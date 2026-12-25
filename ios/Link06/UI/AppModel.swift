import Foundation
import SwiftUI
import Combine

struct PaintPreset: Identifiable {
    let name: String
    let hex: UInt32
    let accentHex: UInt32
    let topImageIndex: Int
    var id: String { name }

    var swatchColor: Color { Color(rgb: hex) }
    var accentColor: Color { Color(rgb: accentHex) }
}

enum ActiveSheet: Identifiable {
    case login
    case climate
    case window
    case fullStatus
    case bleKey
    case appearance
    case trips
    case settings
    case engine
    case map

    var id: Int {
        switch self {
        case .login: return 1
        case .climate: return 2
        case .window: return 3
        case .fullStatus: return 4
        case .bleKey: return 5
        case .appearance: return 6
        case .trips: return 7
        case .settings: return 8
        case .engine: return 9
        case .map: return 10
        }
    }
}

@MainActor
final class AppModel: ObservableObject {
    static let paints: [PaintPreset] = [
        PaintPreset(name: "极光绿", hex: 0x356A56, accentHex: 0x4FD6A0, topImageIndex: 0),
        PaintPreset(name: "森珀绿", hex: 0x264D40, accentHex: 0x4AC89B, topImageIndex: 0),
        PaintPreset(name: "冰川绿", hex: 0x7BA99C, accentHex: 0x7BD6BC, topImageIndex: 1),
        PaintPreset(name: "暮光紫", hex: 0x5E4B78, accentHex: 0xB39BFF, topImageIndex: 2),
        PaintPreset(name: "Shero紫", hex: 0x754D86, accentHex: 0xCE9BFF, topImageIndex: 2),
        PaintPreset(name: "落樱粉", hex: 0xC68C9B, accentHex: 0xF6A9BE, topImageIndex: 3),
        PaintPreset(name: "樱花粉", hex: 0xD9A3B0, accentHex: 0xFFB8C9, topImageIndex: 3),
        PaintPreset(name: "沙丘米", hex: 0xB6A68E, accentHex: 0xE6D3B3, topImageIndex: 4),
        PaintPreset(name: "银盐白", hex: 0xD8DCE0, accentHex: 0x89C4FF, topImageIndex: 5),
        PaintPreset(name: "薄雾蓝", hex: 0x6F8EA3, accentHex: 0x7EC8FF, topImageIndex: 6),
        PaintPreset(name: "极地灰", hex: 0x5A616A, accentHex: 0x99B2C8, topImageIndex: 7)
    ]

    static let allMetrics: [(id: String, title: String)] = [
        ("range", "续航"),
        ("fuel", "油量"),
        ("odo", "总里程"),
        ("int_temp", "车内温度"),
        ("ext_temp", "车外温度"),
        ("batt", "蓄电池"),
        ("tyre", "胎压"),
        ("svc", "保养"),
        ("avg_fuel", "平均油耗"),
        ("coolant", "冷却液")
    ]

    @Published var session: CloudSession = KeychainStore.loadSession()
    @Published var vehicles: [VehicleInfo] = LynkCloudClient.shared.cachedVehicles()
    @Published var status: VehicleStatus = VehicleStatus()
    @Published var keyProfile: KeyProfile = KeychainStore.loadKeyProfile()
    @Published var activeSheet: ActiveSheet?
    @Published var isRefreshing: Bool = false
    @Published var isSendingControl: Bool = false
    @Published var toastMessage: String?
    @Published var passiveEnabled: Bool = UserDefaults.standard.bool(forKey: "passive_enabled")
    @Published var cycleFireEnabled: Bool = UserDefaults.standard.object(forKey: "ble_cycle_fire") as? Bool ?? true
    @Published var holdSafety: Bool = UserDefaults.standard.object(forKey: "hold_safety") as? Bool ?? true
    @Published var paintName: String = UserDefaults.standard.string(forKey: "paint_name") ?? "极光绿"
    @Published var plateText: String = UserDefaults.standard.string(forKey: "plate_text") ?? ""
    @Published var plateColor: String = UserDefaults.standard.string(forKey: "plate_color") ?? "blue"
    @Published var introMode: String = UserDefaults.standard.string(forKey: "intro_mode") ?? "drive"
    @Published var selectedMetrics: [String] = UserDefaults.standard.stringArray(forKey: "home_metrics")
        ?? ["range", "fuel", "odo", "int_temp", "ext_temp", "batt", "tyre", "svc"]

