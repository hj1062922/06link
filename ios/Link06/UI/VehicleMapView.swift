import SwiftUI
import MapKit
import CoreLocation
import UIKit

final class PhoneLocationManager: NSObject, ObservableObject, CLLocationManagerDelegate {
    @Published var location: CLLocation?
    @Published var authStatus: CLAuthorizationStatus

    private let manager: CLLocationManager

    override init() {
        let m = CLLocationManager()
        self.manager = m
        self.authStatus = m.authorizationStatus
        super.init()
        m.delegate = self
        m.desiredAccuracy = kCLLocationAccuracyBest
        m.distanceFilter = 5
    }

    func start() {
        authStatus = manager.authorizationStatus
        switch authStatus {
        case .notDetermined:
            manager.requestWhenInUseAuthorization()
        case .authorizedWhenInUse, .authorizedAlways:
            manager.startUpdatingLocation()
        default:
            break
        }
    }

    func stop() {
        manager.stopUpdatingLocation()
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        authStatus = manager.authorizationStatus
        if authStatus == .authorizedWhenInUse || authStatus == .authorizedAlways {
            manager.startUpdatingLocation()
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        if let latest = locations.last {
            location = latest
        }
    }
}

struct MapCameraRequest: Equatable {
    enum Target: Equatable {
        case fitBoth
        case car
        case phone
    }
    let id: Int
    let target: Target
}

private final class CarMapAnnotation: NSObject, MKAnnotation {
    @objc dynamic var coordinate: CLLocationCoordinate2D
    var title: String?
    var subtitle: String?
    var heading: Double?

    init(coordinate: CLLocationCoordinate2D, title: String?, subtitle: String?, heading: Double?) {
        self.coordinate = coordinate
        self.title = title
        self.subtitle = subtitle
        self.heading = heading
    }
}

private struct VehicleMapRepresentable: UIViewRepresentable {
    let carCoord: CLLocationCoordinate2D?
    let carHeading: Double?
    let carTitle: String
    let carSubtitle: String
    let accentHex: UInt32
    let cameraRequest: MapCameraRequest

    func makeCoordinator() -> Coordinator {
        Coordinator(accentHex: accentHex)
    }

    func makeUIView(context: Context) -> MKMapView {
        let map = MKMapView(frame: .zero)
        map.delegate = context.coordinator
        map.showsUserLocation = true
        map.showsCompass = true
        map.showsScale = true
        map.overrideUserInterfaceStyle = .dark
        map.userTrackingMode = .none
        context.coordinator.mapView = map
        return map
    }

    func updateUIView(_ map: MKMapView, context: Context) {
        context.coordinator.accentHex = accentHex
        context.coordinator.updateCarAnnotation(
            on: map,
            coord: carCoord,
            title: carTitle,
            subtitle: carSubtitle,
            heading: carHeading
        )
        if context.coordinator.lastCameraRequestId != cameraRequest.id {
            context.coordinator.lastCameraRequestId = cameraRequest.id
            context.coordinator.applyCamera(target: cameraRequest.target, on: map, animated: context.coordinator.hasInitialCamera)
            context.coordinator.hasInitialCamera = true
        }
    }

    final class Coordinator: NSObject, MKMapViewDelegate {
        weak var mapView: MKMapView?
        var accentHex: UInt32
        var lastCameraRequestId: Int = -1
        var hasInitialCamera: Bool = false
        private var didAutoFitWithUser: Bool = false
        private var carAnnotation: CarMapAnnotation?

        init(accentHex: UInt32) {
            self.accentHex = accentHex
        }

        private var accentUIColor: UIColor {
            let r = CGFloat((accentHex >> 16) & 0xFF) / 255.0
            let g = CGFloat((accentHex >> 8) & 0xFF) / 255.0
            let b = CGFloat(accentHex & 0xFF) / 255.0
            return UIColor(red: r, green: g, blue: b, alpha: 1.0)
        }

