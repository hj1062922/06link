package dev.link06.carcontrol;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseArray;

import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@SuppressLint("MissingPermission")
public final class BleKeyService extends Service {
    interface StatusListener {
        void onStatus(int command);
    }

    static final String EXTRA_COMMAND = "command";
    private static StatusListener statusListener;

    static void setStatusListener(StatusListener listener) {
        statusListener = listener;
    }
    private static final String CONNECT = "dev.link06.carcontrol.CONNECT";
    private static final String COMMAND = "dev.link06.carcontrol.COMMAND";
    private static final String STOP = "dev.link06.carcontrol.STOP";
    private static final String PREFS = "ble_radio";
    private static final UUID SERVICE = UUID.fromString("02362AF7-CF3A-11E1-EFDE-0002A5D5C51B");
    private static final UUID WRITE = UUID.fromString("02362A10-CF3A-11E1-EFDE-0002A5D5C51B");
    private static final UUID NOTIFY = UUID.fromString("02362A11-CF3A-11E1-EFDE-0002A5D5C51B");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB");
    private static final long COMMAND_TTL = 15_000;

    public static volatile String currentStatus = "未连接";
    public static volatile boolean isReady;
    public static volatile boolean hasVehicleStatus;
    public static volatile boolean carAllLocked;
    private static volatile int doorMask;
    private static volatile int windowMask;
    private static volatile int trunkState;
    private static volatile int hoodState;
    private static volatile int engineState;
    private static volatile String activeVin = "";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SecureRandom random = new SecureRandom();
    private final ArrayDeque<byte[]> writes = new ArrayDeque<>();
    private BluetoothAdapter adapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeCharacteristic;
    private KeyProfile key;
    private SharedPreferences preferences;
    private byte[] txKey;
    private byte[] idKey;
    private byte[] mobileId;
    private byte[] digitalKey;
    private byte[] vin;
    private byte[] radioRandom;
    private byte[] phoneRandom;
    private byte[] vehicleRandom;
    private byte[] authenticationKey;
    private byte[] phoneKey;
    private byte[] sessionKey;
    private int sequence = 1;
    private int carProtoVer = 3;
    private int controlCounter;
    private int pendingCommand;
    private long pendingAt;
    private int handshakeFailures;
    private int lastCommand;
    private int lastRssi;
    private long lastStatusAt;
    private boolean stopped = true;
    private boolean scanning;
    private boolean writeBusy;
    private boolean peConfirmed;
    private int lastPeSent = -1;
    private int peRetryCount;
    private String carMac;
    private Runnable reconnect;
    private Runnable handshakeTimeout;
    private Runnable lowPower;
    private Runnable peRetry;

    public static void connect(Context context) {
        Intent intent = new Intent(context, BleKeyService.class).setAction(CONNECT);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
        else context.startService(intent);
    }

    public static void disconnect(Context context) {
        context.startService(new Intent(context, BleKeyService.class).setAction(STOP));
    }

    public static boolean matchesVehicle(String vehicleVin) {
        return isReady && vehicleVin != null && vehicleVin.equalsIgnoreCase(activeVin);
    }

    public static void command(Context context, int command) {
        if (command < 1 || command > 7) return;
        Intent intent = new Intent(context, BleKeyService.class).setAction(COMMAND).putExtra(EXTRA_COMMAND, command);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
        else context.startService(intent);
    }

