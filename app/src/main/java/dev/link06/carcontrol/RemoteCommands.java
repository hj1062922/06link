package dev.link06.carcontrol;

import org.json.JSONArray;
import org.json.JSONObject;

final class RemoteCommands {
    private RemoteCommands() { }

    static JSONObject create(boolean v2, String action, String userId, long timestamp, String pin) throws Exception {
        return create(v2, action, userId, timestamp, pin, null);
    }

    static JSONObject create(boolean v2, String action, String userId, long timestamp, String pin, String sessionId) throws Exception {
        JSONObject command = new JSONObject()
                .put("command", "start")
                .put("creator", "tc")
                .put("timestamp", String.valueOf(timestamp))
                .put("userId", userId);
        if (pin != null && !pin.isEmpty()) command.put("pin", pin);
        if (action.equals("lock") || action.equals("unlock")) {
            command.put("serviceId", v2 ? action.equals("lock") ? "RDL_2" : "RDU_2"
                    : action.equals("lock") ? "RDL" : "RDU");
            if (v2) command.put("serviceParameters", params("door", "all"));
            else if (action.equals("unlock")) command.put("serviceParameters", params("time.window", "1"));
        } else if (action.equals("find_light") || action.equals("find_horn") || action.equals("find_horn_light")) {
            command.put("serviceId", "RHL");
            command.put("operationScheduling", duration(10));
            command.put("serviceParameters", params("rhl", action.equals("find_light") ? "light-flash"
                    : action.equals("find_horn") ? "horn" : "horn-light-flash"));
        } else if (action.equals("trunk_open") || action.equals("trunk_close")) {
            boolean close = action.equals("trunk_close");
            command.put("command", close ? "stop" : "start");
            if (v2) {
                command.put("serviceId", "RDU_2");
                command.put("serviceParameters", params("target", "trunk"));
            } else {
                command.put("serviceId", "RTU");
            }
        } else if (action.equals("win_open") || action.equals("win_ventilate") || action.equals("win_close")) {
            boolean close = action.equals("win_close");
            command.put("serviceId", v2 ? "RWS_2" : "RWS");
            command.put("command", close ? "stop" : "start");
            command.put("serviceParameters", v2
                    ? params("target", action.equals("win_ventilate") ? "ventilate" : "window")
                    : params("rws", action.equals("win_ventilate") ? "ventilate" : "all"));
        } else if (action.equals("roof_open") || action.equals("roof_close")) {
            boolean close = action.equals("roof_close");
            if (!v2) {
                if (!close) throw new IllegalStateException("当前车型不支持远程开天窗");
                command.put("serviceId", "RWS");
                command.put("command", "stop");
                command.put("serviceParameters", params("rws", "all"));
            } else {
                command.put("serviceId", "RWS_2");
                command.put("command", close ? "stop" : "start");
                command.put("serviceParameters", params("target", "sunroof"));
            }
        } else if (action.equals("engine_stop")) {
            command.put("serviceId", "RES");
            command.put("command", "stop");
        } else if (action.equals("engine_start") || action.matches("engine_start_(10|20|30)")) {
            int minutes = action.equals("engine_start") ? 10 : Integer.parseInt(action.substring(13));
            command.put("serviceId", "RES");
            command.put("operationScheduling", duration(v2 ? minutes : Math.min(minutes, 10)));
        } else if (action.equals("ac_cool") || action.equals("ac_warm") || action.matches("ac_start_(1[7-9]|2[0-9]|3[0-2])_(10|20|30)")) {
            String temp = action.equals("ac_cool") ? "17" : action.equals("ac_warm") ? "30" : action.split("_")[2];
            int minutes = action.startsWith("ac_start_") ? Integer.parseInt(action.split("_")[3]) : 10;
            command.put("serviceId", v2 ? "RCE_2" : "RCE");
            command.put("operationScheduling", duration(v2 ? minutes : Math.min(minutes, 10)));
            if (v2) {
                command.put("serviceParameters", params("rce.temp", temp).put(param("rce.conditioner", "1")));
            } else {
                command.put("serviceParameters", params("rce.conditioner", "1")
                        .put(param("rce.temp", temp))
                        .put(param("rce", temp)));
            }
        } else if (action.equals("ac_stop")) {
            command.put("serviceId", v2 ? "RCE_2" : "RCE");
            command.put("command", "stop");
            if (v2) command.put("serviceParameters", params("rce.conditioner", "1"));
        } else if (action.equals("air_purge_start") || action.equals("air_purge_stop")) {
            boolean stop = action.endsWith("stop");
            command.put("command", stop ? "stop" : "start");
            if (v2) {
                command.put("serviceId", "RCC_2");
                command.put("serviceParameters", params("rcc.ventilation", "cabin"));
            } else {
                command.put("serviceId", "RPC");
                if (!stop) {
                    command.put("operationScheduling", duration(5));
                    command.put("serviceParameters", params("rpc", "35"));
                }
            }
        } else if (action.equals("seat_stop_all")) {
            if (v2) {
                command.put("serviceId", "RCE_2");
                command.put("command", "stop");
                command.put("serviceParameters", params("rce.heat", "all").put(param("rce.level", "0")));
            } else {
                command.put("serviceId", "RSH");
                command.put("command", "stop");
                command.put("serviceParameters", params("rsh.seat", "all"));
            }
        } else if (action.matches("seat_(front-left|front-right|back-left|back-right)_[0-3]")) {
            String position = action.substring(5, action.length() - 2);
            int level = action.charAt(action.length() - 1) - '0';
            if (v2) {
                command.put("serviceId", "RCE_2");
                command.put("command", level == 0 ? "stop" : "start");
                command.put("serviceParameters", params("rce.heat", position).put(param("rce.level", String.valueOf(level))));
                if (level > 0) command.put("operationScheduling", new JSONObject().put("duration", 90));
            } else {
                command.put("serviceId", "RSH");
                command.put("command", level == 0 ? "stop" : "start");
                command.put("serviceParameters", params("rsh.seat", position));
                if (level > 0) {
                    command.getJSONArray("serviceParameters").put(param("rsh.level", String.valueOf(level)));
                    command.put("operationScheduling", duration(8));
                }
            }
        } else {
            throw new IllegalArgumentException("未知控车指令: " + action);
        }
        if (!v2 && "stop".equals(command.optString("command")) && sessionId != null && !sessionId.isEmpty()) {
            command.put("sessionId", sessionId);
        }
        return command;
    }

    private static JSONObject duration(int minutes) throws Exception {
        return new JSONObject().put("duration", minutes * 6);
    }

    private static JSONObject param(String key, String value) throws Exception {
        return new JSONObject().put("key", key).put("value", value);
    }

    private static JSONArray params(String key, String value) throws Exception {
        return new JSONArray().put(param(key, value));
    }
}
