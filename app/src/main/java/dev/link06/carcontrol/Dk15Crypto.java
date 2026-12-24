package dev.link06.carcontrol;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class Dk15Crypto {
    static final byte[] IV = {1, 2, 3, 4, 5, 6, 7, 8, 1, 2, 3, 4, 5, 6, 7, 8};

    private Dk15Crypto() {
    }

    static byte[] frame(int command, byte[] payload, int sequence) {
        return frame(3, command, payload, sequence);
    }

    static byte[] frame(int version, int command, byte[] payload, int sequence) {
        int size = payload.length + 8;
        ByteBuffer result = ByteBuffer.allocate(size + 2);
        result.put((byte) 0xFE).put((byte) (version == 1 ? 1 : 3)).putShort((short) size)
                .put((byte) (command >> 8)).put((byte) command).putShort((short) sequence).put(payload);
        int crc = crc16(result.array(), 0, size);
        result.put((byte) (crc >> 8)).put((byte) crc);
        return result.array();
    }

    static boolean validFrame(byte[] frame) {
        if (frame == null || frame.length < 10 || frame[0] != (byte) 0xFE) return false;
        int ver = frame[1] & 255;
        if (ver < 1 || ver > 3) return false;
        int size = ((frame[2] & 255) << 8) | (frame[3] & 255);
        if (size != frame.length - 2) return false;
        int crc = crc16(frame, 0, size);
        return frame[size] == (byte) (crc >> 8) && frame[size + 1] == (byte) crc;
    }

    static int crc16(byte[] data, int offset, int length) {
        int crc = 0;
        for (int i = offset; i < offset + length; i++) {
            crc ^= (data[i] & 255) << 8;
            for (int bit = 0; bit < 8; bit++) crc = ((crc << 1) ^ ((crc & 0x8000) == 0 ? 0 : 0x1021)) & 65535;
        }
        return crc;
    }

    static byte[] broadcastTag(byte[] communicationKey, byte[] radioRandom) throws Exception {
        if (radioRandom.length != 8) throw new IllegalArgumentException("广播随机数长度错误");
        byte[] input = Arrays.copyOf(radioRandom, 16);
        for (int i = 0; i < 8; i++) input[i + 8] = (byte) ~radioRandom[i];
        Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(communicationKey, "AES"), new IvParameterSpec(IV));
        return Arrays.copyOfRange(cipher.doFinal(input), 3, 7);
    }

    static byte[] confirmation(byte[] communicationKey, byte[] radioRandom) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(communicationKey);
        return Arrays.copyOf(digest.digest(radioRandom), 8);
    }

    static byte[] authenticationKey(byte[] identityKey, byte[] mobileId, byte[] phoneRandom,
                                    byte[] vin, byte[] vehicleRandom, byte[] digitalKey) throws Exception {
        ByteBuffer input = ByteBuffer.allocate(67);
        input.put(mobileId).put(phoneRandom).put(vin).put(vehicleRandom)
                .put(digitalKey, 49, 2).put(digitalKey, 0, 16);
        return Arrays.copyOf(hmac(identityKey, input.array()), 16);
    }

    static byte[] sessionKey(byte[] authenticationKey, byte[] vehicleKey, byte[] phoneKey,
                             byte[] vin, byte[] mobileId) throws Exception {
        byte[] seed = ByteBuffer.allocate(97).put(vehicleKey).put(phoneKey).put(vin).put(mobileId).array();
        return Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(hmac(authenticationKey, seed)), 16);
    }

    static int counter(byte[] phoneKey, byte[] vehicleKey) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(phoneKey);
        byte[] hash = digest.digest(vehicleKey);
        long value = ((hash[28] & 255L) << 24) | ((hash[29] & 255L) << 16) | ((hash[30] & 255L) << 8) | (hash[31] & 255L);
        return (int) (value % 1_000_000);
    }

    static byte[] gcm(int mode, byte[] key, byte[] value) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, IV));
        return cipher.doFinal(value);
    }

    static byte[] hmac(byte[] key, byte[] value) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(value);
    }

    static byte[] vin(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    static boolean accepted(byte[] payload) {
        return payload.length >= 2 && payload[0] == (byte) 0x90 && payload[1] == 0;
    }
}
