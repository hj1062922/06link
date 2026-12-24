import Foundation

enum RemoteCommandError: LocalizedError {
    case unsupported(String)
    case unknownAction(String)

    var errorDescription: String? {
        switch self {
        case .unsupported(let m), .unknownAction(let m): return m
        }
    }
}

enum RemoteCommands {
    static func create(
        v2: Bool,
        action: String,
        userId: String,
        timestamp: Int64,
        pin: String? = nil,
        sessionId: String? = nil
    ) throws -> [String: Any] {
        var cmd: [String: Any] = [
            "command": "start",
            "creator": "tc",
            "timestamp": String(timestamp),
            "userId": userId
        ]
        if let pin = pin, !pin.isEmpty {
            cmd["pin"] = pin
        }

        if action == "lock" || action == "unlock" {
            let isLock = action == "lock"
            cmd["serviceId"] = v2 ? (isLock ? "RDL_2" : "RDU_2") : (isLock ? "RDL" : "RDU")
            if v2 {
                cmd["serviceParameters"] = params("door", "all")
            } else if !isLock {
                cmd["serviceParameters"] = params("time.window", "1")
            }
        } else if action == "find_light" || action == "find_horn" || action == "find_horn_light" {
            cmd["serviceId"] = "RHL"
            cmd["operationScheduling"] = duration(10)
            let val = action == "find_light" ? "light-flash" : action == "find_horn" ? "horn" : "horn-light-flash"
            cmd["serviceParameters"] = params("rhl", val)
        } else if action == "trunk_open" || action == "trunk_close" {
            let close = action == "trunk_close"
            cmd["command"] = close ? "stop" : "start"
            if v2 {
                cmd["serviceId"] = "RDU_2"
                cmd["serviceParameters"] = params("target", "trunk")
            } else {
                cmd["serviceId"] = "RTU"
            }
        } else if action == "win_open" || action == "win_ventilate" || action == "win_close" {
            let close = action == "win_close"
            cmd["serviceId"] = v2 ? "RWS_2" : "RWS"
            cmd["command"] = close ? "stop" : "start"
            cmd["serviceParameters"] = v2
                ? params("target", action == "win_ventilate" ? "ventilate" : "window")
                : params("rws", action == "win_ventilate" ? "ventilate" : "all")
        } else if action == "roof_open" || action == "roof_close" {
            let close = action == "roof_close"
            if !v2 {
                if !close {
                    throw RemoteCommandError.unsupported("当前车型不支持远程开天窗")
                }
                cmd["serviceId"] = "RWS"
                cmd["command"] = "stop"
                cmd["serviceParameters"] = params("rws", "all")
            } else {
                cmd["serviceId"] = "RWS_2"
                cmd["command"] = close ? "stop" : "start"
                cmd["serviceParameters"] = params("target", "sunroof")
            }
        } else if action == "engine_stop" {
            cmd["serviceId"] = "RES"
            cmd["command"] = "stop"
        } else if action == "engine_start" || action == "engine_start_10" || action == "engine_start_20" || action == "engine_start_30" {
            let minutes: Int = action == "engine_start" ? 10 : (Int(action.dropFirst(13)) ?? 10)
            cmd["serviceId"] = "RES"
            cmd["operationScheduling"] = duration(v2 ? minutes : min(minutes, 10))
        } else if let ac = parseAcAction(action) {
            cmd["serviceId"] = v2 ? "RCE_2" : "RCE"
            cmd["operationScheduling"] = duration(v2 ? ac.minutes : min(ac.minutes, 10))
            if v2 {
                cmd["serviceParameters"] = [
                    param("rce.temp", ac.temp),
                    param("rce.conditioner", "1")
                ]
            } else {
                cmd["serviceParameters"] = [
                    param("rce.conditioner", "1"),
                    param("rce.temp", ac.temp),
                    param("rce", ac.temp)
                ]
            }
        } else if action == "ac_stop" {
            cmd["serviceId"] = v2 ? "RCE_2" : "RCE"
            cmd["command"] = "stop"
            if v2 {
                cmd["serviceParameters"] = params("rce.conditioner", "1")
            }
        } else if action == "air_purge_start" || action == "air_purge_stop" {
            let stop = action.hasSuffix("stop")
            cmd["command"] = stop ? "stop" : "start"
            if v2 {
                cmd["serviceId"] = "RCC_2"
                cmd["serviceParameters"] = params("rcc.ventilation", "cabin")
            } else {
                cmd["serviceId"] = "RPC"
                if !stop {
                    cmd["operationScheduling"] = duration(5)
                    cmd["serviceParameters"] = params("rpc", "35")
                }
            }
        } else if action == "seat_stop_all" {
            if v2 {
                cmd["serviceId"] = "RCE_2"
                cmd["command"] = "stop"
                cmd["serviceParameters"] = [param("rce.heat", "all"), param("rce.level", "0")]
            } else {
                cmd["serviceId"] = "RSH"
                cmd["command"] = "stop"
                cmd["serviceParameters"] = params("rsh.seat", "all")
            }
        } else if let seat = parseSeatAction(action) {
            if v2 {
                cmd["serviceId"] = "RCE_2"
                cmd["command"] = seat.level == 0 ? "stop" : "start"
                cmd["serviceParameters"] = [
                    param("rce.heat", seat.position),
                    param("rce.level", String(seat.level))
                ]
                if seat.level > 0 {
                    cmd["operationScheduling"] = ["duration": 90]
                }
            } else {
                cmd["serviceId"] = "RSH"
                cmd["command"] = seat.level == 0 ? "stop" : "start"
                var list = params("rsh.seat", seat.position)
                if seat.level > 0 {
                    list.append(param("rsh.level", String(seat.level)))
                    cmd["operationScheduling"] = duration(8)
                }
                cmd["serviceParameters"] = list
            }
        } else {
            throw RemoteCommandError.unknownAction("未知控车指令: \(action)")
        }

        if !v2, (cmd["command"] as? String) == "stop", let sid = sessionId, !sid.isEmpty {
            cmd["sessionId"] = sid
        }
        return cmd
    }

    private static func parseAcAction(_ action: String) -> (temp: String, minutes: Int)? {
        if action == "ac_cool" { return ("17", 10) }
        if action == "ac_warm" { return ("30", 10) }
        let parts = action.split(separator: "_")
        guard parts.count == 4, parts[0] == "ac", parts[1] == "start",
              let temp = Int(parts[2]), (17...32).contains(temp),
              let minutes = Int(parts[3]), [10, 20, 30].contains(minutes) else {
            return nil
        }
        return (String(temp), minutes)
    }

    private static func parseSeatAction(_ action: String) -> (position: String, level: Int)? {
        guard action.hasPrefix("seat_"), action.count > 7 else { return nil }
        let body = String(action.dropFirst(5))
        guard let lastUnderscore = body.lastIndex(of: "_") else { return nil }
        let position = String(body[..<lastUnderscore])
        let levelStr = String(body[body.index(after: lastUnderscore)...])
        let validPositions: Set<String> = ["front-left", "front-right", "back-left", "back-right"]
        guard validPositions.contains(position), let level = Int(levelStr), (0...3).contains(level) else {
            return nil
        }
        return (position, level)
    }

    private static func duration(_ minutes: Int) -> [String: Any] {
        ["duration": minutes * 6]
    }

    private static func param(_ key: String, _ value: String) -> [String: String] {
        ["key": key, "value": value]
    }

    private static func params(_ key: String, _ value: String) -> [[String: String]] {
        [param(key, value)]
    }
}
