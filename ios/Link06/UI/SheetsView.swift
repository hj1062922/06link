import SwiftUI
import UniformTypeIdentifiers

// MARK: - Login Sheet (Password & SMS + GeeTest V4)

struct LoginSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss

    @State private var mode = 0 // 0 = SMS, 1 = Password
    @State private var mobile = ""
    @State private var smsCode = ""
    @State private var password = ""
    @State private var loading = false
    @State private var errorMsg = ""
    @State private var smsCertify = ""
    @State private var captchaConfig: [String: Any]?
    @State private var showCaptcha = false

    var body: some View {
        NavigationView {
            Form {
                Section {
                    Picker("登录方式", selection: $mode) {
                        Text("短信验证码").tag(0)
                        Text("账号密码").tag(1)
                    }
                    .pickerStyle(.segmented)
                }

                Section(header: Text("领克官方账号")) {
                    TextField("手机号 / 账号", text: $mobile)
                        .keyboardType(mode == 0 ? .phonePad : .default)
                        .textContentType(.username)
                        .textInputAutocapitalization(.never)

                    if mode == 0 {
                        HStack {
                            TextField("6 位短信验证码", text: $smsCode)
                                .keyboardType(.numberPad)
                            Button("获取验证码") { startGeeTest() }
                                .disabled(loading || mobile.trimmingCharacters(in: .whitespaces).count < 11)
                        }
                    } else {
                        SecureField("登录密码", text: $password)
                            .textContentType(.password)
                    }
                }

                if !errorMsg.isEmpty {
                    Section {
                        Text(errorMsg)
                            .font(.system(size: 13))
                            .foregroundColor(CockpitTheme.danger)
                            .textSelection(.enabled)
                    }
                }

                Section {
                    Button {
                        submitLogin()
                    } label: {
                        HStack {
                            Spacer()
                            if loading { ProgressView() } else { Text("登录").font(.system(size: 16, weight: .semibold)) }
                            Spacer()
                        }
                    }
                    .disabled(loading || mobile.isEmpty || (mode == 0 ? smsCode.isEmpty : password.isEmpty))
                }

                Section(footer: Text("所有登录请求直连领克官方接口，令牌仅加密保存在本机 iOS 钥匙串 (Keychain)。")) {
                    EmptyView()
                }
            }
            .navigationTitle("登录领克账号")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .sheet(isPresented: $showCaptcha) {
                if let cfg = captchaConfig {
                    GeeTestCaptchaSheet(
                        config: cfg,
                        onSuccess: { lot, out, pass, gen in
                            showCaptcha = false
                            sendSmsAfterCaptcha(lot: lot, output: out, pass: pass, gen: gen)
                        },
                        onCancel: { showCaptcha = false },
                        onError: { msg in errorMsg = msg }
                    )
                }
            }
        }
        .navigationViewStyle(.stack)
    }

    private func startGeeTest() {
        errorMsg = ""
        loading = true
        Task {
            defer { loading = false }
            do {
                captchaConfig = try await LynkCloudClient.shared.fetchGeeTestConfig()
                showCaptcha = true
            } catch {
                errorMsg = error.localizedDescription
            }
        }
    }

    private func sendSmsAfterCaptcha(lot: String, output: String, pass: String, gen: String) {
        loading = true
        Task {
            defer { loading = false }
            do {
                smsCertify = try await LynkCloudClient.shared.validateGeeTestAndSendSms(
                    mobile: mobile, lotNumber: lot, captchaOutput: output, passToken: pass, genTime: gen
                )
                model.showToast("验证码已发送")
            } catch {
                errorMsg = error.localizedDescription
            }
        }
    }

    private func submitLogin() {
        errorMsg = ""
        loading = true
        Task {
            defer { loading = false }
            do {
                if mode == 0 {
                    if !smsCertify.isEmpty {
                        _ = try await LynkCloudClient.shared.loginWithAppServicesSms(mobile: mobile, code: smsCode)
                    } else {
                        do {
                            _ = try await LynkCloudClient.shared.loginWithAppServicesSms(mobile: mobile, code: smsCode)
                        } catch {
                            _ = try await LynkCloudClient.shared.loginWithSmsCode(mobile: mobile, code: smsCode)
                        }
                    }
                } else {
                    _ = try await LynkCloudClient.shared.loginWithPassword(username: mobile, password: password)
                }
                await model.onLoginComplete()
                dismiss()
            } catch {
                errorMsg = error.localizedDescription
            }
        }
    }
}