        func updateCarAnnotation(
            on map: MKMapView,
            coord: CLLocationCoordinate2D?,
            title: String,
            subtitle: String,
            heading: Double?
        ) {
            guard let coord = coord, CLLocationCoordinate2DIsValid(coord) else {
                if let existing = carAnnotation {
                    map.removeAnnotation(existing)
                    carAnnotation = nil
                }
                return
            }
            if let existing = carAnnotation {
                existing.coordinate = coord
                existing.title = title
                existing.subtitle = subtitle
                existing.heading = heading
            } else {
                let ann = CarMapAnnotation(coordinate: coord, title: title, subtitle: subtitle, heading: heading)
                carAnnotation = ann
                map.addAnnotation(ann)
            }
        }

        func applyCamera(target: MapCameraRequest.Target, on map: MKMapView, animated: Bool) {
            let padding = UIEdgeInsets(top: 90, left: 56, bottom: 255, right: 56)
            let userCoord = validUserCoordinate(on: map)
            let car = carAnnotation?.coordinate

            switch target {
            case .car:
                if let car = car {
                    focusSingle(coord: car, spanMeters: 550, on: map, padding: padding, animated: animated)
                }
            case .phone:
                if let user = userCoord {
                    focusSingle(coord: user, spanMeters: 550, on: map, padding: padding, animated: animated)
                }
            case .fitBoth:
                if let car = car, let user = userCoord {
                    didAutoFitWithUser = true
                    let p1 = MKMapPoint(car)
                    let p2 = MKMapPoint(user)
                    let minSpan = MKMapPointsPerMeterAtLatitude(car.latitude) * 350.0
                    let rawW = abs(p1.x - p2.x)
                    let rawH = abs(p1.y - p2.y)
                    let w = max(rawW, minSpan)
                    let h = max(rawH, minSpan)
                    let cx = (p1.x + p2.x) * 0.5
                    let cy = (p1.y + p2.y) * 0.5
                    let rect = MKMapRect(x: cx - w * 0.5, y: cy - h * 0.5, width: w, height: h)
                    map.setVisibleMapRect(rect, edgePadding: padding, animated: animated)
                } else if let car = car {
                    focusSingle(coord: car, spanMeters: 700, on: map, padding: padding, animated: animated)
                } else if let user = userCoord {
                    focusSingle(coord: user, spanMeters: 700, on: map, padding: padding, animated: animated)
                }
            }
        }

        private func focusSingle(coord: CLLocationCoordinate2D, spanMeters: Double, on map: MKMapView, padding: UIEdgeInsets, animated: Bool) {
            let pts = MKMapPointsPerMeterAtLatitude(coord.latitude) * spanMeters
            let center = MKMapPoint(coord)
            let rect = MKMapRect(x: center.x - pts * 0.5, y: center.y - pts * 0.5, width: pts, height: pts)
            map.setVisibleMapRect(rect, edgePadding: padding, animated: animated)
        }

        private func validUserCoordinate(on map: MKMapView) -> CLLocationCoordinate2D? {
            guard let loc = map.userLocation.location else { return nil }
            let c = loc.coordinate
            guard CLLocationCoordinate2DIsValid(c), !(abs(c.latitude) < 1e-6 && abs(c.longitude) < 1e-6) else { return nil }
            return c
        }

        func mapView(_ mapView: MKMapView, didUpdate userLocation: MKUserLocation) {
            guard !didAutoFitWithUser, carAnnotation != nil, validUserCoordinate(on: mapView) != nil else { return }
            applyCamera(target: .fitBoth, on: mapView, animated: true)
        }

        func mapView(_ mapView: MKMapView, viewFor annotation: MKAnnotation) -> MKAnnotationView? {
            guard annotation is CarMapAnnotation else { return nil }
            let reuseId = "Link06CarPin"
            let view = mapView.dequeueReusableAnnotationView(withIdentifier: reuseId)
                ?? MKAnnotationView(annotation: annotation, reuseIdentifier: reuseId)
            view.annotation = annotation
            view.canShowCallout = true
            view.image = makeCarBadgeImage(accent: accentUIColor)
            view.centerOffset = CGPoint(x: 0, y: -4)
            return view
        }

