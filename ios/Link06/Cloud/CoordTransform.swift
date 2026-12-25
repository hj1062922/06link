import Foundation
import CoreLocation

enum CoordTransform {
    private static let a: Double = 6378245.0
    private static let ee: Double = 0.00669342162296594323

    static func outOfChina(lat: Double, lon: Double) -> Bool {
        lon < 72.004 || lon > 137.8347 || lat < 0.8293 || lat > 55.8271
    }

    static func wgs84ToGcj02(lat: Double, lon: Double) -> (lat: Double, lon: Double) {
        guard lat.isFinite, lon.isFinite, !outOfChina(lat: lat, lon: lon) else {
            return (lat, lon)
        }
        var dLat = transformLat(x: lon - 105.0, y: lat - 35.0)
        var dLon = transformLon(x: lon - 105.0, y: lat - 35.0)
        let radLat = lat / 180.0 * .pi
        var magic = sin(radLat)
        magic = 1.0 - ee * magic * magic
        let sqrtMagic = sqrt(magic)
        dLat = (dLat * 180.0) / ((a * (1.0 - ee)) / (magic * sqrtMagic) * .pi)
        dLon = (dLon * 180.0) / (a / sqrtMagic * cos(radLat) * .pi)
        return (lat + dLat, lon + dLon)
    }

    static func gcj02ToWgs84(lat: Double, lon: Double) -> (lat: Double, lon: Double) {
        guard lat.isFinite, lon.isFinite, !outOfChina(lat: lat, lon: lon) else {
            return (lat, lon)
        }
        var wLat = lat
        var wLon = lon
        for _ in 0..<4 {
            let g = wgs84ToGcj02(lat: wLat, lon: wLon)
            wLat += lat - g.lat
            wLon += lon - g.lon
        }
        return (wLat, wLon)
    }

    /// Coordinate suitable for Apple MKMapView annotations / MKPlacemark (GCJ-02 inside Mainland China).
    static func toMapCoordinate(lat: Double, lon: Double, isMars: Bool) -> CLLocationCoordinate2D {
        if isMars {
            return CLLocationCoordinate2D(latitude: lat, longitude: lon)
        }
        let g = wgs84ToGcj02(lat: lat, lon: lon)
        return CLLocationCoordinate2D(latitude: g.lat, longitude: g.lon)
    }

    /// WGS-84 coordinate suitable for CLGeocoder and CLLocation distance calculations.
    static func toWgs84(lat: Double, lon: Double, isMars: Bool) -> CLLocationCoordinate2D {
        if !isMars {
            return CLLocationCoordinate2D(latitude: lat, longitude: lon)
        }
        let w = gcj02ToWgs84(lat: lat, lon: lon)
        return CLLocationCoordinate2D(latitude: w.lat, longitude: w.lon)
    }

    /// Parses Lynk TSP coordinate pair. Values with |v| > 1000 are milli-arcseconds (v / 3_600_000.0).
    static func parseRawPair(rawLat: Double, rawLon: Double, isMars: Bool = false) -> (lat: Double, lon: Double, isMars: Bool)? {
        guard rawLat.isFinite, rawLon.isFinite else { return nil }
        let lat = abs(rawLat) > 1000.0 ? rawLat / 3_600_000.0 : rawLat
        let lon = abs(rawLon) > 1000.0 ? rawLon / 3_600_000.0 : rawLon
        guard lat.isFinite, lon.isFinite else { return nil }
        guard !(abs(lat) < 1e-6 && abs(lon) < 1e-6) else { return nil }
        guard (-90.0...90.0).contains(lat), (-180.0...180.0).contains(lon) else { return nil }
        return (lat, lon, isMars)
    }

    static func parseCoordDict(_ dict: [String: Any]) -> (lat: Double, lon: Double, isMars: Bool)? {
        guard let rawLat = doubleValue(dict["latitude"] ?? dict["lat"]),
              let rawLon = doubleValue(dict["longitude"] ?? dict["lon"] ?? dict["lng"]) else {
            return nil
        }
        let mars = boolValue(dict["marsCoordinates"] ?? dict["mars"])
        return parseRawPair(rawLat: rawLat, rawLon: rawLon, isMars: mars)
    }