// MARK: - Climate & Seat Heating Sheet (60pt Temp Display)

struct ClimateSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss

    @State private var temp: Double = 22
    @State private var duration: Int = 10
    @State private var showSeats = false

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(spacing: 18) {
                    VStack(spacing: 4) {
                        Text("\(Int(temp))°C")
                            .font(.system(size: 60, weight: .bold, design: .rounded))
                            .foregroundColor(temp <= 20 ? Color(rgb: 0x62C8FF) : temp >= 27 ? CockpitTheme.warn : .white)
                        Text(model.status.interiorTemp.isEmpty ? "远程空调温控" : "当前车内 \(model.status.interiorTemp)°C")
                            .font(.system(size: 13))
                            .foregroundColor(CockpitTheme.sub)
                    }
                    .padding(.top, 8)

                    VStack(spacing: 12) {
                        HStack {
                            Text("17°C").font(.system(size: 12)).foregroundColor(CockpitTheme.sub)
                            Slider(value: $temp, in: 17...32, step: 1).tint(model.accentColor)
                            Text("32°C").font(.system(size: 12)).foregroundColor(CockpitTheme.sub)
                        }

                        Picker("运行时长", selection: $duration) {
                            Text("10 分钟").tag(10)
                            Text("20 分钟").tag(20)
                            Text("30 分钟").tag(30)
                        }
                        .pickerStyle(.segmented)
                    }
                    .padding(16)
                    .background(CockpitTheme.card)
                    .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))

                    HStack(spacing: 10) {
                        actionPill("极速制冷", icon: "snowflake", tint: Color(rgb: 0x62C8FF)) {
                            model.performControl("ac_cool", preferBle: false)
                        }
                        actionPill("极速制热", icon: "flame.fill", tint: CockpitTheme.warn) {
                            model.performControl("ac_warm", preferBle: false)
                        }
                    }

                    HStack(spacing: 10) {
                        actionPill("开启 \(Int(temp))°C", icon: "power", tint: model.accentColor) {
                            model.performControl("ac_start_\(Int(temp))_\(duration)", preferBle: false)
                        }
                        actionPill("关闭空调", icon: "xmark.circle.fill", tint: CockpitTheme.danger) {
                            model.performControl("ac_stop", preferBle: false)
                        }
                    }

                    HStack(spacing: 10) {
                        actionPill("开启空气净化", icon: "aqi.medium", tint: CockpitTheme.ok) {
                            model.performControl("air_purge_start", preferBle: false)
                        }
                        actionPill("关闭净化", icon: "aqi.low", tint: CockpitTheme.sub) {
                            model.performControl("air_purge_stop", preferBle: false)
                        }
                    }

                    DisclosureGroup("前排座椅加热", isExpanded: $showSeats) {
                        VStack(spacing: 12) {
                            seatRow(title: "主驾座椅", key: "front-left", current: model.status.seatHeatDrv)
                            seatRow(title: "副驾座椅", key: "front-right", current: model.status.seatHeatPass)
                            Button("关闭全部座椅加热") {
                                model.performControl("seat_stop_all", preferBle: false)
                            }
                            .font(.system(size: 13, weight: .medium))
                            .foregroundColor(CockpitTheme.danger)
                            .padding(.top, 4)
                        }
                        .padding(.top, 10)
                    }
                    .padding(16)
                    .background(CockpitTheme.card)
                    .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                }
                .padding(16)
            }
            .background(CockpitTheme.bg.ignoresSafeArea())
            .navigationTitle("空调与座椅")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("完成") { dismiss() } }
            }
        }
        .navigationViewStyle(.stack)
    }

    private func seatRow(title: String, key: String, current: Int) -> some View {
        HStack {
            Text(title).font(.system(size: 14, weight: .medium))
            Spacer()
            ForEach(0..<4, id: \.self) { level in
                Button(level == 0 ? "关" : "\(level)档") {
                    model.performControl("seat_\(key)_\(level)", preferBle: false)
                }
                .font(.system(size: 12, weight: .semibold))
                .foregroundColor(current == level ? .black : .white)
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(current == level ? CockpitTheme.warn : CockpitTheme.fill)
                .clipShape(Capsule())
            }
        }
    }

    private func actionPill(_ title: String, icon: String, tint: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                Image(systemName: icon).font(.system(size: 14, weight: .semibold))
                Text(title).font(.system(size: 14, weight: .semibold))
            }
            .foregroundColor(tint)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 13)
            .background(tint.opacity(0.14))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(tint.opacity(0.35), lineWidth: 1))
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}

