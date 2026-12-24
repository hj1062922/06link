package dev.link06.carcontrol;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

final class KeyProfile {
    private static final String PREFS = "link06_key";
    private static final String CURRENT = "current";

    final String dkId;
    final String vin;
    final String mobileIdHex;
    final String txKeyHex;
    final String idKeyHex;
    final String dkHex;

    private KeyProfile(String vin, String mobileId, String txKey, String idKey, String dkHex) {
        this.vin = vin == null ? "" : vin.trim().toUpperCase(java.util.Locale.ROOT);
        this.mobileIdHex = cleanHex(mobileId);
        this.txKeyHex = cleanHex(txKey);
        this.idKeyHex = cleanHex(idKey);
        this.dkHex = cleanHex(dkHex);
        this.dkId = dkId(this.dkHex);
    }

    private static SharedPreferences prefs(Context context) {
        return KeyVault.preferences(context, PREFS);
    }

    static KeyProfile getActive(Context context) {
        try {
            String value = prefs(context).getString(CURRENT, "");
            if (value.isEmpty()) return new KeyProfile("", "", "", "", "");
            JSONObject key = new JSONObject(value);
            return new KeyProfile(key.optString("vin"), key.optString("mobileId"),
                    key.optString("txKey"), key.optString("idKey"), key.optString("digitalKey"));
        } catch (Exception error) {
            return new KeyProfile("", "", "", "", "");
        }
    }

    static void saveCustomProfile(Context context, String vin, String mobileId, String txKey,
                                  String idKey, String digitalKey) throws Exception {
        KeyProfile key = new KeyProfile(vin, mobileId, txKey, idKey, digitalKey);
        if (!key.isValid()) throw new IllegalArgumentException("钥匙需要完整有效的 DK1.5 字段");
        JSONObject value = new JSONObject();
        value.put("vin", key.vin);
        value.put("mobileId", key.mobileIdHex);
        value.put("txKey", key.txKeyHex);
        value.put("idKey", key.idKeyHex);
        value.put("digitalKey", key.dkHex);
        if (!prefs(context).edit().putString(CURRENT, value.toString()).commit()) {
            throw new IllegalStateException("钥匙保存失败");
        }
    }

    static void clear(Context context) {
        if (!prefs(context).edit().clear().commit()) throw new IllegalStateException("本机钥匙删除失败");
    }

    boolean isValid() {
        return vin.matches("[A-HJ-NPR-Z0-9]{17}") && isHex(mobileIdHex, 16)
                && isHex(txKeyHex, 16) && isHex(idKeyHex, 16) && isHex(dkHex, 149);
    }

    private static boolean isHex(String value, int bytes) {
        return value != null && value.length() == bytes * 2 && value.matches("[0-9a-f]+");
    }

    private static String cleanHex(String value) {
        return value == null ? "" : value.replaceAll("[^0-9a-fA-F]", "").toLowerCase(java.util.Locale.ROOT);
    }

    private static String dkId(String digitalKey) {
        if (digitalKey.length() < 32) return "";
        return new String(hex(digitalKey.substring(0, 32)), StandardCharsets.UTF_8);
    }

    private static byte[] hex(String value) {
        byte[] result = new byte[value.length() / 2];
        for (int i = 0; i < result.length; i++) result[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        return result;
    }

    byte[] mobileIdBytes() { return hex(mobileIdHex); }
    byte[] txKeyBytes() { return hex(txKeyHex); }
    byte[] idKeyBytes() { return hex(idKeyHex); }
    byte[] dkBytes() { return hex(dkHex); }
}
