import XCTest
@testable import Link06

final class ProtocolSelfTests: XCTestCase {

    func testDk15CryptoMatchesAndroidVectors() throws {
        let txKey = try XCTUnwrap(Data(hexString: "00112233445566778899aabbccddeeff"))
        let rand8 = try XCTUnwrap(Data(hexString: "0102030405060708"))

        // Ground-truth vectors generated directly from Android Java Dk15Crypto
        let tag = try Dk15Crypto.broadcastTag(communicationKey: txKey, radioRandom: rand8)
        XCTAssertEqual(tag.hexString, "6241ef1f")

        let confirm = Dk15Crypto.confirmation(communicationKey: txKey, radioRandom: rand8)
        XCTAssertEqual(confirm.hexString, "6279138f52002a90")

        let plain = Data("Link06TestPayload".utf8)
        let enc = try Dk15Crypto.gcmEncrypt(key: txKey, plaintext: plain)
        XCTAssertEqual(enc.hexString, "0d02e30d65630e677822d819c0e41f0476a9c52838caeca6c99e94bc61937c511d")
        let dec = try Dk15Crypto.gcmDecrypt(key: txKey, ciphertextAndTag: enc)
        XCTAssertEqual(dec, plain)
    }

    func testDk15FrameAndAdvertisementParsing() throws {
        let txKey = try XCTUnwrap(Data(hexString: "00112233445566778899aabbccddeeff"))
        let rand8 = try XCTUnwrap(Data(hexString: "0102030405060708"))
        let tag = try Dk15Crypto.broadcastTag(communicationKey: txKey, radioRandom: rand8)
        let vin = Dk15Crypto.vinBytes("L6T79T2E5PN000123")

        // v1, v2, and v3 frames + CRC tamper rejection
        let f1 = Dk15Crypto.frame(version: 1, command: 0x0001, payload: Data([1, 2, 3]), sequence: 7)
        let f2 = Dk15Crypto.frame(version: 2, command: 0x0109, payload: Data([1, 2]), sequence: 8)
        let f3 = Dk15Crypto.frame(version: 3, command: 0x0501, payload: Data([1]), sequence: 9)
        XCTAssertTrue(Dk15Crypto.validFrame(f1))
        XCTAssertTrue(Dk15Crypto.validFrame(f2))
        XCTAssertTrue(Dk15Crypto.validFrame(f3))
        XCTAssertEqual(f1[1], 1)
        XCTAssertEqual(f2[1], 2)
        XCTAssertEqual(f3[1], 3)
        var tampered = f3
        tampered[tampered.count - 1] ^= 0xFF
        XCTAssertFalse(Dk15Crypto.validFrame(tampered))

        // Official 19-byte raw payload: tboxVersion at payload[0]
        var raw19 = Data(count: 19)
        raw19[0] = 2 // official DkBleMatcher15 bqData[6] -> v2
        raw19[5] = vin[15]
        raw19[6] = vin[16]
        raw19.replaceSubrange(7..<11, with: tag)
        raw19.replaceSubrange(11..<19, with: rand8)

        let matched19 = try XCTUnwrap(Dk15Crypto.parseAdvertisement(mfgData: raw19, vin: vin, txKey: txKey))
        XCTAssertEqual(matched19.radioRandom, rand8)
        XCTAssertEqual(matched19.protoVer, 2)

        // Legacy [0, 1] layout fallback
        var legacy19 = raw19
        legacy19[0] = 0
        legacy19[1] = 1
        let matchedLegacy = try XCTUnwrap(Dk15Crypto.parseAdvertisement(mfgData: legacy19, vin: vin, txKey: txKey))
        XCTAssertEqual(matchedLegacy.protoVer, 1)

        // 21-byte CoreBluetooth payload (2-byte company ID + 19-byte): tboxVersion at payload[0] (raw[2])
        var ios21 = Data([0x4C, 0x00]) + raw19
        ios21[2] = 3
        let matched21 = try XCTUnwrap(Dk15Crypto.parseAdvertisement(mfgData: ios21, vin: vin, txKey: txKey))
        XCTAssertEqual(matched21.radioRandom, rand8)
        XCTAssertEqual(matched21.protoVer, 3)

        // 25-byte CoreBluetooth payload (2-byte company ID + 23-byte): tboxVersion at payload[4] (raw[6])
        var raw23 = Data(count: 23)
        raw23[4] = 1 // official bqData[6] -> v1
        raw23[9] = vin[15]
        raw23[10] = vin[16]
        raw23.replaceSubrange(11..<15, with: tag)
        raw23.replaceSubrange(15..<23, with: rand8)
        let ios25 = Data([0x4C, 0x00]) + raw23
        let matched25 = try XCTUnwrap(Dk15Crypto.parseAdvertisement(mfgData: ios25, vin: vin, txKey: txKey))
        XCTAssertEqual(matched25.radioRandom, rand8)
        XCTAssertEqual(matched25.protoVer, 1)

        // Wrong VIN tail must reject
        var bad = ios21
        bad[7] ^= 0x01
        XCTAssertNil(Dk15Crypto.parseAdvertisement(mfgData: bad, vin: vin, txKey: txKey))
    }