// MARK: - Window & Sunroof 3-Segment Sheet

struct WindowSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationView {
            VStack(spacing: 18) {
                HStack(spacing: 8) {
                    segButton("全关车窗", icon: "arrow.up.to.line", active: model.status.winState == 0) {
                        model.performControl("win_close", preferBle: false)
                    }
                    segButton("车窗透气", icon: "wind", active: model.status.winState == 1) {
                        model.performControl("win_ventilate", preferBle: false)
                    }
                    segButton("全开车窗", icon: "arrow.down.to.line", active: model.status.winState == 2) {
                        model.performControl("win_open", preferBle: false)
                    }
                }
                .padding(6)
                .background(CockpitTheme.card)
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))

                VStack(spacing: 10) {
                    HStack {
                        Text("车窗状态").foregroundColor(CockpitTheme.sub)
                        Spacer()
                        Text(model.status.winDetail.isEmpty ? (model.status.winState == 0 ? "已全关" : "—") : "未关：\(model.status.winDetail)")
                            .foregroundColor(model.status.winState > 0 ? CockpitTheme.warn : .white)
                    }
                    Divider().background(CockpitTheme.stroke)
                    HStack {
                        Text("天窗状态").foregroundColor(CockpitTheme.sub)
                        Spacer()
                        Text(model.status.sunroofOpen ? "未关闭" : "已关闭")
                            .foregroundColor(model.status.sunroofOpen ? CockpitTheme.warn : .white)
                    }
                }
                .font(.system(size: 14))
                .padding(16)
                .background(CockpitTheme.card)
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))

                HStack(spacing: 10) {
                    Button {
                        model.performControl("roof_close", preferBle: false)
                    } label: {
                        Text("一键关天窗 / 关窗")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundColor(.white)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 14)
                            .background(CockpitTheme.fill)
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                    if LynkCloudClient.shared.isActionSupported(vin: model.session.vin, action: "roof_open") {
                        Button {
                            model.performControl("roof_open", preferBle: false)
                        } label: {
                            Text("开天窗")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundColor(model.accentColor)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 14)
                                .background(model.accentColor.opacity(0.15))
                                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }
                    }
                }
                Spacer()
            }
            .padding(16)
            .background(CockpitTheme.bg.ignoresSafeArea())
            .navigationTitle("车窗与天窗")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("完成") { dismiss() } }
            }
        }
        .navigationViewStyle(.stack)
    }

    private func segButton(_ title: String, icon: String, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 6) {
                Image(systemName: icon).font(.system(size: 18, weight: .semibold))
                Text(title).font(.system(size: 12, weight: .semibold))
            }
            .foregroundColor(active ? .black : .white)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 14)
            .background(active ? model.accentColor : CockpitTheme.fill)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}

// MARK: - Engine Start / Stop Sheet

