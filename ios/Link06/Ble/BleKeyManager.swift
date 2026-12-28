import Foundation
import CoreBluetooth
import Combine
import Security
import UIKit

final class BleKeyManager: NSObject, ObservableObject {
    static let shared = BleKeyManager()

    private static let serviceUUID = CBUUID(string: "02362AF7-CF3A-11E1-EFDE-0002A5D5C51B")
    private static let shortServiceUUID = CBUUID(string: "2AF7")
    private static let writeUUID = CBUUID(string: "02362A10-CF3A-11E1-EFDE-0002A5D5C51B")
    private static let notifyUUID = CBUUID(string: "02362A11-CF3A-11E1-EFDE-0002A5D5C51B")
    private static let commandTTL: TimeInterval = 15
    private static let minRssi: Int = -88
    private static let cycleFireInterval: TimeInterval = 25

    @Published private(set) var currentStatus: String = "未连接"
    @Published private(set) var isReady: Bool = false
    @Published private(set) var peConfirmed: Bool = false
    @Published private(set) var hasVehicleStatus: Bool = false
    @Published private(set) var carAllLocked: Bool = false
    @Published private(set) var lastRssi: Int = 0
    @Published private(set) var activeVin: String = ""
    @Published private(set) var protoVer: Int = 3
    @Published private(set) var cycleFireActive: Bool = false
    @Published private(set) var advHasServiceUUID: Bool? = nil
    @Published private(set) var recentLogs: [String] = []

    private var doorMask: Int = 0
    private var windowMask: Int = 0
    private var trunkState: Int = -1
    private var hoodState: Int = -1
    private var engineState: Int = 0
    private var eptReady: Int = 0
    private var sunroofState: Int = 0

    var onCommandConfirmed: ((Int) -> Void)?
    var onStatusUpdated: (() -> Void)?

    private var central: CBCentralManager!
    private var peripheral: CBPeripheral?
    private var writeChar: CBCharacteristic?

    private var key: KeyProfile?
    private var txKey = Data()
    private var idKey = Data()
    private var mobileId = Data()
    private var digitalKey = Data()
    private var vinBytes = Data()

    private var radioRandom = Data()
    private var phoneRandom = Data()
    private var vehicleRandom = Data()
    private var authKey = Data()
    private var phoneKey = Data()
    private var sessionKey: Data?

    private var sequence: UInt16 = 1
    private var carProtoVer: Int = 3
    private var controlCounter: UInt32 = 0
    private var pendingCommand: Int = 0
    private var pendingAt: Date = .distantPast
    private var lastCommand: Int = 0
    private var lastCommandIsSilent: Bool = false
    private var handshakeFailures: Int = 0
    private var lastPeSent: Int = -1
    private var peRetryCount: Int = 0
    private var stopped: Bool = true
    private var isInBackground: Bool = false
    private var writeBusy: Bool = false
    private var writeQueue: [Data] = []

    private var reconnectWork: DispatchWorkItem?
    private var handshakeWork: DispatchWorkItem?
    private var peRetryWork: DispatchWorkItem?
    private var cycleFireInitialWork: DispatchWorkItem?
    private var rssiTimer: Timer?
    private var cycleFireTimer: Timer?
    private var lifecycleObservers: [NSObjectProtocol] = []
    private var bgTaskId: UIBackgroundTaskIdentifier = .invalid

    private override init() {
        super.init()
        isInBackground = Thread.isMainThread ? (UIApplication.shared.applicationState == .background) : false
        central = CBCentralManager(
            delegate: self,
            queue: .main,
            options: [
                CBCentralManagerOptionRestoreIdentifierKey: "dev.link06.ble.central",
                CBCentralManagerOptionShowPowerAlertKey: true
            ]
        )
        let bg = NotificationCenter.default.addObserver(
            forName: UIApplication.didEnterBackgroundNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.handleAppBackgrounded()
        }
        let fg = NotificationCenter.default.addObserver(
            forName: UIApplication.willEnterForegroundNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.handleAppForegrounded()
        }
        lifecycleObservers = [bg, fg]
    }

    var isPassiveEnabled: Bool {
        UserDefaults.standard.bool(forKey: "passive_enabled")
    }

    var isCycleFireEnabled: Bool {
        UserDefaults.standard.object(forKey: "ble_cycle_fire") as? Bool ?? true
    }

    func setCycleFireEnabled(_ enabled: Bool) {
        UserDefaults.standard.set(enabled, forKey: "ble_cycle_fire")
        if enabled {
            scheduleCycleFireIfNeeded(immediateDelay: 1.5)
        } else {
            stopCycleFire()
        }
    }

