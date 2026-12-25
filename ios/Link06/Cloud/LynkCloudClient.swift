import Foundation
import CryptoKit
import CommonCrypto
import Security
import UIKit

struct FetchedKey {
    var vin: String = ""
    var mobileId: String = ""
    var txKey: String = ""
    var idKey: String = ""
    var dkHex: String = ""
    var dkId: String = ""
}

struct VehicleInfo: Identifiable, Codable, Equatable {
    var vin: String
    var temId: String
    var seriesName: String
    var seriesCodeVs: String? = nil
    var modelName: String
    var plateNo: String
    var vehicleType: Int
    var appearanceName: String
    var colorName: String
    var defaultVehicle: Bool
    var current: Bool
    var createTime: Int64

    var id: String { vin }

    var label: String {
        var name = seriesName.trimmingCharacters(in: .whitespacesAndNewlines)
        if name.isEmpty { name = modelName.trimmingCharacters(in: .whitespacesAndNewlines) }
        if !name.isEmpty, name.allSatisfy({ $0.isNumber }) { name = "领克" + name }
        if name.isEmpty { name = "车辆" }
        let plate = plateNo.trimmingCharacters(in: .whitespacesAndNewlines)
        return "\(name) · \(plate.isEmpty ? "未上牌" : plate)"
    }

    var isLynk06: Bool {
        seriesName.contains("06") || (seriesCodeVs ?? "").hasPrefix("BX11")
    }
}

struct VehicleStatus: Equatable {
    var vin: String = ""
    var engineStatus: String = ""
    var distanceToEmpty: String = ""
    var fuelLevel: String = ""
    var fuelLevelPct: String = ""
    var chargeLevel: String = ""
    var electricRange: String = ""
    var hasElectric: Bool = false
    var charging: Bool = false
    var plugged: Bool = false
    var chargeMinutes: Int = -1
    var odometer: String = ""
    var interiorTemp: String = ""
    var exteriorTemp: String = ""
    var batteryVoltage: String = ""
    var batteryChargeLevel: String = ""
    var batteryState: String = ""
    var batteryHealth: String = ""
    var statusTime: String = ""
    var daysToService: String = ""
    var brakeFluidStatus: String = ""
    var washerFluidStatus: String = ""
    var tyreTemp: [String] = ["", "", "", ""]
    var tyreState: [Int] = [-1, -1, -1, -1]
    var doorLockState: [Int] = [-1, -1, -1, -1]
    var doorOpenState: [Int] = [-1, -1, -1, -1]
    var trunkState: Int = -1
    var hoodState: Int = -1
    var seatHeatDrv: Int = -1
    var seatHeatPass: Int = -1
    var seatHeatRearLeft: Int = -1
    var seatHeatRearRight: Int = -1
    var sunroofStatus: String = ""
    var tyreFL: String = ""
    var tyreFR: String = ""
    var tyreRL: String = ""
    var tyreRR: String = ""
    var distanceToService: String = ""
    var avgSpeed: String = ""
    var avgFuel: String = ""
    var coolantTemp: String = ""
    var engineOilLevel: String = ""
    var engineOilPressure: String = ""
    var engineOilTemp: String = ""
    var engineCoolantLevel: String = ""
    var winState: Int = -1
    var winDetail: String = ""
    var sunroofOpen: Bool = false
    var doorOpen: [Bool] = [false, false, false, false]
    var winPos: [Int] = [-1, -1, -1, -1]
    var serviceWarning: String = ""
    var speed: String = ""
    var preClimateActive: Bool = false
    var preClimateKnown: Bool = false
    var hasDoorLockStatus: Bool = false
    var allDoorsLocked: Bool = false
    var anyDoorOpen: Bool = false
    var trunkOpen: Bool = false
    var hoodOpen: Bool = false
    var tyreWarning: Bool = false
    var tyreWarn: [Bool] = [false, false, false, false]
    var issues: [(String, String)] = []
    var abnormalAlert: String = ""
    var hasPosition: Bool = false
    var latitude: Double = .nan
    var longitude: Double = .nan
    var marsCoordinates: Bool = false
    var posCanBeTrusted: Bool = true
    var posUploadEnabled: Bool = true
    var altitude: String = ""
    var direction: Double = .nan
    var posTime: String = ""

    static func == (lhs: VehicleStatus, rhs: VehicleStatus) -> Bool {
        lhs.vin == rhs.vin && lhs.statusTime == rhs.statusTime && lhs.allDoorsLocked == rhs.allDoorsLocked
            && lhs.engineStatus == rhs.engineStatus && lhs.doorOpen == rhs.doorOpen && lhs.trunkOpen == rhs.trunkOpen
            && lhs.winState == rhs.winState && lhs.distanceToEmpty == rhs.distanceToEmpty && lhs.interiorTemp == rhs.interiorTemp
            && lhs.hasPosition == rhs.hasPosition
            && (!lhs.hasPosition || (lhs.latitude == rhs.latitude && lhs.longitude == rhs.longitude))
            && lhs.posUploadEnabled == rhs.posUploadEnabled
    }
}

struct TripRecord: Identifiable {
    var id: String
    var startTime: Int64
    var endTime: Int64
    var distance: Double
    var averageSpeed: Double
    var fuel: Double
    var fuelIsPer100Km: Bool = false
    var electric: Double
    var regeneration: Double
    var startAddress: String
    var endAddress: String
    var startLat: Double? = nil
    var startLon: Double? = nil
    var startMars: Bool = false
    var endLat: Double? = nil
    var endLon: Double? = nil
    var endMars: Bool = false

    /// 百公里油耗 (L/100km). CarShare 2.0 TSP returns L/100km directly; V1 returns total fuel (L).
    var fuelPer100Km: Double? {
        guard fuel.isFinite, fuel > 0 else { return nil }
        if fuelIsPer100Km {
            return fuel <= 100 ? fuel : nil
        }
        guard distance.isFinite, distance >= 0.2 else { return nil }
        let rate = (fuel / distance) * 100.0
        return (rate.isFinite && rate > 0 && rate <= 100) ? rate : nil
    }

    /// 单次行程总耗油 (L).
    var totalFuelLiters: Double? {
        guard fuel.isFinite, fuel > 0 else { return nil }
        if fuelIsPer100Km {
            guard fuel <= 100, distance.isFinite, distance > 0 else { return nil }
            let total = fuel * distance / 100.0
            return (total.isFinite && total > 0) ? total : nil
        }
        return fuel
    }

    var hasStartCoord: Bool { startLat != nil && startLon != nil }
    var hasEndCoord: Bool { endLat != nil && endLon != nil }
}

struct TripPage {
    var records: [TripRecord]
    var total: Int
    var page: Int
    var pageSize: Int
    var hasMore: Bool { page * pageSize < total }
}

enum CloudError: LocalizedError {
    case message(String)
    var errorDescription: String? {
        switch self { case .message(let s): return s }
    }
}

final class LynkCloudClient {
    static let shared = LynkCloudClient()
    static let redirectUri = "http://www.abcde.com"

    private static let accept = "application/json;responseformat=3"
    private static let appId = "lynkco"
    private static let bleAuthKey = "1"
    private static let userAgent = "okhttp/3.12.6"
    static let tspPublicKey = "MIICIjANBgkqhkiG9w0BAQEFAAOCAg8AMIICCgKCAgEAiPgWXiEJ3XyxjcOY1VgrXCwZkRInb/o80r1quXJ8BZoNuW9madJNuLs9RjjQQvpFBE0+BbdY5pduVechEsBn/zydukZ73UvCjcPO3Jbis/NlPI0z53d3v9vGi4D3GBS2o0oTymXDYXtMRs6Sht6D+SQIbMLYxRJd28GYwoJZ2N9MUveJZSL7seyIANtPvNihllHEZV6AykN8kqsdFSpyW+1gV2Vu2ZBaFIXrQOjPGlU7g77kgTOX5hO09Ai2OkF11r9/wGgfFydoCP1p5jO0tMm3mLIiYZd3QsS9YclppM3cc+pbCHuP+vFeFkCv4KsmbDvlbny6CuvuT5wykp28HlnnPDXRjET7OWa92gnIhrLbOh3UJfwM30NtHWtiLYWUyhX7Gg5Ah+mN1lQqAt+BvEV6WzA6YSzYgb+jJUWFBGErBYQrk8n0vs9BV6cxGWHgYA9wwkoP17ugS8Bw/rfPVsghDIV1twWVINZSIe7z65HUMzVuP3Mskbfu0YRl8Imi5+GpirDKtBoXQH2eBZa0JQR6Km49XgWqND52toB5QI7VT+0Wn7gBXd7KYnGFJM4dhN5LUXaGjyfwaGJfoPofb4fmCYNSknzoEJn1KKeXc8A5gfe4tQfW/PJukbYc/MeVMjY+Ic2vkqiAOQ/H4HxKhC5L/aJxbAvFnygjt/Qt8D8CAwEAAQ=="

