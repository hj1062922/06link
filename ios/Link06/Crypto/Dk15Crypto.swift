import Foundation
import CryptoKit
import CommonCrypto

enum Dk15Error: LocalizedError {
    case invalidLength(String)
    case cryptoFailed(String)

    var errorDescription: String? {
        switch self {
        case .invalidLength(let m), .cryptoFailed(let m): return m
        }
    }
}

enum Dk15Crypto {
    static let iv = Data([1, 2, 3, 4, 5, 6, 7, 8, 1, 2, 3, 4, 5, 6, 7, 8])

    static func frame(version: Int = 3, command: UInt16, payload: Data, sequence: UInt16) -> Data {
        let size = UInt16(payload.count + 8)
        var result = Data(capacity: Int(size) + 2)
        result.append(0xFE)
        result.append(UInt8((1...3).contains(version) ? version : 3))
        result.append(UInt8(size >> 8))
        result.append(UInt8(size & 0xFF))
        result.append(UInt8(command >> 8))
        result.append(UInt8(command & 0xFF))
        result.append(UInt8(sequence >> 8))
        result.append(UInt8(sequence & 0xFF))
        result.append(payload)
        let crc = crc16(result, offset: 0, length: Int(size))
        result.append(UInt8(crc >> 8))
        result.append(UInt8(crc & 0xFF))
        return result
    }

    static func validFrame(_ frame: Data) -> Bool {
        let bytes = Data(frame)
        guard bytes.count >= 10, bytes[0] == 0xFE else { return false }
        let ver = Int(bytes[1])
        guard ver >= 1 && ver <= 3 else { return false }
        let size = (Int(bytes[2]) << 8) | Int(bytes[3])
        guard size == bytes.count - 2 else { return false }
        let crc = crc16(bytes, offset: 0, length: size)
        return bytes[size] == UInt8(crc >> 8) && bytes[size + 1] == UInt8(crc & 0xFF)
    }

    static func crc16(_ data: Data, offset: Int, length: Int) -> UInt16 {
        let bytes = Data(data)
        var crc: UInt16 = 0
        for i in offset..<(offset + length) {
            crc ^= UInt16(bytes[i]) << 8
            for _ in 0..<8 {
                if (crc & 0x8000) != 0 {
                    crc = (crc << 1) ^ 0x1021
                } else {
                    crc <<= 1
                }
            }
        }
        return crc
    }

    static func broadcastTag(communicationKey: Data, radioRandom: Data) throws -> Data {
        guard radioRandom.count == 8 else { throw Dk15Error.invalidLength("广播随机数长度错误") }
        guard communicationKey.count == 16 else { throw Dk15Error.invalidLength("通信密钥长度错误") }
        let r = Data(radioRandom)
        var input = Data(count: 16)
        for i in 0..<8 {
            input[i] = r[i]
            input[i + 8] = ~r[i]
        }
        var output = Data(count: 16)
        var outMoved: Int = 0
        let status: CCCryptorStatus = output.withUnsafeMutableBytes { outBuf in
            input.withUnsafeBytes { inBuf in
                communicationKey.withUnsafeBytes { keyBuf in
                    iv.withUnsafeBytes { ivBuf in
                        CCCrypt(
                            CCOperation(kCCEncrypt),
                            CCAlgorithm(kCCAlgorithmAES),
                            CCOptions(0),
                            keyBuf.baseAddress, communicationKey.count,
                            ivBuf.baseAddress,
                            inBuf.baseAddress, input.count,
                            outBuf.baseAddress, outBuf.count,
                            &outMoved
                        )
                    }
                }
            }
        }
        guard status == kCCSuccess, outMoved >= 7 else {
            throw Dk15Error.cryptoFailed("AES-CBC 广播标签计算失败 (\(status))")
        }
        return Data(output[3..<7])
    }

    static func confirmation(communicationKey: Data, radioRandom: Data) -> Data {
        var hasher = SHA256()
        hasher.update(data: communicationKey)
        hasher.update(data: radioRandom)
        return Data(Data(hasher.finalize()).prefix(8))
    }

    static func authenticationKey(
        identityKey: Data,
        mobileId: Data,
        phoneRandom: Data,
        vin: Data,
        vehicleRandom: Data,
        digitalKey: Data
    ) throws -> Data {
        let dk = Data(digitalKey)
        guard dk.count >= 51 else { throw Dk15Error.invalidLength("数字钥匙长度不足") }
        var input = Data(capacity: 67)
        input.append(mobileId)
        input.append(phoneRandom)
        input.append(vin)
        input.append(vehicleRandom)
        input.append(dk[49..<51])
        input.append(dk[0..<16])
        return Data(hmacSha256(key: identityKey, value: input).prefix(16))
    }