    func matchesVehicle(_ vin: String) -> Bool {
        isReady && !vin.isEmpty && vin.caseInsensitiveCompare(activeVin) == .orderedSame
    }

    func connect(force: Bool = false) {
        guard force || isPassiveEnabled else {
            stopCleanly("未启用蓝牙钥匙")
            return
        }
        guard loadKey() else { return }
        stopped = false
        pendingCommand = 0
        if sessionKey != nil && peripheral != nil {
            if isPassiveEnabled {
                if carProtoVer == 1 {
                    updateStatus("已连 v1 蓝牙钥匙（不支持车端 0501 无感开关）")
                } else if !peConfirmed {
                    peRetryCount = 0
                    sendPeSwitch(2)
                }
                scheduleCycleFireIfNeeded(immediateDelay: 1.5)
            }
            return
        }
        if central.state == .poweredOn {
            startScanOrPendingConnect()
        } else {
            updateStatus("等待系统蓝牙就绪")
        }
    }

    func disconnect() {
        stopped = true
        pendingCommand = 0
        stopCycleFire()
        if sessionKey != nil && peConfirmed {
            sendPeSwitch(0)
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in
                self?.stopCleanly("无感进入服务已停止")
            }
        } else {
            stopCleanly("蓝牙钥匙已停止")
        }
    }

    func sendCommand(_ command: Int) {
        guard (1...8).contains(command) else { return }
        guard loadKey() else { return }
        if command == 8 {
            if sessionKey != nil && peripheral != nil {
                sendControl(8, silent: true)
            }
            return
        }
        stopped = false
        if sessionKey != nil && peripheral != nil {
            sendControl(command, silent: false)
        } else {
            pendingCommand = command
            pendingAt = Date()
            updateStatus("正在连接，准备发送指令")
            if central.state == .poweredOn {
                startScanOrPendingConnect()
            }
        }
    }

    func applySnapshot(to previous: VehicleStatus?) -> VehicleStatus? {
        guard hasVehicleStatus else { return previous }
        var st = previous ?? VehicleStatus()
        st.hasDoorLockStatus = true
        st.allDoorsLocked = carAllLocked
        for i in 0..<4 {
            st.doorOpen[i] = (doorMask & (1 << i)) != 0
            st.doorOpenState[i] = st.doorOpen[i] ? 1 : 0
            st.winPos[i] = (windowMask & (1 << i)) != 0 ? 100 : 0
        }
        st.anyDoorOpen = doorMask != 0
        st.winState = windowMask == 0 ? 0 : 2
        st.trunkState = trunkState
        st.hoodState = hoodState
        st.trunkOpen = trunkState == 1
        st.hoodOpen = hoodState == 1
        if engineState == 1 || engineState == 3 {
            st.engineStatus = "engine_running"
        } else if engineState == 0 {
            st.engineStatus = "engine_off"
        }
        return st
    }

    // MARK: - Internal State

    @discardableResult
    private func loadKey() -> Bool {
        let profile = KeychainStore.loadKeyProfile()
        guard profile.isValid else {
            key = nil
            stopCleanly("未配置有效的 DK1.5 钥匙")
            return false
        }
        key = profile
        activeVin = profile.vin
        vinBytes = Dk15Crypto.vinBytes(profile.vin)
        txKey = profile.txKeyBytes
        idKey = profile.idKeyBytes
        mobileId = profile.mobileIdBytes
        digitalKey = profile.dkBytes
        return true
    }

    static func mergeScanServiceUUIDs(defaults: [String], cached: [String]) -> [String] {
        var seen = Set<String>()
        var out: [String] = []
        for raw in defaults + cached {
            let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            guard !trimmed.isEmpty, seen.insert(trimmed).inserted else { continue }
            out.append(trimmed)
        }
        return out
    }

    private func backgroundScanUUIDs() -> [CBUUID] {
        let cached = activeVin.isEmpty
            ? []
            : (UserDefaults.standard.stringArray(forKey: "ble_adv_uuids_\(activeVin)") ?? [])
        let merged = Self.mergeScanServiceUUIDs(
            defaults: [Self.serviceUUID.uuidString, Self.shortServiceUUID.uuidString],
            cached: cached
        )
        return merged.map { CBUUID(string: $0) }
    }

    private func beginBgTask() {
        guard bgTaskId == .invalid else { return }
        bgTaskId = UIApplication.shared.beginBackgroundTask(withName: "Link06BleHandshake") { [weak self] in
            self?.endBgTask()
        }
    }

    private func endBgTask() {
        guard bgTaskId != .invalid else { return }
        let id = bgTaskId
        bgTaskId = .invalid
        UIApplication.shared.endBackgroundTask(id)
    }

    private func startScanOrPendingConnect() {
        guard !stopped, peripheral == nil, key != nil, central.state == .poweredOn else { return }
        central.stopScan()
        if isInBackground {
            // iOS suspends nil-service scans in background; scan with all known car service UUIDs.
            let uuids = backgroundScanUUIDs()
            central.scanForPeripherals(withServices: uuids, options: nil)
            appendLog("切换后台服务过滤扫描 (\(uuids.map(\.uuidString).joined(separator: ",")))")
        } else {
            // Scan broadly in foreground so manufacturer-data-only vehicle ads match reliably.
            central.scanForPeripherals(withServices: nil, options: [CBCentralManagerScanOptionAllowDuplicatesKey: true])
            appendLog("开始前台广播扫描 (RSSI >= \(Self.minRssi) dBm)")
        }
        updateStatus("正在寻找已绑定的车辆")
    }

    private func handleAppBackgrounded() {
        isInBackground = true
        if !stopped && peripheral != nil && (!isReady || (isPassiveEnabled && !peConfirmed && carProtoVer != 1)) {
            // Keep brief background budget so an in-flight handshake or 0501 PE enable finishes cleanly.
            beginBgTask()
        }
        if !stopped && peripheral == nil && key != nil && central.state == .poweredOn {
            startScanOrPendingConnect()
        }
    }

    private func handleAppForegrounded() {
        isInBackground = false
        endBgTask()
        if !stopped && peripheral == nil && key != nil && central.state == .poweredOn {
            startScanOrPendingConnect()
        }
    }

    private func appendLog(_ message: String) {
        let df = DateFormatter()
        df.locale = Locale(identifier: "en_US_POSIX")
        df.dateFormat = "HH:mm:ss"
        let line = "[\(df.string(from: Date()))] \(message)"
        recentLogs.append(line)
        if recentLogs.count > 30 {
            recentLogs.removeFirst(recentLogs.count - 30)
        }
    }

    private func scheduleReconnect(after seconds: TimeInterval) {
        reconnectWork?.cancel()
        guard !stopped else { return }
        let work = DispatchWorkItem { [weak self] in
            guard let self = self, !self.stopped, self.sessionKey == nil else { return }
            self.startScanOrPendingConnect()
        }
        reconnectWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + seconds, execute: work)
    }

    private func closePeripheral() {
        central.stopScan()
        reconnectWork?.cancel()
        handshakeWork?.cancel()
        peRetryWork?.cancel()
        stopCycleFire()
        rssiTimer?.invalidate()
        rssiTimer = nil
        writeBusy = false
        writeQueue.removeAll()
        sessionKey = nil
        isReady = false
        hasVehicleStatus = false
        peConfirmed = false
        lastCommand = 0
        lastCommandIsSilent = false
        lastPeSent = -1
        peRetryCount = 0
        eptReady = 0
        sunroofState = 0
        writeChar = nil
        if let p = peripheral {
            p.delegate = nil
            central.cancelPeripheralConnection(p)
            peripheral = nil
        }
        endBgTask()
    }

    private func stopCleanly(_ status: String) {
        stopped = true
        pendingCommand = 0
        closePeripheral()
        updateStatus(status)
    }

    private func updateStatus(_ text: String) {
        currentStatus = text
        isReady = sessionKey != nil
        onStatusUpdated?()
    }

    private func nextSequence() -> UInt16 {
        let cur = sequence
        sequence &+= 1
        return cur
    }

    private func enqueueWrite(_ data: Data) {
        guard peripheral != nil, writeChar != nil else { return }
        writeQueue.append(data)
        flushWrites()
    }

    private func flushWrites() {
        guard let p = peripheral, let ch = writeChar else { return }
        let supportsNoResp = ch.properties.contains(.writeWithoutResponse)
        let supportsWithResp = ch.properties.contains(.write)
        let maxNoResp = supportsNoResp ? p.maximumWriteValueLength(for: .withoutResponse) : 0
        while !writeQueue.isEmpty {
            let nextLen = writeQueue[0].count
            let useNoResp = supportsNoResp && (nextLen <= maxNoResp || !supportsWithResp)
            if useNoResp {
                if !p.canSendWriteWithoutResponse { return }
                let packet = writeQueue.removeFirst()
                p.writeValue(packet, for: ch, type: .withoutResponse)
            } else {
                if writeBusy { return }
                writeBusy = true
                let packet = writeQueue.removeFirst()
                p.writeValue(packet, for: ch, type: .withResponse)
                return
            }
        }
    }

    // MARK: - DK1.5 Handshake & Protocol

    private func beginHandshake() {
        guard let p = peripheral, let ch = writeChar else { return }
        let maxNoResp = ch.properties.contains(.writeWithoutResponse) ? p.maximumWriteValueLength(for: .withoutResponse) : 0
        let maxWithResp = ch.properties.contains(.write) ? p.maximumWriteValueLength(for: .withResponse) : 0
        let maxLen = max(maxNoResp, maxWithResp)
        if maxLen < 60 {
            updateStatus("车辆蓝牙 MTU 不足 (\(maxLen))")
            closePeripheral()
            scheduleReconnect(after: 3)
            return
        }
        updateStatus("正在验证数字钥匙")
        enqueueWrite(Data("123456".utf8))

        handshakeWork?.cancel()
        let timeout = DispatchWorkItem { [weak self] in
            guard let self = self, !self.stopped, self.sessionKey == nil else { return }
            self.handshakeFailures += 1
            self.updateStatus(self.handshakeFailures >= 4 ? "握手连续失败，60秒后重试" : "握手超时，等待重连")
            self.closePeripheral()
            self.scheduleReconnect(after: self.handshakeFailures >= 4 ? 60 : 1.5)
        }
        handshakeWork = timeout
        DispatchQueue.main.asyncAfter(deadline: .now() + 5, execute: timeout)

        DispatchQueue.main.asyncAfter(deadline: .now() + 0.8) { [weak self] in
            guard let self = self, self.peripheral != nil, self.sessionKey == nil, !self.stopped else { return }
            let confirm = Dk15Crypto.confirmation(communicationKey: self.txKey, radioRandom: self.radioRandom)
            self.enqueueWrite(Dk15Crypto.frame(version: self.carProtoVer, command: 1, payload: confirm, sequence: self.nextSequence()))
        }
    }

    private func onFrame(_ frame: Data) {
        guard Dk15Crypto.validFrame(frame) else {
            updateStatus("收到无效蓝牙帧")
            return
        }
        let bytes = Data(frame)
        let length = (Int(bytes[2]) << 8) | Int(bytes[3])
        let command = (UInt16(bytes[4]) << 8) | UInt16(bytes[5])
        let payload = Data(bytes[8..<length])

        do {
            if command <= 5 && sessionKey != nil { return }
            switch command {
            case 1:
                phoneRandom = randomBytes(8)
                var plain = Data(capacity: 40)
                plain.append(mobileId)
                plain.append(phoneRandom)
                plain.append(digitalKey.prefix(16))
                let enc = try Dk15Crypto.gcmEncrypt(key: txKey, plaintext: plain)
                enqueueWrite(Dk15Crypto.frame(version: carProtoVer, command: 2, payload: enc, sequence: nextSequence()))

            case 2:
                try requireAccepted(payload)
                let plain = try Dk15Crypto.gcmDecrypt(key: txKey, ciphertextAndTag: Data(payload.dropFirst(2)))
                guard plain.count >= 25 else { throw Dk15Error.invalidLength("车辆随机数不完整") }
                vehicleRandom = Data(plain[17..<25])
                var proof = Data(capacity: 25)
                proof.append(vinBytes)
                proof.append(vehicleRandom)
                let enc = try Dk15Crypto.gcmEncrypt(key: idKey, plaintext: proof)
                enqueueWrite(Dk15Crypto.frame(version: carProtoVer, command: 3, payload: enc, sequence: nextSequence()))

            case 3:
                try requireAccepted(payload)
                _ = try Dk15Crypto.gcmDecrypt(key: idKey, ciphertextAndTag: Data(payload.dropFirst(2)))
                let enc = try Dk15Crypto.gcmEncrypt(key: idKey, plaintext: digitalKey)
                enqueueWrite(Dk15Crypto.frame(version: carProtoVer, command: 4, payload: enc, sequence: nextSequence()))

            case 4:
                try requireAccepted(payload)
                authKey = try Dk15Crypto.authenticationKey(
                    identityKey: idKey,
                    mobileId: mobileId,
                    phoneRandom: phoneRandom,
                    vin: vinBytes,
                    vehicleRandom: vehicleRandom,
                    digitalKey: digitalKey
                )
                phoneKey = randomBytes(32)
                let enc = try Dk15Crypto.gcmEncrypt(key: authKey, plaintext: phoneKey)
                enqueueWrite(Dk15Crypto.frame(version: carProtoVer, command: 5, payload: enc, sequence: nextSequence()))

            case 5:
                try requireAccepted(payload)
                let vehicleKey = try Dk15Crypto.gcmDecrypt(key: authKey, ciphertextAndTag: Data(payload.dropFirst(2)))
                guard vehicleKey.count == 32 else { throw Dk15Error.invalidLength("车辆会话密钥不完整") }
                sessionKey = Dk15Crypto.sessionKey(
                    authenticationKey: authKey,
                    vehicleKey: vehicleKey,
                    phoneKey: phoneKey,
                    vin: vinBytes,
                    mobileId: mobileId
                )
                controlCounter = Dk15Crypto.counter(phoneKey: phoneKey, vehicleKey: vehicleKey)
                handshakeFailures = 0
                peRetryCount = 0
                lastPeSent = -1
                handshakeWork?.cancel()
                protoVer = carProtoVer
                appendLog("DK1.5 认证成功 (v\(carProtoVer))")
                updateStatus("蓝牙钥匙已就绪")
                startRssiTimer()
                sendPreSync()
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in
                    guard let self = self, !self.stopped, self.sessionKey != nil, self.peripheral != nil else { return }
                    if self.carProtoVer == 1 {
                        self.appendLog("协议 v1 跳过 0501 无感开关查询")
                        if self.isPassiveEnabled {
                            self.updateStatus("已连 v1 蓝牙钥匙（不支持车端 0501 无感开关）")
                        }
                    } else {
                        self.sendPeSwitch(2)
                    }
                }
                scheduleCycleFireIfNeeded(immediateDelay: 3.0)
                if pendingCommand != 0 {
                    if Date().timeIntervalSince(pendingAt) <= Self.commandTTL {
                        sendControl(pendingCommand, silent: false)
                    } else {
                        updateStatus("排队指令已过期，未发送")
                    }
                    pendingCommand = 0
                }

            case 0x0100:
                if lastCommand != 0 && !lastCommandIsSilent {
                    updateStatus("车端已响应指令 \(lastCommand)，等待状态同步")
                }

            case 0x0101:
                guard let sk = sessionKey else { return }
                _ = try Dk15Crypto.gcmDecrypt(key: sk, ciphertextAndTag: payload)
                let ackCmd: UInt16 = carProtoVer == 2 ? 0xFFFE : 0x2000
                enqueueWrite(Dk15Crypto.frame(version: carProtoVer, command: ackCmd, payload: Data([0xFF]), sequence: 0))
                if lastCommandIsSilent {
                    appendLog("车端已确认保活指令 (cmd=\(lastCommand))")
                } else {
                    appendLog("车端已确认控车指令 (cmd=\(lastCommand))")
                    updateStatus("车端已确认指令 \(lastCommand)")
                    onCommandConfirmed?(lastCommand)
                }

            case 0x0102:
                guard let sk = sessionKey else { return }
                let statusBytes = try Dk15Crypto.gcmDecrypt(key: sk, ciphertextAndTag: payload)
                parseStatus(statusBytes)

            case 0x0501:
                handlePeResponse(payload)

            default:
                break
            }
        } catch {
            if sessionKey == nil {
                updateStatus("钥匙协议校验失败，等待重连")
                closePeripheral()
                scheduleReconnect(after: 2.5)
            }
        }
    }

    private func requireAccepted(_ payload: Data) throws {
        guard Dk15Crypto.accepted(payload) else {
            throw Dk15Error.cryptoFailed("车辆拒绝了钥匙")
        }
    }

    private func sendPreSync() {
        guard carProtoVer == 2 || carProtoVer == 3, let sk = sessionKey else { return }
        let seq = nextSequence()
        let time = UInt32(Date().timeIntervalSince1970)
        var data = Data([
            UInt8(seq >> 8), UInt8(seq & 0xFF),
            UInt8((time >> 24) & 0xFF), UInt8((time >> 16) & 0xFF),
            UInt8((time >> 8) & 0xFF), UInt8(time & 0xFF),
            1, 1, 0, UInt8(carProtoVer), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0
        ])
        if mobileId.count >= 8 {
            data.replaceSubrange(12..<20, with: mobileId.prefix(8))
        }
        if let enc = try? Dk15Crypto.gcmEncrypt(key: sk, plaintext: data) {
            enqueueWrite(Dk15Crypto.frame(version: carProtoVer, command: 0x0109, payload: enc, sequence: seq))
            appendLog("已发送 0109 时间同步 (v\(carProtoVer))")
        }
    }

    private func sendControl(_ command: Int, silent: Bool = false) {
        guard let sk = sessionKey, peripheral != nil, (1...8).contains(command) else { return }
        if silent && (writeBusy || !writeQueue.isEmpty) { return }
        let nonce = randomBytes(8)
        let ctr = controlCounter
        controlCounter &+= 1
        var data = Data(capacity: 14)
        data.append(0)
        data.append(UInt8(command))
        data.append(UInt8((ctr >> 24) & 0xFF))
        data.append(UInt8((ctr >> 16) & 0xFF))
        data.append(UInt8((ctr >> 8) & 0xFF))
        data.append(UInt8(ctr & 0xFF))
        data.append(nonce)
        lastCommand = command
        lastCommandIsSilent = silent
        if let enc = try? Dk15Crypto.gcmEncrypt(key: sk, plaintext: data) {
            enqueueWrite(Dk15Crypto.frame(version: carProtoVer, command: 0x0100, payload: enc, sequence: nextSequence()))
            if silent {
                appendLog("发送 CycleFire(8) 预启动保活")
            } else {
                appendLog("发送控车指令 cmd=\(command)")
                updateStatus("已发送指令 \(command)，等待车端确认")
            }
        } else if !silent {
            updateStatus("指令加密失败，未发送")
        }
    }

    private func sendPeSwitch(_ value: UInt8) {
        peRetryWork?.cancel()
        if carProtoVer == 1 {
            appendLog("v1 协议不支持 0501 无感开关")
            return
        }
        guard let sk = sessionKey else { return }
        if value == 1 && !isPassiveEnabled { return }
        lastPeSent = Int(value)
        guard let enc = try? Dk15Crypto.gcmEncrypt(key: sk, plaintext: Data([value])) else {
            updateStatus("无感进入设置失败")
            return
        }
        enqueueWrite(Dk15Crypto.frame(version: carProtoVer, command: 0x0501, payload: enc, sequence: nextSequence()))
        appendLog("发送 0501 PE=\(value)")
        if value == 1 || value == 2 {
            let delay: TimeInterval = peRetryCount < 3 ? 3.5 : 6.0
            let work = DispatchWorkItem { [weak self] in
                guard let self = self, !self.stopped, self.sessionKey != nil, self.peripheral != nil,
                      !self.peConfirmed, self.carProtoVer != 1, self.isPassiveEnabled else { return }
                guard self.peRetryCount < 5 else { return }
                self.peRetryCount += 1
                self.sendPeSwitch(1)
            }
            peRetryWork = work
            DispatchQueue.main.asyncAfter(deadline: .now() + delay, execute: work)
        }
        updateStatus(value == 2 ? "正在查询车端无感进入状态" : value == 1 ? "正在启用车端无感进入" : "正在停用无感进入")
    }

    private func handlePeResponse(_ payload: Data) {
        let sent = lastPeSent
        lastPeSent = -1
        let p = Data(payload)
        guard p.count >= 4, p[2] == 0x90, p[3] == 0x00 else {
            appendLog("0501 响应异常 (\(p.hexString))")
            updateStatus("车端未确认无感进入设置")
            return
        }
        let on = p[1] == 1
        peConfirmed = on
        appendLog("0501 响应 status=\(p[1]) (sent=\(sent))")
        if on {
            peRetryCount = 0
            peRetryWork?.cancel()
            endBgTask()
            updateStatus("无感进入已开启 · 由车辆判断靠近与离车")
            scheduleCycleFireIfNeeded(immediateDelay: 1.5)
        } else {
            updateStatus("车端无感进入未开启")
            if sent == 2 && isPassiveEnabled {
                peRetryCount = 0
                sendPeSwitch(1)
            }
        }
    }

    private func parseStatus(_ raw: Data) {
        let data = Data(raw)
        guard data.count >= 8 else { return }
        doorMask = ((data[0] & 3) != 0 ? 1 : 0)
            | (((data[0] >> 2) & 3) != 0 ? 2 : 0)
            | (((data[0] >> 4) & 3) != 0 ? 4 : 0)
            | (((data[0] >> 6) & 3) != 0 ? 8 : 0)
        var lockKnown = true
        for i in 0..<4 {
            if ((data[1] >> (i * 2)) & 3) > 1 { lockKnown = false }
        }
        carAllLocked = lockKnown && data[1] == 0x55
        windowMask = ((data[2] & 3) != 0 ? 1 : 0)
            | (((data[2] >> 2) & 3) != 0 ? 2 : 0)
            | (((data[2] >> 4) & 3) != 0 ? 4 : 0)
            | (((data[2] >> 6) & 3) != 0 ? 8 : 0)
        hoodState = Int((data[3] >> 2) & 3)
        trunkState = Int((data[3] >> 4) & 3)
        sunroofState = Int(data[4] & 7)
        eptReady = Int((data[4] >> 3) & 3)
        engineState = Int((data[4] >> 5) & 3)
        hasVehicleStatus = lockKnown
        if engineState == 1 || engineState == 3 || eptReady == 1 {
            stopCycleFire()
        } else {
            scheduleCycleFireIfNeeded()
        }
        updateStatus(peConfirmed
            ? "无感进入已开启 · \(carAllLocked ? "已上锁" : "未完全上锁")"
            : "蓝牙已连接 · \(lockKnown ? (carAllLocked ? "已上锁" : "未完全上锁") : "锁止状态未知")")
    }

    private func scheduleCycleFireIfNeeded(immediateDelay: TimeInterval? = nil) {
        guard !stopped, sessionKey != nil, peripheral != nil,
              isPassiveEnabled, isCycleFireEnabled,
              engineState != 1, engineState != 3, eptReady != 1 else {
            stopCycleFire()
            return
        }
        if let delay = immediateDelay {
            cycleFireInitialWork?.cancel()
            let work = DispatchWorkItem { [weak self] in
                guard let self = self, !self.stopped, self.sessionKey != nil, self.peripheral != nil,
                      self.isPassiveEnabled, self.isCycleFireEnabled,
                      self.engineState != 1, self.engineState != 3, self.eptReady != 1 else { return }
                self.sendControl(8, silent: true)
            }
            cycleFireInitialWork = work
            DispatchQueue.main.asyncAfter(deadline: .now() + delay, execute: work)
        }
        guard cycleFireTimer == nil else {
            cycleFireActive = true
            return
        }
        cycleFireActive = true
        cycleFireTimer = Timer.scheduledTimer(withTimeInterval: Self.cycleFireInterval, repeats: true) { [weak self] _ in
            guard let self = self, !self.stopped, self.sessionKey != nil, self.peripheral != nil,
                  self.isPassiveEnabled, self.isCycleFireEnabled,
                  self.engineState != 1, self.engineState != 3, self.eptReady != 1 else {
                self?.stopCycleFire()
                return
            }
            self.sendControl(8, silent: true)
        }
    }

    private func stopCycleFire() {
        cycleFireInitialWork?.cancel()
        cycleFireInitialWork = nil
        cycleFireTimer?.invalidate()
        cycleFireTimer = nil
        if cycleFireActive { cycleFireActive = false }
    }

    private func startRssiTimer() {
        rssiTimer?.invalidate()
        rssiTimer = Timer.scheduledTimer(withTimeInterval: 6.0, repeats: true) { [weak self] _ in
            guard let self = self, !self.stopped, self.sessionKey != nil else { return }
            self.peripheral?.readRSSI()
        }
    }

    private func randomBytes(_ count: Int) -> Data {
        var data = Data(count: count)
        _ = data.withUnsafeMutableBytes { SecRandomCopyBytes(kSecRandomDefault, count, $0.baseAddress!) }
        return data
    }
}