    private static let xk: [Int8] = [90, 51, -57, 30, -124, -71, 109, 2, -15, 72, -102, 39, -43]
    private static let baseUrl = dx([50, 71, -77, 110, -9, -125, 66, 45, -112, 56, -13, 9, -83, 57, 91, -90, 112, -29, -36, 31, 44, -110, 38])
    private static let appSecret = dx([54, 74, -87, 117, -25, -9, 40, 86, -94])
    private static let appGwBase = dx([50, 71, -77, 110, -9, -125, 66, 45, -112, 56, -22, 10, -90, 63, 65, -79, 119, -25, -36, 30, 44, -99, 49, -12, 76, -74, 53, 29, -92, 113, -23, -105, 14, 108])
    private static let gwCaKey = dx([104, 3, -13, 40, -80, -115, 94, 58, -57])
    private static let gwCaSecret = dx([11, 112, -85, 41, -15, -35, 32, 49, -95, 10, -93, 68, -102, 19, 124, -80, 111, -15, -50, 61, 101, -99, 33, -15, 97, -124, 52, 73, -115, 76, -9, -31])
    private static let gwTenantId = dx([111, 5, -2, 46, -76, -120, 91, 54, -62, 120, -86, 21])
    private static let gwAppCode = dx([105, 85, -90, 45, -73, -120, 89, 59, -56, 112, -8, 67, -31, 107, 10, -14, 127, -67, -33, 8, 48, -107, 46, -87, 66, -19, 111, 86, -15, 127, -75, -117])
    private static let gwCepAppId = dx([111, 10, -16, 46, -75, -38, 93, 58, -108, 44, -82, 18, -31, 59, 7, -12, 127, -67, -37])
    private static let gwOauthAppSecret = dx([21, 103, -92, 47, -54, -19, 52, 49, -65, 34, -49, 95, -101, 30, 84, -13, 76, -18, -20, 23, 83, -63, 29, -32, 106, -127, 15, 75, -107, 91, -42, -3, 35, 50, -72, 125, -53, 93, -97, 24, 125, -125, 92, -63, -10, 57, 83, -63, 5, -32, 75, -105, 20, 118, -126, 44, -42, -45, 59, 71, -65, 13, -45, 18, -101, 32, 114, -13, 80, -76, -20, 21, 80, -91, 2, -34, 106, -111, 19, 75, -106, 100, -63, -118, 35, 87, -92, 123, -53, 23, -121, 31, 98, -84, 79, -2, -9, 23, 106, -75, 5, -49, 113, -106, 20, 89, -106, 43, -54, -45, 60, 50, -68, 50, -36, 101, -102, 30, 114, -80, 81, -63, -12, 26, 76, -101, 44, -36])
    private static let aesKeySuffix = dx([107, 66, -90, 100, -74, -50, 30, 122])
    static let aesIv = dx([107, 1, -12, 42, -79, -113, 90, 58, -64, 122, -87, 19, -32, 108, 4, -1])

    private let urlSession: URLSession
    private let lock = NSLock()
    private var capsCache: [String: [String: [String: Any]]] = [:]
    private var carShare20Cache: [String: Bool] = [:]
    private var lastCmdSessions: [String: String] = [:]

    private init() {
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 15
        cfg.timeoutIntervalForResource = 25
        urlSession = URLSession(configuration: cfg)
    }

    private func withLock<T>(_ body: () -> T) -> T {
        lock.lock()
        defer { lock.unlock() }
        return body()
    }

    private static func dx(_ bytes: [Int8]) -> String {
        var out = [UInt8](repeating: 0, count: bytes.count)
        for i in 0..<bytes.count {
            out[i] = UInt8(bitPattern: bytes[i] ^ xk[i % xk.count])
        }
        return String(bytes: out, encoding: .utf8) ?? ""
    }

    // MARK: - Auth

    func loginWithPassword(username: String, password: String) async throws -> CloudSession {
        let devId = KeychainStore.deviceIdentifier()
        let encPwd = try Self.rsaEncryptBase64(password, publicKeyBase64: Self.tspPublicKey)
        let body = try jsonString(["username": username.trimmingCharacters(in: .whitespaces), "password": encPwd])
        let raw = try await requestRaw(deviceId: devId, method: "POST", path: "/auth/lid/token", query: nil, body: body, token: "", needAuthApi: false)
        let json = try parseJsonDict(raw)
        guard isOk(json) else { throw CloudError.message(extractMsg(json, raw)) }
        guard let data = json["data"] as? [String: Any],
              let lidToken = data["accessToken"] as? String, !lidToken.isEmpty else {
            throw CloudError.message("未返回 lid accessToken")
        }
        return try await exchangeForTsp(deviceId: devId, identityType: "lid", accessToken: lidToken, account: username.trimmingCharacters(in: .whitespaces))
    }

    func fetchGeeTestConfig() async throws -> [String: Any] {
        let raw = try await appServicesRequest(method: "GET", path: "/auth/v1/security/config", query: ["type": "GEE_TEST_V4"], body: nil, headers: nil)
        let json = try parseJsonDict(raw)
        guard (json["code"] as? String) == "success", let data = json["data"] as? [String: Any] else {
            throw CloudError.message("获取人机验证配置失败: \(json["message"] as? String ?? raw)")
        }
        return data
    }

    func validateGeeTestAndSendSms(mobile: String, lotNumber: String, captchaOutput: String, passToken: String, genTime: String) async throws -> String {
        let validateBody = try jsonString([
            "lotNumber": lotNumber,
            "captchaOutput": captchaOutput,
            "passToken": passToken,
            "genTime": genTime,
            "scene": "mobileChangeSendsms"
        ])
        let raw1 = try await appServicesRequest(method: "POST", path: "/auth/v1/security/geeTestV4/validate", query: nil, body: validateBody, headers: nil)
        let json1 = try parseJsonDict(raw1)
        guard (json1["code"] as? String) == "success",
              let data1 = json1["data"] as? [String: Any],
              let certifyId = data1["certifyId"] as? String, !certifyId.isEmpty else {
            throw CloudError.message("人机验证校验失败: \(json1["message"] as? String ?? raw1)")
        }
        let smsBody = try jsonString([
            "mobile": mobile.trimmingCharacters(in: .whitespaces),
            "challenge": certifyId
        ])
        let raw2 = try await appServicesRequest(method: "POST", path: "/auth/login/sliding/sendSms", query: nil, body: smsBody, headers: nil)
        let json2 = try parseJsonDict(raw2)
        guard (json2["code"] as? String) == "success" else {
            throw CloudError.message("发送短信失败: \(json2["message"] as? String ?? raw2)")
        }
        return certifyId
    }

    func loginWithAppServicesSms(mobile: String, code: String) async throws -> CloudSession {
        let devId = KeychainStore.deviceIdentifier()
        let query: [String: String] = [
            "appVersion": "4.3.1",
            "deviceId": devId,
            "deviceType": "ANDROID",
            "mobile": mobile.trimmingCharacters(in: .whitespaces),
            "verificationCode": code.trimmingCharacters(in: .whitespaces)
        ]
        let raw = try await appServicesRequest(method: "POST", path: "/auth/login/mobileCodeLogin", query: query, body: "{}", headers: nil)
        let json = try parseJsonDict(raw)
        guard (json["code"] as? String) == "success", let data = json["data"] as? [String: Any] else {
            throw CloudError.message("验证码登录失败: \(json["message"] as? String ?? raw)")
        }
        let secureFlag = intVal(data["secureFlag"], default: 1)
        if secureFlag != 1 {
            throw CloudError.message("需要安全验证 (secureFlag=\(secureFlag))")
        }
        guard let center = data["centerTokenDto"] as? [String: Any],
              let centerToken = center["token"] as? String, !centerToken.isEmpty else {
            throw CloudError.message("登录未返回 centerTokenDto.token")
        }
        return try await exchangeAppTokenForTsp(deviceId: devId, centerToken: centerToken, account: mobile.trimmingCharacters(in: .whitespaces))
    }