        private func makeCarBadgeImage(accent: UIColor) -> UIImage {
            let size = CGSize(width: 44, height: 44)
            let renderer = UIGraphicsImageRenderer(size: size)
            return renderer.image { ctx in
                let rect = CGRect(origin: .zero, size: size).insetBy(dx: 3, dy: 3)
                ctx.cgContext.setShadow(offset: CGSize(width: 0, height: 3), blur: 6, color: UIColor.black.withAlphaComponent(0.55).cgColor)
                let bg = UIBezierPath(ovalIn: rect)
                UIColor(red: 0.08, green: 0.11, blue: 0.14, alpha: 0.96).setFill()
                bg.fill()
                accent.setStroke()
                bg.lineWidth = 2.5
                bg.stroke()

                if let sym = UIImage(systemName: "car.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 17, weight: .bold))?
                    .withTintColor(accent, renderingMode: .alwaysOriginal) {
                    let symRect = CGRect(
                        x: (size.width - sym.size.width) * 0.5,
                        y: (size.height - sym.size.height) * 0.5,
                        width: sym.size.width,
                        height: sym.size.height
                    )
                    sym.draw(in: symRect)
                }
            }
        }
    }
}

struct VehicleMapSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss

    @StateObject private var phoneLoc = PhoneLocationManager()
    @State private var cameraReq = MapCameraRequest(id: 0, target: .fitBoth)
    @State private var carAddress: String = ""
    @State private var lastGeocodeKey: String = ""
    @State private var geocoding: Bool = false

    private var carMapCoord: CLLocationCoordinate2D? {
        guard model.status.hasPosition else { return nil }
        return CoordTransform.toMapCoordinate(
            lat: model.status.latitude,
            lon: model.status.longitude,
            isMars: model.status.marsCoordinates
        )
    }

    private var carWgsLocation: CLLocation? {
        guard model.status.hasPosition else { return nil }
        let w = CoordTransform.toWgs84(
            lat: model.status.latitude,
            lon: model.status.longitude,
            isMars: model.status.marsCoordinates
        )
        return CLLocation(latitude: w.latitude, longitude: w.longitude)
    }

    private var distanceText: String? {
        guard let car = carWgsLocation, let phone = phoneLoc.location else { return nil }
        return CoordTransform.formatDistance(phone.distance(from: car))
    }

    private var carLabel: String {
        model.currentVehicle?.label ?? "领克 06"
    }

    private var locationDenied: Bool {
        phoneLoc.authStatus == .denied || phoneLoc.authStatus == .restricted
    }