    func testCloudSigningAndEncryptionMatchesAndroidVectors() throws {
        let sig = LynkCloudClient.signRequest(
            path: "/remote-control/vehicle/status/TESTVIN",
            query: ["target": "more,basic", "latest": "false"],
            timestamp: "1700000000000",
            method: "GET",
            nonce: "NONCE123",
            body: "{\"a\":1}"
        )
        XCTAssertEqual(sig, "lLVySD6MMpLw50dfplVaVrTDQpo=")

        let aesKey = try LynkCloudClient.deriveAesKey("abcd12345678")
        let enc = try LynkCloudClient.aesCbcEncryptHex("1", key: aesKey, iv: LynkCloudClient.aesIv)
        XCTAssertEqual(enc, "ac2d9a67706d04e16241ea28b41af6f0")
        let dec = try LynkCloudClient.aesCbcDecryptHex(enc, key: aesKey, iv: LynkCloudClient.aesIv)
        XCTAssertEqual(dec, "1")

        // Real 4096-bit SPKI RSA encryption must succeed on Apple Security.framework
        let rsa = try LynkCloudClient.rsaEncryptBase64("TestPass123", publicKeyBase64: LynkCloudClient.tspPublicKey)
        XCTAssertFalse(rsa.isEmpty)
        XCTAssertNotNil(Data(base64Encoded: rsa))

        // OAuth accessCode extraction must reject API error codes and handle nested/plain success formats
        XCTAssertEqual(LynkCloudClient.extractAccessCode("{\"code\":\"401\",\"message\":\"unauthorized\"}"), "")
        XCTAssertEqual(LynkCloudClient.extractAccessCode("{\"code\":\"fail\",\"message\":\"bad secret\",\"data\":null}"), "")
        XCTAssertEqual(LynkCloudClient.extractAccessCode("{\"code\":\"success\",\"data\":{\"accessCode\":\"AUTH_1\"}}"), "AUTH_1")
        XCTAssertEqual(LynkCloudClient.extractAccessCode("{\"code\":\"success\",\"data\":{\"code\":\"AUTH_2\"}}"), "AUTH_2")
        XCTAssertEqual(LynkCloudClient.extractAccessCode("{\"code\":\"success\",\"data\":\"{\\\"code\\\":\\\"AUTH_3\\\"}\"}"), "AUTH_3")
        XCTAssertEqual(LynkCloudClient.extractAccessCode("{\"code\":\"success\",\"data\":\"AUTH_4\"}"), "AUTH_4")
    }

    func testRemoteCommandsV1AndV2() throws {
        // V1 engine start caps duration at 60 (10 * 6)
        let resV1 = try RemoteCommands.create(v2: false, action: "engine_start_30", userId: "u1", timestamp: 1)
        XCTAssertEqual(resV1["serviceId"] as? String, "RES")
        XCTAssertEqual((resV1["operationScheduling"] as? [String: Any])?["duration"] as? Int, 60)

        // V1 AC sends 3-parameter RCE compatibility set
        let acV1 = try RemoteCommands.create(v2: false, action: "ac_start_22_20", userId: "u1", timestamp: 1)
        XCTAssertEqual(acV1["serviceId"] as? String, "RCE")
        XCTAssertEqual((acV1["operationScheduling"] as? [String: Any])?["duration"] as? Int, 60)
        XCTAssertEqual((acV1["serviceParameters"] as? [[String: String]])?.count, 3)

        // V1 stop attaches previous sessionId
        let acStopV1 = try RemoteCommands.create(v2: false, action: "ac_stop", userId: "u1", timestamp: 1, sessionId: "SID999")
        XCTAssertEqual(acStopV1["command"] as? String, "stop")
        XCTAssertEqual(acStopV1["sessionId"] as? String, "SID999")

        // V1 roof_open throws, roof_close maps to RWS stop
        XCTAssertThrowsError(try RemoteCommands.create(v2: false, action: "roof_open", userId: "u1", timestamp: 1))
        let roofV1 = try RemoteCommands.create(v2: false, action: "roof_close", userId: "u1", timestamp: 1)
        XCTAssertEqual(roofV1["serviceId"] as? String, "RWS")
        XCTAssertEqual(roofV1["command"] as? String, "stop")

        // V2 trunk & air purge
        let trunkV2 = try RemoteCommands.create(v2: true, action: "trunk_open", userId: "u1", timestamp: 1)
        XCTAssertEqual(trunkV2["serviceId"] as? String, "RDU_2")
        let purgeV2 = try RemoteCommands.create(v2: true, action: "air_purge_start", userId: "u1", timestamp: 1)
        XCTAssertEqual(purgeV2["serviceId"] as? String, "RCC_2")
    }