    func loginWithSmsCode(mobile: String, code: String) async throws -> CloudSession {
        let devId = KeychainStore.deviceIdentifier()
        let body = try jsonString([
            "mobile": mobile.trimmingCharacters(in: .whitespaces),
            "verificationCode": code.trimmingCharacters(in: .whitespaces),
            "source": "2",
            "lang": "cn",
            "type": Self.bleAuthKey,
            "device_id": devId
        ])
        guard let url = URL(string: "https://sso.lynkco.com/uaa/mobileCodeLogin") else {
            throw CloudError.message("无效登录地址")
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue(Self.userAgent, forHTTPHeaderField: "User-Agent")
        req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("zh-CN", forHTTPHeaderField: "Accept-Language")
        req.httpBody = Data(body.utf8)
        let (data, resp) = try await urlSession.data(for: req)
        let raw = String(data: data, encoding: .utf8) ?? "{\"code\":\"\((resp as? HTTPURLResponse)?.statusCode ?? 0)\"}"
        let json = try parseJsonDict(raw)
        var ssoToken = stringVal(json["access_token"])
        if ssoToken.isEmpty { ssoToken = stringVal(json["accessToken"]) }
        if ssoToken.isEmpty, let d = json["data"] as? [String: Any] {
            ssoToken = stringVal(d["access_token"]).isEmpty ? stringVal(d["accessToken"]) : stringVal(d["access_token"])
        }
        guard !ssoToken.isEmpty else {
            throw CloudError.message(extractMsg(json, raw))
        }
        do {
            return try await exchangeForTsp(deviceId: devId, identityType: "haowu", accessToken: ssoToken, account: mobile.trimmingCharacters(in: .whitespaces))
        } catch {
            return try await exchangeForTsp(deviceId: devId, identityType: "lid", accessToken: ssoToken, account: mobile.trimmingCharacters(in: .whitespaces))
        }
    }

    private func exchangeAppTokenForTsp(deviceId: String, centerToken: String, account: String) async throws -> CloudSession {
        var trace: [String] = []
        do {
            let raw = try await appServicesRequest(
                method: "GET",
                path: "/auth/oauth2/access-code",
                query: ["scope": "openid", "state": "vehiclenet"],
                body: nil,
                headers: ["token": centerToken, "AppSecret": Self.gwOauthAppSecret, "x-requireToken": "true"]
            )
            let code = Self.extractAccessCode(raw)
            if !code.isEmpty {
                return try await loginWithAuthCode(code, account: account)
            }
            trace.append("ac:\(shortApiTag(raw))")
        } catch {
            trace.append("ac:\(error.localizedDescription)")
        }

        do {
            let raw = try await appServicesRequest(
                method: "GET",
                path: "/auth/oauth2/v4/auth-code",
                query: ["clientId": "30000028", "responseType": "code", "scope": "snsapiUserinfo"],
                body: nil,
                headers: ["token": centerToken, "x-requireToken": "true"]
            )
            let code = Self.extractAccessCode(raw)
            if !code.isEmpty {
                return try await loginWithAuthCode(code, account: account)
            }
            trace.append("v4:\(shortApiTag(raw))")
        } catch {
            trace.append("v4:\(error.localizedDescription)")
        }

        do {
            return try await exchangeForTsp(deviceId: deviceId, identityType: "haowu", accessToken: centerToken, account: account)
        } catch {
            trace.append("hw:\(error.localizedDescription)")
            do {
                return try await exchangeForTsp(deviceId: deviceId, identityType: "lid", accessToken: centerToken, account: account)
            } catch {
                trace.append("lid:\(error.localizedDescription)")
                throw CloudError.message("换取TSP令牌失败: \(trace.joined(separator: " | "))")
            }
        }
    }

    func loginWithAuthCode(_ authCode: String, account: String = "") async throws -> CloudSession {
        let devId = KeychainStore.deviceIdentifier()
        let code = authCode.trimmingCharacters(in: .whitespacesAndNewlines)
        let query = ["identity_type": "lid"]
        var raw = ""
        do {
            let body1 = try jsonString(["authCode": code, "redirectUri": Self.redirectUri])
            raw = try await requestRaw(deviceId: devId, method: "POST", path: "/auth/account/token", query: query, body: body1, token: "", needAuthApi: false)
            if !isOk((try? parseJsonDict(raw)) ?? [:]) {
                let body2 = try jsonString(["authCode": code])
                raw = try await requestRaw(deviceId: devId, method: "POST", path: "/auth/account/session/secure", query: query, body: body2, token: "", needAuthApi: false)
            }
        } catch {
            let body2 = try jsonString(["authCode": code])
            raw = try await requestRaw(deviceId: devId, method: "POST", path: "/auth/account/session/secure", query: query, body: body2, token: "", needAuthApi: false)
        }
        return try saveTspResponse(raw, account: account)
    }

    private func exchangeForTsp(deviceId: String, identityType: String, accessToken: String, account: String) async throws -> CloudSession {
        let body = try jsonString(["accessToken": accessToken])
        let raw = try await requestRaw(deviceId: deviceId, method: "POST", path: "/auth/account/session/secure", query: ["identity_type": identityType], body: body, token: "", needAuthApi: false)
        return try saveTspResponse(raw, account: account)
    }

    private func saveTspResponse(_ raw: String, account: String) throws -> CloudSession {
        let json = try parseJsonDict(raw)
        guard isOk(json) else { throw CloudError.message("换取TSP令牌失败: \(extractMsg(json, raw))") }
        guard let data = json["data"] as? [String: Any] else { throw CloudError.message("TSP响应缺少 data") }
        let token = stringVal(data["accessToken"])
        let refresh = stringVal(data["refreshToken"])
        let clientId = stringVal(data["clientId"])
        var uid = stringVal(data["userId"])
        if uid.isEmpty { uid = Self.parseUidFromJwt(token) }
        guard !token.isEmpty, !uid.isEmpty else {
            throw CloudError.message("未返回有效 TSP token 或 userId")
        }
        var session = KeychainStore.loadSession()
        session.token = token
        session.refreshToken = refresh
        session.userId = uid
        session.clientId = clientId
        session.kickedOut = false
        if !account.isEmpty { session.account = account }
        KeychainStore.saveSession(session)
        return session
    }

    func refreshSession() async throws -> Bool {
        var session = KeychainStore.loadSession()
        guard !session.refreshToken.isEmpty else { return false }
        let body = try jsonString(["refreshToken": session.refreshToken])
        let raw = try await requestRaw(deviceId: KeychainStore.deviceIdentifier(), method: "PUT", path: "/auth/account/session/secure", query: nil, body: body, token: session.token, needAuthApi: false)
        guard let json = try? parseJsonDict(raw), isOk(json),
              let data = json["data"] as? [String: Any] else { return false }
        let newToken = stringVal(data["accessToken"])
        guard !newToken.isEmpty else { return false }
        let newRefresh = stringVal(data["refreshToken"])
        session.token = newToken
        if !newRefresh.isEmpty { session.refreshToken = newRefresh }
        let uid = Self.parseUidFromJwt(newToken)
        if !uid.isEmpty { session.userId = uid }
        KeychainStore.saveSession(session)
        return true
    }

    // MARK: - Vehicles & Capabilities

    func getVehicles() async throws -> [VehicleInfo] {
        var session = KeychainStore.loadSession()
        guard session.isLoggedIn else { throw CloudError.message("请先登录领克账号") }
        let json = try await requestWithAutoRefresh(method: "GET", path: "/gid/vehicle/\(session.userId)", query: nil, body: "", needAuthApi: false)
        let list = (json["data"] as? [String: Any])?["list"] as? [[String: Any]] ?? []
        let vehicles = list.compactMap { item -> VehicleInfo? in
            let vin = stringVal(item["vin"])
            guard !vin.isEmpty else { return nil }
            return VehicleInfo(
                vin: vin,
                temId: stringVal(item["temId"]),
                seriesName: stringVal(item["seriesName"]),
                seriesCodeVs: stringVal(item["seriesCodeVs"]),
                modelName: stringVal(item["modelName"]),
                plateNo: stringVal(item["plateNo"]),
                vehicleType: intVal(item["vehicleType"], default: 0),
                appearanceName: stringVal(item["appearanceName"]),
                colorName: stringVal(item["colorName"]),
                defaultVehicle: boolVal(item["defaultVehicle"]),
                current: boolVal(item["current"]),
                createTime: int64Val(item["createTime"])
            )
        }
        if let encoded = try? JSONEncoder().encode(vehicles) {
            UserDefaults.standard.set(encoded, forKey: "cached_vehicles")
        }
        let picked = UserDefaults.standard.bool(forKey: "vin_picked")
        if let chosen = chooseVehicle(vehicles, currentVin: session.vin, picked: picked) {
            let vinChanged = chosen.vin != session.vin
            let temChanged = !chosen.temId.isEmpty && chosen.temId != session.temId
            if vinChanged || temChanged {
                session.vin = chosen.vin
                if !chosen.temId.isEmpty { session.temId = chosen.temId }
                KeychainStore.saveSession(session)
            }
        }
        return vehicles
    }

    func cachedVehicles() -> [VehicleInfo] {
        guard let data = UserDefaults.standard.data(forKey: "cached_vehicles"),
              let list = try? JSONDecoder().decode([VehicleInfo].self, from: data) else {
            return []
        }
        return list
    }

    func currentVehicle() -> VehicleInfo? {
        let vin = KeychainStore.loadSession().vin
        return cachedVehicles().first { $0.vin == vin }
    }

    func selectVehicle(_ vehicle: VehicleInfo) {
        var session = KeychainStore.loadSession()
        session.vin = vehicle.vin
        session.temId = vehicle.temId
        KeychainStore.saveSession(session)
        UserDefaults.standard.set(true, forKey: "vin_picked")
    }

    private func chooseVehicle(_ list: [VehicleInfo], currentVin: String, picked: Bool) -> VehicleInfo? {
        let matched = list.first { !$0.vin.isEmpty && $0.vin == currentVin }
        if picked, let matched = matched { return matched }
        if let def = list.first(where: { $0.defaultVehicle || $0.current }) { return def }
        let l06 = list.filter { $0.isLynk06 }.max(by: { $0.createTime < $1.createTime })
        return l06 ?? matched ?? list.first
    }

    func refreshCapabilities(vin: String? = nil) async throws -> [String: [String: Any]] {
        let session = KeychainStore.loadSession()
        var targetVin = (vin ?? "").isEmpty ? session.vin : vin!
        var vehicleType = 0
        if let v = cachedVehicles().first(where: { $0.vin == targetVin }) {
            vehicleType = v.vehicleType
        } else if let list = try? await getVehicles() {
            if targetVin.isEmpty { targetVin = list.first?.vin ?? "" }
            vehicleType = list.first(where: { $0.vin == targetVin })?.vehicleType ?? 0
        }
        guard !targetVin.isEmpty else { throw CloudError.message("缺少 VIN") }
        let query: [String: String] = [
            "pageSize": "2000",
            "pageIndex": "1",
            "vehicleType": String(vehicleType),
            "sortField": "",
            "direction": ""
        ]
        let json = try await requestWithAutoRefresh(method: "GET", path: "/geelyTCAccess/tcservices/capability/\(targetVin)", query: query, body: "", needAuthApi: false)
        let list = (json["data"] as? [String: Any])?["list"] as? [[String: Any]] ?? []
        var caps: [String: [String: Any]] = [:]
        for item in list {
            let fid = stringVal(item["functionId"])
            guard !fid.isEmpty else { continue }
            caps[fid] = [
                "on": boolVal(item["valueEnable"]),
                "enum": stringVal(item["valueEnum"]),
                "show": stringVal(item["showType"])
            ]
        }
        if !caps.isEmpty {
            let show = stringVal(caps["car_share"]?["show"])
            let v2 = show.caseInsensitiveCompare("carshare2") == .orderedSame
                || show.caseInsensitiveCompare("carshare2.0") == .orderedSame
                || caps["remote_control_window_2"] != nil
                || caps["remote_climate_control_2"] != nil
            withLock {
                capsCache[targetVin] = caps
                carShare20Cache[targetVin] = v2
            }
            if let data = try? JSONSerialization.data(withJSONObject: caps) {
                UserDefaults.standard.set(data, forKey: "caps_\(targetVin)")
            }
        }
        return caps
    }

    func cachedCapabilities(vin: String) -> [String: [String: Any]]? {
        guard !vin.isEmpty else { return nil }
        if let mem = withLock({ capsCache[vin] }) { return mem }
        if let data = UserDefaults.standard.data(forKey: "caps_\(vin)"),
           let parsed = try? JSONSerialization.jsonObject(with: data) as? [String: [String: Any]] {
            withLock { capsCache[vin] = parsed }
            return parsed
        }
        return nil
    }

    func isCarShare20(vin: String) async throws -> Bool {
        if let cached = withLock({ carShare20Cache[vin] }) { return cached }
        var caps = cachedCapabilities(vin: vin)
        if caps == nil || caps!.isEmpty {
            caps = try await refreshCapabilities(vin: vin)
        }
        let c = caps ?? [:]
        let show = stringVal(c["car_share"]?["show"])
        let v2 = show.caseInsensitiveCompare("carshare2") == .orderedSame
            || show.caseInsensitiveCompare("carshare2.0") == .orderedSame
            || c["remote_control_window_2"] != nil
            || c["remote_climate_control_2"] != nil
        withLock { carShare20Cache[vin] = v2 }
        return v2
    }

    func isActionSupported(vin: String, action: String) -> Bool {
        guard let caps = cachedCapabilities(vin: vin), !caps.isEmpty else { return true }
        if action == "find_light" || action == "find_horn" || action == "find_horn_light" {
            guard let hf = caps["honk_flash"] else { return true }
            if !boolVal(hf["on"], default: true) { return false }
            let en = stringVal(hf["enum"])
            if en.isEmpty { return true }
            if action == "find_light" { return en.contains("flash") }
            if action == "find_horn" { return en.contains("honk") }
            return true
        }
        if action == "roof_open" {
            return boolVal(caps["remote_control_skylight_2"]?["on"])
        }
        if action == "roof_close" {
            if let sk = caps["remote_control_skylight_2"] { return boolVal(sk["on"]) }
            return anyCapOn(caps, ["remote_window_close", "remote_control_window", "remote_control_window_2"])
        }
        if action == "win_close" { return anyCapOn(caps, ["remote_window_close", "remote_control_window", "remote_control_window_2"]) }
        if action == "win_open" { return anyCapOn(caps, ["remote_window_open", "remote_control_window", "remote_control_window_2"]) }
        if action == "win_ventilate" { return anyCapOn(caps, ["remote_window_ventilate", "remote_control_window", "remote_control_window_2"]) }
        if action.hasPrefix("engine_") { return anyCapOn(caps, ["remote_control_engine_start", "remote_start_engine"]) }
        if action.hasPrefix("ac_") { return anyCapOn(caps, ["remote_air_condition_switch", "remote_climate_control_2", "remote_preClimate_control"]) }
        if action.hasPrefix("seat_") {
            if action.contains("back-") {
                let en = stringVal(caps["seatheat_area"]?["enum"])
                if !en.contains("back") { return false }
            }
            return anyCapOn(caps, ["remote_seat_preheat_switch"])
        }
        if action.hasPrefix("air_purge_") {
            return anyCapOn(caps, ["remote_open_pm25_purification", "remote_purification", "remote_air_purification"])
        }
        return true
    }

    private func anyCapOn(_ caps: [String: [String: Any]], _ keys: [String]) -> Bool {
        var found = false
        for key in keys {
            if let cap = caps[key] {
                found = true
                if boolVal(cap["on"]) { return true }
            }
        }
        return !found
    }

    // MARK: - Vehicle Status

    func getVehicleStatus(vin: String? = nil) async throws -> VehicleStatus {
        var session = KeychainStore.loadSession()
        var targetVin = (vin ?? "").isEmpty ? session.vin : vin!
        if targetVin.isEmpty || session.userId.isEmpty {
            _ = try await getVehicles()
            session = KeychainStore.loadSession()
            if targetVin.isEmpty { targetVin = session.vin }
        }
        guard !targetVin.isEmpty, !session.userId.isEmpty else {
            throw CloudError.message("缺少 VIN 或 userId")
        }
        let query: [String: String] = [
            "latest": "false",
            "target": "more,basic",
            "userId": session.userId
        ]
        let json = try await requestWithAutoRefresh(method: "GET", path: "/remote-control/vehicle/status/\(targetVin)", query: query, body: "", needAuthApi: false)
        guard let data = json["data"] as? [String: Any],
              let vs = data["vehicleStatus"] as? [String: Any] else {
            throw CloudError.message("未返回 vehicleStatus")
        }
        var st = VehicleStatus()
        st.vin = targetVin

        if let basic = vs["basicVehicleStatus"] as? [String: Any] {
            st.engineStatus = stringVal(basic["engineStatus"])
            st.distanceToEmpty = stringVal(basic["distanceToEmpty"])
            st.speed = stringVal(basic["speed"])
            if let dir = Double(stringVal(basic["direction"])), dir.isFinite {
                st.direction = dir
            }
            if let pos = (basic["position"] as? [String: Any]) ?? (vs["position"] as? [String: Any]) {
                st.posCanBeTrusted = boolVal(pos["posCanBeTrusted"], default: true)
                if pos["carLocatorStatUploadEn"] != nil && !(pos["carLocatorStatUploadEn"] is NSNull) {
                    st.posUploadEnabled = boolVal(pos["carLocatorStatUploadEn"], default: true)
                }
                st.altitude = cleanNumber(stringVal(pos["altitude"]))
                st.posTime = stringVal(pos["updateTime"])
                if let parsed = CoordTransform.parseCoordDict(pos) {
                    st.hasPosition = true
                    st.latitude = parsed.lat
                    st.longitude = parsed.lon
                    st.marsCoordinates = parsed.isMars
                }
            }
        }
        if let add = vs["additionalVehicleStatus"] as? [String: Any] {
            if let m = add["maintenanceStatus"] as? [String: Any] {
                st.odometer = stringVal(m["odometer"])
                st.distanceToService = stringVal(m["distanceToService"])
                st.daysToService = stringVal(m["daysToService"])
                st.brakeFluidStatus = stringVal(m["brakeFluidLevelStatus"])
                st.washerFluidStatus = stringVal(m["washerFluidLevelStatus"])
                st.tyreFL = formatKpa(stringVal(m["tyreStatusDriver"]))
                st.tyreFR = formatKpa(stringVal(m["tyreStatusPassenger"]))
                st.tyreRL = formatKpa(stringVal(m["tyreStatusDriverRear"]))
                st.tyreRR = formatKpa(stringVal(m["tyreStatusPassengerRear"]))
                let tempKeys = ["tyreTempDriver", "tyreTempPassenger", "tyreTempDriverRear", "tyreTempPassengerRear"]
                let warnKeys = ["tyrePreWarningDriver", "tyrePreWarningPassenger", "tyrePreWarningDriverRear", "tyrePreWarningPassengerRear"]
                for i in 0..<4 {
                    st.tyreTemp[i] = cleanNumber(stringVal(m[tempKeys[i]]))
                    let w = stringVal(m[warnKeys[i]])
                    st.tyreState[i] = Int(w) ?? -1
                    st.tyreWarn[i] = st.tyreState[i] > 0 && st.tyreState[i] != 3 && st.tyreState[i] != 7
                }
                st.tyreWarning = st.tyreWarn.contains(true)
                if let batt = m["mainBatteryStatus"] as? [String: Any] {
                    st.batteryVoltage = cleanNumber(stringVal(batt["voltage"]))
                    st.batteryChargeLevel = cleanNumber(stringVal(batt["chargeLevel"]))
                    st.batteryState = stringVal(batt["stateOfCharge"])
                    st.batteryHealth = stringVal(batt["stateOfHealth"])
                }
                st.serviceWarning = stringVal(m["serviceWarningStatus"])
            }
            if let r = add["runningStatus"] as? [String: Any] {
                st.fuelLevel = stringVal(r["fuelLevel"])
                st.fuelLevelPct = stringVal(r["fuelLevelPct"])
                st.avgSpeed = stringVal(r["avgSpeed"])
                st.avgFuel = stringVal(r["aveFuelConsumption"])
                st.coolantTemp = stringVal(r["engineCoolantTemperature"])
                st.engineOilLevel = stringVal(r["engineOilLevelStatus"])
                st.engineOilPressure = stringVal(r["engineOilPressureWarning"])
                st.engineOilTemp = saneTemp(stringVal(r["engineOilTemperature"]), min: -40, max: 250)
                st.engineCoolantLevel = stringVal(r["engineCoolantLevelStatus"])
            }
            if let ev = add["electricVehicleStatus"] as? [String: Any] {
                st.chargeLevel = cleanNumber(stringVal(ev["chargeLevel"]))
                st.electricRange = cleanNumber(stringVal(ev["distanceToEmptyOnBatteryOnly"]))
                st.hasElectric = !st.chargeLevel.isEmpty || !st.electricRange.isEmpty
                st.charging = boolVal(ev["isCharging"])
                st.plugged = st.charging || boolVal(ev["isPluggedIn"]) || stringVal(ev["bmshChgConnState"]) == "1" || nonZero(stringVal(ev["statusOfChargerConnection"]))
                if st.charging, let raw = Double(stringVal(ev["timeToFullyCharged"])),
                   let mins = Self.safeRoundInt(raw), mins > 0, mins < 1440 {
                    st.chargeMinutes = mins
                }
            }
            if let cl = add["climateStatus"] as? [String: Any] {
                st.interiorTemp = boolVal(cl["interiorTempValidity"], default: true) ? saneTemp(stringVal(cl["interiorTemp"]), min: -39.5, max: 85) : ""
                st.exteriorTemp = boolVal(cl["exteriorTempValidity"], default: true) ? saneTemp(decodeExtTemp(stringVal(cl["exteriorTemp"])), min: -39.5, max: 60) : ""
                let names = ["主驾", "副驾", "左后", "右后"]
                let keys = ["Driver", "Passenger", "DriverRear", "PassengerRear"]
                var openNames: [String] = []
                var anyWinOpen = false
                var hasWin = false
                for i in 0..<4 {
                    let ws = stringVal(cl["winStatus" + keys[i]])
                    let wp = stringVal(cl["winPos" + keys[i]])
                    let pos = Double(wp).flatMap(Self.safeRoundInt) ?? 0
                    if pos <= 100 && (!ws.isEmpty || !wp.isEmpty) {
                        let isOpen = ws == "0" || ws == "1" || pos > 0
                        st.winPos[i] = isOpen ? 100 : 0
                        if isOpen {
                            openNames.append(names[i])
                            anyWinOpen = true
                        }
                        hasWin = true
                    }
                }
                let srPos = Double(stringVal(cl["sunroofPos"])).flatMap(Self.safeRoundInt) ?? 0
                st.sunroofStatus = stringVal(cl["sunroofOpenStatus"])
                st.sunroofOpen = srPos > 0 || st.sunroofStatus == "2"
                if hasWin && !st.sunroofOpen {
                    st.winState = anyWinOpen ? (stringVal(cl["ventilateStatus"]) == "1" ? 1 : 2) : 0
                }
                st.winDetail = openNames.joined(separator: " · ")
                st.seatHeatDrv = level03(stringVal(cl["drvHeatSts"]))
                st.seatHeatPass = level03(stringVal(cl["passHeatingSts"]))
                st.seatHeatRearLeft = level03(stringVal(cl["rlHeatingSts"]))
                st.seatHeatRearRight = level03(stringVal(cl["rrHeatingSts"]))
                st.preClimateKnown = cl["preClimateActive"] != nil && !(cl["preClimateActive"] is NSNull)
                st.preClimateActive = boolVal(cl["preClimateActive"])
            }
            if let ds = add["drivingSafetyStatus"] as? [String: Any] {
                let lockKeys = ["doorLockStatusDriver", "doorLockStatusPassenger", "doorLockStatusDriverRear", "doorLockStatusPassengerRear"]
                let locks = lockKeys.map { stringVal(ds[$0]) }
                st.hasDoorLockStatus = locks.allSatisfy { $0 == "0" || $0 == "1" }
                st.allDoorsLocked = st.hasDoorLockStatus && locks.allSatisfy { $0 == "1" }
                for i in 0..<4 { st.doorLockState[i] = binaryState(locks[i]) }
                let openKeys = ["doorOpenStatusDriver", "doorOpenStatusPassenger", "doorOpenStatusDriverRear", "doorOpenStatusPassengerRear"]
                for i in 0..<4 {
                    st.doorOpenState[i] = binaryState(stringVal(ds[openKeys[i]]))
                    st.doorOpen[i] = st.doorOpenState[i] == 1
                }
                st.trunkState = binaryState(stringVal(ds["trunkOpenStatus"]))
                st.hoodState = binaryState(stringVal(ds["engineHoodOpenStatus"]))
                st.trunkOpen = st.trunkState == 1
                st.hoodOpen = st.hoodState == 1
                st.anyDoorOpen = st.doorOpen.contains(true)
            }
        }
        st.statusTime = stringVal(vs["updateTime"])
        st.issues = Self.issuesOf(st)
        var seen = Set<String>()
        st.abnormalAlert = st.issues.map(\.1).filter { seen.insert($0).inserted }.joined(separator: " ")
        return st
    }

    static func issuesOf(_ st: VehicleStatus) -> [(String, String)] {
        var out: [(String, String)] = []
        let running = st.engineStatus == "engine_running"
        if let v = Double(st.batteryVoltage), v.isFinite {
            if v < 11.8 { out.append(("batt", "蓄电池电压低 \(st.batteryVoltage)V")) }
            else if !running && v < 12.2 { out.append(("batt", "蓄电池偏低 \(st.batteryVoltage)V")) }
        }
        let dte = Double(st.distanceToEmpty).flatMap { $0.isFinite ? $0 : nil }
        let fuel = Double(st.fuelLevel).flatMap { $0.isFinite ? $0 : nil }
        let pct = Double(st.fuelLevelPct).flatMap { $0.isFinite ? $0 : nil }
        if (dte != nil && dte! <= 50) || (pct != nil && pct! <= 12) || (pct == nil && fuel != nil && fuel! <= 6) {
            let dteInt = dte.flatMap(safeRoundInt)
            let msg = dteInt == nil ? "油量低" : "油量低，续航 \(dteInt!) km"
            out.append(("range", msg))
            out.append(("fuel", msg))
        }
        if st.tyreWarning { out.append(("tyre", "胎压异常")) }
        if st.anyDoorOpen { out.append(("doors", "车门未关")) }
        else if st.hasDoorLockStatus && !st.allDoorsLocked && !running { out.append(("doors", "车门未锁")) }
        if st.trunkOpen { out.append(("trunk", "尾门未关")) }
        if st.hoodOpen { out.append(("hood", "机盖未关")) }
        if st.winState > 0 && !running { out.append(("win", st.sunroofOpen ? "天窗未关" : "车窗未关")) }
        if !st.serviceWarning.isEmpty && st.serviceWarning != "0" {
            out.append(("svc", "需要保养"))
        } else if let d = Double(st.distanceToService), let di = safeRoundInt(d), d <= 500 {
            out.append(("svc", "快到保养 (\(di) km)"))
        }
        if st.engineOilPressure == "1" { out.append(("oil", "机油压力报警")) }
        else if ["1", "2", "3", "4"].contains(st.engineOilLevel) { out.append(("oil", "机油液位异常")) }
        if let ct = Double(st.coolantTemp), ct.isFinite, ct >= 110 { out.append(("coolant", "水温过高 \(st.coolantTemp)°C")) }
        return out
    }

    // MARK: - Remote Control

    func control(action: String, pin: String? = nil) async throws -> String {
        var session = KeychainStore.loadSession()
        if session.vin.isEmpty {
            _ = try await getVehicles()
            session = KeychainStore.loadSession()
        }
        guard !session.vin.isEmpty else { throw CloudError.message("请先选择车辆") }
        guard isActionSupported(vin: session.vin, action: action) else {
            throw CloudError.message("当前车型不支持此项远程控制")
        }
        let status = try await getVehicleStatus(vin: session.vin)
        if let spd = Double(status.speed), spd.isFinite, spd > 0 {
            throw CloudError.message("车辆行驶中，禁止远程操作")
        }
        session = KeychainStore.loadSession()
        let v2 = try await isCarShare20(vin: session.vin)
        let hint = serviceHintFor(v2: v2, action: action)
        var prevSid: String?
        if !v2, let hint = hint {
            prevSid = withLock { lastCmdSessions["\(session.vin):\(hint)"] }
        }
        let payload = try RemoteCommands.create(
            v2: v2,
            action: action,
            userId: session.userId,
            timestamp: Int64(Date().timeIntervalSince1970 * 1000),
            pin: pin,
            sessionId: prevSid
        )
        let body = try jsonString(payload)
        let resp = try await requestWithAutoRefresh(method: "PUT", path: "/remote-control/vehicle/telematics/\(session.vin)", query: nil, body: body, needAuthApi: false)
        let returnedSid = stringVal((resp["data"] as? [String: Any])?["sessionId"])
        let sid = stringVal(payload["serviceId"])
        if !returnedSid.isEmpty, !sid.isEmpty {
            withLock {
                if (payload["command"] as? String) == "start" {
                    lastCmdSessions["\(session.vin):\(sid)"] = returnedSid
                } else {
                    lastCmdSessions.removeValue(forKey: "\(session.vin):\(sid)")
                }
            }
        }
        return returnedSid
    }

    private func serviceHintFor(v2: Bool, action: String) -> String? {
        if action == "engine_stop" { return "RES" }
        if action == "ac_stop" { return v2 ? "RCE_2" : "RCE" }
        if action == "air_purge_stop" { return v2 ? "RCC_2" : "RPC" }
        if action == "win_close" || action == "roof_close" { return v2 ? "RWS_2" : "RWS" }
        if action == "seat_stop_all" || (action.hasPrefix("seat_") && action.hasSuffix("_0")) { return v2 ? "RCE_2" : "RSH" }
        return nil
    }

    // MARK: - Trips

    func getTripLogs(page: Int) async throws -> TripPage {
        guard (1...200).contains(page) else { throw CloudError.message("行程页码无效") }
        var session = KeychainStore.loadSession()
        if session.vin.isEmpty || session.userId.isEmpty {
            _ = try await getVehicles()
            session = KeychainStore.loadSession()
        }
        guard !session.vin.isEmpty, !session.userId.isEmpty else {
            throw CloudError.message("请先登录并选择车辆")
        }
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.calendar = Calendar(identifier: .gregorian)
        fmt.dateFormat = "yyyy/MM/dd"
        let now = Date()
        let start = now.addingTimeInterval(-30 * 24 * 3600)
        let query: [String: String] = [
            "startTime": fmt.string(from: start) + " 00:00:00",
            "endTime": fmt.string(from: now) + " 23:59:59",
            "pageSize": "5",
            "pageIndex": String(page),
            "direction": "desc",
            "sortField": "startTime",
            "userId": session.userId
        ]
        let json = try await requestWithAutoRefresh(
            method: "GET",
            path: "/vehicle-history-service/journal-service/vehicle/status/journalLog/\(session.vin)",
            query: query,
            body: "",
            needAuthApi: false
        )
        guard let data = json["data"] as? [String: Any] else {
            throw CloudError.message("官方接口未返回行程数据")
        }
        let list = data["list"] as? [[String: Any]] ?? []
        let pag = data["pagination"] as? [String: Any]
        let total = intVal(pag?["totalSize"] ?? pag?["totleSize"], default: list.count)
        let v2 = (try? await isCarShare20(vin: session.vin)) ?? false
        let records: [TripRecord] = list.map { Self.parseTripItem($0, isCarShare20: v2) }
            .sorted { $0.startTime > $1.startTime }
        return TripPage(records: records, total: total, page: page, pageSize: 5)
    }

    static func parseTripItem(_ item: [String: Any], isCarShare20: Bool) -> TripRecord {
        let startTs = staticNormTs(item["startTime"])
        let rawId = staticStringVal(item["tripId"])
        let endpoints = extractTripEndpoints(item)
        return TripRecord(
            id: rawId.isEmpty ? UUID().uuidString : "\(rawId)_\(startTs)",
            startTime: startTs,
            endTime: staticNormTs(item["endTime"]),
            distance: Double(staticStringVal(item["traveledDistance"])) ?? .nan,
            averageSpeed: Double(staticStringVal(item["avgSpeed"])) ?? .nan,
            fuel: Double(staticStringVal(item["fuelConsumption"])) ?? .nan,
            fuelIsPer100Km: isCarShare20,
            electric: Double(staticStringVal(item["electricConsumption"])) ?? .nan,
            regeneration: Double(staticStringVal(item["electricRegeneration"])) ?? .nan,
            startAddress: staticAddress(item, regeo: "startRegeo", keys: ["firstAddress", "firstAdress", "tripStartAddr", "startAddress"]),
            endAddress: staticAddress(item, regeo: "endRegeo", keys: ["secondAddress", "secondAdress", "tripEndAddr", "endAddress"]),
            startLat: endpoints.start?.lat,
            startLon: endpoints.start?.lon,
            startMars: endpoints.start?.isMars ?? false,
            endLat: endpoints.end?.lat,
            endLon: endpoints.end?.lon,
            endMars: endpoints.end?.isMars ?? false
        )
    }

    private static func extractTripEndpoints(_ item: [String: Any]) -> (start: (lat: Double, lon: Double, isMars: Bool)?, end: (lat: Double, lon: Double, isMars: Bool)?) {
        func extractFromArray(_ key: String) -> (start: (lat: Double, lon: Double, isMars: Bool)?, end: (lat: Double, lon: Double, isMars: Bool)?)? {
            guard let arr = item[key] as? [[String: Any]], !arr.isEmpty else { return nil }
            let pts: [(lat: Double, lon: Double, isMars: Bool)] = arr.compactMap { entry in
                if let pos = entry["position"] as? [String: Any], let c = CoordTransform.parseCoordDict(pos) {
                    return c
                }
                return CoordTransform.parseCoordDict(entry)
            }
            guard let first = pts.first, let last = pts.last else { return nil }
            return (first, last)
        }
        if let found = extractFromArray("trackpoints") { return found }
        if let found = extractFromArray("waypoints") { return found }
        let startPos = (item["startPosition"] as? [String: Any]).flatMap(CoordTransform.parseCoordDict)
        let endPos = (item["endPosition"] as? [String: Any]).flatMap(CoordTransform.parseCoordDict)
        return (startPos, endPos)
    }

    private static func staticNormTs(_ v: Any?) -> Int64 {
        let raw: Int64
        if let n = v as? NSNumber { raw = n.int64Value }
        else if let s = v as? String, let i = Int64(s) { raw = i }
        else { raw = 0 }
        return raw > 0 && raw < 100_000_000_000 ? raw * 1000 : raw
    }

    private static func staticAddress(_ item: [String: Any], regeo: String, keys: [String]) -> String {
        for k in keys {
            let v = staticStringVal(item[k])
            if !v.isEmpty { return v }
        }
        if let obj = item[regeo] as? [String: Any] {
            return staticStringVal(obj["formatted_address"])
        }
        return ""
    }

    // MARK: - Digital Key Fetch

    func fetchDigitalKey() async throws -> FetchedKey {
        _ = try? await getVehicles()
        let session = KeychainStore.loadSession()
        guard !session.vin.isEmpty, !session.temId.isEmpty else {
            throw CloudError.message("未找到车辆 VIN 或 temId")
        }
        if let caps = cachedCapabilities(vin: session.vin),
           let bk = caps["bluetooth_key"], !boolVal(bk["on"]) {
            throw CloudError.message("当前车辆不支持手机蓝牙钥匙")
        }
        let activeResp = try await requestWithAutoRefresh(
            method: "GET",
            path: "/api/digitalkey-manager-15/v1/activeStatus",
            query: ["vin": session.vin, "temId": session.temId],
            body: "",
            needAuthApi: true
        )
        let activeEnc = stringVal(activeResp["data"])
        guard !activeEnc.isEmpty else {
            throw CloudError.message("未返回蓝牙钥匙激活状态数据")
        }
        let freshToken = KeychainStore.loadSession().token
        let activeJsonStr = try Self.aesCbcDecryptHex(activeEnc, key: try Self.deriveAesKey(freshToken), iv: Self.aesIv)
        let activeJson = try parseJsonDict(activeJsonStr)
        let dkId = stringVal(activeJson["digitalKeyId"])
        guard !dkId.isEmpty else {
            let st = stringVal(activeJson["activeStatus"])
            throw CloudError.message("该账号的蓝牙钥匙尚未开通 (activeStatus=\(st.isEmpty ? "?" : st))，请先在官方 App 激活一次。")
        }
        let dkResp = try await requestWithAutoRefresh(
            method: "GET",
            path: "/api/digitalkey-manager-15/v1/digitalkey/\(dkId)",
            query: nil,
            body: "",
            needAuthApi: true
        )
        let dkEnc = stringVal(dkResp["data"])
        guard !dkEnc.isEmpty else {
            throw CloudError.message("未返回蓝牙钥匙密文数据")
        }
        let dkJsonStr = try Self.aesCbcDecryptHex(dkEnc, key: try Self.deriveAesKey(KeychainStore.loadSession().token), iv: Self.aesIv)
        let dkJson = try parseJsonDict(dkJsonStr)
        var fetched = FetchedKey()
        fetched.dkId = dkId
        fetched.vin = stringVal(dkJson["vin"]).isEmpty ? session.vin : stringVal(dkJson["vin"])
        fetched.mobileId = stringVal(dkJson["phoneId"]).isEmpty ? stringVal(dkJson["mobileId"]) : stringVal(dkJson["phoneId"])
        fetched.txKey = stringVal(dkJson["communicateKey"]).isEmpty ? stringVal(dkJson["communicationKey"]) : stringVal(dkJson["communicateKey"])
        fetched.idKey = stringVal(dkJson["identityKey"])
        let dkB64 = stringVal(dkJson["digitalKey"])
        if let decoded = Data(base64Encoded: dkB64, options: .ignoreUnknownCharacters) {
            fetched.dkHex = decoded.hexString
        }
        return fetched
    }

    // MARK: - HTTP & Signing

    private func requestWithAutoRefresh(method: String, path: String, query: [String: String]?, body: String, needAuthApi: Bool) async throws -> [String: Any] {
        var session = KeychainStore.loadSession()
        let devId = KeychainStore.deviceIdentifier()
        var raw = try await requestRaw(deviceId: devId, method: method, path: path, query: query, body: body, token: session.token, needAuthApi: needAuthApi)
        var json = try parseJsonDict(raw)
        if stringVal(json["code"]) == "1402", (try? await refreshSession()) == true {
            session = KeychainStore.loadSession()
            raw = try await requestRaw(deviceId: devId, method: method, path: path, query: query, body: body, token: session.token, needAuthApi: needAuthApi)
            json = try parseJsonDict(raw)
        }
        guard isOk(json) else {
            if stringVal(json["code"]) == "1408" {
                session.kickedOut = true
                KeychainStore.saveSession(session)
            }
            throw CloudError.message(extractMsg(json, raw))
        }
        if session.kickedOut {
            session.kickedOut = false
            KeychainStore.saveSession(session)
        }
        return json
    }

    private func requestRaw(deviceId: String, method: String, path: String, query: [String: String]?, body: String, token: String, needAuthApi: Bool) async throws -> String {
        let ts = String(Int64(Date().timeIntervalSince1970 * 1000))
        let nonce = Self.officialNonce()
        let sig = Self.signRequest(path: path, query: query, timestamp: ts, method: method, nonce: nonce, body: body)

        var fullUrl = Self.baseUrl + path
        if let query = query, !query.isEmpty {
            let sorted = query.keys.sorted().map { k in
                "\(Self.formUrlEncode(k))=\(Self.formUrlEncode(query[k] ?? ""))"
            }.joined(separator: "&")
            fullUrl += "?" + sorted
        }
        guard let url = URL(string: fullUrl) else { throw CloudError.message("无效请求地址") }
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.setValue(Self.userAgent, forHTTPHeaderField: "User-Agent")
        req.setValue(Self.appId, forHTTPHeaderField: "X-APP-ID")
        req.setValue(Self.accept, forHTTPHeaderField: "Accept")
        req.setValue("close", forHTTPHeaderField: "Connection")
        req.setValue("android", forHTTPHeaderField: "X-AGENT-TYPE")
        req.setValue("mobile", forHTTPHeaderField: "X-DEVICE-TYPE")
        req.setValue("LYNKCO", forHTTPHeaderField: "X-OPERATOR-CODE")
        req.setValue(deviceId, forHTTPHeaderField: "X-DEVICE-IDENTIFIER")
        req.setValue("production", forHTTPHeaderField: "X-ENV-TYPE")
        req.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
        req.setValue("lidNew", forHTTPHeaderField: "X-VERSION")
        req.setValue(TimeZone.current.identifier, forHTTPHeaderField: "X-TIMEZONE")
        req.setValue("zh-CN", forHTTPHeaderField: "Accept-Language")
        req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        req.setValue("1.0", forHTTPHeaderField: "X-api-signature-version")
        req.setValue(nonce, forHTTPHeaderField: "X-api-signature-nonce")
        req.setValue("CMA", forHTTPHeaderField: "PLATFORM")

        let isAuthEx = (method == "POST" && path.contains("/auth/account/session/secure")) || path.contains("/auth/customer")
        let useAuth = !token.isEmpty && !isAuthEx
        if useAuth {
            req.setValue(token, forHTTPHeaderField: "Authorization")
        }
        let clientId = KeychainStore.loadSession().clientId
        if clientId.isEmpty {
            req.setValue("Apple", forHTTPHeaderField: "X-DEVICE-MANUFACTURE")
            req.setValue("iPhone", forHTTPHeaderField: "X-DEVICE-BRAND")
            req.setValue("iPhone", forHTTPHeaderField: "X-DEVICE-MODEL")
            req.setValue("", forHTTPHeaderField: "X-DEVICE-RELEASE-DATE")
            req.setValue("17.0", forHTTPHeaderField: "X-AGENT-VERSION")
        } else if !isAuthEx {
            req.setValue(clientId, forHTTPHeaderField: "X-CLIENT-ID")
        }
        req.setValue(sig, forHTTPHeaderField: "X-SIGNATURE")
        req.setValue(ts, forHTTPHeaderField: "X-TIMESTAMP")
        if useAuth && needAuthApi {
            let authApi = try Self.aesCbcEncryptHex(Self.bleAuthKey, key: try Self.deriveAesKey(token), iv: Self.aesIv)
            req.setValue(authApi, forHTTPHeaderField: "X-AUTH-API")
        }
        if !body.isEmpty {
            req.httpBody = Data(body.utf8)
        }
        let (data, resp) = try await urlSession.data(for: req)
        if let str = String(data: data, encoding: .utf8), !str.isEmpty { return str }
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        return "{\"code\":\"\(code)\",\"message\":\"HTTP \(code)\"}"
    }

    private func appServicesRequest(method: String, path: String, query: [String: String]?, body: String?, headers: [String: String]?) async throws -> String {
        let ts = String(Int64(Date().timeIntervalSince1970 * 1000))
        let nonce = UUID().uuidString.lowercased()
        let sortedKeys = query?.keys.sorted() ?? []
        let rawQuery = sortedKeys.map { "\($0)=\(query?[$0] ?? "")" }.joined(separator: "&")
        let encQuery = sortedKeys.map { "\(Self.formUrlEncode($0))=\(Self.formUrlEncode(query?[$0] ?? ""))" }.joined(separator: "&")
        let signPath = rawQuery.isEmpty ? path : "\(path)?\(rawQuery)"
        let urlPath = encQuery.isEmpty ? path : "\(path)?\(encQuery)"

        let s2s = "\(method.uppercased())\n*/*\n\napplication/json\n\nX-Ca-Key:\(Self.gwCaKey)\nX-Ca-Nonce:\(nonce)\nX-Ca-Signature-Method:HmacSHA256\nX-Ca-Timestamp:\(ts)\n\(signPath)"
        let mac = HMAC<SHA256>.authenticationCode(for: Data(s2s.utf8), using: SymmetricKey(data: Data(Self.gwCaSecret.utf8)))
        let sig = Data(mac).base64EncodedString()

        guard let url = URL(string: Self.appGwBase + urlPath) else { throw CloudError.message("无效网关地址") }
        var req = URLRequest(url: url)
        req.httpMethod = method.uppercased()
        req.setValue(Self.userAgent, forHTTPHeaderField: "User-Agent")
        req.setValue("*/*", forHTTPHeaderField: "Accept")
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(Self.gwCaKey, forHTTPHeaderField: "X-Ca-Key")
        req.setValue(nonce, forHTTPHeaderField: "X-Ca-Nonce")
        req.setValue("HmacSHA256", forHTTPHeaderField: "X-Ca-Signature-Method")
        req.setValue(ts, forHTTPHeaderField: "X-Ca-Timestamp")
        req.setValue("X-Ca-Key,X-Ca-Timestamp,X-Ca-Nonce,X-Ca-Signature-Method", forHTTPHeaderField: "X-Ca-Signature-Headers")
        req.setValue(sig, forHTTPHeaderField: "X-Ca-Signature")
        req.setValue("APPCODE \(Self.gwAppCode)", forHTTPHeaderField: "Authorization")
        req.setValue("AppId=\(Self.gwCepAppId)", forHTTPHeaderField: "Authentication")
        req.setValue("BUYER", forHTTPHeaderField: "acl-app")
        req.setValue(Self.gwTenantId, forHTTPHeaderField: "tenantId")
        headers?.forEach { req.setValue($1, forHTTPHeaderField: $0) }
        if method.uppercased() == "POST" || method.uppercased() == "PUT" {
            req.httpBody = Data((body ?? "").utf8)
        }
        let (data, resp) = try await urlSession.data(for: req)
        if let str = String(data: data, encoding: .utf8), !str.isEmpty { return str }
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        return "{\"code\":\"\(code)\",\"message\":\"HTTP \(code)\"}"
    }

    // MARK: - Crypto Helpers (internal for unit tests)

    static func signRequest(path: String, query: [String: String]?, timestamp: String, method: String, nonce: String, body: String) -> String {
        let headerBlock = "application/json;responseformat=3\nx-api-signature-nonce:\(nonce)\nx-api-signature-version:1.0\n"
        var queryStr = ""
        if let query = query, !query.isEmpty {
            queryStr = query.keys.sorted().map { key in
                "\(key)=\(rfc3986Encode(query[key] ?? ""))"
            }.joined(separator: "&")
        }
        let md5Digest = Data(Insecure.MD5.hash(data: Data(body.utf8)))
        // Android Base64.encodeToString(..., Base64.DEFAULT) appends a trailing "\n".
        let md5B64WithNewline = md5Digest.base64EncodedString() + "\n"
        let s2s = "\(headerBlock)\n\(queryStr)\n\(md5B64WithNewline)\(timestamp)\n\(method)\n\(path)"
        let mac = HMAC<Insecure.SHA1>.authenticationCode(for: Data(s2s.utf8), using: SymmetricKey(data: Data(appSecret.utf8)))
        return Data(mac).base64EncodedString()
    }

    static func deriveAesKey(_ token: String) throws -> String {
        guard token.count >= 8 else { throw CloudError.message("无效 token") }
        return String(token.suffix(8)) + aesKeySuffix
    }

    static func aesCbcEncryptHex(_ plaintext: String, key: String, iv: String) throws -> String {
        let out = try aesCbcCrypt(op: CCOperation(kCCEncrypt), data: Data(plaintext.utf8), key: Data(key.utf8), iv: Data(iv.utf8))
        return out.hexString
    }

    static func aesCbcDecryptHex(_ hexCiphertext: String, key: String, iv: String) throws -> String {
        guard let raw = Data(hexString: hexCiphertext) else { throw CloudError.message("无效加密响应") }
        let out = try aesCbcCrypt(op: CCOperation(kCCDecrypt), data: raw, key: Data(key.utf8), iv: Data(iv.utf8))
        guard let str = String(data: out, encoding: .utf8) else { throw CloudError.message("解密响应编码失败") }
        return str
    }

    private static func aesCbcCrypt(op: CCOperation, data: Data, key: Data, iv: Data) throws -> Data {
        var out = Data(count: data.count + kCCBlockSizeAES128)
        var outMoved: Int = 0
        let status: CCCryptorStatus = out.withUnsafeMutableBytes { outBuf in
            data.withUnsafeBytes { inBuf in
                key.withUnsafeBytes { keyBuf in
                    iv.withUnsafeBytes { ivBuf in
                        CCCrypt(
                            op,
                            CCAlgorithm(kCCAlgorithmAES),
                            CCOptions(kCCOptionPKCS7Padding),
                            keyBuf.baseAddress, key.count,
                            ivBuf.baseAddress,
                            inBuf.baseAddress, data.count,
                            outBuf.baseAddress, outBuf.count,
                            &outMoved
                        )
                    }
                }
            }
        }
        guard status == kCCSuccess else { throw CloudError.message("AES 加解密失败 (\(status))") }
        out.count = outMoved
        return out
    }

    static func rsaEncryptBase64(_ plaintext: String, publicKeyBase64: String) throws -> String {
        guard let spki = Data(base64Encoded: publicKeyBase64, options: .ignoreUnknownCharacters) else {
            throw CloudError.message("RSA 公钥格式错误")
        }
        let attrs: [String: Any] = [
            kSecAttrKeyType as String: kSecAttrKeyTypeRSA,
            kSecAttrKeyClass as String: kSecAttrKeyClassPublic
        ]
        var error: Unmanaged<CFError>?
        let key: SecKey
        if let direct = SecKeyCreateWithData(spki as CFData, attrs as CFDictionary, &error) {
            key = direct
        } else if let pkcs1 = stripSpkiHeader(spki),
                  let stripped = SecKeyCreateWithData(pkcs1 as CFData, attrs as CFDictionary, &error) {
            key = stripped
        } else {
            throw CloudError.message("RSA 公钥加载失败")
        }
        guard let encrypted = SecKeyCreateEncryptedData(key, .rsaEncryptionPKCS1, Data(plaintext.utf8) as CFData, &error) as Data? else {
            throw CloudError.message("RSA 密码加密失败")
        }
        return encrypted.base64EncodedString()
    }

    private static func stripSpkiHeader(_ der: Data) -> Data? {
        // Locate BIT STRING (0x03) inside X.509 SubjectPublicKeyInfo and skip length + 0x00 unused-bits byte
        let bytes = [UInt8](der)
        let oid: [UInt8] = [0x06, 0x09, 0x2A, 0x86, 0x48, 0x86, 0xF7, 0x0D, 0x01, 0x01, 0x01, 0x05, 0x00]
        for i in 0..<(bytes.count - oid.count - 4) {
            if Array(bytes[i..<(i + oid.count)]) == oid {
                var idx = i + oid.count
                // Skip AlgorithmIdentifier wrapper end if needed, find 0x03 BIT STRING
                while idx < bytes.count && bytes[idx] != 0x03 { idx += 1 }
                guard idx + 2 < bytes.count, bytes[idx] == 0x03 else { return nil }
                idx += 1
                let lenByte = bytes[idx]
                if (lenByte & 0x80) != 0 {
                    idx += 1 + Int(lenByte & 0x7F)
                } else {
                    idx += 1
                }
                if idx < bytes.count && bytes[idx] == 0x00 { idx += 1 }
                return idx < bytes.count ? Data(bytes[idx...]) : nil
            }
        }
        return nil
    }

    static func parseUidFromJwt(_ token: String) -> String {
        let parts = token.split(separator: ".")
        guard parts.count >= 2 else { return "" }
        var b64 = String(parts[1]).replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while b64.count % 4 != 0 { b64 += "=" }
        guard let data = Data(base64Encoded: b64),
              let dict = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return "" }
        if let s = dict["uid"] as? String { return s }
        if let n = dict["uid"] as? NSNumber { return n.stringValue }
        return ""
    }