    @Published var trips: [TripRecord] = []
    @Published var tripPage: Int = 1
    @Published var tripsHasMore: Bool = false
    @Published var tripsLoading: Bool = false

    let ble = BleKeyManager.shared
    let car3d = Car3DController()

    private var cancellables = Set<AnyCancellable>()
    private var toastWork: DispatchWorkItem?
    private var tripGeocodeCache: [String: String] = [:]
    private var tripGeocodeTask: Task<Void, Never>?

    init() {
        car3d.paint = paintName
        car3d.plateText = plateText
        car3d.plateColor = plateColor
        car3d.introMode = introMode

        ble.objectWillChange
            .receive(on: DispatchQueue.main)
            .sink { [weak self] _ in
                self?.objectWillChange.send()
            }
            .store(in: &cancellables)

        ble.onStatusUpdated = { [weak self] in
            Task { @MainActor in
                self?.mergeBleSnapshot()
            }
        }
        ble.onCommandConfirmed = { [weak self] cmd in
            Task { @MainActor in
                guard let self = self else { return }
                if cmd == 1 { self.car3d.playLock(true) }
                else if cmd == 2 { self.car3d.playLock(false) }
                else if cmd == 7 { self.car3d.playFind() }
                self.showToast("蓝牙控车已确认")
            }
        }

        if passiveEnabled && keyProfile.isValid {
            ble.connect()
        }
        if session.isLoggedIn {
            Task { await refreshStatus(silent: true) }
        }
    }

    var currentPaint: PaintPreset {
        Self.paints.first(where: { $0.name == paintName }) ?? Self.paints[0]
    }

    var accentColor: Color { currentPaint.accentColor }

    var effectiveVin: String {
        !session.vin.isEmpty ? session.vin : keyProfile.vin
    }

    var currentVehicle: VehicleInfo? {
        vehicles.first(where: { $0.vin == session.vin }) ?? vehicles.first
    }

    var headerSubtitle: String {
        if let v = currentVehicle { return v.label }
        return session.isLoggedIn ? (session.vin.isEmpty ? "已登录" : maskVin(session.vin)) : "点击右上角登录领克账号"
    }