    @Override public void onCreate() {
        super.onCreate();
        preferences = KeyVault.preferences(this, PREFS);
        BluetoothManager manager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        adapter = manager == null ? null : manager.getAdapter();
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel("vehicle_key", "蓝牙车钥匙", NotificationManager.IMPORTANCE_LOW));
        reconnect = () -> {
            if (!stopped && sessionKey == null) startScan(false);
        };
        handshakeTimeout = () -> {
            if (!stopped && sessionKey == null) {
                handshakeFailures++;
                updateStatus("握手超时，等待重连");
                closeGatt();
                if (handshakeFailures >= 4) {
                    handler.postDelayed(reconnect, 60_000);
                    updateStatus("握手连续失败，60秒后重试；请核对钥匙类型");
                } else handler.postDelayed(reconnect, 1500);
            }
        };
        lowPower = () -> {
            if (!stopped && sessionKey == null && gatt == null) startScan(true);
        };
        peRetry = () -> {
            if (stopped || sessionKey == null || gatt == null || peConfirmed || carProtoVer == 1) return;
            if (!KeyVault.preferences(this, "link06_settings").getBoolean("passive_enabled", false)) return;
            if (peRetryCount >= 5) {
                DebugLog.w("BLE", "PE=1 重试达到上限，等待下次重连");
                return;
            }
            peRetryCount++;
            DebugLog.w("BLE", "PE=1 未收到回执，重试第 " + peRetryCount + " 次");
            sendPeSwitch(1);
        };
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? CONNECT : intent.getAction();
        if (STOP.equals(action)) {
            disable();
            return START_NOT_STICKY;
        }
        if (!KeyProfile.getActive(this).isValid()
                || !KeyVault.preferences(this, "link06_settings").getBoolean("passive_enabled", false)) {
            stopCleanly("未启用蓝牙钥匙");
            return START_NOT_STICKY;
        }
        if (!hasPermissions() || adapter == null || !adapter.isEnabled()) {
            stopCleanly("请开启蓝牙并授予附近设备权限");
            return START_NOT_STICKY;
        }
        stopped = false;
        foreground("蓝牙钥匙待连接");
        loadKey();
        if (key == null) return START_NOT_STICKY;
        if (CONNECT.equals(action)) {
            pendingCommand = 0;
            startScan(false);
        } else if (COMMAND.equals(action)) {
            int command = intent.getIntExtra(EXTRA_COMMAND, 0);
            if (command >= 1 && command <= 7) {
                if (sessionKey != null && gatt != null) sendControl(command);
                else {
                    pendingCommand = command;
                    pendingAt = SystemClock.elapsedRealtime();
                    updateStatus("正在连接，准备发送已确认的指令");
                    startScan(false);
                }
            }
        }
        return CONNECT.equals(action) ? START_STICKY : START_NOT_STICKY;
    }

    private boolean hasPermissions() {
        return Build.VERSION.SDK_INT < 31
                || checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private void loadKey() {
        try {
            key = null;
            key = KeyProfile.getActive(this);
            if (!key.isValid()) {
                key = null;
                stopCleanly("未配置有效的 DK1.5 钥匙");
                return;
            }
            activeVin = key.vin;
            vin = Dk15Crypto.vin(key.vin);
            txKey = key.txKeyBytes();
            idKey = key.idKeyBytes();
            mobileId = key.mobileIdBytes();
            digitalKey = key.dkBytes();
            carMac = preferences.getString("mac_" + key.dkId, null);
        } catch (Exception error) {
            key = null;
            stopCleanly("钥匙读取失败，请重新同步");
        }
    }

    private void startScan(boolean powerSaving) {
        if (stopped || gatt != null || key == null || !key.isValid()) return;
        stopScan();
        try {
            scanner = adapter.getBluetoothLeScanner();
            if (scanner == null) {
                stopCleanly("无法获取蓝牙扫描器");
                return;
            }
            List<ScanFilter> filters = null;
            if (powerSaving && carMac != null) {
                filters = Collections.singletonList(new ScanFilter.Builder().setDeviceAddress(carMac).build());
            }
            scanner.startScan(filters, new ScanSettings.Builder()
                    .setScanMode(powerSaving ? ScanSettings.SCAN_MODE_LOW_POWER : ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build(), scanCallback);
            scanning = true;
            updateStatus(powerSaving ? "低功耗等待车辆" : "正在寻找已绑定的车辆");
            handler.removeCallbacks(lowPower);
            if (!powerSaving) {
                handler.postDelayed(lowPower, 12_000);
            }
        } catch (Exception error) {
            updateStatus("蓝牙扫描失败：" + error.getMessage());
            handler.postDelayed(reconnect, 5000);
        }
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override public void onScanFailed(int errorCode) {
            scanning = false;
            updateStatus("扫描失败（" + errorCode + "），稍后重试");
            handler.postDelayed(reconnect, 5000);
        }

        @Override public void onScanResult(int callbackType, ScanResult result) {
            if (stopped || gatt != null || result.getDevice() == null) return;
            ScanRecord record = result.getScanRecord();
            SparseArray<byte[]> manufacturers = record == null ? null : record.getManufacturerSpecificData();
            if (manufacturers == null) return;
            for (int i = 0; i < manufacturers.size(); i++) {
                byte[] data = manufacturers.valueAt(i);
                if (data == null) continue;
                int offset = data.length == 19 ? 5 : data.length == 23 ? 9 : -1;
                if (offset < 0 || data[offset] != vin[15] || data[offset + 1] != vin[16]) continue;
                byte[] tag = Arrays.copyOfRange(data, offset + 2, offset + 6);
                byte[] random = Arrays.copyOfRange(data, offset + 6, offset + 14);
                try {
                    if (!Arrays.equals(Dk15Crypto.broadcastTag(txKey, random), tag)) continue;
                    radioRandom = random;
                    carProtoVer = (data.length >= 2 && (data[0] & 255) == 0 && (data[1] & 255) == 1) ? 1 : 3;
                    carMac = result.getDevice().getAddress();
                    preferences.edit().putString("mac_" + key.dkId, carMac).apply();
                    lastRssi = result.getRssi();
                    stopScan();
                    DebugLog.w("BLE", "命中车辆广播 protoVer=" + carProtoVer + " rssi=" + lastRssi);
                    updateStatus("已验证车辆广播，正在连接");
                    gatt = result.getDevice().connectGatt(BleKeyService.this, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
                    return;
                } catch (Exception error) {
                    DebugLog.w("BLE", "广播校验异常: " + error.getMessage());
                    continue;
                }
            }
        }
    };

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt bluetoothGatt, int status, int newState) {
            if (bluetoothGatt != gatt) return;
            if (newState == BluetoothGatt.STATE_CONNECTED) {
                updateStatus("已连接，读取钥匙服务");
                bluetoothGatt.discoverServices();
            } else if (newState == BluetoothGatt.STATE_DISCONNECTED) {
                sessionKey = null;
                isReady = false;
                hasVehicleStatus = false;
                peConfirmed = false;
                closeGatt();
                if (!stopped) {
                    updateStatus("连接已断开，等待车辆");
                    handler.postDelayed(reconnect, 2000);
                }
            }
        }

        @Override public void onServicesDiscovered(BluetoothGatt bluetoothGatt, int status) {
            BluetoothGattService service = bluetoothGatt.getService(SERVICE);
            if (status != BluetoothGatt.GATT_SUCCESS || service == null) {
                updateStatus("车辆不是受支持的 DK1.5 钥匙服务");
                closeGatt();
                handler.postDelayed(reconnect, 5000);
                return;
            }
            writeCharacteristic = service.getCharacteristic(WRITE);
            BluetoothGattCharacteristic notify = service.getCharacteristic(NOTIFY);
            if (writeCharacteristic == null || notify == null) {
                stopCleanly("钥匙读写通道不完整");
                return;
            }
            bluetoothGatt.setCharacteristicNotification(notify, true);
            BluetoothGattDescriptor descriptor = notify.getDescriptor(CCCD);
            if (descriptor == null) {
                bluetoothGatt.requestMtu(247);
                return;
            }
            byte[] value = (notify.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                    ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
            if (Build.VERSION.SDK_INT >= 33) bluetoothGatt.writeDescriptor(descriptor, value);
            else {
                descriptor.setValue(value);
                bluetoothGatt.writeDescriptor(descriptor);
            }
        }

        @Override public void onDescriptorWrite(BluetoothGatt bluetoothGatt, BluetoothGattDescriptor descriptor, int status) {
            bluetoothGatt.requestMtu(247);
        }

        @Override public void onMtuChanged(BluetoothGatt bluetoothGatt, int mtu, int status) {
            if (mtu < 100) {
                updateStatus("车辆蓝牙 MTU 不足，无法传递钥匙");
                closeGatt();
                return;
            }
            updateStatus("正在验证数字钥匙");
            write("123456".getBytes());
            handler.removeCallbacks(handshakeTimeout);
            handler.postDelayed(handshakeTimeout, 5000);
            handler.postDelayed(() -> {
                if (gatt != null && sessionKey == null && !stopped) {
                    try {
                        write(Dk15Crypto.frame(carProtoVer, 1, Dk15Crypto.confirmation(txKey, radioRandom), nextSequence()));
                    } catch (Exception error) {
                        updateStatus("无法发起钥匙握手");
                    }
                }
            }, 800);
        }

        @Override public void onCharacteristicChanged(BluetoothGatt bluetoothGatt, BluetoothGattCharacteristic characteristic, byte[] value) {
            onFrame(value);
        }

        @Override public void onCharacteristicChanged(BluetoothGatt bluetoothGatt, BluetoothGattCharacteristic characteristic) {
            if (Build.VERSION.SDK_INT < 33) {
                onFrame(characteristic.getValue());
            }
        }

        @Override public void onCharacteristicWrite(BluetoothGatt bluetoothGatt, BluetoothGattCharacteristic characteristic, int status) {
            writeBusy = false;
            if (status != BluetoothGatt.GATT_SUCCESS) {
                updateStatus("蓝牙写入失败，未重复发送车控");
                closeGatt();
                handler.postDelayed(reconnect, 2000);
            } else nextWrite();
        }

        @Override public void onReadRemoteRssi(BluetoothGatt bluetoothGatt, int rssi, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS) lastRssi = rssi;
        }
    };

    private void onFrame(byte[] frame) {
        if (!Dk15Crypto.validFrame(frame)) {
            updateStatus("收到无效蓝牙帧");
            return;
        }
        int length = ((frame[2] & 255) << 8) | (frame[3] & 255);
        int command = ((frame[4] & 255) << 8) | (frame[5] & 255);
        byte[] payload = Arrays.copyOfRange(frame, 8, length);
        try {
            if (command <= 5 && sessionKey != null) return;
            if (command == 1) {
                phoneRandom = new byte[8];
                random.nextBytes(phoneRandom);
                byte[] plaintext = ByteBuffer.allocate(40).put(mobileId).put(phoneRandom).put(digitalKey, 0, 16).array();
                write(Dk15Crypto.frame(carProtoVer, 2, Dk15Crypto.gcm(javax.crypto.Cipher.ENCRYPT_MODE, txKey, plaintext), nextSequence()));
            } else if (command == 2) {
                requireAccepted(payload);
                byte[] plaintext = Dk15Crypto.gcm(javax.crypto.Cipher.DECRYPT_MODE, txKey, Arrays.copyOfRange(payload, 2, payload.length));
                if (plaintext.length < 25) throw new IllegalStateException("车辆随机数不完整");
                vehicleRandom = Arrays.copyOfRange(plaintext, 17, 25);
                byte[] proof = ByteBuffer.allocate(25).put(vin).put(vehicleRandom).array();
                write(Dk15Crypto.frame(carProtoVer, 3, Dk15Crypto.gcm(javax.crypto.Cipher.ENCRYPT_MODE, idKey, proof), nextSequence()));
            } else if (command == 3) {
                requireAccepted(payload);
                Dk15Crypto.gcm(javax.crypto.Cipher.DECRYPT_MODE, idKey, Arrays.copyOfRange(payload, 2, payload.length));
                write(Dk15Crypto.frame(carProtoVer, 4, Dk15Crypto.gcm(javax.crypto.Cipher.ENCRYPT_MODE, idKey, digitalKey), nextSequence()));
            } else if (command == 4) {
                requireAccepted(payload);
                authenticationKey = Dk15Crypto.authenticationKey(idKey, mobileId, phoneRandom, vin, vehicleRandom, digitalKey);
                phoneKey = new byte[32];
                random.nextBytes(phoneKey);
                write(Dk15Crypto.frame(carProtoVer, 5, Dk15Crypto.gcm(javax.crypto.Cipher.ENCRYPT_MODE, authenticationKey, phoneKey), nextSequence()));
            } else if (command == 5) {
                requireAccepted(payload);
                byte[] vehicleKey = Dk15Crypto.gcm(javax.crypto.Cipher.DECRYPT_MODE, authenticationKey, Arrays.copyOfRange(payload, 2, payload.length));
                if (vehicleKey.length != 32) throw new IllegalStateException("车辆会话密钥不完整");
                sessionKey = Dk15Crypto.sessionKey(authenticationKey, vehicleKey, phoneKey, vin, mobileId);
                controlCounter = Dk15Crypto.counter(phoneKey, vehicleKey);
                isReady = true;
                handshakeFailures = 0;
                peRetryCount = 0;
                lastPeSent = -1;
                handler.removeCallbacks(handshakeTimeout);
                DebugLog.w("BLE", "DK1.5 握手完成 protoVer=" + carProtoVer);
                updateStatus("蓝牙钥匙已就绪");
                sendPreSync();
                handler.postDelayed(() -> {
                    if (!stopped && sessionKey != null && gatt != null) {
                        sendPeSwitch(2);
                    }
                }, 600);
                if (pendingCommand != 0) {
                    if (SystemClock.elapsedRealtime() - pendingAt <= COMMAND_TTL) sendControl(pendingCommand);
                    else updateStatus("排队指令已过期，未发送");
                    pendingCommand = 0;
                }
            } else if (command == 0x0100) {
                if (lastCommand != 0) updateStatus("车端已响应指令 " + lastCommand + "，等待状态同步");
            } else if (command == 0x0101) {
                byte[] result = Dk15Crypto.gcm(javax.crypto.Cipher.DECRYPT_MODE, sessionKey, payload);
                write(Dk15Crypto.frame(carProtoVer, 0x2000, new byte[]{-1}, 0));
                int code = result.length >= 2 ? ((result[0] & 255) << 8) | (result[1] & 255) : 0;
                DebugLog.w("BLE", "0101 回执 cmd=" + lastCommand + " code=0x" + Integer.toHexString(code));
                updateStatus("车端已确认指令 " + lastCommand);
                notifyCommand(lastCommand);
            } else if (command == 0x0102) {
                parseStatus(Dk15Crypto.gcm(javax.crypto.Cipher.DECRYPT_MODE, sessionKey, payload));
            } else if (command == 0x0501) {
                handlePeResponse(payload);
            }
        } catch (Exception error) {
            DebugLog.w("BLE", "帧处理异常 cmd=0x" + Integer.toHexString(command) + " err=" + error.getMessage());
            if (sessionKey == null) {
                updateStatus("钥匙协议校验失败，等待重连");
                closeGatt();
                handler.postDelayed(reconnect, 2500);
            }
        }
    }

    private static void requireAccepted(byte[] payload) {
        if (!Dk15Crypto.accepted(payload)) throw new IllegalStateException("车辆拒绝了钥匙");
    }

    private void sendPreSync() {
        if (sessionKey == null) return;
        try {
            int seq = nextSequence();
            int time = (int) (System.currentTimeMillis() / 1000);
            byte[] data = {(byte) (seq >> 8), (byte) seq, (byte) (time >> 24), (byte) (time >> 16),
                    (byte) (time >> 8), (byte) time, 1, 1, 0, 3, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0};
            System.arraycopy(mobileId, 0, data, 12, 8);
            write(Dk15Crypto.frame(carProtoVer, 0x0109, Dk15Crypto.gcm(javax.crypto.Cipher.ENCRYPT_MODE, sessionKey, data), seq));
        } catch (Exception error) {
            updateStatus("车辆状态同步失败");
        }
    }

    private void sendControl(int command) {
        if (sessionKey == null || gatt == null || command < 1 || command > 7) return;
        try {
            byte[] nonce = new byte[8];
            random.nextBytes(nonce);
            ByteBuffer data = ByteBuffer.allocate(14).put((byte) 0).put((byte) command).putInt(controlCounter++).put(nonce);
            lastCommand = command;
            write(Dk15Crypto.frame(carProtoVer, 0x0100, Dk15Crypto.gcm(javax.crypto.Cipher.ENCRYPT_MODE, sessionKey, data.array()), nextSequence()));
            DebugLog.w("BLE", "发送蓝牙控车 cmd=" + command);
            updateStatus("已发送指令 " + command + "，等待车端确认");
        } catch (Exception error) {
            updateStatus("指令加密失败，未发送");
        }
    }

    private void sendPeSwitch(int value) {
        handler.removeCallbacks(peRetry);
        if (carProtoVer == 1) {
            DebugLog.w("BLE", "protoVer=1 不支持 0501 PE 开关，跳过");
            return;
        }
        if (sessionKey == null || (value == 1 && !KeyVault.preferences(this, "link06_settings").getBoolean("passive_enabled", false))) return;
        lastPeSent = value;
        try {
            write(Dk15Crypto.frame(carProtoVer, 0x0501, Dk15Crypto.gcm(javax.crypto.Cipher.ENCRYPT_MODE, sessionKey, new byte[]{(byte) value}), nextSequence()));
            DebugLog.w("BLE", "发送 0501 PE=" + value);
            if (value == 1 || value == 2) {
                handler.postDelayed(peRetry, peRetryCount < 3 ? 3500 : 6000);
            }
            updateStatus(value == 2 ? "正在查询车端无感进入状态" : value == 1 ? "正在启用车端无感进入" : "正在停用本钥匙无感进入");
        } catch (Exception error) {
            updateStatus("无感进入设置失败");
        }
    }

    private void handlePeResponse(byte[] payload) {
        int sent = lastPeSent;
        lastPeSent = -1;
        if (payload.length < 4 || payload[2] != (byte) 0x90 || payload[3] != 0) {
            DebugLog.w("BLE", "0501 未成功 len=" + payload.length);
            updateStatus("车端未确认无感进入设置");
            return;
        }
        boolean on = payload[1] == 1;
        peConfirmed = on;
        DebugLog.w("BLE", "0501 回执 sent=" + sent + " switch=" + (payload[0] & 255) + " status=" + (payload[1] & 255));
        if (on) {
            peRetryCount = 0;
            handler.removeCallbacks(peRetry);
            updateStatus("无感进入已开启 · 由车辆判断靠近与离车");
        } else {
            updateStatus("车端无感进入未开启");
            if (sent == 2 && KeyVault.preferences(this, "link06_settings").getBoolean("passive_enabled", false)) {
                peRetryCount = 0;
                sendPeSwitch(1);
            }
        }
    }

    private void parseStatus(byte[] data) {
        if (data.length < 8) return;
        doorMask = ((data[0] & 3) != 0 ? 1 : 0) | (((data[0] >> 2) & 3) != 0 ? 2 : 0)
                | (((data[0] >> 4) & 3) != 0 ? 4 : 0) | (((data[0] >> 6) & 3) != 0 ? 8 : 0);
        boolean lockKnown = true;
        for (int i = 0; i < 4; i++) if (((data[1] >> (i * 2)) & 3) > 1) lockKnown = false;
        carAllLocked = lockKnown && (data[1] & 255) == 0x55;
        windowMask = ((data[2] & 3) != 0 ? 1 : 0) | (((data[2] >> 2) & 3) != 0 ? 2 : 0)
                | (((data[2] >> 4) & 3) != 0 ? 4 : 0) | (((data[2] >> 6) & 3) != 0 ? 8 : 0);
        hoodState = (data[3] >> 2) & 3;
        trunkState = (data[3] >> 4) & 3;
        engineState = (data[4] >> 5) & 3;
        hasVehicleStatus = lockKnown;
        lastStatusAt = SystemClock.elapsedRealtime();
        updateStatus(peConfirmed ? "无感进入已开启 · " + (carAllLocked ? "已上锁" : "未完全上锁")
                : "蓝牙已连接 · " + (lockKnown ? carAllLocked ? "已上锁" : "未完全上锁" : "锁止状态未知"));
        broadcast(0);
    }

    private int nextSequence() {
        return sequence++ & 65535;
    }

    private void write(byte[] data) {
        if (gatt == null || writeCharacteristic == null) return;
        writes.add(data);
        if (!writeBusy) nextWrite();
    }

    private void nextWrite() {
        byte[] data = writes.poll();
        if (data == null || gatt == null) return;
        writeBusy = true;
        boolean accepted;
        if (Build.VERSION.SDK_INT >= 33) {
            accepted = gatt.writeCharacteristic(writeCharacteristic, data, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
                    == android.bluetooth.BluetoothStatusCodes.SUCCESS;
        } else {
            writeCharacteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
            writeCharacteristic.setValue(data);
            accepted = gatt.writeCharacteristic(writeCharacteristic);
        }
        if (!accepted) {
            writeBusy = false;
            writes.clear();
            updateStatus("蓝牙写入队列失败");
            closeGatt();
        }
    }

    private final Runnable rssi = new Runnable() {
        @Override public void run() {
            if (!stopped && gatt != null && sessionKey != null) {
                gatt.readRemoteRssi();
                handler.postDelayed(this, 6000);
            }
        }
    };

    private void updateStatus(String value) {
        currentStatus = value;
        isReady = sessionKey != null;
        if (isReady) {
            handler.removeCallbacks(rssi);
            handler.postDelayed(rssi, 6000);
        }
        foreground(value);
        broadcast(0);
    }

    private void foreground(String value) {
        if (stopped) return;
        Intent launch = new Intent(this, MainActivity.class);
        Notification notification = new Notification.Builder(this, "vehicle_key")
                .setContentTitle("Link06 蓝牙钥匙").setContentText(value)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentIntent(PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE))
                .setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(6, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(6, notification);
    }

    private void notifyCommand(int command) {
        broadcast(command);
    }

    private void broadcast(int command) {
        StatusListener listener = statusListener;
        if (listener != null) handler.post(() -> listener.onStatus(command));
    }

    public static LynkCloudClient.VehicleStatus snapshot(LynkCloudClient.VehicleStatus previous) {
        if (!hasVehicleStatus) return previous;
        LynkCloudClient.VehicleStatus status = previous == null ? new LynkCloudClient.VehicleStatus() : previous;
        status.hasDoorLockStatus = true;
        status.allDoorsLocked = carAllLocked;
        for (int i = 0; i < 4; i++) {
            status.doorOpen[i] = (doorMask & (1 << i)) != 0;
            status.doorOpenState[i] = status.doorOpen[i] ? 1 : 0;
            status.winPos[i] = (windowMask & (1 << i)) != 0 ? 100 : 0;
        }
        status.anyDoorOpen = doorMask != 0;
        status.winState = windowMask == 0 ? 0 : 2;
        status.trunkState = trunkState;
        status.hoodState = hoodState;
        status.trunkOpen = trunkState == 1;
        status.hoodOpen = hoodState == 1;
        if (engineState == 1) status.engineStatus = "engine_running";
        return status;
    }

    private void stopScan() {
        if (scanner != null && scanning) {
            try { scanner.stopScan(scanCallback); } catch (Exception ignored) { }
        }
        scanning = false;
        handler.removeCallbacks(lowPower);
    }

    private void closeGatt() {
        stopScan();
        handler.removeCallbacks(handshakeTimeout);
        handler.removeCallbacks(peRetry);
        writes.clear();
        writeBusy = false;
        sessionKey = null;
        isReady = false;
        hasVehicleStatus = false;
        lastCommand = 0;
        lastPeSent = -1;
        peRetryCount = 0;
        if (gatt != null) {
            try { gatt.disconnect(); } catch (Exception ignored) { }
            try { gatt.close(); } catch (Exception ignored) { }
            gatt = null;
        }
    }

    private void disable() {
        stopped = true;
        pendingCommand = 0;
        if (sessionKey != null && peConfirmed) {
            sendPeSwitch(0);
            handler.postDelayed(() -> stopCleanly("无感进入服务已停止"), 600);
        } else stopCleanly("蓝牙钥匙已停止");
    }

    private void stopCleanly(String value) {
        stopped = true;
        pendingCommand = 0;
        closeGatt();
        handler.removeCallbacksAndMessages(null);
        currentStatus = value;
        isReady = false;
        hasVehicleStatus = false;
        peConfirmed = false;
        broadcast(0);
        stopForeground(true);
        stopSelf();
    }

    @Override public void onDestroy() {
        stopped = true;
        pendingCommand = 0;
        closeGatt();
        handler.removeCallbacksAndMessages(null);
        currentStatus = "未连接";
        isReady = false;
        hasVehicleStatus = false;
        peConfirmed = false;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
