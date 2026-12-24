import SwiftUI
import UIKit

struct HomeView: View {
    @EnvironmentObject var model: AppModel
    @ObservedObject var car3d: Car3DController

    var body: some View {
        ZStack(alignment: .bottom) {
            CockpitTheme.bg.ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(spacing: 14) {
                    headerBar
                    heroStage
                    statusCard
                    quickControlsCard
                    bleBannerCard
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .padding(.bottom, 32)
            }
            .refreshable {
                await model.refreshStatus(silent: false)
            }

            if let toast = model.toastMessage {
                Text(toast)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundColor(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(Color(rgb: 0x222630).opacity(0.95))
                    .overlay(Capsule().stroke(Color.white.opacity(0.12), lineWidth: 1))
                    .clipShape(Capsule())
                    .shadow(color: .black.opacity(0.45), radius: 12, y: 6)
                    .padding(.bottom, 18)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .sheet(item: $model.activeSheet) { sheet in
            sheetContent(sheet)
                .environmentObject(model)
                .preferredColorScheme(.dark)
        }
    }

    // MARK: - Header

    private var headerBar: some View {
        HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 8) {
                    Text("06")
                        .font(.system(size: 26, weight: .heavy, design: .rounded))
                        .foregroundColor(.white)
                    statusBadge
                }
                Text(model.headerSubtitle)
                    .font(.system(size: 12, weight: .medium))
                    .foregroundColor(CockpitTheme.sub)
                    .lineLimit(1)
            }
            .contentShape(Rectangle())
            .onTapGesture {
                if !model.session.isLoggedIn {
                    model.activeSheet = .login
                } else {
                    model.activeSheet = .settings
                }
            }

            Spacer(minLength: 4)

            HStack(spacing: 8) {
                headerIconButton("paintpalette") { model.activeSheet = .appearance }
                headerIconButton("point.topleft.down.curvedto.point.bottomright.up") {
                    model.activeSheet = .trips
                }
                headerIconButton("gearshape") { model.activeSheet = .settings }
            }
        }
        .padding(.top, 2)
    }