    func testSafeNumberParsingAndStatusIssuesNeverTrap() {
        XCTAssertEqual(LynkCloudClient.safeRoundInt(123.6), 124)
        XCTAssertNil(LynkCloudClient.safeRoundInt(.nan))
        XCTAssertNil(LynkCloudClient.safeRoundInt(.infinity))
        XCTAssertNil(LynkCloudClient.safeRoundInt(1e20))

        var st = VehicleStatus()
        st.batteryVoltage = "11.5"
        st.distanceToEmpty = "NaN"
        st.fuelLevelPct = "10"
        st.distanceToService = "Infinity"
        st.coolantTemp = "115"
        st.tyreWarning = true
        st.hasDoorLockStatus = true
        st.allDoorsLocked = false
        let issues = Dictionary(LynkCloudClient.issuesOf(st), uniquingKeysWith: { first, _ in first })
        XCTAssertNotNil(issues["batt"])
        XCTAssertNotNil(issues["fuel"])
        XCTAssertNotNil(issues["tyre"])
        XCTAssertNotNil(issues["doors"])
        XCTAssertNotNil(issues["coolant"])
        XCTAssertNil(issues["svc"])

        let validKey = KeyProfile(
            vin: "L6T79T2E5PN000123",
            mobileId: String(repeating: "aa", count: 16),
            txKey: String(repeating: "bb", count: 16),
            idKey: String(repeating: "cc", count: 16),
            digitalKey: String(repeating: "dd", count: 149)
        )
        XCTAssertTrue(validKey.isValid)
        XCTAssertFalse(KeyProfile(vin: "SHORT", mobileId: "", txKey: "", idKey: "", digitalKey: "").isValid)
    }