    static func sessionKey(
        authenticationKey: Data,
        vehicleKey: Data,
        phoneKey: Data,
        vin: Data,
        mobileId: Data
    ) -> Data {
        var seed = Data(capacity: 97)
        seed.append(vehicleKey)
        seed.append(phoneKey)
        seed.append(vin)
        seed.append(mobileId)
        let mac = hmacSha256(key: authenticationKey, value: seed)
        return Data(Data(SHA256.hash(data: mac)).prefix(16))
    }

    static func counter(phoneKey: Data, vehicleKey: Data) -> UInt32 {
        var hasher = SHA256()
        hasher.update(data: phoneKey)
        hasher.update(data: vehicleKey)
        let hash = Data(hasher.finalize())
        let value: UInt64 = (UInt64(hash[28]) << 24)
            | (UInt64(hash[29]) << 16)
            | (UInt64(hash[30]) << 8)
            | UInt64(hash[31])
        return UInt32(value % 1_000_000)
    }

    static func gcmEncrypt(key: Data, plaintext: Data) throws -> Data {
        let nonce = try AES.GCM.Nonce(data: iv)
        let sealed = try AES.GCM.seal(plaintext, using: SymmetricKey(data: key), nonce: nonce)
        return sealed.ciphertext + sealed.tag
    }

    static func gcmDecrypt(key: Data, ciphertextAndTag: Data) throws -> Data {
        let raw = Data(ciphertextAndTag)
        guard raw.count >= 16 else { throw Dk15Error.invalidLength("GCM 密文长度不足") }
        let nonce = try AES.GCM.Nonce(data: iv)
        let ct = raw.prefix(raw.count - 16)
        let tag = raw.suffix(16)
        let box = try AES.GCM.SealedBox(nonce: nonce, ciphertext: ct, tag: tag)
        return try AES.GCM.open(box, using: SymmetricKey(data: key))
    }

    static func hmacSha256(key: Data, value: Data) -> Data {
        let code = HMAC<SHA256>.authenticationCode(for: value, using: SymmetricKey(data: key))
        return Data(code)
    }

    static func vinBytes(_ value: String) -> Data {
        Data(value.utf8)
    }

    static func accepted(_ payload: Data) -> Bool {
        let p = Data(payload)
        return p.count >= 2 && p[0] == 0x90 && p[1] == 0x00
    }

    /// Parses CoreBluetooth manufacturer data (which includes a 2-byte Company ID prefix: 21 or 25 bytes)
    /// as well as raw 19/23-byte manufacturer payloads (Android SparseArray layout).
    static func parseAdvertisement(mfgData: Data, vin: Data, txKey: Data) -> (radioRandom: Data, protoVer: Int)? {
        guard vin.count == 17 else { return nil }
        let raw = Data(mfgData)
        let payload: Data
        if raw.count == 21 || raw.count == 25 {
            payload = Data(raw.dropFirst(2))
        } else if raw.count == 19 || raw.count == 23 {
            payload = raw
        } else {
            return nil
        }
        let offset = payload.count == 19 ? 5 : 9
        guard payload[offset] == vin[15], payload[offset + 1] == vin[16] else { return nil }
        let tag = Data(payload[(offset + 2)..<(offset + 6)])
        let random = Data(payload[(offset + 6)..<(offset + 14)])
        guard let expected = try? broadcastTag(communicationKey: txKey, radioRandom: random),
              expected == tag else {
            return nil
        }
        // Official DkBleMatcher15 reads tboxVersion from bqData[6], which maps to payload[offset - 5]
        // (payload[0] for 19-byte mfg payload, payload[4] for 23-byte mfg payload).
        // Fall back to payload[offset - 4] when the high byte is 0 for legacy [0, ver] layouts.
        let tboxByte = Int(payload[offset - 5])
        let altByte = Int(payload[offset - 4])
        let protoVer: Int
        if (1...3).contains(tboxByte) {
            protoVer = tboxByte
        } else if tboxByte == 0 && (1...3).contains(altByte) {
            protoVer = altByte
        } else {
            protoVer = 3
        }
        return (random, protoVer)
    }
}