    private var statusBadge: some View {
        let isBle = model.ble.matchesVehicle(model.session.vin)
        let label: String
        let dot: Color
        if isBle && model.ble.peConfirmed {
            label = "无感就绪"
            dot = CockpitTheme.ok
        } else if isBle {
            label = "蓝牙已连"
            dot = CockpitTheme.ok
        } else if model.session.isLoggedIn {
            label = model.isRefreshing ? "刷新中" : "云端在线"
            dot = model.accentColor
        } else {
            label = "未登录"
            dot = CockpitTheme.muted
        }
        return Button {
            model.activeSheet = isBle || model.keyProfile.isValid ? .bleKey : .login
        } label: {
            HStack(spacing: 5) {
                Circle().fill(dot).frame(width: 6, height: 6)
                Text(label)
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundColor(.white.opacity(0.9))
            }
            .padding(.horizontal, 9)
            .padding(.vertical, 4)
            .background(CockpitTheme.fill)
            .overlay(Capsule().stroke(CockpitTheme.stroke, lineWidth: 1))
            .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    private func headerIconButton(_ icon: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 15, weight: .semibold))
                .foregroundColor(.white.opacity(0.88))
                .frame(width: 36, height: 36)
                .background(CockpitTheme.card)
                .overlay(Circle().stroke(CockpitTheme.stroke, lineWidth: 1))
                .clipShape(Circle())
        }
        .buttonStyle(.plain)
    }

    // MARK: - 3D Car Hero Stage

    private var heroStage: some View {
        ZStack {
            RadialGradient(
                colors: [model.currentPaint.swatchColor.opacity(0.32), Color.clear],
                center: .center,
                startRadius: 16,
                endRadius: 175
            )
            .frame(height: 256)

            if !car3d.isReady {
                if let img = UIImage(named: "hero_base") {
                    Image(uiImage: img)
                        .resizable()
                        .scaledToFit()
                        .frame(height: 210)
                        .opacity(0.75)
                }
            }

            Car3DWebView(controller: car3d)
                .opacity(car3d.isReady ? 1 : 0)
                .animation(.easeOut(duration: 0.3), value: car3d.isReady)
                .frame(height: 256)

            VStack {
                Spacer()
                HStack(spacing: 8) {
                    statusChip(
                        icon: model.status.hasDoorLockStatus
                            ? (model.status.allDoorsLocked ? "lock.fill" : "lock.open.fill")
                            : "lock.slash",
                        text: model.status.hasDoorLockStatus
                            ? (model.status.allDoorsLocked ? "已落锁" : "未锁车")
                            : "锁态未知",
                        tint: model.status.hasDoorLockStatus && !model.status.allDoorsLocked
                            ? CockpitTheme.warn : CockpitTheme.sub
                    )
                    if model.status.engineStatus == "engine_running" {
                        statusChip(icon: "bolt.car.fill", text: "发动机运行中", tint: CockpitTheme.ok)
                    }
                    if model.status.preClimateActive {
                        statusChip(icon: "snowflake", text: "空调运行中", tint: model.accentColor)
                    }
                    if model.status.anyDoorOpen || model.status.trunkOpen {
                        statusChip(icon: "exclamationmark.triangle.fill", text: "门/尾门未关", tint: CockpitTheme.danger)
                    }
                }
                .padding(.bottom, 4)
            }
        }
        .frame(height: 266)
    }

    private func statusChip(icon: String, text: String, tint: Color) -> some View {
        HStack(spacing: 4) {
            Image(systemName: icon).font(.system(size: 11, weight: .semibold))
            Text(text).font(.system(size: 11, weight: .medium))
        }
        .foregroundColor(tint)
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(CockpitTheme.card.opacity(0.88))
        .overlay(Capsule().stroke(CockpitTheme.stroke, lineWidth: 1))
        .clipShape(Capsule())
    }

    // MARK: - Vehicle Status Card

    private var statusCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(model.status.distanceToEmpty.isEmpty ? "—" : "\(model.status.distanceToEmpty) km")
                        .font(.system(size: 28, weight: .bold, design: .rounded))
                        .foregroundColor(.white)
                    Text(rangeSubtitle)
                        .font(.system(size: 12))
                        .foregroundColor(CockpitTheme.sub)
                }
                Spacer()
                HStack(spacing: 4) {
                    Text("详细车况")
                        .font(.system(size: 12, weight: .medium))
                        .foregroundColor(CockpitTheme.sub)
                    Image(systemName: "chevron.right")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(CockpitTheme.muted)
                }
            }

            RangeMeterBar(fraction: fuelFraction, tint: fuelFraction > 0 && fuelFraction <= 0.15 ? CockpitTheme.warn : model.accentColor)

            let columns = Array(repeating: GridItem(.flexible(), spacing: 8), count: 4)
            LazyVGrid(columns: columns, spacing: 12) {
                ForEach(model.selectedMetrics.prefix(8), id: \.self) { id in
                    let title = AppModel.allMetrics.first(where: { $0.id == id })?.title ?? id
                    let metric = model.metricValue(id)
                    VStack(spacing: 3) {
                        Text(metric.value)
                            .font(.system(size: 14, weight: .semibold, design: .rounded))
                            .foregroundColor(metric.warn ? CockpitTheme.warn : .white)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                        Text(title)
                            .font(.system(size: 11))
                            .foregroundColor(CockpitTheme.sub)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity)
                }
            }

            if !model.status.abnormalAlert.isEmpty {
                HStack(spacing: 6) {
                    Image(systemName: "exclamationmark.circle.fill")
                        .font(.system(size: 12))
                        .foregroundColor(CockpitTheme.warn)
                    Text(model.status.abnormalAlert)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundColor(CockpitTheme.warn)
                        .lineLimit(2)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 7)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(CockpitTheme.warn.opacity(0.12))
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
        }
        .padding(16)
        .background(CockpitTheme.card)
        .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).stroke(CockpitTheme.stroke, lineWidth: 1))
        .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
        .onTapGesture {
            model.activeSheet = .fullStatus
        }
    }

    private var rangeSubtitle: String {
        var parts: [String] = []
        if !model.status.fuelLevelPct.isEmpty { parts.append("油量 \(model.status.fuelLevelPct)%") }
        else if !model.status.fuelLevel.isEmpty { parts.append("油量 \(model.status.fuelLevel) L") }
        if !model.status.interiorTemp.isEmpty { parts.append("车内 \(model.status.interiorTemp)°C") }
        if parts.isEmpty { return "下拉刷新获取实时车况" }
        return parts.joined(separator: " · ")
    }

    private var fuelFraction: Double {
        if let pct = Double(model.status.fuelLevelPct), pct >= 0 {
            return min(1, pct / 100.0)
        }
        if let fuel = Double(model.status.fuelLevel), fuel >= 0 {
            return min(1, fuel / 51.0)
        }
        if let dte = Double(model.status.distanceToEmpty), dte >= 0 {
            return min(1, dte / 650.0)
        }
        return 0
    }

    // MARK: - Quick Controls Card (3 + 4 CocoKey Layout)

    private var quickControlsCard: some View {
        VStack(spacing: 16) {
            HStack(spacing: 12) {
                HoldActionButton(
                    title: "锁车",
                    systemImage: "lock.fill",
                    accent: model.accentColor,
                    active: model.status.hasDoorLockStatus && model.status.allDoorsLocked,
                    requireHold: model.holdSafety
                ) {
                    model.performControl("lock")
                }

                HoldActionButton(
                    title: "解锁",
                    systemImage: "lock.open.fill",
                    accent: model.accentColor,
                    active: model.status.hasDoorLockStatus && !model.status.allDoorsLocked,
                    requireHold: model.holdSafety
                ) {
                    model.performControl("unlock")
                }

                HoldActionButton(
                    title: "寻车",
                    systemImage: "sun.max.fill",
                    accent: model.accentColor,
                    active: false,
                    requireHold: false
                ) {
                    model.performControl("find_horn_light")
                }
            }

            Divider().background(CockpitTheme.stroke)

            HStack(spacing: 10) {
                SecondaryControlButton(
                    title: "空调",
                    systemImage: "fanblades.fill",
                    accent: model.accentColor,
                    active: model.status.preClimateActive
                ) {
                    model.activeSheet = .climate
                }

                SecondaryControlButton(
                    title: "车窗",
                    systemImage: "wind",
                    accent: model.accentColor,
                    active: model.status.winState > 0 || model.status.sunroofOpen
                ) {
                    model.activeSheet = .window
                }

                SecondaryControlButton(
                    title: "尾门",
                    systemImage: "tray.and.arrow.up.fill",
                    accent: model.accentColor,
                    active: model.status.trunkOpen
                ) {
                    model.performControl(model.status.trunkOpen ? "trunk_close" : "trunk_open")
                }

                SecondaryControlButton(
                    title: "启动",
                    systemImage: "power",
                    accent: model.accentColor,
                    active: model.status.engineStatus == "engine_running"
                ) {
                    model.activeSheet = .engine
                }
            }

            if model.holdSafety {
                Text("防误触已开启 · 长按 0.5 秒触发锁车/解锁")
                    .font(.system(size: 11))
                    .foregroundColor(CockpitTheme.muted)
            }
        }
        .padding(16)
        .background(CockpitTheme.card)
        .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).stroke(CockpitTheme.stroke, lineWidth: 1))
        .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
    }

    // MARK: - BLE Proximity Strip

    private var bleBannerCard: some View {
        Button {
            model.activeSheet = .bleKey
        } label: {
            HStack(spacing: 12) {
                Image(systemName: model.ble.isReady ? "wave.3.right.circle.fill" : "key.fill")
                    .font(.system(size: 22))
                    .foregroundColor(model.ble.isReady ? CockpitTheme.ok : model.accentColor)
                VStack(alignment: .leading, spacing: 2) {
                    Text("蓝牙钥匙 · 无感进入")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(.white)
                    Text(model.ble.currentStatus)
                        .font(.system(size: 12))
                        .foregroundColor(CockpitTheme.sub)
                        .lineLimit(1)
                }
                Spacer()
                Image(systemName: "chevron.right")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(CockpitTheme.muted)
            }
            .padding(14)
            .background(CockpitTheme.card)
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(CockpitTheme.stroke, lineWidth: 1))
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private func sheetContent(_ sheet: ActiveSheet) -> some View {
        switch sheet {
        case .login: LoginSheet()
        case .climate: ClimateSheet()
        case .window: WindowSheet()
        case .fullStatus: FullStatusSheet()
        case .bleKey: BleKeySheet()
        case .appearance: AppearanceSheet()
        case .trips: TripsSheet()
        case .settings: SettingsSheet()
        case .engine: EngineSheet()
        }
    }
}
