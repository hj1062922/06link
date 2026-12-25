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

        // v1 and v3 frames + CRC tamper rejection
        let f1 = Dk15Crypto.frame(version: 1, command: 0x0001, payload: Data([1, 2, 3]), sequence: 7)
        let f3 = Dk15Crypto.frame(version: 3, command: 0x0501, payload: Data([1]), sequence: 9)
        XCTAssertTrue(Dk15Crypto.validFrame(f1))
        XCTAssertTrue(Dk15Crypto.validFrame(f3))
        var tampered = f3
        tampered[tampered.count - 1] ^= 0xFF
        XCTAssertFalse(Dk15Crypto.validFrame(tampered))

        // Build 19-byte raw payload (Android) and 21-byte CoreBluetooth payload (2-byte company ID + 19-byte)
        var raw19 = Data(count: 19)
        raw19[0] = 0
        raw19[1] = 1 // protoVer = 1
        raw19[5] = vin[15]
        raw19[6] = vin[16]
        raw19.replaceSubrange(7..<11, with: tag)
        raw19.replaceSubrange(11..<19, with: rand8)

        let matched19 = try XCTUnwrap(Dk15Crypto.parseAdvertisement(mfgData: raw19, vin: vin, txKey: txKey))
        XCTAssertEqual(matched19.radioRandom, rand8)
        XCTAssertEqual(matched19.protoVer, 1)

        var ios21 = Data([0x4C, 0x00]) + raw19
        ios21[2] = 0
        ios21[3] = 3 // protoVer = 3
        let matched21 = try XCTUnwrap(Dk15Crypto.parseAdvertisement(mfgData: ios21, vin: vin, txKey: txKey))
        XCTAssertEqual(matched21.radioRandom, rand8)
        XCTAssertEqual(matched21.protoVer, 3)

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
}
