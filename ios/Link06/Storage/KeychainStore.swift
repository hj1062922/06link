import Foundation
import Security

struct CloudSession: Codable, Equatable {
    var token: String = ""
    var refreshToken: String = ""
    var userId: String = ""
    var vin: String = ""
    var temId: String = ""
    var account: String = ""
    var clientId: String = ""
    var kickedOut: Bool = false

    var isLoggedIn: Bool {
        !token.isEmpty && !userId.isEmpty
    }
}

struct KeyProfile: Codable, Equatable {
    var vin: String
    var mobileIdHex: String
    var txKeyHex: String
    var idKeyHex: String
    var dkHex: String

    init(vin: String = "", mobileId: String = "", txKey: String = "", idKey: String = "", digitalKey: String = "") {
        self.vin = vin.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        self.mobileIdHex = Self.cleanHex(mobileId)
        self.txKeyHex = Self.cleanHex(txKey)
        self.idKeyHex = Self.cleanHex(idKey)
        self.dkHex = Self.cleanHex(digitalKey)
    }

    var dkId: String {
        guard dkHex.count >= 32, let data = Data(hexString: String(dkHex.prefix(32))) else { return "" }
        return String(data: data, encoding: .utf8) ?? ""
    }

    var isValid: Bool {
        Self.isValidVin(vin)
            && Self.isHex(mobileIdHex, bytes: 16)
            && Self.isHex(txKeyHex, bytes: 16)
            && Self.isHex(idKeyHex, bytes: 16)
            && Self.isHex(dkHex, bytes: 149)
    }

    var mobileIdBytes: Data { Data(hexString: mobileIdHex) ?? Data() }
    var txKeyBytes: Data { Data(hexString: txKeyHex) ?? Data() }
    var idKeyBytes: Data { Data(hexString: idKeyHex) ?? Data() }
    var dkBytes: Data { Data(hexString: dkHex) ?? Data() }

    static func cleanHex(_ raw: String) -> String {
        raw.filter { $0.isHexDigit }.lowercased()
    }

    private static func isHex(_ value: String, bytes: Int) -> Bool {
        value.count == bytes * 2 && value.allSatisfy { $0.isHexDigit }
    }

    private static func isValidVin(_ value: String) -> Bool {
        guard value.count == 17 else { return false }
        let allowed = CharacterSet(charactersIn: "ABCDEFGHJKLMNPRSTUVWXYZ0123456789")
        return value.unicodeScalars.allSatisfy { allowed.contains($0) }
    }
}

enum KeychainStore {
    private static let service = "dev.link06.carcontrol"
    private static let sessionKey = "cloud_session_v1"
    private static let keyProfileKey = "dk15_key_profile_v1"
    private static let deviceIdKey = "device_id_v1"

    static func saveData(_ data: Data, account: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ]
        SecItemDelete(query as CFDictionary)
        var add = query
        add[kSecValueData as String] = data
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(add as CFDictionary, nil)
    }

    static func loadData(account: String) -> Data? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess else { return nil }
        return result as? Data
    }

    static func delete(account: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ]
        SecItemDelete(query as CFDictionary)
    }

    static func loadSession() -> CloudSession {
        guard let data = loadData(account: sessionKey),
              let decoded = try? JSONDecoder().decode(CloudSession.self, from: data) else {
            return CloudSession()
        }
        return decoded
    }

    static func saveSession(_ session: CloudSession) {
        if let data = try? JSONEncoder().encode(session) {
            saveData(data, account: sessionKey)
        }
    }

    static func clearSession() {
        delete(account: sessionKey)
        UserDefaults.standard.removeObject(forKey: "cached_vehicles")
        UserDefaults.standard.removeObject(forKey: "vin_picked")
    }

    static func loadKeyProfile() -> KeyProfile {
        guard let data = loadData(account: keyProfileKey),
              let decoded = try? JSONDecoder().decode(KeyProfile.self, from: data) else {
            return KeyProfile()
        }
        return decoded
    }

    static func saveKeyProfile(_ profile: KeyProfile) throws {
        guard profile.isValid else {
            throw NSError(domain: "Link06", code: 1, userInfo: [NSLocalizedDescriptionKey: "钥匙需要完整有效的 DK1.5 字段"])
        }
        let data = try JSONEncoder().encode(profile)
        saveData(data, account: keyProfileKey)
    }

    static func clearKeyProfile() {
        delete(account: keyProfileKey)
    }

    static func deviceIdentifier() -> String {
        if let data = loadData(account: deviceIdKey),
           let str = String(data: data, encoding: .utf8),
           str.count == 32 {
            return str
        }
        let fresh = UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
        if let data = fresh.data(using: .utf8) {
            saveData(data, account: deviceIdKey)
        }
        return fresh
    }
}

extension Data {
    init?(hexString: String) {
        let clean = hexString.filter { !$0.isWhitespace }
        guard clean.count % 2 == 0 else { return nil }
        var data = Data(capacity: clean.count / 2)
        var idx = clean.startIndex
        while idx < clean.endIndex {
            let next = clean.index(idx, offsetBy: 2)
            guard let byte = UInt8(clean[idx..<next], radix: 16) else { return nil }
            data.append(byte)
            idx = next
        }
        self = data
    }

    var hexString: String {
        map { String(format: "%02x", $0) }.joined()
    }
}