struct EngineSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var duration = 10

    var body: some View {
        NavigationView {
            VStack(spacing: 18) {
                Text(model.status.engineStatus == "engine_running" ? "发动机当前正在运行" : "远程启动发动机")
                    .font(.system(size: 18, weight: .bold))
                Picker("时长", selection: $duration) {
                    Text("10 分钟").tag(10)
                    Text("20 分钟").tag(20)
                    Text("30 分钟").tag(30)
                }
                .pickerStyle(.segmented)

                HStack(spacing: 12) {
                    Button {
                        model.performControl("engine_start_\(duration)", preferBle: false)
                        dismiss()
                    } label: {
                        Text("远程启动")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundColor(.black)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 14)
                            .background(model.accentColor)
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }

                    Button {
                        model.performControl("engine_stop", preferBle: false)
                        dismiss()
                    } label: {
                        Text("远程熄火")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundColor(CockpitTheme.danger)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 14)
                            .background(CockpitTheme.danger.opacity(0.16))
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                }
                Spacer()
            }
            .padding(16)
            .background(CockpitTheme.bg.ignoresSafeArea())
            .navigationTitle("远程启动")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("关闭") { dismiss() } }
            }
        }
        .navigationViewStyle(.stack)
    }
}

// MARK: - Full Status & Top-Down Tyres Sheet

struct FullStatusSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationView {
            List {
                Section(header: Text("四轮胎压")) {
                    TyresTopDownView(
                        carTopIndex: model.currentPaint.topImageIndex,
                        values: [model.status.tyreFL, model.status.tyreFR, model.status.tyreRL, model.status.tyreRR],
                        warns: model.status.tyreWarn,
                        accent: model.accentColor
                    )
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
                }

                if !model.status.issues.isEmpty {
                    Section(header: Text("车辆提醒")) {
                        ForEach(Array(model.status.issues.enumerated()), id: \.offset) { _, item in
                            Label(item.1, systemImage: "exclamationmark.triangle.fill")
                                .foregroundColor(CockpitTheme.warn)
                        }
                    }
                }

                Section(header: Text("车辆位置")) {
                    Button {
                        dismiss()
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                            model.activeSheet = .map
                        }
                    } label: {
                        HStack {
                            Label("查看车辆与手机实时地图", systemImage: "map.fill")
                                .foregroundColor(model.accentColor)
                            Spacer()
                            Text(model.status.hasPosition ? "已定位" : "未定位")
                                .font(.system(size: 12))
                                .foregroundColor(model.status.hasPosition ? CockpitTheme.ok : CockpitTheme.muted)
                            Image(systemName: "chevron.right")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(CockpitTheme.muted)
                        }
                    }
                }

                Section(header: Text("详细车况")) {
                    row("续航里程", model.status.distanceToEmpty.isEmpty ? "—" : "\(model.status.distanceToEmpty) km")
                    row("油量", fuelDisplayText)
                    row("总里程", odometerDisplayText)
                    row("车内 / 车外温度", "\(model.status.interiorTemp.isEmpty ? "—" : model.status.interiorTemp + "°C") / \(model.status.exteriorTemp.isEmpty ? "—" : model.status.exteriorTemp + "°C")")
                    row("蓄电池电压", model.status.batteryVoltage.isEmpty ? "—" : "\(model.status.batteryVoltage) V")
                    row("平均油耗", model.status.avgFuel.isEmpty ? "—" : "\(model.status.avgFuel) L/100km")
                    row("机油液位", LynkCloudClient.oilLevelText(model.status.engineOilLevel))
                    row("制动液 / 玻璃水", "\(LynkCloudClient.fluidStateText(model.status.brakeFluidStatus, brake: true)) / \(LynkCloudClient.fluidStateText(model.status.washerFluidStatus, brake: false))")
                    row("保养剩余里程", model.status.distanceToService.isEmpty ? "—" : "\(model.status.distanceToService) km")
                }
            }
            .navigationTitle("详细车况")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("完成") { dismiss() } }
                ToolbarItem(placement: .primaryAction) {
                    Button("刷新") { Task { await model.refreshStatus(silent: false) } }
                }
            }
        }
        .navigationViewStyle(.stack)
    }

    private var fuelDisplayText: String {
        if !model.status.fuelLevelPct.isEmpty {
            return model.status.fuelLevel.isEmpty
                ? "\(model.status.fuelLevelPct)%"
                : "\(model.status.fuelLevelPct)% (\(model.status.fuelLevel) L)"
        }
        return model.status.fuelLevel.isEmpty ? "—" : "\(model.status.fuelLevel) L"
    }

    private var odometerDisplayText: String {
        if let d = Double(model.status.odometer), let n = LynkCloudClient.safeRoundInt(d) {
            return "\(n) km"
        }
        return model.status.odometer.isEmpty ? "—" : "\(model.status.odometer) km"
    }

    private func row(_ title: String, _ value: String) -> some View {
        HStack {
            Text(title).foregroundColor(CockpitTheme.sub)
            Spacer()
            Text(value).foregroundColor(.white)
        }
        .font(.system(size: 14))
    }
}