extension BleKeyManager: CBCentralManagerDelegate, CBPeripheralDelegate {
    func centralManager(_ central: CBCentralManager, willRestoreState dict: [String: Any]) {
        // Cold-restored peripherals lack a fresh radioRandom needed for DK1.5 handshake;
        // cancel stale connections so poweredOn performs a clean scan and handshake.
        if let peripherals = dict[CBCentralManagerRestoredStatePeripheralsKey] as? [CBPeripheral] {
            for p in peripherals {
                central.cancelPeripheralConnection(p)
            }
        }
        if isPassiveEnabled && loadKey() {
            stopped = false
        }
    }

    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        switch central.state {
        case .poweredOn:
            if !stopped || (isPassiveEnabled && KeychainStore.loadKeyProfile().isValid) {
                if loadKey() {
                    stopped = false
                    startScanOrPendingConnect()
                }
            }
        case .poweredOff:
            closePeripheral()
            updateStatus("系统蓝牙已关闭")
        case .unauthorized:
            updateStatus("请在系统设置授予蓝牙权限")
        default:
            break
        }
    }

    func centralManager(_ central: CBCentralManager, didDiscover p: CBPeripheral, advertisementData: [String: Any], rssi RSSI: NSNumber) {
        guard !stopped, peripheral == nil else { return }
        let rssiVal = RSSI.intValue
        if rssiVal != 127 && rssiVal < Self.minRssi { return }
        guard let mfg = advertisementData[CBAdvertisementDataManufacturerDataKey] as? Data,
              let matched = Dk15Crypto.parseAdvertisement(mfgData: mfg, vin: vinBytes, txKey: txKey) else {
            return
        }
        let svcUUIDs = (advertisementData[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID] ?? [])
            + (advertisementData[CBAdvertisementDataOverflowServiceUUIDsKey] as? [CBUUID] ?? [])
            + (advertisementData[CBAdvertisementDataSolicitedServiceUUIDsKey] as? [CBUUID] ?? [])
        let uuidStrings = svcUUIDs.map(\.uuidString)
        let hasAnySvc = !uuidStrings.isEmpty
        advHasServiceUUID = hasAnySvc
        if hasAnySvc && !activeVin.isEmpty {
            let existing = UserDefaults.standard.stringArray(forKey: "ble_adv_uuids_\(activeVin)") ?? []
            let merged = Self.mergeScanServiceUUIDs(defaults: existing, cached: uuidStrings)
            UserDefaults.standard.set(merged, forKey: "ble_adv_uuids_\(activeVin)")
        }
        radioRandom = matched.radioRandom
        carProtoVer = matched.protoVer
        protoVer = matched.protoVer
        lastRssi = rssiVal == 127 ? 0 : rssiVal
        let svcDesc = hasAnySvc ? uuidStrings.joined(separator: ",") : "无"
        appendLog("匹配车辆广播 v\(carProtoVer) rssi=\(rssiVal)dBm svcUUID=\(svcDesc)")
        if let dkId = key?.dkId, !dkId.isEmpty {
            UserDefaults.standard.set(p.identifier.uuidString, forKey: "ble_uuid_\(dkId)")
        }
        central.stopScan()
        peripheral = p
        p.delegate = self
        if isInBackground { beginBgTask() }
        updateStatus("已验证车辆广播，正在连接")
        central.connect(p, options: nil)
    }

    func centralManager(_ central: CBCentralManager, didConnect p: CBPeripheral) {
        guard p == peripheral else { return }
        if isInBackground { beginBgTask() }
        updateStatus("已连接，读取钥匙服务")
        p.discoverServices([Self.serviceUUID])
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect p: CBPeripheral, error: Error?) {
        guard p == peripheral else { return }
        closePeripheral()
        updateStatus("蓝牙连接失败，等待重试")
        if isInBackground {
            startScanOrPendingConnect()
        } else {
            scheduleReconnect(after: 2)
        }
    }

    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral p: CBPeripheral, error: Error?) {
        guard p == peripheral else { return }
        closePeripheral()
        if !stopped {
            updateStatus("连接已断开，等待车辆")
            // In background iOS may suspend before asyncAfter fires; restart hardware-filtered scan synchronously.
            if isInBackground {
                startScanOrPendingConnect()
            } else {
                scheduleReconnect(after: 2)
            }
        }
    }

    func peripheral(_ p: CBPeripheral, didDiscoverServices error: Error?) {
        guard p == peripheral, error == nil,
              let svc = p.services?.first(where: { $0.uuid == Self.serviceUUID }) else {
            updateStatus("车辆不是受支持的 DK1.5 钥匙服务")
            closePeripheral()
            scheduleReconnect(after: 5)
            return
        }
        p.discoverCharacteristics([Self.writeUUID, Self.notifyUUID], for: svc)
    }

    func peripheral(_ p: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        guard p == peripheral, error == nil, let chars = service.characteristics else {
            stopCleanly("钥匙读写通道不完整")
            return
        }
        writeChar = chars.first(where: { $0.uuid == Self.writeUUID })
        guard writeChar != nil, let notifyChar = chars.first(where: { $0.uuid == Self.notifyUUID }) else {
            stopCleanly("钥匙读写通道不完整")
            return
        }
        p.setNotifyValue(true, for: notifyChar)
    }

    func peripheral(_ p: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic, error: Error?) {
        guard p == peripheral else { return }
        if error != nil {
            closePeripheral()
            scheduleReconnect(after: 2)
            return
        }
        if characteristic.isNotifying {
            beginHandshake()
        }
    }

    func peripheral(_ p: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard p == peripheral, error == nil, let value = characteristic.value else { return }
        onFrame(value)
    }

    func peripheral(_ p: CBPeripheral, didWriteValueFor characteristic: CBCharacteristic, error: Error?) {
        writeBusy = false
        if error != nil {
            updateStatus("蓝牙写入失败，未重复发送")
            closePeripheral()
            scheduleReconnect(after: 2)
        } else {
            flushWrites()
        }
    }

    func peripheralIsReady(toSendWriteWithoutResponse p: CBPeripheral) {
        flushWrites()
    }

    func peripheral(_ p: CBPeripheral, didReadRSSI RSSI: NSNumber, error: Error?) {
        if error == nil { lastRssi = RSSI.intValue }
    }
}