    func testCoordTransformAndTripParsing() throws {
        // Hangzhou WGS-84 <-> GCJ-02 round-trip accuracy (< 1e-6 deg ~ 0.1m)
        let wgsLat = 30.27415
        let wgsLon = 120.15515
        let gcj = CoordTransform.wgs84ToGcj02(lat: wgsLat, lon: wgsLon)
        XCTAssertGreaterThan(abs(gcj.lon - wgsLon), 0.002)
        let back = CoordTransform.gcj02ToWgs84(lat: gcj.lat, lon: gcj.lon)
        XCTAssertEqual(back.lat, wgsLat, accuracy: 1e-6)
        XCTAssertEqual(back.lon, wgsLon, accuracy: 1e-6)

        // Outside China must pass through unchanged
        let nyc = CoordTransform.wgs84ToGcj02(lat: 40.7128, lon: -74.0060)
        XCTAssertEqual(nyc.lat, 40.7128, accuracy: 1e-9)
        XCTAssertEqual(nyc.lon, -74.0060, accuracy: 1e-9)

        // Milli-arcsecond TSP coordinate parsing (/ 3_600_000.0) & zero rejection
        let parsed = try XCTUnwrap(CoordTransform.parseCoordDict([
            "latitude": 108_986_940,
            "longitude": 432_558_540,
            "marsCoordinates": false
        ]))
        XCTAssertEqual(parsed.lat, 30.27415, accuracy: 1e-5)
        XCTAssertEqual(parsed.lon, 120.15515, accuracy: 1e-5)
        XCTAssertFalse(parsed.isMars)
        XCTAssertNil(CoordTransform.parseCoordDict(["latitude": 0, "longitude": 0]))
        XCTAssertNil(CoordTransform.parseCoordDict(["latitude": 99.0, "longitude": 120.0]))
        XCTAssertEqual(CoordTransform.formatDistance(350), "350 m")
        XCTAssertEqual(CoordTransform.formatDistance(2450), "2.5 km")

        // Trip parsing: CarShare 2.0 returns L/100km directly + trackpoints endpoints
        let itemV2: [String: Any] = [
            "tripId": "t1",
            "startTime": 1_700_000_000_000,
            "endTime": 1_700_001_800_000,
            "traveledDistance": "25.0",
            "avgSpeed": "50.0",
            "fuelConsumption": "7.6",
            "trackpoints": [
                ["position": ["latitude": 108_986_940, "longitude": 432_558_540, "marsCoordinates": false]],
                ["position": ["latitude": 109_050_000, "longitude": 432_620_000, "marsCoordinates": false]]
            ]
        ]
        let tripV2 = LynkCloudClient.parseTripItem(itemV2, isCarShare20: true)
        XCTAssertEqual(try XCTUnwrap(tripV2.fuelPer100Km), 7.6, accuracy: 1e-6)
        XCTAssertEqual(try XCTUnwrap(tripV2.totalFuelLiters), 1.9, accuracy: 1e-6)
        XCTAssertTrue(tripV2.hasStartCoord)
        XCTAssertTrue(tripV2.hasEndCoord)
        XCTAssertEqual(try XCTUnwrap(tripV2.startLat), 30.27415, accuracy: 1e-5)

        // Trip parsing: V1 returns total fuel (L) -> compute L/100km
        let itemV1: [String: Any] = [
            "tripId": "t2",
            "startTime": 1_700_000_000,
            "endTime": 1_700_001_200,
            "traveledDistance": "30.0",
            "fuelConsumption": "2.1",
            "tripStartAddr": "文三路",
            "tripEndAddr": "西溪园区"
        ]
        let tripV1 = LynkCloudClient.parseTripItem(itemV1, isCarShare20: false)
        XCTAssertEqual(try XCTUnwrap(tripV1.fuelPer100Km), 7.0, accuracy: 1e-6)
        XCTAssertEqual(try XCTUnwrap(tripV1.totalFuelLiters), 2.1, accuracy: 1e-6)
        XCTAssertEqual(tripV1.startAddress, "文三路")
        XCTAssertEqual(tripV1.endAddress, "西溪园区")

        // Negative sentinel & tiny-distance guards
        let tripZero = LynkCloudClient.parseTripItem(["traveledDistance": "0.1", "fuelConsumption": "0.5"], isCarShare20: false)
        XCTAssertNil(tripZero.fuelPer100Km)
        XCTAssertEqual(try XCTUnwrap(tripZero.totalFuelLiters), 0.5, accuracy: 1e-6)
        let tripNeg = LynkCloudClient.parseTripItem(["traveledDistance": "10", "fuelConsumption": "-1"], isCarShare20: true)
        XCTAssertNil(tripNeg.fuelPer100Km)
        XCTAssertNil(tripNeg.totalFuelLiters)
    }

    func testCloudExpectationReconcileAndScanUUIDMerge() {
        let now = Date()
        var expect = CloudExpectation(engineRunning: false, allDoorsLocked: true, preClimateActive: nil, expiresAt: now.addingTimeInterval(60))

        // Stale TSP cache still says engine_running & unlocked -> keep optimistic expected state
        var stale = VehicleStatus()
        stale.engineStatus = "engine_running"
        stale.hasDoorLockStatus = true
        stale.allDoorsLocked = false
        expect.reconcile(status: &stale, now: now)
        XCTAssertEqual(stale.engineStatus, "engine_off")
        XCTAssertTrue(stale.allDoorsLocked)
        XCTAssertEqual(expect.engineRunning, false)
        XCTAssertEqual(expect.allDoorsLocked, true)

        // Once TSP reports real engine_off & locked -> clear expectations
        var synced = VehicleStatus()
        synced.engineStatus = "engine_off"
        synced.hasDoorLockStatus = true
        synced.allDoorsLocked = true
        expect.reconcile(status: &synced, now: now.addingTimeInterval(5))
        XCTAssertTrue(expect.isEmpty)

        // Expired expectation must not override real server state
        var expired = CloudExpectation(engineRunning: false, expiresAt: now.addingTimeInterval(-1))
        var running = VehicleStatus()
        running.engineStatus = "engine_running"
        expired.reconcile(status: &running, now: now)
        XCTAssertEqual(running.engineStatus, "engine_running")
        XCTAssertTrue(expired.isEmpty)

        // Background scan UUID merge deduplicates case-insensitively and preserves order
        let uuids = BleKeyManager.mergeScanServiceUUIDs(
            defaults: ["02362af7-cf3a-11e1-efde-0002a5d5c51b", "2af7"],
            cached: ["2AF7", "  fff0 ", ""]
        )
        XCTAssertEqual(uuids, ["02362AF7-CF3A-11E1-EFDE-0002A5D5C51B", "2AF7", "FFF0"])
    }
}