// MARK: - BLE Key & Proximity Sheet

struct BleKeySheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var syncing = false
    @State private var showImporter = false
    @State private var showLogs = false

    var body: some View {
        NavigationView {
            List {
                Section(header: Text("无感进入 (PE)")) {
                    Toggle(isOn: Binding(
                        get: { model.passiveEnabled },
                        set: { model.setPassiveEnabled($0) }
                    )) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("靠近解锁 / 离车上锁")
                            Text("开启后连接车端 DK1.5 蓝牙钥匙并激活无感进入 (0x0501)")
                                .font(.system(size: 12))
                                .foregroundColor(CockpitTheme.sub)
                        }
                    }
                    .tint(model.accentColor)

                    Toggle(isOn: Binding(
                        get: { model.cycleFireEnabled },
                        set: { model.setCycleFireEnabled($0) }
                    )) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("一键启动预激活保活 (CycleFire)")
                            Text("每 25 秒静默发送预启动指令 (cmd=8)，发动机启动后自动暂停")
                                .font(.system(size: 12))
                                .foregroundColor(CockpitTheme.sub)
                        }
                    }
                    .tint(model.accentColor)

                    HStack {
                        Text("连接状态").foregroundColor(CockpitTheme.sub)
                        Spacer()
                        Text(model.ble.currentStatus)
                            .foregroundColor(model.ble.isReady ? CockpitTheme.ok : .white)
                            .multilineTextAlignment(.trailing)
                    }
                    if model.ble.isReady {
                        HStack {
                            Text("车端协议 / PE 确认").foregroundColor(CockpitTheme.sub)
                            Spacer()
                            Text("DK1.5 v\(model.ble.protoVer) · \(model.ble.peConfirmed ? "PE 已开" : "PE 未开")")
                                .foregroundColor(model.ble.peConfirmed ? CockpitTheme.ok : CockpitTheme.warn)
                        }
                        if model.ble.lastRssi != 0 {
                            HStack {
                                Text("信号强度 RSSI").foregroundColor(CockpitTheme.sub)
                                Spacer()
                                Text("\(model.ble.lastRssi) dBm")
                            }
                        }
                    }
                    if let hasSvc = model.ble.advHasServiceUUID {
                        HStack {
                            Text("iOS 息屏后台唤醒").foregroundColor(CockpitTheme.sub)
                            Spacer()
                            Text(hasSvc ? "支持（广播含服务 UUID）" : "仅厂商广播，息屏无法主动重连")
                                .font(.system(size: 12))
                                .foregroundColor(hasSvc ? CockpitTheme.ok : CockpitTheme.warn)
                        }
                    }
                }

                Section(header: Text("本机 DK1.5 数字钥匙")) {
                    HStack {
                        Text("钥匙状态").foregroundColor(CockpitTheme.sub)
                        Spacer()
                        Text(model.keyProfile.isValid ? "已就绪 (\(model.maskVin(model.keyProfile.vin)))" : "未配置")
                            .foregroundColor(model.keyProfile.isValid ? CockpitTheme.ok : CockpitTheme.warn)
                    }
                    Button {
                        syncing = true
                        Task {
                            await model.syncDigitalKeyFromCloud()
                            syncing = false
                        }
                    } label: {
                        HStack {
                            Label("从领克云端同步钥匙", systemImage: "icloud.and.arrow.down")
                            Spacer()
                            if syncing { ProgressView() }
                        }
                    }
                    .disabled(syncing)

                    Button {
                        showImporter = true
                    } label: {
                        Label("导入本地钥匙 JSON 文件", systemImage: "doc.badge.plus")
                    }

                    if model.keyProfile.isValid {
                        Button(role: .destructive) {
                            model.clearDigitalKey()
                        } label: {
                            Label("清除本机蓝牙钥匙", systemImage: "trash")
                        }
                    }
                }

                if model.keyProfile.isValid {
                    Section(header: Text("蓝牙直连操作")) {
                        Button("立即重新扫描连接") { model.ble.connect(force: true) }
                        Button("蓝牙解锁 (cmd=2)") { model.ble.sendCommand(2) }
                        Button("蓝牙锁车 (cmd=1)") { model.ble.sendCommand(1) }
                        Button("蓝牙开尾门 (cmd=6)") { model.ble.sendCommand(6) }
                        Button("蓝牙关尾门 (cmd=5)") { model.ble.sendCommand(5) }
                        Button("蓝牙寻车 (cmd=7)") { model.ble.sendCommand(7) }
                        Button("蓝牙一键关窗 (cmd=3)") { model.ble.sendCommand(3) }
                    }
                }

                if !model.ble.recentLogs.isEmpty {
                    Section {
                        DisclosureGroup("蓝牙诊断日志 (\(model.ble.recentLogs.count))", isExpanded: $showLogs) {
                            ForEach(Array(model.ble.recentLogs.reversed().enumerated()), id: \.offset) { _, line in
                                Text(line)
                                    .font(.system(size: 11, design: .monospaced))
                                    .foregroundColor(CockpitTheme.sub)
                                    .textSelection(.enabled)
                            }
                        }
                    }
                }
            }
            .navigationTitle("蓝牙钥匙")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("完成") { dismiss() } }
            }
            .fileImporter(isPresented: $showImporter, allowedContentTypes: [.json]) { result in
                if case .success(let url) = result {
                    model.importKeyJson(from: url)
                }
            }
        }
        .navigationViewStyle(.stack)
    }
}