    static func cacheKey(wgsLat: Double, wgsLon: Double) -> String {
        String(format: "%.4f,%.4f", wgsLat, wgsLon)
    }

    static func cacheKey(lat: Double, lon: Double, isMars: Bool) -> String {
        let wgs = toWgs84(lat: lat, lon: lon, isMars: isMars)
        return cacheKey(wgsLat: wgs.latitude, wgsLon: wgs.longitude)
    }

    static func reverseGeocode(lat: Double, lon: Double, isMars: Bool, includeAdmin: Bool = false) async -> String? {
        let wgs = toWgs84(lat: lat, lon: lon, isMars: isMars)
        let loc = CLLocation(latitude: wgs.latitude, longitude: wgs.longitude)
        let geocoder = CLGeocoder()
        return await withCheckedContinuation { continuation in
            geocoder.reverseGeocodeLocation(loc, preferredLocale: Locale(identifier: "zh_CN")) { placemarks, _ in
                if let p = placemarks?.first {
                    let formatted = formatPlacemark(p, includeAdmin: includeAdmin)
                    continuation.resume(returning: formatted.isEmpty ? nil : formatted)
                } else {
                    continuation.resume(returning: nil)
                }
            }
        }
    }

    static func formatPlacemark(_ p: CLPlacemark, includeAdmin: Bool = false) -> String {
        let country = clean(p.country)
        let admin = clean(p.administrativeArea)
        let city = clean(p.locality)
        let district = clean(p.subLocality)
        let street = clean(p.thoroughfare) + clean(p.subThoroughfare)
        var detail = clean(p.name)

        for prefix in [country, admin, city, district] where !prefix.isEmpty {
            if detail.hasPrefix(prefix), detail.count > prefix.count {
                detail = String(detail.dropFirst(prefix.count))
            }
        }
        if detail.isEmpty || detail == city || detail == admin || detail == district {
            detail = street
        }

        var parts: [String] = []
        if includeAdmin {
            if !city.isEmpty {
                parts.append(city)
            } else if !admin.isEmpty {
                parts.append(admin)
            }
        }
        if !district.isEmpty, !parts.contains(district) {
            parts.append(district)
        }
        if !detail.isEmpty {
            if parts.last != detail { parts.append(detail) }
        } else if !street.isEmpty, parts.last != street {
            parts.append(street)
        } else if parts.isEmpty, !city.isEmpty {
            parts.append(city)
        } else if parts.isEmpty, !admin.isEmpty {
            parts.append(admin)
        }
        return parts.joined()
    }

    static func formatDistance(_ meters: Double) -> String {
        guard meters.isFinite, meters >= 0 else { return "—" }
        if meters < 1000 {
            return "\(Int(meters.rounded())) m"
        }
        if meters < 100_000 {
            return String(format: "%.1f km", meters / 1000.0)
        }
        return "\(Int((meters / 1000.0).rounded())) km"
    }

    private static func clean(_ s: String?) -> String {
        (s ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func doubleValue(_ v: Any?) -> Double? {
        if let n = v as? NSNumber {
            if CFGetTypeID(n) == CFBooleanGetTypeID() { return nil }
            return n.doubleValue
        }
        if let s = v as? String {
            return Double(s.trimmingCharacters(in: .whitespacesAndNewlines))
        }
        return nil
    }

    private static func boolValue(_ v: Any?) -> Bool {
        if let b = v as? Bool { return b }
        if let n = v as? NSNumber { return n.boolValue }
        if let s = v as? String { return s.lowercased() == "true" || s == "1" }
        return false
    }

    private static func transformLat(x: Double, y: Double) -> Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * .pi) + 20.0 * sin(2.0 * x * .pi)) * 2.0 / 3.0
        ret += (20.0 * sin(y * .pi) + 40.0 * sin(y / 3.0 * .pi)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * .pi) + 320.0 * sin(y * .pi / 30.0)) * 2.0 / 3.0
        return ret
    }

    private static func transformLon(x: Double, y: Double) -> Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * .pi) + 20.0 * sin(2.0 * x * .pi)) * 2.0 / 3.0
        ret += (20.0 * sin(x * .pi) + 40.0 * sin(x / 3.0 * .pi)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * .pi) + 300.0 * sin(x / 30.0 * .pi)) * 2.0 / 3.0
        return ret
    }
}
