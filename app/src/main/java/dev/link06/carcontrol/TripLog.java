package dev.link06.carcontrol;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class TripLog {
    String id = "";
    long startTime;
    long endTime;
    double distance = Double.NaN;
    double averageSpeed = Double.NaN;
    double fuel = Double.NaN;
    double electric = Double.NaN;
    double regeneration = Double.NaN;
    int trackCount;
    String startAddress = "";
    String endAddress = "";

    static final class Page {
        final List<TripLog> records = new ArrayList<>();
        int total;
        int page;
        int pageSize;

        boolean hasMore() {
            return page * pageSize < total;
        }
    }

    static Page parse(JSONObject data, int page, int pageSize) throws Exception {
        Page result = new Page();
        result.page = page;
        result.pageSize = pageSize;
        if (data == null) return result;
        JSONArray list = data.optJSONArray("list");
        if (list == null) return result;
        JSONObject pagination = data.optJSONObject("pagination");
        if (pagination != null) {
            result.total = pagination.optInt("totalSize", pagination.optInt("totleSize", list.length()));
        } else result.total = list.length();
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item == null) continue;
            TripLog trip = new TripLog();
            trip.id = item.optString("tripId");
            trip.startTime = timestamp(item.opt("startTime"));
            trip.endTime = timestamp(item.opt("endTime"));
            trip.distance = number(item, "traveledDistance");
            trip.averageSpeed = number(item, "avgSpeed");
            trip.fuel = number(item, "fuelConsumption");
            trip.electric = number(item, "electricConsumption");
            trip.regeneration = number(item, "electricRegeneration");
            JSONArray points = item.optJSONArray("trackpoints");
            if (points == null) points = item.optJSONArray("waypoints");
            trip.trackCount = points == null ? 0 : points.length();
            trip.startAddress = address(item, "startRegeo", "firstAddress", "firstAdress");
            trip.endAddress = address(item, "endRegeo", "secondAddress", "secondAdress");
            result.records.add(trip);
        }
        Collections.sort(result.records, (left, right) -> Long.compare(right.startTime, left.startTime));
        return result;
    }

    private static long timestamp(Object value) {
        try {
            long time = Long.parseLong(String.valueOf(value));
            return time > 0 && time < 100000000000L ? time * 1000 : time;
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static double number(JSONObject item, String key) {
        try {
            String value = item.optString(key);
            return value.isEmpty() || "null".equals(value) ? Double.NaN : Double.parseDouble(value);
        } catch (Exception ignored) {
            return Double.NaN;
        }
    }

    private static String address(JSONObject item, String regeo, String... names) {
        for (String name : names) {
            String value = item.optString(name);
            if (!value.isEmpty() && !"null".equals(value)) return value;
        }
        JSONObject address = item.optJSONObject(regeo);
        return address == null ? "" : address.optString("formatted_address");
    }
}