// MARK: - Appearance, 3D Paint, 3D License Plate & Metric Picker

struct AppearanceSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss

    @State private var plateInput = ""
    @State private var plateCol = "blue"

    var body: some View {
        NavigationView {
            List {
                Section(header: Text("3D 车漆配色")) {
                    let cols = Array(repeating: GridItem(.flexible(), spacing: 10), count: 4)
                    LazyVGrid(columns: cols, spacing: 12) {
                        ForEach(AppModel.paints) { preset in
                            let selected = model.paintName == preset.name
                            Button {
                                model.setPaint(preset.name)
                            } label: {
                                VStack(spacing: 5) {
                                    Circle()
                                        .fill(preset.swatchColor)
                                        .frame(width: 34, height: 34)
                                        .overlay(
                                            Circle().stroke(selected ? Color.white : Color.white.opacity(0.2), lineWidth: selected ? 2.5 : 1)
                                        )
                                    Text(preset.name)
                                        .font(.system(size: 11, weight: selected ? .bold : .regular))
                                        .foregroundColor(selected ? .white : CockpitTheme.sub)
                                        .lineLimit(1)
                                }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.vertical, 6)
                }

                Section(header: Text("3D 车牌设置")) {
                    TextField("例如：浙A·06888", text: $plateInput)
                    Picker("车牌类型", selection: $plateCol) {
                        Text("燃油蓝牌").tag("blue")
                        Text("新能源绿牌").tag("green")
                    }
                    .pickerStyle(.segmented)
                    Button("应用到 3D 车模") {
                        model.setPlate(text: plateInput, color: plateCol)
                        model.showToast("已更新 3D 车牌")
                    }
                }

                Section(header: Text("入场运镜动画")) {
                    Picker("风格", selection: Binding(
                        get: { model.introMode },
                        set: { model.setIntroMode($0) }
                    )) {
                        Text("驶入 (Drive)").tag("drive")
                        Text("环绕 (Orbit)").tag("orbit")
                    }
                    .pickerStyle(.segmented)
                    Button("重播 3D 入场动画") {
                        model.car3d.playIntro(model.introMode)
                        dismiss()
                    }
                }

                Section(header: Text("首页车况指标 (最多 8 项)")) {
                    let cols = Array(repeating: GridItem(.flexible(), spacing: 8), count: 3)
                    LazyVGrid(columns: cols, spacing: 8) {
                        ForEach(AppModel.allMetrics, id: \.id) { item in
                            let idx = model.selectedMetrics.firstIndex(of: item.id)
                            Button {
                                model.toggleMetric(item.id)
                            } label: {
                                Text(idx == nil ? item.title : "\(idx! + 1) · \(item.title)")
                                    .font(.system(size: 12, weight: idx == nil ? .regular : .semibold))
                                    .foregroundColor(idx == nil ? CockpitTheme.sub : model.accentColor)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 8)
                                    .background(idx == nil ? CockpitTheme.fill : model.accentColor.opacity(0.16))
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.vertical, 4)
                }
            }
            .navigationTitle("外观与显示")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("完成") { dismiss() } }
            }
            .onAppear {
                plateInput = model.plateText
                plateCol = model.plateColor
            }
        }
        .navigationViewStyle(.stack)
    }
}