    var body: some View {
        NavigationView {
            ZStack(alignment: .bottom) {
                VehicleMapRepresentable(
                    carCoord: carMapCoord,
                    carHeading: model.status.direction.isFinite ? model.status.direction : nil,
                    carTitle: carLabel,
                    carSubtitle: carAddress.isEmpty ? "车辆当前位置" : carAddress,
                    accentHex: model.currentPaint.accentHex,
                    cameraRequest: cameraReq
                )
                .ignoresSafeArea(edges: .bottom)

                VStack {
                    HStack {
                        Spacer()
                        VStack(spacing: 8) {
                            mapControlButton("viewfinder", label: "全览") {
                                requestCamera(.fitBoth)
                            }
                            mapControlButton("car.fill", label: "看车") {
                                if model.status.hasPosition {
                                    requestCamera(.car)
                                } else {
                                    model.showToast("暂未获取到车辆定位")
                                }
                            }
                            mapControlButton("location.fill", label: "看我") {
                                if locationDenied {
                                    openSystemSettings()
                                } else {
                                    phoneLoc.start()
                                    requestCamera(.phone)
                                }
                            }
                        }
                        .padding(.trailing, 12)
                        .padding(.top, 12)
                    }
                    Spacer()
                }

                telemetryCard
                    .padding(.horizontal, 14)
                    .padding(.bottom, 12)
            }
            .navigationTitle("车辆实时定位")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("完成") { dismiss() }
                }
                ToolbarItem(placement: .primaryAction) {
                    Button {
                        Task {
                            await model.refreshStatus(silent: false)
                            await updateCarAddress(force: true)
                            requestCamera(.fitBoth)
                        }
                    } label: {
                        if model.isRefreshing {
                            ProgressView()
                        } else {
                            Text("刷新")
                        }
                    }
                    .disabled(model.isRefreshing)
                }
            }
            .onAppear {
                phoneLoc.start()
                Task {
                    if !model.status.hasPosition && model.session.isLoggedIn {
                        await model.refreshStatus(silent: true)
                    }
                    await updateCarAddress(force: false)
                    requestCamera(.fitBoth)
                }
            }
            .onDisappear {
                phoneLoc.stop()
            }
            .onChange(of: model.status) { _ in
                Task { await updateCarAddress(force: false) }
            }
        }
        .navigationViewStyle(.stack)
    }

    private var telemetryCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .center, spacing: 8) {
                Image(systemName: "car.circle.fill")
                    .font(.system(size: 20))
                    .foregroundColor(model.accentColor)
                VStack(alignment: .leading, spacing: 2) {
                    Text(carLabel)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(.white)
                        .lineLimit(1)
                    if model.status.hasPosition {
                        Text(geocoding && carAddress.isEmpty
                             ? "正在解析车辆地址…"
                             : (carAddress.isEmpty ? formattedCoordText : carAddress))
                            .font(.system(size: 12))
                            .foregroundColor(CockpitTheme.sub)
                            .lineLimit(2)
                    } else {
                        Text(model.session.isLoggedIn ? "暂未获取到车辆位置，点击刷新获取" : "请先登录领克账号查看车辆位置")
                            .font(.system(size: 12))
                            .foregroundColor(CockpitTheme.warn)
                    }
                }
                Spacer(minLength: 4)
                if let dist = distanceText {
                    VStack(alignment: .trailing, spacing: 2) {
                        Text(dist)
                            .font(.system(size: 15, weight: .bold, design: .rounded))
                            .foregroundColor(model.accentColor)
                        Text("距你")
                            .font(.system(size: 10))
                            .foregroundColor(CockpitTheme.muted)
                    }
                }
            }

            if !model.status.posUploadEnabled {
                HStack(spacing: 6) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .font(.system(size: 11))
                    Text("车机位置上报开关已关闭，定位可能不是最新")
                        .font(.system(size: 11))
                }
                .foregroundColor(CockpitTheme.warn)
            }

            if locationDenied {
                HStack(spacing: 6) {
                    Image(systemName: "location.slash.fill")
                        .font(.system(size: 11))
                    Text("未开启手机定位权限，无法显示蓝点与距离")
                        .font(.system(size: 11))
                    Spacer()
                    Button("去开启") { openSystemSettings() }
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(model.accentColor)
                }
                .foregroundColor(CockpitTheme.sub)
            }

            HStack(spacing: 8) {
                Text(metaLine)
                    .font(.system(size: 11))
                    .foregroundColor(CockpitTheme.muted)
                    .lineLimit(1)
                Spacer()
            }

            HStack(spacing: 8) {
                cardButton("刷新车位", icon: "arrow.clockwise", tint: .white, fill: CockpitTheme.fill) {
                    Task {
                        await model.refreshStatus(silent: false)
                        await updateCarAddress(force: true)
                        requestCamera(.fitBoth)
                    }
                }
                cardButton("寻车", icon: "sun.max.fill", tint: model.accentColor, fill: model.accentColor.opacity(0.15)) {
                    model.performControl("find_horn_light")
                }
                cardButton("导航去车旁", icon: "figure.walk", tint: .black, fill: model.accentColor) {
                    openInAppleMaps()
                }
                .disabled(!model.status.hasPosition)
                .opacity(model.status.hasPosition ? 1 : 0.45)
            }
        }
        .padding(14)
        .background(CockpitTheme.card.opacity(0.95))
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(CockpitTheme.stroke, lineWidth: 1))
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .shadow(color: Color.black.opacity(0.45), radius: 14, y: 6)
    }

    private var formattedCoordText: String {
        guard model.status.hasPosition else { return "—" }
        return String(format: "%.5f, %.5f", model.status.latitude, model.status.longitude)
    }

    private var metaLine: String {
        var parts: [String] = []
        if model.status.hasPosition {
            parts.append(formattedCoordText)
            if !model.status.posCanBeTrusted { parts.append("定位精度偏低") }
        }
        let ts = !model.status.posTime.isEmpty ? model.status.posTime : model.status.statusTime
        if let formatted = formatTimestamp(ts) {
            parts.append("更新 \(formatted)")
        }
        if phoneLoc.location != nil {
            parts.append("手机实时定位中")
        }
        return parts.isEmpty ? "等待定位数据…" : parts.joined(separator: " · ")
    }

    private func mapControlButton(_ icon: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 2) {
                Image(systemName: icon)
                    .font(.system(size: 14, weight: .semibold))
                Text(label)
                    .font(.system(size: 9, weight: .medium))
            }
            .foregroundColor(.white)
            .frame(width: 44, height: 44)
            .background(CockpitTheme.card.opacity(0.92))
            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(CockpitTheme.stroke, lineWidth: 1))
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func cardButton(_ title: String, icon: String, tint: Color, fill: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 5) {
                Image(systemName: icon).font(.system(size: 12, weight: .semibold))
                Text(title).font(.system(size: 12, weight: .semibold)).lineLimit(1)
            }
            .foregroundColor(tint)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
            .background(fill)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func requestCamera(_ target: MapCameraRequest.Target) {
        cameraReq = MapCameraRequest(id: cameraReq.id + 1, target: target)
    }

    private func updateCarAddress(force: Bool) async {
        guard model.status.hasPosition else {
            carAddress = ""
            return
        }
        let wgs = CoordTransform.toWgs84(
            lat: model.status.latitude,
            lon: model.status.longitude,
            isMars: model.status.marsCoordinates
        )
        let key = CoordTransform.cacheKey(wgsLat: wgs.latitude, wgsLon: wgs.longitude)
        if !force && key == lastGeocodeKey && !carAddress.isEmpty { return }
        lastGeocodeKey = key
        geocoding = true
        defer { geocoding = false }
        if let resolved = await CoordTransform.reverseGeocode(
            lat: model.status.latitude,
            lon: model.status.longitude,
            isMars: model.status.marsCoordinates,
            includeAdmin: true
        ) {
            carAddress = resolved
        }
    }

    private func openInAppleMaps() {
        guard let coord = carMapCoord else { return }
        let placemark = MKPlacemark(coordinate: coord)
        let item = MKMapItem(placemark: placemark)
        item.name = carAddress.isEmpty ? carLabel : "\(carLabel) (\(carAddress))"
        item.openInMaps(launchOptions: [
            MKLaunchOptionsDirectionsModeKey: MKLaunchOptionsDirectionsModeWalking
        ])
    }

    private func openSystemSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) {
            UIApplication.shared.open(url)
        }
    }

    private func formatTimestamp(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        if let num = Int64(trimmed), num > 0 {
            let ms = num < 100_000_000_000 ? num * 1000 : num
            let df = DateFormatter()
            df.locale = Locale(identifier: "en_US_POSIX")
            df.dateFormat = "MM-dd HH:mm"
            return df.string(from: Date(timeIntervalSince1970: TimeInterval(ms) / 1000.0))
        }
        return trimmed
    }
}