    private static func officialNonce() -> String {
        let chars = Array("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789")
        var s = UUID().uuidString.lowercased()
        for _ in 0..<7 { s.append(chars[Int.random(in: 0..<chars.count)]) }
        s += String(Int64(Date().timeIntervalSince1970 * 1000))
        return String(s.suffix(36))
    }

    private static func rfc3986Encode(_ s: String) -> String {
        let allowed = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")
        return s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s
    }

    private static func formUrlEncode(_ s: String) -> String {
        rfc3986Encode(s)
    }

    // MARK: - JSON & Parsing Utilities

    static func extractAccessCode(_ raw: String) -> String {
        guard let data = raw.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return ""
        }
        let topCode = staticStringVal(json["code"])
        let topOk = staticBoolVal(json["success"]) || ["success", "1000", "200"].contains(topCode.lowercased())
        let hasErrorWrapper = !topCode.isEmpty && !topOk && (json["message"] != nil || json["msg"] != nil || json["data"] != nil || json["result"] != nil)
        if hasErrorWrapper {
            return ""
        }
        let topAccess = staticStringVal(json["accessCode"])
        if !topAccess.isEmpty && topAccess != "null" { return topAccess }
        for k in ["data", "result"] {
            if let obj = json[k] as? [String: Any] {
                for field in ["accessCode", "authCode", "code"] {
                    let v = staticStringVal(obj[field])
                    if !v.isEmpty && v != "null" { return v }
                }
            } else if let str = json[k] as? String {
                let trimmed = str.trimmingCharacters(in: .whitespacesAndNewlines)
                if trimmed.hasPrefix("{"),
                   let nestedData = trimmed.data(using: .utf8),
                   let obj = try? JSONSerialization.jsonObject(with: nestedData) as? [String: Any] {
                    for field in ["accessCode", "authCode", "code"] {
                        let v = staticStringVal(obj[field])
                        if !v.isEmpty && v != "null" { return v }
                    }
                } else if topOk, !trimmed.isEmpty, trimmed != "null" {
                    return trimmed
                }
            }
        }
        if !topCode.isEmpty && !["success", "1000", "200", "null", "fail", "failed", "error"].contains(topCode.lowercased()),
           !(topCode.count == 3 && topCode.allSatisfy(\.isNumber)) {
            return topCode
        }
        return ""
    }

    private func shortApiTag(_ raw: String) -> String {
        guard let json = try? parseJsonDict(raw) else { return String(raw.prefix(40)) }
        let c = stringVal(json["code"])
        let m = stringVal(json["message"])
        return m.isEmpty ? (c.isEmpty ? "empty" : c) : "\(c):\(m)"
    }

    private static func staticStringVal(_ v: Any?) -> String {
        if let s = v as? String { return s == "null" ? "" : s }
        if let n = v as? NSNumber {
            if CFGetTypeID(n) == CFBooleanGetTypeID() { return n.boolValue ? "true" : "false" }
            return n.stringValue
        }
        return ""
    }

    private static func staticBoolVal(_ v: Any?, default def: Bool = false) -> Bool {
        if let b = v as? Bool { return b }
        if let n = v as? NSNumber { return n.boolValue }
        if let s = v as? String { return s.lowercased() == "true" || s == "1" }
        return def
    }

    private func isOk(_ json: [String: Any]) -> Bool {
        if boolVal(json["success"]) { return true }
        return stringVal(json["code"]) == "1000"
    }

    private func extractMsg(_ json: [String: Any], _ raw: String) -> String {
        let msg = stringVal(json["message"])
        let code = stringVal(json["code"])
        if msg.isEmpty { return String(raw.prefix(120)) }
        return code.isEmpty ? msg : "\(msg) (\(code))"
    }

    private func parseJsonDict(_ raw: String) throws -> [String: Any] {
        guard let data = raw.data(using: .utf8),
              let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw CloudError.message(String(raw.prefix(120)))
        }
        return obj
    }

    private func jsonString(_ dict: [String: Any]) throws -> String {
        let data = try JSONSerialization.data(withJSONObject: dict)
        return String(data: data, encoding: .utf8) ?? "{}"
    }

    private func stringVal(_ v: Any?) -> String {
        if let s = v as? String { return s == "null" ? "" : s }
        if let n = v as? NSNumber {
            if CFGetTypeID(n) == CFBooleanGetTypeID() { return n.boolValue ? "true" : "false" }
            return n.stringValue
        }
        return ""
    }

    private func intVal(_ v: Any?, default def: Int) -> Int {
        if let n = v as? NSNumber { return n.intValue }
        if let s = v as? String, let i = Int(s) { return i }
        return def
    }

    private func int64Val(_ v: Any?) -> Int64 {
        if let n = v as? NSNumber { return n.int64Value }
        if let s = v as? String, let i = Int64(s) { return i }
        return 0
    }

    private func boolVal(_ v: Any?, default def: Bool = false) -> Bool {
        if let b = v as? Bool { return b }
        if let n = v as? NSNumber { return n.boolValue }
        if let s = v as? String { return s.lowercased() == "true" || s == "1" }
        return def
    }

    private func binaryState(_ s: String) -> Int {
        s == "0" ? 0 : s == "1" ? 1 : -1
    }

    private func nonZero(_ s: String) -> Bool {
        let t = s.trimmingCharacters(in: .whitespaces)
        return !t.isEmpty && t != "0" && t.lowercased() != "false"
    }

    private func level03(_ s: String) -> Int {
        guard let v = Int(s.trimmingCharacters(in: .whitespaces)), (0...3).contains(v) else { return -1 }
        return v
    }

    static func safeRoundInt(_ value: Double) -> Int? {
        guard value.isFinite, value >= -1e15, value <= 1e15 else { return nil }
        return Int(value.rounded())
    }

    private func cleanNumber(_ s: String) -> String {
        guard let v = Double(s.trimmingCharacters(in: .whitespaces)), v.isFinite else { return "" }
        if v == v.rounded(), let rounded = Self.safeRoundInt(v) { return String(rounded) }
        return String(v)
    }

    private func formatKpa(_ s: String) -> String {
        guard !s.isEmpty, let v = Double(s), let rounded = Self.safeRoundInt(v) else { return s }
        return String(rounded)
    }

    private func decodeExtTemp(_ s: String) -> String {
        guard !s.isEmpty, var d = Double(s) else { return "" }
        if d == floor(d) { d = (d * 0.5) - 40.0 }
        return String((d * 10.0).rounded() / 10.0)
    }

    private func saneTemp(_ s: String, min: Double, max: Double) -> String {
        guard let d = Double(s), !d.isNaN, d >= min, d <= max else { return "" }
        return cleanNumber(s)
    }

    static func tyreStateText(_ state: Int) -> String {
        switch state {
        case 0: return "正常"
        case 1: return "胎压低"
        case 2: return "胎压严重偏低"
        case 4: return "胎压高"
        case 5: return "胎压严重偏高"
        case 3, 7: return "未知"
        default: return state < 0 ? "未上报" : "状态码 \(state)"
        }
    }

    static func oilLevelText(_ state: String) -> String {
        switch state {
        case "0": return "正常"
        case "1": return "偏低"
        case "2": return "严重偏低"
        case "3": return "偏高"
        case "4": return "严重偏高"
        case "7": return "未知"
        default: return state.isEmpty ? "未上报" : "状态码 \(state)"
        }
    }

    static func fluidStateText(_ state: String, brake: Bool) -> String {
        if state.isEmpty { return "未上报" }
        if state == "0" { return "正常" }
        if state == "1" { return "液位低" }
        if brake && state == "2" { return "液位严重偏低" }
        if brake && state == "3" { return "液位高" }
        return "状态码 \(state)"
    }
}