// MARK: - 30-Day Trips Sheet

struct TripsSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationView {
            List {
                if model.trips.isEmpty && !model.tripsLoading {
                    Text(model.session.isLoggedIn ? "近 30 天暂无行程记录" : "请先登录领克账号查看行程")
                        .foregroundColor(CockpitTheme.sub)
                }
                ForEach(model.trips) { trip in
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(alignment: .firstTextBaseline) {
                            Text(formatDate(trip.startTime))
                                .font(.system(size: 13, weight: .semibold))
                            Spacer()
                            if let rate = trip.fuelPer100Km {
                                Text(String(format: "%.1f L/100km", rate))
                                    .font(.system(size: 12, weight: .semibold, design: .rounded))
                                    .foregroundColor(CockpitTheme.warn)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background(CockpitTheme.warn.opacity(0.14))
                                    .clipShape(Capsule())
                            }
                            Text(trip.distance.isFinite ? String(format: "%.1f km", trip.distance) : "—")
                                .font(.system(size: 15, weight: .bold, design: .rounded))
                                .foregroundColor(model.accentColor)
                        }

                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 6) {
                                Circle()
                                    .fill(CockpitTheme.ok)
                                    .frame(width: 7, height: 7)
                                Text(tripPointText(addr: trip.startAddress, hasCoord: trip.hasStartCoord, fallback: "起点未上报"))
                                    .font(.system(size: 12))
                                    .foregroundColor(trip.startAddress.isEmpty ? CockpitTheme.muted : .white.opacity(0.9))
                                    .lineLimit(1)
                            }
                            HStack(spacing: 6) {
                                Circle()
                                    .fill(CockpitTheme.warn)
                                    .frame(width: 7, height: 7)
                                Text(tripPointText(addr: trip.endAddress, hasCoord: trip.hasEndCoord, fallback: "终点未上报"))
                                    .font(.system(size: 12))
                                    .foregroundColor(trip.endAddress.isEmpty ? CockpitTheme.muted : .white.opacity(0.9))
                                    .lineLimit(1)
                            }
                        }