    func showToast(_ message: String) {
        toastWork?.cancel()
        withAnimation(.easeOut(duration: 0.2)) {
            toastMessage = message
        }
        let work = DispatchWorkItem { [weak self] in
            withAnimation(.easeIn(duration: 0.25)) {
                self?.toastMessage = nil
            }
        }
        toastWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.6, execute: work)
    }

    func setPaint(_ name: String) {
        paintName = name
        UserDefaults.standard.set(name, forKey: "paint_name")
        car3d.setPaint(name)
    }

    func setPlate(text: String, color: String) {
        plateText = text.trimmingCharacters(in: .whitespacesAndNewlines)
        plateColor = color == "green" ? "green" : "blue"
        UserDefaults.standard.set(plateText, forKey: "plate_text")
        UserDefaults.standard.set(plateColor, forKey: "plate_color")
        car3d.setPlate(plateText, color: plateColor)
    }

    func setIntroMode(_ mode: String) {
        introMode = mode == "orbit" ? "orbit" : "drive"
        UserDefaults.standard.set(introMode, forKey: "intro_mode")
        car3d.playIntro(introMode)
    }

    func setHoldSafety(_ enabled: Bool) {
        holdSafety = enabled
        UserDefaults.standard.set(enabled, forKey: "hold_safety")
    }

    func toggleMetric(_ id: String) {
        if let idx = selectedMetrics.firstIndex(of: id) {
            if selectedMetrics.count > 1 { selectedMetrics.remove(at: idx) }
        } else if selectedMetrics.count < 8 {
            selectedMetrics.append(id)
        }
        UserDefaults.standard.set(selectedMetrics, forKey: "home_metrics")
    }

    func setPassiveEnabled(_ enabled: Bool) {
        passiveEnabled = enabled
        UserDefaults.standard.set(enabled, forKey: "passive_enabled")
        if enabled {
            if keyProfile.isValid {
                ble.connect()
                showToast("已开启蓝牙无感进入")
            } else {
                showToast("请先同步或导入蓝牙数字钥匙")
            }
        } else {
            ble.disconnect()
            showToast("已关闭蓝牙无感进入")
        }
    }

    func setCycleFireEnabled(_ enabled: Bool) {
        cycleFireEnabled = enabled
        ble.setCycleFireEnabled(enabled)
        showToast(enabled ? "已开启无感一键启动保活" : "已关闭无感启动保活")
    }

    func reloadSessionState() {
        session = KeychainStore.loadSession()
        vehicles = LynkCloudClient.shared.cachedVehicles()
        keyProfile = KeychainStore.loadKeyProfile()
    }

    func onLoginComplete() async {
        reloadSessionState()
        do {
            vehicles = try await LynkCloudClient.shared.getVehicles()
            session = KeychainStore.loadSession()
            if let v = currentVehicle {
                let matched = matchVehiclePaint(v)
                if !matched.isEmpty && UserDefaults.standard.string(forKey: "paint_name") == nil {
                    setPaint(matched)
                }
                if !v.plateNo.isEmpty && plateText.isEmpty {
                    setPlate(text: v.plateNo, color: v.plateNo.count >= 8 ? "green" : "blue")
                }
            }
            _ = try? await LynkCloudClient.shared.refreshCapabilities(vin: session.vin)
            await refreshStatus(silent: false)
        } catch {
            showToast("拉取车辆失败：\(error.localizedDescription)")
        }
    }

    func logout() {
        KeychainStore.clearSession()
        session = CloudSession()
        vehicles = []
        status = VehicleStatus()
        trips = []
        showToast("已退出云端账号")
    }

    func selectVehicle(_ v: VehicleInfo) {
        LynkCloudClient.shared.selectVehicle(v)
        reloadSessionState()
        Task {
            _ = try? await LynkCloudClient.shared.refreshCapabilities(vin: v.vin)
            await refreshStatus(silent: false)
        }
    }

    func refreshStatus(silent: Bool = false) async {
        guard session.isLoggedIn else {
            if !silent { activeSheet = .login }
            return
        }
        if silent && session.kickedOut { return }
        if isRefreshing { return }
        isRefreshing = true
        defer { isRefreshing = false }
        do {
            let fresh = try await LynkCloudClient.shared.getVehicleStatus(vin: session.vin)
            session = KeychainStore.loadSession()
            status = fresh
            mergeBleSnapshot()
            car3d.update(status: status, animateLock: true)
            if !silent { showToast("车况已刷新") }
        } catch {
            session = KeychainStore.loadSession()
            if !silent { showToast("刷新失败：\(error.localizedDescription)") }
        }
    }

    func mergeBleSnapshot() {
        if ble.matchesVehicle(effectiveVin), let merged = ble.applySnapshot(to: status) {
            status = merged
            car3d.update(status: status, animateLock: true)
        }
    }

    func performControl(_ action: String, preferBle: Bool = true) {
        if preferBle && ble.matchesVehicle(effectiveVin) {
            let bleCmd: Int?
            switch action {
            case "lock": bleCmd = 1
            case "unlock": bleCmd = 2
            case "win_close": bleCmd = 3
            case "win_open": bleCmd = 4
            case "trunk_close": bleCmd = 5
            case "trunk_open": bleCmd = 6
            case "find_light", "find_horn", "find_horn_light": bleCmd = 7
            default: bleCmd = nil
            }
            if let cmd = bleCmd {
                ble.sendCommand(cmd)
                showToast("已通过蓝牙发送指令")
                return
            }
        }
        guard session.isLoggedIn else {
            activeSheet = .login
            showToast("请先登录领克账号")
            return
        }
        if isSendingControl {
            showToast("上一条指令正在发送…")
            return
        }
        Task {
            isSendingControl = true
            defer { isSendingControl = false }
            do {
                _ = try await LynkCloudClient.shared.control(action: action)
                if action == "lock" { car3d.playLock(true) }
                else if action == "unlock" { car3d.playLock(false) }
                else if action.hasPrefix("find_") { car3d.playFind() }
                showToast("云端指令已下发")
                try? await Task.sleep(nanoseconds: 2_500_000_000)
                await refreshStatus(silent: true)
            } catch {
                showToast(error.localizedDescription)
            }
        }
    }

    func syncDigitalKeyFromCloud() async {
        guard session.isLoggedIn else {
            showToast("请先登录领克账号")
            return
        }
        do {
            let fetched = try await LynkCloudClient.shared.fetchDigitalKey()
            let profile = KeyProfile(
                vin: fetched.vin,
                mobileId: fetched.mobileId,
                txKey: fetched.txKey,
                idKey: fetched.idKey,
                digitalKey: fetched.dkHex
            )
            try KeychainStore.saveKeyProfile(profile)
            keyProfile = profile
            showToast("DK1.5 蓝牙钥匙已同步")
            if passiveEnabled { ble.connect() }
        } catch {
            showToast("同步钥匙失败：\(error.localizedDescription)")
        }
    }

    func importKeyJson(from url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        do {
            let data = try Data(contentsOf: url)
            guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                showToast("JSON 格式无效")
                return
            }
            let vin = (json["vin"] as? String) ?? ""
            let mobileId = (json["mobileId"] as? String) ?? (json["phoneId"] as? String) ?? ""
            let txKey = (json["txKey"] as? String) ?? (json["communicateKey"] as? String) ?? ""
            let idKey = (json["idKey"] as? String) ?? (json["identityKey"] as? String) ?? ""
            let rawDk = (json["digitalKey"] as? String) ?? (json["dkHex"] as? String) ?? ""
            let dkHex: String
            if KeyProfile.cleanHex(rawDk).count == 298 {
                dkHex = rawDk
            } else if let decoded = Data(base64Encoded: rawDk, options: .ignoreUnknownCharacters), decoded.count == 149 {
                dkHex = decoded.hexString
            } else {
                dkHex = rawDk
            }
            let profile = KeyProfile(vin: vin, mobileId: mobileId, txKey: txKey, idKey: idKey, digitalKey: dkHex)
            try KeychainStore.saveKeyProfile(profile)
            keyProfile = profile
            showToast("蓝牙钥匙导入成功")
            if passiveEnabled { ble.connect() }
        } catch {
            showToast("导入失败：\(error.localizedDescription)")
        }
    }

    func clearDigitalKey() {
        ble.disconnect()
        KeychainStore.clearKeyProfile()
        keyProfile = KeyProfile()
        showToast("已清除本机蓝牙钥匙")
    }

    func loadTrips(reset: Bool) async {
        guard session.isLoggedIn else { return }
        if tripsLoading { return }
        tripsLoading = true
        defer { tripsLoading = false }
        let next = reset ? 1 : tripPage + 1
        do {
            let page = try await LynkCloudClient.shared.getTripLogs(page: next)
            if reset { trips = page.records } else { trips.append(contentsOf: page.records) }
            tripPage = page.page
            tripsHasMore = page.hasMore
            resolveTripAddresses()
        } catch {
            showToast("加载行程失败：\(error.localizedDescription)")
        }
    }

    private func resolveTripAddresses() {
        tripGeocodeTask?.cancel()
        applyCachedTripAddresses()

        var seen = Set<String>()
        var pending: [(key: String, lat: Double, lon: Double, isMars: Bool)] = []
        for trip in trips {
            if trip.startAddress.isEmpty, let lat = trip.startLat, let lon = trip.startLon {
                let key = CoordTransform.cacheKey(lat: lat, lon: lon, isMars: trip.startMars)
                if tripGeocodeCache[key] == nil, seen.insert(key).inserted {
                    pending.append((key, lat, lon, trip.startMars))
                }
            }
            if trip.endAddress.isEmpty, let lat = trip.endLat, let lon = trip.endLon {
                let key = CoordTransform.cacheKey(lat: lat, lon: lon, isMars: trip.endMars)
                if tripGeocodeCache[key] == nil, seen.insert(key).inserted {
                    pending.append((key, lat, lon, trip.endMars))
                }
            }
        }
        guard !pending.isEmpty else { return }

        tripGeocodeTask = Task { @MainActor [weak self] in
            for (idx, item) in pending.enumerated() {
                if Task.isCancelled { return }
                if idx > 0 {
                    try? await Task.sleep(nanoseconds: 250_000_000)
                }
                if Task.isCancelled { return }
                if let addr = await CoordTransform.reverseGeocode(
                    lat: item.lat,
                    lon: item.lon,
                    isMars: item.isMars,
                    includeAdmin: false
                ), !addr.isEmpty {
                    guard let self = self, !Task.isCancelled else { return }
                    self.tripGeocodeCache[item.key] = addr
                    self.applyCachedTripAddresses()
                }
            }
        }
    }

    private func applyCachedTripAddresses() {
        var changed = false
        var updated = trips
        for i in updated.indices {
            if updated[i].startAddress.isEmpty, let lat = updated[i].startLat, let lon = updated[i].startLon {
                let key = CoordTransform.cacheKey(lat: lat, lon: lon, isMars: updated[i].startMars)
                if let addr = tripGeocodeCache[key] {
                    updated[i].startAddress = addr
                    changed = true
                }
            }
            if updated[i].endAddress.isEmpty, let lat = updated[i].endLat, let lon = updated[i].endLon {
                let key = CoordTransform.cacheKey(lat: lat, lon: lon, isMars: updated[i].endMars)
                if let addr = tripGeocodeCache[key] {
                    updated[i].endAddress = addr
                    changed = true
                }
            }
        }
        if changed {
            trips = updated
        }
    }

    func metricValue(_ id: String) -> (value: String, warn: Bool) {
        let issues = Dictionary(status.issues, uniquingKeysWith: { first, _ in first })
        switch id {
        case "range":
            let v = status.distanceToEmpty.isEmpty ? "—" : "\(status.distanceToEmpty) km"
            return (v, issues["range"] != nil)
        case "fuel":
            let v = !status.fuelLevelPct.isEmpty ? "\(status.fuelLevelPct)%" : (!status.fuelLevel.isEmpty ? "\(status.fuelLevel) L" : "—")
            return (v, issues["fuel"] != nil)
        case "odo":
            if let d = Double(status.odometer), let n = LynkCloudClient.safeRoundInt(d) { return ("\(n) km", false) }
            return (status.odometer.isEmpty ? "—" : "\(status.odometer) km", false)
        case "int_temp":
            return (status.interiorTemp.isEmpty ? "—" : "\(status.interiorTemp)°C", false)
        case "ext_temp":
            return (status.exteriorTemp.isEmpty ? "—" : "\(status.exteriorTemp)°C", false)
        case "batt":
            return (status.batteryVoltage.isEmpty ? "—" : "\(status.batteryVoltage)V", issues["batt"] != nil)
        case "tyre":
            if status.tyreWarning { return ("异常", true) }
            return (status.tyreFL.isEmpty ? "—" : "正常", false)
        case "svc":
            if !status.distanceToService.isEmpty { return ("\(status.distanceToService) km", issues["svc"] != nil) }
            return ("—", issues["svc"] != nil)
        case "avg_fuel":
            return (status.avgFuel.isEmpty ? "—" : "\(status.avgFuel) L/100km", false)
        case "coolant":
            return (status.coolantTemp.isEmpty ? "—" : "\(status.coolantTemp)°C", issues["coolant"] != nil)
        default:
            return ("—", false)
        }
    }

    func matchVehiclePaint(_ vehicle: VehicleInfo) -> String {
        let names = Set(Self.paints.map(\.name))
        if names.contains(vehicle.appearanceName) { return vehicle.appearanceName }
        if names.contains(vehicle.colorName) { return vehicle.colorName }
        if vehicle.colorName.caseInsensitiveCompare("I33 SUPERSONIC GREEN") == .orderedSame { return "极光绿" }
        return ""
    }

    func maskVin(_ vin: String) -> String {
        guard vin.count >= 8 else { return vin }
        return "\(vin.prefix(4))…\(vin.suffix(4))"
    }
}

extension Color {
    init(rgb: UInt32, opacity: Double = 1.0) {
        let r = Double((rgb >> 16) & 0xFF) / 255.0
        let g = Double((rgb >> 8) & 0xFF) / 255.0
        let b = Double(rgb & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: opacity)
    }
}