                        HStack(spacing: 12) {
                            if let totalFuel = trip.totalFuelLiters {
                                Text(String(format: "耗油 %.1f L", totalFuel))
                            }
                            if trip.electric.isFinite && trip.electric > 0 {
                                Text(String(format: "电耗 %.1f kWh", trip.electric))
                            }
                            if trip.averageSpeed.isFinite && trip.averageSpeed > 0 {
                                Text(String(format: "均速 %.0f km/h", trip.averageSpeed))
                            }
                            if trip.endTime > trip.startTime {
                                Text("\(max(1, (trip.endTime - trip.startTime) / 60000)) 分钟")
                            }
                        }
                        .font(.system(size: 11))
                        .foregroundColor(CockpitTheme.muted)
                    }
                    .padding(.vertical, 4)
                }
                if model.tripsHasMore {
                    Button("加载更多") {
                        Task { await model.loadTrips(reset: false) }
                    }
                }
            }
            .navigationTitle("30 天行程记录")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("完成") { dismiss() } }
                ToolbarItem(placement: .primaryAction) {
                    Button("刷新") { Task { await model.loadTrips(reset: true) } }
                }
            }
            .onAppear {
                if model.trips.isEmpty && model.session.isLoggedIn {
                    Task { await model.loadTrips(reset: true) }
                }
            }
        }
        .navigationViewStyle(.stack)
    }

    private func tripPointText(addr: String, hasCoord: Bool, fallback: String) -> String {
        if !addr.isEmpty { return addr }
        return hasCoord ? "正在解析地址…" : fallback
    }

    private func formatDate(_ ms: Int64) -> String {
        guard ms > 0 else { return "—" }
        let df = DateFormatter()
        df.locale = Locale(identifier: "en_US_POSIX")
        df.calendar = Calendar(identifier: .gregorian)
        df.dateFormat = "MM-dd HH:mm"
        return df.string(from: Date(timeIntervalSince1970: TimeInterval(ms) / 1000))
    }
}

// MARK: - Settings Sheet

struct SettingsSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationView {
            List {
                Section(header: Text("领克云端账号")) {
                    if model.session.isLoggedIn {
                        HStack {
                            Text("当前账号").foregroundColor(CockpitTheme.sub)
                            Spacer()
                            Text(model.session.account.isEmpty ? model.session.userId : model.session.account)
                        }
                        Button("刷新车辆能力配置") {
                            Task {
                                do {
                                    _ = try await LynkCloudClient.shared.refreshCapabilities(vin: model.session.vin)
                                    model.showToast("车辆能力已刷新")
                                } catch {
                                    model.showToast(error.localizedDescription)
                                }
                            }
                        }
                        Button("退出登录", role: .destructive) { model.logout() }
                    } else {
                        Button("登录领克账号") {
                            dismiss()
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                                model.activeSheet = .login
                            }
                        }
                    }
                }

                if model.vehicles.count > 1 {
                    Section(header: Text("切换车辆")) {
                        ForEach(model.vehicles) { v in
                            Button {
                                model.selectVehicle(v)
                                dismiss()
                            } label: {
                                HStack {
                                    Text(v.label).foregroundColor(.white)
                                    Spacer()
                                    if v.vin == model.session.vin {
                                        Image(systemName: "checkmark").foregroundColor(model.accentColor)
                                    }
                                }
                            }
                        }
                    }
                }

                Section(header: Text("安全与交互")) {
                    Toggle("防误触长按 0.5 秒（锁车/解锁）", isOn: Binding(
                        get: { model.holdSafety },
                        set: { model.setHoldSafety($0) }
                    ))
                    .tint(model.accentColor)
                }

                Section(header: Text("关于")) {
                    HStack {
                        Text("Link06 iOS").foregroundColor(CockpitTheme.sub)
                        Spacer()
                        Text("1.0.0 · 无第三方追踪").foregroundColor(CockpitTheme.muted)
                    }
                }
            }
            .navigationTitle("设置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("完成") { dismiss() } }
            }
        }
        .navigationViewStyle(.stack)
    }
}
