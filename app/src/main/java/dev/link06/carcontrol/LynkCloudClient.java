package dev.link06.carcontrol;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Base64;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.X509EncodedKeySpec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/* JADX INFO: loaded from: classes.dex */
public final class LynkCloudClient {
    private static final String ACCEPT = "application/json;responseformat=3";
    private static final String APP_ID = "lynkco";
    private static final String BLE_AUTH_KEY = "1";
    private static final String K_ACCOUNT = "account";
    private static final String K_BLE_CAP = "ble_cap";
    private static final String K_CLIENT_ID = "client_id";
    private static final String K_DEVICE_ID = "device_id";
    private static final String K_KICKED = "kicked_out";
    private static final String K_REFRESH = "refresh_token";
    private static final String K_TEM_ID = "tem_id";
    private static final String K_TOKEN = "token";
    private static final String K_UID = "user_id";
    private static final String K_VEHICLES = "vehicles";
    private static final String K_VIN = "vin";
    private static final String K_VIN_PICKED = "vin_picked";
    private static final String PREFS = "lynk_cloud_prefs";
    public static final String REDIRECT_URI = "http://www.abcde.com";
    private static final String TSP_PUBLIC_KEY = "MIICIjANBgkqhkiG9w0BAQEFAAOCAg8AMIICCgKCAgEAiPgWXiEJ3XyxjcOY1VgrXCwZkRInb/o80r1quXJ8BZoNuW9madJNuLs9RjjQQvpFBE0+BbdY5pduVechEsBn/zydukZ73UvCjcPO3Jbis/NlPI0z53d3v9vGi4D3GBS2o0oTymXDYXtMRs6Sht6D+SQIbMLYxRJd28GYwoJZ2N9MUveJZSL7seyIANtPvNihllHEZV6AykN8kqsdFSpyW+1gV2Vu2ZBaFIXrQOjPGlU7g77kgTOX5hO09Ai2OkF11r9/wGgfFydoCP1p5jO0tMm3mLIiYZd3QsS9YclppM3cc+pbCHuP+vFeFkCv4KsmbDvlbny6CuvuT5wykp28HlnnPDXRjET7OWa92gnIhrLbOh3UJfwM30NtHWtiLYWUyhX7Gg5Ah+mN1lQqAt+BvEV6WzA6YSzYgb+jJUWFBGErBYQrk8n0vs9BV6cxGWHgYA9wwkoP17ugS8Bw/rfPVsghDIV1twWVINZSIe7z65HUMzVuP3Mskbfu0YRl8Imi5+GpirDKtBoXQH2eBZa0JQR6Km49XgWqND52toB5QI7VT+0Wn7gBXd7KYnGFJM4dhN5LUXaGjyfwaGJfoPofb4fmCYNSknzoEJn1KKeXc8A5gfe4tQfW/PJukbYc/MeVMjY+Ic2vkqiAOQ/H4HxKhC5L/aJxbAvFnygjt/Qt8D8CAwEAAQ==";
    private static final String UA = "okhttp/3.12.6";
    private static long winCapsFailedAt;
    private static final byte[] XK = {90, 51, -57, 30, -124, -71, 109, 2, -15, 72, -102, 39, -43};
    private static final String BASE_URL = dx(new byte[]{50, 71, -77, 110, -9, -125, 66, 45, -112, 56, -13, 9, -83, 57, 91, -90, 112, -29, -36, 31, 44, -110, 38});
    private static final String APP_SECRET = dx(new byte[]{54, 74, -87, 117, -25, -9, 40, 86, -94});
    private static final String APP_GW_BASE = dx(new byte[]{50, 71, -77, 110, -9, -125, 66, 45, -112, 56, -22, 10, -90, 63, 65, -79, 119, -25, -36, 30, 44, -99, 49, -12, 76, -74, 53, 29, -92, 113, -23, -105, 14, 108});
    private static final String GW_CA_KEY = dx(new byte[]{104, 3, -13, 40, -80, -115, 94, 58, -57});
    private static final String GW_CA_SECRET = dx(new byte[]{(byte) 11, 112, -85, 41, -15, -35, 32, 49, -95, 10, -93, 68, -102, 19, 124, -80, 111, -15, -50, 61, 101, -99, 33, -15, 97, -124, 52, 73, -115, 76, -9, -31});
    private static final String GW_TENANT_ID = dx(new byte[]{111, 5, -2, 46, -76, -120, 91, 54, -62, 120, -86, 21});
    private static final String GW_APP_CODE = dx(new byte[]{105, 85, -90, 45, -73, -120, 89, 59, -56, 112, -8, 67, -31, 107, 10, -14, 127, -67, -33, 8, 48, -107, 46, -87, 66, -19, 111, 86, -15, 127, -75, -117});
    private static final String GW_CEP_APP_ID = dx(new byte[]{111, 10, -16, 46, -75, -38, 93, 58, -108, 44, -82, 18, -31, 59, 7, -12, 127, -67, -37});
    private static final String GW_OAUTH_APP_SECRET = dx(new byte[]{21, 103, -92, 47, -54, -19, 52, 49, -65, 34, -49, 95, -101, 30, 84, -13, 76, -18, -20, 23, 83, -63, 29, -32, 106, -127, 15, 75, -107, 91, -42, -3, 35, 50, -72, 125, -53, 93, -97, 24, 125, -125, 92, -63, -10, 57, 83, -63, 5, -32, 75, -105, 20, 118, -126, 44, -42, -45, 59, 71, -65, 13, -45, 18, -101, 32, 114, -13, 80, -76, -20, 21, 80, -91, 2, -34, 106, -111, 19, 75, -106, 100, -63, -118, 35, 87, -92, 123, -53, 23, -121, 31, 98, -84, 79, -2, -9, 23, 106, -75, 5, -49, 113, -106, 20, 89, -106, 43, -54, -45, 60, 50, -68, 50, -36, 101, -102, 30, 114, -80, 81, -63, -12, 26, 76, -101, 44, -36});
    private static final String AES_KEY_SUFFIX = dx(new byte[]{107, 66, -90, 100, -74, -50, 30, 122});
    private static final String AES_IV = dx(new byte[]{107, 1, -12, 42, -79, -113, 90, 58, -64, 122, -87, 19, -32, 108, 4, -1});
    private static volatile String clientId = null;
    private static String memDeviceId = null;
    private static final Map<String, int[]> winCapsCache = new HashMap();
    private static final Map<String, Boolean> carShare20Cache = new HashMap<>();
    private static final Map<String, JSONObject> capsMemCache = new HashMap<>();
    private static final Map<String, String> lastCmdSessions = new HashMap<>();
    private static volatile String lastAlarmRaw = null;
    private static final Map<String, String> lastLoggedResp = new HashMap();
    private static final Pattern SENSITIVE_KEY = Pattern.compile("(?i)(.*(token|key|secret|cert|sign|passw|pwd|mobile|phone|idcard|identity|userid|user_id|email|latitude|longitude|address|nickname|realname|owner|imei|iccid|imsi|msisdn|seed|salt).*|vin|.*[a-z]Vin|vin[A-Z_].*)");

    public static final class FetchedKey {
        public String vin = "";
        public String mobileId = "";
        public String txKey = "";
        public String idKey = "";
        public String dkHex = "";
        public String dkId = "";
    }

    public static final class VehicleStatus {
        public String vin = "";
        public String engineStatus = "";
        public String distanceToEmpty = "";
        public String fuelLevel = "";
        public String fuelLevelPct = "";
        public String chargeLevel = "";
        public String electricRange = "";
        public boolean hasElectric = false;
        public boolean charging = false;
        public boolean plugged = false;
        public int chargeMinutes = -1;
        public String odometer = "";
        public String interiorTemp = "";
        public String exteriorTemp = "";
        public String batteryVoltage = "";
        public String batteryChargeLevel = "";
        public String batteryState = "";
        public String batteryHealth = "";
        public String statusTime = "";
        public String daysToService = "";
        public String brakeFluidStatus = "";
        public String washerFluidStatus = "";
        public String[] tyreTemp = {"", "", "", ""};
        public int[] tyreState = {-1, -1, -1, -1};
        public int[] doorLockState = {-1, -1, -1, -1};
        public int[] doorOpenState = {-1, -1, -1, -1};
        public int trunkState = -1;
        public int hoodState = -1;
        public int seatHeatRearLeft = -1;
        public int seatHeatRearRight = -1;
        public String sunroofStatus = "";
        public String tyreFL = "";
        public String tyreFR = "";
        public String tyreRL = "";
        public String tyreRR = "";
        public String distanceToService = "";
        public String avgSpeed = "";
        public String avgFuel = "";
        public String coolantTemp = "";
        public String engineOilLevel = "";
        public String engineOilPressure = "";
        public String engineOilTemp = "";
        public String engineCoolantLevel = "";
        public double lat = 0.0d;
        public double lon = 0.0d;
        public boolean marsCoords = false;
        public LinkedHashMap<String, String> issues = new LinkedHashMap<>();
        public boolean posTrusted = true;
        public int winState = -1;
        public String winDetail = "";
        public boolean sunroofOpen = false;
        public boolean[] doorOpen = new boolean[4];
        public int[] winPos = {-1, -1, -1, -1};
        public int seatHeatDrv = -1;
        public int seatHeatPass = -1;
        public String serviceWarning = "";
        public String speed = "";
        public String posTime = "";
        public boolean preClimateActive = false;
        public boolean preClimateKnown = false;
        public boolean hasDoorLockStatus = false;
        public boolean allDoorsLocked = false;
        public boolean anyDoorOpen = false;
        public boolean trunkOpen = false;
        public boolean hoodOpen = false;
        public boolean alarmActive = false;
        public boolean tyreWarning = false;
        public final boolean[] tyreWarn = new boolean[4];
        public String abnormalAlert = "";
        public String summaryText = "";
    }

    private static String dx(byte[] bArr) {
        byte[] bArr2 = new byte[bArr.length];
        for (int i = 0; i < bArr.length; i++) {
            byte b = bArr[i];
            byte[] bArr3 = XK;
            bArr2[i] = (byte) (b ^ bArr3[i % bArr3.length]);
        }
        return new String(bArr2, StandardCharsets.UTF_8);
    }

    public static final class Session {
        public final String account;
        public final String refreshToken;
        public final String temId;
        public final String token;
        public final String userId;
        public final String vin;

        Session(String str, String str2, String str3, String str4, String str5, String str6) {
            this.token = str;
            this.refreshToken = str2;
            this.userId = str3;
            this.vin = str4;
            this.temId = str5;
            this.account = str6;
        }

        public boolean isLoggedIn() {
            String str;
            String str2 = this.token;
            return (str2 == null || str2.isEmpty() || (str = this.userId) == null || str.isEmpty()) ? false : true;
        }
    }

    private static boolean nonZero(String str) {
        String strTrim = str == null ? "" : str.trim();
        return (strTrim.isEmpty() || "0".equals(strTrim) || "false".equalsIgnoreCase(strTrim)) ? false : true;
    }

    private LynkCloudClient() {
    }

    public static Session loadSession(Context context) {
        SharedPreferences sharedPreferences = KeyVault.preferences(context, PREFS);
        if (clientId == null) {
            clientId = sharedPreferences.getString(K_CLIENT_ID, "");
        }
        return new Session(sharedPreferences.getString(K_TOKEN, ""), sharedPreferences.getString(K_REFRESH, ""), sharedPreferences.getString(K_UID, ""), sharedPreferences.getString(K_VIN, ""), sharedPreferences.getString(K_TEM_ID, ""), sharedPreferences.getString(K_ACCOUNT, ""));
    }

    public static void saveSession(Context context, String str, String str2, String str3, String str4, String str5, String str6) {
        SharedPreferences.Editor editorEdit = KeyVault.preferences(context, PREFS).edit();
        if (str != null) {
            editorEdit.putString(K_TOKEN, str);
        }
        if (str2 != null) {
            editorEdit.putString(K_REFRESH, str2);
        }
        if (str3 != null) {
            editorEdit.putString(K_UID, str3);
        }
        if (str4 != null) {
            editorEdit.putString(K_VIN, str4);
        }
        if (str5 != null) {
            editorEdit.putString(K_TEM_ID, str5);
        }
        if (str6 != null) {
            editorEdit.putString(K_ACCOUNT, str6);
        }
        editorEdit.apply();
    }

    private static void saveClientId(Context context, String str) {
        if (str == null) {
            str = "";
        }
        clientId = str;
        KeyVault.preferences(context, PREFS).edit().putString(K_CLIENT_ID, clientId).apply();
    }

    public static boolean isKickedOut(Context context) {
        return KeyVault.preferences(context, PREFS).getBoolean(K_KICKED, false);
    }

    private static void setKickedOut(Context context, boolean z) {
        SharedPreferences sharedPreferences = KeyVault.preferences(context, PREFS);
        if (sharedPreferences.getBoolean(K_KICKED, false) == z) {
            return;
        }
        sharedPreferences.edit().putBoolean(K_KICKED, z).apply();
        DebugLog.w("CLOUD", z ? "账号已于别处登录 (1408)，暂停自动刷新车况" : "云端会话恢复，恢复自动刷新车况");
    }

    public static void clearSession(Context context) {
        clientId = "";
        KeyVault.preferences(context, PREFS).edit().clear().apply();
    }

    public static void setManualToken(Context context, String str, String str2, String str3, String str4) {
        String strTrim = str == null ? "" : str.trim();
        if (strTrim.startsWith("bearer ") || strTrim.startsWith("Bearer ")) {
            strTrim = strTrim.substring(7).trim();
        }
        String str5 = strTrim;
        String uidFromJwt = parseUidFromJwt(str5);
        if (uidFromJwt.isEmpty()) {
            uidFromJwt = null;
        }
        saveSession(context, str5, str2, uidFromJwt, str3, str4, null);
    }

    private static synchronized String randomDeviceId() {
        if (memDeviceId == null) {
            memDeviceId = UUID.randomUUID().toString().replace("-", "");
        }
        return memDeviceId;
    }

    private static String getDeviceIdentifier(Context context) {
        String strReplace;
        if (context == null) {
            return randomDeviceId();
        }
        SharedPreferences sharedPreferences = KeyVault.preferences(context, PREFS);
        String string = sharedPreferences.getString(K_DEVICE_ID, "");
        if (string.length() == 32) {
            return string;
        }
        try {
            String string2 = Settings.Secure.getString(context.getContentResolver(), "android_id");
            if (string2 == null || string2.isEmpty()) {
                string2 = UUID.randomUUID().toString();
            }
            strReplace = toHex(MessageDigest.getInstance("MD5").digest(("LynkDev|" + string2).getBytes("UTF-8")));
        } catch (Exception unused) {
            strReplace = UUID.randomUUID().toString().replace("-", "");
        }
        sharedPreferences.edit().putString(K_DEVICE_ID, strReplace).apply();
        return strReplace;
    }

    public static Session loginWithPassword(Context context, String str, String str2) throws Exception {
        String deviceIdentifier = getDeviceIdentifier(context);
        JSONObject jSONObject = new JSONObject();
        jSONObject.put("username", str.trim());
        jSONObject.put("password", rsaEncryptBase64(str2, TSP_PUBLIC_KEY));
        String strRequestRaw = requestRaw(deviceIdentifier, "POST", "/auth/lid/token", null, jSONObject.toString(), "", false);
        JSONObject jSONObject2 = new JSONObject(strRequestRaw);
        if (!isOk(jSONObject2)) {
            throw new IllegalStateException(extractMsg(jSONObject2, strRequestRaw));
        }
        JSONObject jSONObjectOptJSONObject = jSONObject2.optJSONObject("data");
        if (jSONObjectOptJSONObject == null) {
            throw new IllegalStateException("登录响应缺少 data");
        }
        String strOptString = jSONObjectOptJSONObject.optString("accessToken", "");
        if (strOptString.isEmpty()) {
            throw new IllegalStateException("未返回 lid accessToken");
        }
        return exchangeForTsp(context, deviceIdentifier, "lid", strOptString, str.trim());
    }

    public static Session loginWithSsoToken(Context context, String str) throws Exception {
        String deviceIdentifier = getDeviceIdentifier(context);
        if (str == null || str.trim().isEmpty()) {
            throw new IllegalArgumentException("SSO token 为空");
        }
        return exchangeForTspWithFallback(context, deviceIdentifier, str.trim(), "");
    }

    public static Session loginWithAuthCode(Context context, String str) throws Exception {
        return loginWithAuthCode(context, str, "");
    }

    public static Session loginWithAuthCode(Context context, String str, String str2) throws Exception {
        String strRequestRaw;
        String deviceIdentifier = getDeviceIdentifier(context);
        if (str == null || str.trim().isEmpty()) {
            throw new IllegalArgumentException("authCode 为空");
        }
        String strTrim = str.trim();
        TreeMap treeMap = new TreeMap();
        treeMap.put("identity_type", "lid");
        JSONObject jSONObject = new JSONObject();
        jSONObject.put("authCode", strTrim);
        jSONObject.put("redirectUri", REDIRECT_URI);
        try {
            strRequestRaw = requestRaw(deviceIdentifier, "POST", "/auth/account/token", treeMap, jSONObject.toString(), "", false);
            if (!isOk(new JSONObject(strRequestRaw))) {
                JSONObject jSONObject2 = new JSONObject();
                jSONObject2.put("authCode", strTrim);
                strRequestRaw = requestRaw(deviceIdentifier, "POST", "/auth/account/session/secure", treeMap, jSONObject2.toString(), "", false);
            }
        } catch (Exception unused) {
            JSONObject jSONObject3 = new JSONObject();
            jSONObject3.put("authCode", strTrim);
            strRequestRaw = requestRaw(deviceIdentifier, "POST", "/auth/account/session/secure", treeMap, jSONObject3.toString(), "", false);
        }
        JSONObject jSONObject4 = new JSONObject(strRequestRaw);
        if (!isOk(jSONObject4)) {
            throw new IllegalStateException("换取TSP令牌失败: " + extractMsg(jSONObject4, strRequestRaw));
        }
        JSONObject jSONObjectOptJSONObject = jSONObject4.optJSONObject("data");
        if (jSONObjectOptJSONObject == null) {
            throw new IllegalStateException("TSP响应缺少 data");
        }
        String strOptString = jSONObjectOptJSONObject.optString("accessToken", "");
        String strOptString2 = jSONObjectOptJSONObject.optString("refreshToken", "");
        saveClientId(context, jSONObjectOptJSONObject.optString("clientId", ""));
        String strOptString3 = jSONObjectOptJSONObject.optString("userId", "");
        if (strOptString3.isEmpty()) {
            strOptString3 = parseUidFromJwt(strOptString);
        }
        String str3 = strOptString3;
        if (strOptString.isEmpty() || str3.isEmpty()) {
            throw new IllegalStateException("未返回有效 TSP token 或 userId");
        }
        saveSession(context, strOptString, strOptString2, str3, null, null, str2 == null ? "" : str2);
        return loadSession(context);
    }

    public static JSONObject fetchGeeTestConfig() throws Exception {
        TreeMap treeMap = new TreeMap();
        treeMap.put("type", "GEE_TEST_V4");
        String strAppServicesRequest = appServicesRequest("GET", "/auth/v1/security/config", treeMap, null, null);
        JSONObject jSONObject = new JSONObject(strAppServicesRequest);
        if (!"success".equals(jSONObject.optString("code", "")) || jSONObject.optJSONObject("data") == null) {
            throw new IllegalStateException("获取人机验证配置失败: " + jSONObject.optString("message", strAppServicesRequest));
        }
        return jSONObject.getJSONObject("data");
    }

    public static String validateGeeTestAndSendSms(String str, String str2, String str3, String str4, String str5) throws Exception {
        JSONObject jSONObject = new JSONObject();
        jSONObject.put("lotNumber", str2);
        jSONObject.put("captchaOutput", str3);
        jSONObject.put("passToken", str4);
        jSONObject.put("genTime", str5);
        jSONObject.put("scene", "mobileChangeSendsms");
        String strAppServicesRequest = appServicesRequest("POST", "/auth/v1/security/geeTestV4/validate", null, jSONObject.toString(), null);
        JSONObject jSONObject2 = new JSONObject(strAppServicesRequest);
        if (!"success".equals(jSONObject2.optString("code", "")) || jSONObject2.optJSONObject("data") == null) {
            throw new IllegalStateException("人机验证校验失败: " + jSONObject2.optString("message", strAppServicesRequest));
        }
        String strOptString = jSONObject2.getJSONObject("data").optString("certifyId", "");
        if (strOptString.isEmpty()) {
            throw new IllegalStateException("人机验证未返回 certifyId");
        }
        JSONObject jSONObject3 = new JSONObject();
        jSONObject3.put("mobile", str.trim());
        jSONObject3.put("challenge", strOptString);
        String strAppServicesRequest2 = appServicesRequest("POST", "/auth/login/sliding/sendSms", null, jSONObject3.toString(), null);
        JSONObject jSONObject4 = new JSONObject(strAppServicesRequest2);
        if ("success".equals(jSONObject4.optString("code", ""))) {
            return strOptString;
        }
        throw new IllegalStateException("发送短信失败: " + jSONObject4.optString("message", strAppServicesRequest2));
    }

    public static Session loginWithAppServicesSms(Context context, String str, String str2, String str3) throws Exception {
        String deviceIdentifier = getDeviceIdentifier(context);
        TreeMap treeMap = new TreeMap();
        treeMap.put("appVersion", "4.3.1");
        treeMap.put("deviceId", deviceIdentifier);
        treeMap.put("deviceType", "ANDROID");
        treeMap.put("mobile", str.trim());
        treeMap.put("verificationCode", str2.trim());
        String strAppServicesRequest = appServicesRequest("POST", "/auth/login/mobileCodeLogin", treeMap, "{}", null);
        JSONObject jSONObject = new JSONObject(strAppServicesRequest);
        if (!"success".equals(jSONObject.optString("code", "")) || jSONObject.optJSONObject("data") == null) {
            throw new IllegalStateException("验证码登录失败: " + jSONObject.optString("message", strAppServicesRequest));
        }
        JSONObject jSONObject2 = jSONObject.getJSONObject("data");
        int iOptInt = jSONObject2.optInt("secureFlag", 1);
        if (iOptInt != 1) {
            throw new IllegalStateException("需要安全验证 (secureFlag=" + iOptInt + "): " + jSONObject.optString("message", ""));
        }
        JSONObject jSONObjectOptJSONObject = jSONObject2.optJSONObject("centerTokenDto");
        String strOptString = jSONObjectOptJSONObject != null ? jSONObjectOptJSONObject.optString(K_TOKEN, "") : "";
        if (strOptString.isEmpty()) {
            throw new IllegalStateException("登录未返回 centerTokenDto.token");
        }
        return exchangeAppTokenForTsp(context, deviceIdentifier, strOptString, str.trim());
    }

    private static Session exchangeAppTokenForTsp(Context context, String str, String str2, String str3) throws Exception {
        String message;
        String str4;
        try {
            TreeMap treeMap = new TreeMap();
            treeMap.put("scope", "openid");
            treeMap.put("state", "vehiclenet");
            TreeMap treeMap2 = new TreeMap();
            treeMap2.put(K_TOKEN, str2);
            treeMap2.put("AppSecret", GW_OAUTH_APP_SECRET);
            treeMap2.put("x-requireToken", "true");
            String strExtractAccessCode = extractAccessCode(appServicesRequest("GET", "/auth/oauth2/access-code", treeMap, null, treeMap2));
            if (!strExtractAccessCode.isEmpty()) {
                return loginWithAuthCode(context, strExtractAccessCode, str3);
            }
        } catch (Exception e) {
            e.getMessage();
        }
        try {
            TreeMap treeMap3 = new TreeMap();
            treeMap3.put("clientId", "30000028");
            treeMap3.put("responseType", "code");
            treeMap3.put("scope", "snsapiUserinfo");
            TreeMap treeMap4 = new TreeMap();
            treeMap4.put(K_TOKEN, str2);
            treeMap4.put("x-requireToken", "true");
            message = appServicesRequest("GET", "/auth/oauth2/v4/auth-code", treeMap3, null, treeMap4);
            String strExtractAccessCode2 = extractAccessCode(message);
            if (!strExtractAccessCode2.isEmpty()) {
                return loginWithAuthCode(context, strExtractAccessCode2, str3);
            }
        } catch (Exception e2) {
            message = e2.getMessage();
        }
        try {
            return exchangeForTspWithFallback(context, str, str2, str3);
        } catch (Exception e3) {
            StringBuilder sb = new StringBuilder("换取TSP令牌失败: ");
            sb.append(e3.getMessage());
            if (message.isEmpty()) {
                str4 = "";
            } else {
                str4 = " | " + message;
            }
            sb.append(str4);
            throw new IllegalStateException(sb.toString());
        }
    }

    private static String extractAccessCode(String str) {
        try {
            JSONObject jSONObject = new JSONObject(str);
            String[] strArr = {"accessCode", "code"};
            for (int i = 0; i < 2; i++) {
                String strOptString = jSONObject.optString(strArr[i], "");
                if (!strOptString.isEmpty() && !"success".equals(strOptString) && !"1000".equals(strOptString) && !"200".equals(strOptString) && !"null".equals(strOptString)) {
                    return strOptString;
                }
            }
            String[] strArr2 = {"data", "result"};
            for (int i2 = 0; i2 < 2; i2++) {
                Object objOpt = jSONObject.opt(strArr2[i2]);
                if (objOpt instanceof JSONObject) {
                    JSONObject jSONObject2 = (JSONObject) objOpt;
                    String strOptString2 = jSONObject2.optString("accessCode", jSONObject2.optString("code", ""));
                    if (!strOptString2.isEmpty() && !"null".equals(strOptString2)) {
                        return strOptString2;
                    }
                } else if (objOpt instanceof String) {
                    String strTrim = ((String) objOpt).trim();
                    if (strTrim.startsWith("{")) {
                        JSONObject jSONObject3 = new JSONObject(strTrim);
                        String strOptString3 = jSONObject3.optString("accessCode", jSONObject3.optString("code", ""));
                        if (!strOptString3.isEmpty() && !"null".equals(strOptString3)) {
                            return strOptString3;
                        }
                    } else {
                        continue;
                    }
                } else {
                    continue;
                }
            }
        } catch (Exception unused) {
        }
        return "";
    }

    private static String appServicesRequest(String str, String str2, TreeMap<String, String> treeMap, String str3, Map<String, String> map) throws Exception {
        String strValueOf = String.valueOf(System.currentTimeMillis());
        String string = UUID.randomUUID().toString();
        StringBuilder sb = new StringBuilder();
        StringBuilder sb2 = new StringBuilder();
        if (treeMap != null && !treeMap.isEmpty()) {
            for (Map.Entry<String, String> entry : treeMap.entrySet()) {
                if (sb.length() > 0) {
                    sb.append('&');
                    sb2.append('&');
                }
                String key = entry.getKey();
                String value = entry.getValue() == null ? "" : entry.getValue();
                sb.append(key);
                sb.append('=');
                sb.append(value);
                sb2.append(URLEncoder.encode(key, "UTF-8"));
                sb2.append('=');
                sb2.append(URLEncoder.encode(value, "UTF-8"));
            }
        }
        String str4 = sb.length() > 0 ? str2 + "?" + ((Object) sb) : str2;
        StringBuilder sb3 = new StringBuilder();
        sb3.append(APP_GW_BASE);
        if (sb2.length() > 0) {
            str2 = str2 + "?" + ((Object) sb2);
        }
        sb3.append(str2);
        String string2 = sb3.toString();
        StringBuilder sb4 = new StringBuilder();
        sb4.append(str.toUpperCase(java.util.Locale.ROOT));
        sb4.append("\n*/*\n\napplication/json\n\nX-Ca-Key:");
        String str5 = GW_CA_KEY;
        sb4.append(str5);
        sb4.append("\nX-Ca-Nonce:");
        sb4.append(string);
        sb4.append("\nX-Ca-Signature-Method:HmacSHA256\nX-Ca-Timestamp:");
        sb4.append(strValueOf);
        sb4.append("\n");
        sb4.append(str4);
        String string3 = sb4.toString();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(GW_CA_SECRET.getBytes("UTF-8"), "HmacSHA256"));
        String strEncodeToString = Base64.encodeToString(mac.doFinal(string3.getBytes("UTF-8")), 2);
        HttpURLConnection httpURLConnection = (HttpURLConnection) new URL(string2).openConnection();
        httpURLConnection.setRequestMethod(str.toUpperCase(java.util.Locale.ROOT));
        httpURLConnection.setConnectTimeout(15000);
        httpURLConnection.setReadTimeout(15000);
        httpURLConnection.setRequestProperty("User-Agent", UA);
        httpURLConnection.setRequestProperty("Accept", "*/*");
        httpURLConnection.setRequestProperty("Content-Type", "application/json");
        httpURLConnection.setRequestProperty("X-Ca-Key", str5);
        httpURLConnection.setRequestProperty("X-Ca-Nonce", string);
        httpURLConnection.setRequestProperty("X-Ca-Signature-Method", "HmacSHA256");
        httpURLConnection.setRequestProperty("X-Ca-Timestamp", strValueOf);
        httpURLConnection.setRequestProperty("X-Ca-Signature-Headers", "X-Ca-Key,X-Ca-Timestamp,X-Ca-Nonce,X-Ca-Signature-Method");
        httpURLConnection.setRequestProperty("X-Ca-Signature", strEncodeToString);
        httpURLConnection.setRequestProperty("Authorization", "APPCODE " + GW_APP_CODE);
        httpURLConnection.setRequestProperty("Authentication", "AppId=" + GW_CEP_APP_ID);
        httpURLConnection.setRequestProperty("acl-app", "BUYER");
        httpURLConnection.setRequestProperty("tenantId", GW_TENANT_ID);
        if (map != null) {
            for (Map.Entry<String, String> entry2 : map.entrySet()) {
                httpURLConnection.setRequestProperty(entry2.getKey(), entry2.getValue());
            }
        }
        if ("POST".equalsIgnoreCase(str) || "PUT".equalsIgnoreCase(str)) {
            httpURLConnection.setDoOutput(true);
            if (str3 == null) {
                str3 = "";
            }
            byte[] bytes = str3.getBytes("UTF-8");
            OutputStream outputStream = httpURLConnection.getOutputStream();
            try {
                outputStream.write(bytes);
                if (outputStream != null) {
                    outputStream.close();
                }
            } catch (Throwable th) {
                if (outputStream != null) {
                    try {
                        outputStream.close();
                    } catch (Throwable th2) {
                        th.addSuppressed(th2);
                    }
                }
                throw th;
            }
        }
        int responseCode = httpURLConnection.getResponseCode();
        InputStream errorStream = (responseCode < 200 || responseCode >= 400) ? httpURLConnection.getErrorStream() : httpURLConnection.getInputStream();
        if (errorStream == null) {
            return "{\"code\":\"" + responseCode + "\",\"message\":\"HTTP " + responseCode + "\"}";
        }
        BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(errorStream, "UTF-8"));
        StringBuilder sb5 = new StringBuilder();
        while (true) {
            String line = bufferedReader.readLine();
            if (line == null) {
                bufferedReader.close();
                return sb5.toString();
            }
            sb5.append(line);
        }
    }

    public static Session loginWithSmsCode(Context context, String str, String str2) throws Exception {
        String deviceIdentifier = getDeviceIdentifier(context);
        JSONObject jSONObject = new JSONObject();
        jSONObject.put("mobile", str.trim());
        jSONObject.put("verificationCode", str2.trim());
        jSONObject.put("source", "2");
        jSONObject.put("lang", "cn");
        jSONObject.put("type", BLE_AUTH_KEY);
        jSONObject.put(K_DEVICE_ID, deviceIdentifier);
        String strPostJsonAbsolute = postJsonAbsolute("https://sso.lynkco.com/uaa/mobileCodeLogin", jSONObject.toString());
        try {
            JSONObject jSONObject2 = new JSONObject(strPostJsonAbsolute);
            String strOptString = jSONObject2.optString("access_token", jSONObject2.optString("accessToken", ""));
            if (strOptString.isEmpty() && jSONObject2.optJSONObject("data") != null) {
                JSONObject jSONObjectOptJSONObject = jSONObject2.optJSONObject("data");
                strOptString = jSONObjectOptJSONObject.optString("access_token", jSONObjectOptJSONObject.optString("accessToken", ""));
            }
            if (strOptString.isEmpty()) {
                throw new IllegalStateException(extractMsg(jSONObject2, strPostJsonAbsolute));
            }
            return exchangeForTspWithFallback(context, deviceIdentifier, strOptString, str.trim());
        } catch (Exception unused) {
            if (strPostJsonAbsolute.length() > 120) {
                strPostJsonAbsolute = strPostJsonAbsolute.substring(0, 120);
            }
            throw new IllegalStateException(strPostJsonAbsolute);
        }
    }

    private static Session exchangeForTspWithFallback(Context context, String str, String str2, String str3) throws Exception {
        try {
            return exchangeForTsp(context, str, "haowu", str2, str3);
        } catch (Exception unused) {
            return exchangeForTsp(context, str, "lid", str2, str3);
        }
    }

    private static Session exchangeForTsp(Context context, String str, String str2, String str3, String str4) throws Exception {
        TreeMap treeMap = new TreeMap();
        treeMap.put("identity_type", str2);
        JSONObject jSONObject = new JSONObject();
        jSONObject.put("accessToken", str3);
        String strRequestRaw = requestRaw(str, "POST", "/auth/account/session/secure", treeMap, jSONObject.toString(), "", false);
        JSONObject jSONObject2 = new JSONObject(strRequestRaw);
        if (!isOk(jSONObject2)) {
            throw new IllegalStateException("换取TSP令牌失败: " + extractMsg(jSONObject2, strRequestRaw));
        }
        JSONObject jSONObjectOptJSONObject = jSONObject2.optJSONObject("data");
        if (jSONObjectOptJSONObject != null) {
            String strOptString = jSONObjectOptJSONObject.optString("accessToken", "");
            String strOptString2 = jSONObjectOptJSONObject.optString("refreshToken", "");
            saveClientId(context, jSONObjectOptJSONObject.optString("clientId", ""));
            String strOptString3 = jSONObjectOptJSONObject.optString("userId", "");
            if (strOptString3.isEmpty()) {
                strOptString3 = parseUidFromJwt(strOptString);
            }
            String str5 = strOptString3;
            if (strOptString.isEmpty() || str5.isEmpty()) {
                throw new IllegalStateException("未返回有效 TSP token 或 userId");
            }
            saveSession(context, strOptString, strOptString2, str5, null, null, str4);
            return loadSession(context);
        }
        throw new IllegalStateException("TSP响应缺少 data");
    }

    private static String postJsonAbsolute(String str, String str2) throws Exception {
        HttpURLConnection httpURLConnection = (HttpURLConnection) new URL(str).openConnection();
        httpURLConnection.setRequestMethod("POST");
        httpURLConnection.setConnectTimeout(15000);
        httpURLConnection.setReadTimeout(15000);
        httpURLConnection.setRequestProperty("User-Agent", UA);
        httpURLConnection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        httpURLConnection.setRequestProperty("Accept", "application/json");
        httpURLConnection.setRequestProperty("Accept-Language", "zh-CN");
        httpURLConnection.setDoOutput(true);
        OutputStream outputStream = httpURLConnection.getOutputStream();
        try {
            outputStream.write(str2.getBytes("UTF-8"));
            if (outputStream != null) {
                outputStream.close();
            }
            int responseCode = httpURLConnection.getResponseCode();
            InputStream errorStream = (responseCode < 200 || responseCode >= 400) ? httpURLConnection.getErrorStream() : httpURLConnection.getInputStream();
            if (errorStream == null) {
                return "{\"code\":\"" + responseCode + "\",\"message\":\"HTTP " + responseCode + "\"}";
            }
            BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(errorStream, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            while (true) {
                String line = bufferedReader.readLine();
                if (line == null) {
                    bufferedReader.close();
                    return sb.toString();
                }
                sb.append(line);
            }
        } catch (Throwable th) {
            if (outputStream != null) {
                try {
                    outputStream.close();
                } catch (Throwable th2) {
                    th.addSuppressed(th2);
                }
            }
            throw th;
        }
    }

    public static boolean refreshSession(Context context) throws Exception {
        JSONObject jSONObjectOptJSONObject;
        Session sessionLoadSession = loadSession(context);
        if (sessionLoadSession.refreshToken.isEmpty()) {
            return false;
        }
        JSONObject jSONObject = new JSONObject();
        jSONObject.put("refreshToken", sessionLoadSession.refreshToken);
        JSONObject jSONObject2 = new JSONObject(requestRaw(getDeviceIdentifier(context), "PUT", "/auth/account/session/secure", null, jSONObject.toString(), sessionLoadSession.token, false));
        if (!isOk(jSONObject2) || (jSONObjectOptJSONObject = jSONObject2.optJSONObject("data")) == null) {
            return false;
        }
        String strOptString = jSONObjectOptJSONObject.optString("accessToken", "");
        String strOptString2 = jSONObjectOptJSONObject.optString("refreshToken", sessionLoadSession.refreshToken);
        if (strOptString.isEmpty()) {
            return false;
        }
        String uidFromJwt = parseUidFromJwt(strOptString);
        if (uidFromJwt.isEmpty()) {
            uidFromJwt = null;
        }
        saveSession(context, strOptString, strOptString2, uidFromJwt, null, null, null);
        return true;
    }

    public static JSONArray getVehicles(Context context) throws Exception {
        Session sessionLoadSession = loadSession(context);
        if (sessionLoadSession.token.isEmpty() || sessionLoadSession.userId.isEmpty()) {
            throw new IllegalStateException("请先登录领克账号");
        }
        JSONObject jSONObjectOptJSONObject = requestWithAutoRefresh(context, "GET", "/gid/vehicle/" + sessionLoadSession.userId, null, "", false).optJSONObject("data");
        JSONArray jSONArrayOptJSONArray = jSONObjectOptJSONObject != null ? jSONObjectOptJSONObject.optJSONArray("list") : null;
        if (jSONArrayOptJSONArray == null) {
            jSONArrayOptJSONArray = new JSONArray();
        }
        SharedPreferences sharedPreferences = KeyVault.preferences(context, PREFS);
        sharedPreferences.edit().putString(K_VEHICLES, jSONArrayOptJSONArray.toString()).apply();
        JSONObject jSONObjectChooseVehicle = chooseVehicle(jSONArrayOptJSONArray, sessionLoadSession.vin, sharedPreferences.getBoolean(K_VIN_PICKED, false));
        if (jSONObjectChooseVehicle != null) {
            String strOptString = jSONObjectChooseVehicle.optString(K_VIN, "");
            String strOptString2 = jSONObjectChooseVehicle.optString("temId", "");
            if (!strOptString.isEmpty() && !strOptString.equals(sessionLoadSession.vin)) {
                DebugLog.w("CLOUD", "当前车辆 -> " + vehicleLabel(jSONObjectChooseVehicle) + " (账号下共 " + jSONArrayOptJSONArray.length() + " 台)");
                saveSession(context, null, null, null, strOptString, strOptString2.isEmpty() ? null : strOptString2, null);
            }
        }
        return jSONArrayOptJSONArray;
    }

    public static boolean needsVehiclePick(Context context) {
        if (cachedVehicles(context).length() <= 1) {
            return false;
        }
        return !vehiclePicked(context) || currentVehicle(context) == null;
    }

    static JSONObject chooseVehicle(JSONArray jSONArray, String str, boolean z) {
        JSONObject jSONObject = null;
        JSONObject jSONObject2 = null;
        JSONObject jSONObject3 = null;
        JSONObject jSONObject4 = null;
        for (int i = 0; i < jSONArray.length(); i++) {
            JSONObject jSONObjectOptJSONObject = jSONArray.optJSONObject(i);
            if (jSONObjectOptJSONObject != null && !jSONObjectOptJSONObject.optString(K_VIN, "").isEmpty()) {
                if (jSONObject4 == null) {
                    jSONObject4 = jSONObjectOptJSONObject;
                }
                if (!str.isEmpty() && str.equals(jSONObjectOptJSONObject.optString(K_VIN))) {
                    jSONObject = jSONObjectOptJSONObject;
                }
                if (jSONObject2 == null && (jSONObjectOptJSONObject.optBoolean("defaultVehicle", false) || jSONObjectOptJSONObject.optBoolean("current", false))) {
                    jSONObject2 = jSONObjectOptJSONObject;
                }
                if (isLynk06(jSONObjectOptJSONObject) && (jSONObject3 == null || jSONObjectOptJSONObject.optLong("createTime", 0L) > jSONObject3.optLong("createTime", 0L))) {
                    jSONObject3 = jSONObjectOptJSONObject;
                }
            }
        }
        return (!z || jSONObject == null) ? jSONObject2 != null ? jSONObject2 : jSONObject3 != null ? jSONObject3 : jSONObject != null ? jSONObject : jSONObject4 : jSONObject;
    }

    static boolean isLynk06(JSONObject jSONObject) {
        return jSONObject.optString("seriesName", "").contains("06") || jSONObject.optString("seriesCodeVs", "").startsWith("BX11");
    }

    public static String vehicleLabel(JSONObject jSONObject) {
        if (jSONObject == null) {
            return "";
        }
        String strTrim = jSONObject.optString("seriesName", "").trim();
        if (strTrim.isEmpty()) {
            strTrim = jSONObject.optString("modelName", "").trim();
        }
        if (strTrim.matches("[0-9]+")) {
            strTrim = "领克" + strTrim;
        }
        String strTrim2 = jSONObject.optString("plateNo", "").trim();
        StringBuilder sb = new StringBuilder();
        if (strTrim.isEmpty()) {
            strTrim = "车辆";
        }
        sb.append(strTrim);
        sb.append(" · ");
        if (strTrim2.isEmpty()) {
            strTrim2 = "未上牌";
        }
        sb.append(strTrim2);
        return sb.toString();
    }

    public static JSONArray cachedVehicles(Context context) {
        try {
            return new JSONArray(KeyVault.preferences(context, PREFS).getString(K_VEHICLES, "[]"));
        } catch (Exception unused) {
            return new JSONArray();
        }
    }

    public static JSONObject currentVehicle(Context context) {
        String str = loadSession(context).vin;
        JSONArray jSONArrayCachedVehicles = cachedVehicles(context);
        for (int i = 0; i < jSONArrayCachedVehicles.length(); i++) {
            JSONObject jSONObjectOptJSONObject = jSONArrayCachedVehicles.optJSONObject(i);
            if (jSONObjectOptJSONObject != null && str.equals(jSONObjectOptJSONObject.optString(K_VIN))) {
                return jSONObjectOptJSONObject;
            }
        }
        return null;
    }

    public static boolean vehiclePicked(Context context) {
        return KeyVault.preferences(context, PREFS).getBoolean(K_VIN_PICKED, false);
    }

    public static Boolean bluetoothKeySupport(Context context, JSONObject jSONObject) {
        JSONObject jSONObject2;
        String strOptString = jSONObject.optString(K_VIN, "");
        if (strOptString.isEmpty()) {
            return null;
        }
        boolean z = false;
        SharedPreferences sharedPreferences = KeyVault.preferences(context, PREFS);
        try {
            jSONObject2 = new JSONObject(sharedPreferences.getString(K_BLE_CAP, "{}"));
        } catch (Exception unused) {
            jSONObject2 = new JSONObject();
        }
        if (jSONObject2.has(strOptString)) {
            return Boolean.valueOf(jSONObject2.optBoolean(strOptString));
        }
        try {
            JSONObject jSONObjectCapabilitiesFor = capabilitiesFor(context, strOptString, jSONObject.optInt("vehicleType", 0));
            if (jSONObjectCapabilitiesFor.length() == 0) {
                return null;
            }
            JSONObject jSONObjectOptJSONObject = jSONObjectCapabilitiesFor.optJSONObject("bluetooth_key");
            if (jSONObjectOptJSONObject != null && jSONObjectOptJSONObject.optBoolean("on", false)) {
                z = true;
            }
            jSONObject2.put(strOptString, z);
            sharedPreferences.edit().putString(K_BLE_CAP, jSONObject2.toString()).apply();
            StringBuilder sb = new StringBuilder();
            sb.append(vehicleLabel(jSONObject));
            sb.append(z ? " 支持" : " 不支持");
            sb.append("手机蓝牙钥匙");
            DebugLog.w("CLOUD", sb.toString());
            return Boolean.valueOf(z);
        } catch (Exception e) {
            DebugLog.w("CLOUD", "读取 " + vehicleLabel(jSONObject) + " 的能力失败: " + e.getMessage());
            return null;
        }
    }

    public static void selectVehicle(Context context, JSONObject jSONObject) {
        saveSession(context, null, null, null, jSONObject.optString(K_VIN, ""), jSONObject.optString("temId", ""), null);
        KeyVault.preferences(context, PREFS).edit().putBoolean(K_VIN_PICKED, true).apply();
        DebugLog.w("CLOUD", "用户选择车辆 " + vehicleLabel(jSONObject));
    }

    public static JSONObject getCapabilities(Context context, String str) throws Exception {
        Session session = loadSession(context);
        if (str == null || str.isEmpty()) str = session.vin;
        int vehicleType = 0;
        try {
            JSONArray vehicles = getVehicles(context);
            for (int i = 0; i < vehicles.length(); i++) {
                JSONObject vehicle = vehicles.optJSONObject(i);
                if (vehicle == null) continue;
                if (str.isEmpty()) str = vehicle.optString(K_VIN);
                if (str.equals(vehicle.optString(K_VIN))) {
                    vehicleType = vehicle.optInt("vehicleType", 0);
                    break;
                }
            }
        } catch (Exception ignored) {
        }
        if (str.isEmpty()) throw new IllegalStateException("缺少 VIN");
        return capabilitiesFor(context, str, vehicleType);
    }

    private static boolean isCarShare20(Context context, String vin) throws Exception {
        synchronized (carShare20Cache) {
            if (carShare20Cache.containsKey(vin)) return carShare20Cache.get(vin);
        }
        JSONObject capabilities = cachedCapabilities(context, vin);
        if (capabilities == null || capabilities.length() == 0) {
            capabilities = getCapabilities(context, vin);
        }
        JSONObject share = capabilities.optJSONObject("car_share");
        String show = share == null ? "" : share.optString("show");
        boolean version2 = "carshare2".equalsIgnoreCase(show) || "carshare2.0".equalsIgnoreCase(show)
                || capabilities.has("remote_control_window_2") || capabilities.has("remote_climate_control_2");
        synchronized (carShare20Cache) {
            carShare20Cache.put(vin, version2);
        }
        return version2;
    }

    public static JSONObject cachedCapabilities(Context context, String vin) {
        if (vin == null || vin.isEmpty()) return null;
        synchronized (capsMemCache) {
            JSONObject cached = capsMemCache.get(vin);
            if (cached != null) return cached;
        }
        try {
            String raw = KeyVault.preferences(context, PREFS).getString("caps_" + vin, "");
            if (raw != null && !raw.isEmpty()) {
                JSONObject parsed = new JSONObject(raw);
                synchronized (capsMemCache) {
                    capsMemCache.put(vin, parsed);
                }
                return parsed;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static JSONObject refreshCapabilities(Context context, String vin) throws Exception {
        if (vin == null || vin.isEmpty()) vin = loadSession(context).vin;
        JSONObject caps = getCapabilities(context, vin);
        if (caps != null && caps.length() > 0 && vin != null && !vin.isEmpty()) {
            synchronized (capsMemCache) {
                capsMemCache.put(vin, caps);
            }
            KeyVault.preferences(context, PREFS).edit().putString("caps_" + vin, caps.toString()).apply();
            JSONObject share = caps.optJSONObject("car_share");
            String show = share == null ? "" : share.optString("show");
            boolean version2 = "carshare2".equalsIgnoreCase(show) || "carshare2.0".equalsIgnoreCase(show)
                    || caps.has("remote_control_window_2") || caps.has("remote_climate_control_2");
            synchronized (carShare20Cache) {
                carShare20Cache.put(vin, version2);
            }
        }
        return caps;
    }

    public static boolean isActionSupported(Context context, String vin, String action) {
        JSONObject caps = cachedCapabilities(context, vin);
        if (caps == null || caps.length() == 0) return true;
        if ("find_light".equals(action) || "find_horn".equals(action) || "find_horn_light".equals(action)) {
            JSONObject hf = caps.optJSONObject("honk_flash");
            if (hf == null) return true;
            if (!hf.optBoolean("on", true)) return false;
            String en = hf.optString("enum", "");
            if (en.isEmpty()) return true;
            if ("find_light".equals(action)) return en.contains("flash");
            if ("find_horn".equals(action)) return en.contains("honk");
            return true;
        }
        if ("roof_open".equals(action)) {
            JSONObject sk = caps.optJSONObject("remote_control_skylight_2");
            return sk != null && sk.optBoolean("on", false);
        }
        if ("roof_close".equals(action)) {
            JSONObject sk = caps.optJSONObject("remote_control_skylight_2");
            if (sk != null) return sk.optBoolean("on", false);
            return anyCapOn(caps, new String[]{"remote_window_close", "remote_control_window", "remote_control_window_2"});
        }
        if ("win_close".equals(action)) {
            return anyCapOn(caps, new String[]{"remote_window_close", "remote_control_window", "remote_control_window_2"});
        }
        if ("win_open".equals(action)) {
            return anyCapOn(caps, new String[]{"remote_window_open", "remote_control_window", "remote_control_window_2"});
        }
        if ("win_ventilate".equals(action)) {
            return anyCapOn(caps, new String[]{"remote_window_ventilate", "remote_control_window", "remote_control_window_2"});
        }
        if (action.startsWith("engine_")) {
            return anyCapOn(caps, new String[]{"remote_control_engine_start", "remote_start_engine"});
        }
        if (action.startsWith("ac_")) {
            return anyCapOn(caps, new String[]{"remote_air_condition_switch", "remote_climate_control_2", "remote_preClimate_control"});
        }
        if (action.startsWith("seat_")) {
            if (action.contains("back-")) {
                JSONObject area = caps.optJSONObject("seatheat_area");
                if (area == null || !area.optString("enum", "").contains("back")) return false;
            }
            return anyCapOn(caps, new String[]{"remote_seat_preheat_switch"});
        }
        if (action.startsWith("air_purge_")) {
            return anyCapOn(caps, new String[]{"remote_open_pm25_purification", "remote_purification", "remote_air_purification"});
        }
        return true;
    }

    private static boolean anyCapOn(JSONObject caps, String[] keys) {
        boolean foundAny = false;
        for (String key : keys) {
            JSONObject cap = caps.optJSONObject(key);
            if (cap != null) {
                foundAny = true;
                if (cap.optBoolean("on", false)) return true;
            }
        }
        return !foundAny;
    }

    static int[] windowCaps(Context context, String str) {
        int i;
        Map<String, int[]> map = winCapsCache;
        synchronized (map) {
            if (map.containsKey(str)) {
                return map.get(str);
            }
            if (System.currentTimeMillis() - winCapsFailedAt < 600000) {
                return null;
            }
            try {
                JSONObject capabilities = getCapabilities(context, str);
                JSONObject jSONObjectOptJSONObject = capabilities.optJSONObject("car_share");
                String strOptString = jSONObjectOptJSONObject == null ? "" : jSONObjectOptJSONObject.optString("show");
                boolean z = "carshare2".equalsIgnoreCase(strOptString) || "carshare2.0".equalsIgnoreCase(strOptString) || capabilities.has("remote_control_window_2");
                JSONObject jSONObjectOptJSONObject2 = capabilities.optJSONObject(z ? "remote_control_window_2" : "remote_window_close");
                int i2 = z ? 2 : 1;
                if (jSONObjectOptJSONObject2 == null) {
                    i = -1;
                } else {
                    i = jSONObjectOptJSONObject2.optBoolean("on") ? 1 : 0;
                }
                int[] iArr = {i2, i};
                StringBuilder sb = new StringBuilder();
                String[] strArr = {"car_share", "remote_window_close", "remote_window_open", "remote_window_ventilate", "remote_control_window", "remote_control_window_2", "remote_control_skylight_2", "window_ventilation", "sunroof_automatic_close"};
                for (int i3 = 0; i3 < 9; i3++) {
                    String str2 = strArr[i3];
                    JSONObject jSONObjectOptJSONObject3 = capabilities.optJSONObject(str2);
                    sb.append(' ');
                    sb.append(str2);
                    sb.append('=');
                    sb.append(jSONObjectOptJSONObject3 == null ? "无" : jSONObjectOptJSONObject3.optBoolean("on") + "/" + jSONObjectOptJSONObject3.optString("show"));
                }
                DebugLog.w("CLOUD", "车窗能力 gen=" + iArr[0] + " closeOk=" + iArr[1] + " |" + ((Object) sb));
                Map<String, int[]> map2 = winCapsCache;
                synchronized (map2) {
                    map2.put(str, iArr);
                }
                return iArr;
            } catch (Exception e) {
                DebugLog.w("CLOUD", "读取车窗能力失败 " + e.getMessage());
                synchronized (winCapsCache) {
                    winCapsFailedAt = System.currentTimeMillis();
                    return null;
                }
            }
        }
    }

    static boolean windowGen2Known(String str) {
        boolean z;
        Map<String, int[]> map = winCapsCache;
        synchronized (map) {
            int[] iArr = map.get(str);
            z = false;
            if (iArr != null && iArr[0] == 2) {
                z = true;
            }
        }
        return z;
    }

    /* JADX WARN: Removed duplicated region for block: B:9:0x0011  */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
    */
    static boolean windowCloseKnownUnsupported(String str) {
        synchronized (winCapsCache) {
            int[] capabilities = winCapsCache.get(str);
            return capabilities != null && capabilities[1] == 0;
        }
    }

    private static JSONObject capabilitiesFor(Context context, String str, int i) throws Exception {
        TreeMap treeMap = new TreeMap();
        treeMap.put("pageSize", "2000");
        treeMap.put("pageIndex", BLE_AUTH_KEY);
        treeMap.put("vehicleType", String.valueOf(i));
        treeMap.put("sortField", "");
        treeMap.put("direction", "");
        JSONObject jSONObjectOptJSONObject = requestWithAutoRefresh(context, "GET", "/geelyTCAccess/tcservices/capability/" + str, treeMap, "", false).optJSONObject("data");
        JSONArray jSONArrayOptJSONArray = jSONObjectOptJSONObject != null ? jSONObjectOptJSONObject.optJSONArray("list") : null;
        JSONObject jSONObject = new JSONObject();
        if (jSONArrayOptJSONArray != null) {
            for (int i2 = 0; i2 < jSONArrayOptJSONArray.length(); i2++) {
                JSONObject jSONObjectOptJSONObject2 = jSONArrayOptJSONArray.optJSONObject(i2);
                if (jSONObjectOptJSONObject2 != null && !jSONObjectOptJSONObject2.optString("functionId").isEmpty()) {
                    jSONObject.put(jSONObjectOptJSONObject2.optString("functionId"), new JSONObject().put("on", jSONObjectOptJSONObject2.optBoolean("valueEnable", false)).put("enum", jSONObjectOptJSONObject2.optString("valueEnum", "")).put("show", jSONObjectOptJSONObject2.optString("showType", "")));
                }
            }
        }
        if (jSONObject.length() > 0 && str != null && !str.isEmpty()) {
            synchronized (capsMemCache) {
                capsMemCache.put(str, jSONObject);
            }
            KeyVault.preferences(context, PREFS).edit().putString("caps_" + str, jSONObject.toString()).apply();
        }
        return jSONObject;
    }

    private static JSONObject activeStatus(Context context, String str, String str2) throws Exception {
        TreeMap treeMap = new TreeMap();
        treeMap.put(K_VIN, str);
        treeMap.put("temId", str2);
        return new JSONObject(aesCbcDecryptHex(requestWithAutoRefresh(context, "GET", "/api/digitalkey-manager-15/v1/activeStatus", treeMap, "", true).optString("data", ""), deriveAesKey(loadSession(context).token), AES_IV));
    }

    public static FetchedKey fetchDigitalKey(Context context, String str, String str2) throws Exception {
        Session sessionLoadSession = loadSession(context);
        String str3 = (str == null || str.isEmpty()) ? sessionLoadSession.vin : str;
        String str4 = (str2 == null || str2.isEmpty()) ? sessionLoadSession.temId : str2;
        if (str == null || str.isEmpty()) {
            try {
                getVehicles(context);
                Session sessionLoadSession2 = loadSession(context);
                str3 = sessionLoadSession2.vin;
                if (str2 == null || str2.isEmpty()) {
                    str4 = sessionLoadSession2.temId;
                }
            } catch (Exception e) {
                DebugLog.w("KEY", "读取车辆列表失败，沿用已保存的车辆: " + e.getMessage());
            }
            if (needsVehiclePick(context)) {
                throw new IllegalStateException("这个账号下有 " + cachedVehicles(context).length() + " 台车，请先到「设置 → 当前车辆」选你要用的那台，再获取钥匙。");
            }
            JSONObject jSONObjectCurrentVehicle = currentVehicle(context);
            if (jSONObjectCurrentVehicle != null && Boolean.FALSE.equals(bluetoothKeySupport(context, jSONObjectCurrentVehicle))) {
                StringBuilder sb = new StringBuilder("「");
                sb.append(vehicleLabel(jSONObjectCurrentVehicle));
                sb.append("」不支持手机蓝牙钥匙（领克云端的车辆功能里没有这一项）。");
                sb.append(cachedVehicles(context).length() > 1 ? "如果你要用的是账号下另一台车，请到「设置 → 当前车辆」换过去。" : "");
                throw new IllegalStateException(sb.toString());
            }
        }
        if (str3.isEmpty() || str4.isEmpty()) {
            getVehicles(context);
            Session sessionLoadSession3 = loadSession(context);
            if (str3.isEmpty()) {
                str3 = sessionLoadSession3.vin;
            }
            if (str4.isEmpty()) {
                str4 = sessionLoadSession3.temId;
            }
        }
        if (str3.isEmpty() || str4.isEmpty()) {
            throw new IllegalStateException("未找到车辆 VIN 或 temId");
        }
        JSONObject jSONObjectActiveStatus = activeStatus(context, str3, str4);
        String strOptString = jSONObjectActiveStatus.optString("digitalKeyId", "");
        if (strOptString.isEmpty()) {
            DebugLog.w("KEY", "activeStatus 返回 " + scrubJson(jSONObjectActiveStatus, null));
            throw new IllegalStateException("这个账号的蓝牙钥匙还没开通 (activeStatus=" + jSONObjectActiveStatus.optString("activeStatus", "?") + ")。请先在领克官方 App 里打开一次蓝牙钥匙，在车旁用它解锁一次，再回来点获取。（被车主授权的家人账号可能取不到，请用车主账号登录试试）");
        }
        JSONObject jSONObject = new JSONObject(aesCbcDecryptHex(requestWithAutoRefresh(context, "GET", "/api/digitalkey-manager-15/v1/digitalkey/" + strOptString, null, "", true).optString("data", ""), deriveAesKey(loadSession(context).token), AES_IV));
        FetchedKey fetchedKey = new FetchedKey();
        fetchedKey.dkId = strOptString;
        fetchedKey.vin = jSONObject.optString(K_VIN, str3);
        fetchedKey.mobileId = jSONObject.optString("phoneId", jSONObject.optString("mobileId", ""));
        fetchedKey.txKey = jSONObject.optString("communicateKey", jSONObject.optString("communicationKey", ""));
        fetchedKey.idKey = jSONObject.optString("identityKey", "");
        String strOptString2 = jSONObject.optString("digitalKey", "");
        if (!strOptString2.isEmpty()) {
            fetchedKey.dkHex = toHex(Base64.decode(strOptString2, 0));
        }
        return fetchedKey;
    }

    private static float num(String str) {
        try {
            return Float.parseFloat(str.trim());
        } catch (Exception unused) {
            return Float.NaN;
        }
    }

    static LinkedHashMap<String, String> issuesOf(VehicleStatus vehicleStatus) {
        String str;
        LinkedHashMap<String, String> linkedHashMap = new LinkedHashMap<>();
        boolean zEquals = "engine_running".equals(vehicleStatus.engineStatus);
        float fNum = num(vehicleStatus.batteryVoltage);
        if (!Float.isNaN(fNum)) {
            if (fNum < 11.8f) {
                linkedHashMap.put("batt", "蓄电池电压低 " + vehicleStatus.batteryVoltage + "V");
            } else if (!zEquals && fNum < 12.2f) {
                linkedHashMap.put("batt", "蓄电池偏低 " + vehicleStatus.batteryVoltage + "V");
            }
        }
        float fNum2 = num(vehicleStatus.distanceToEmpty);
        float fNum3 = num(vehicleStatus.fuelLevel);
        float fNum4 = num(vehicleStatus.fuelLevelPct);
        if ((!Float.isNaN(fNum2) && fNum2 <= 50.0f) || ((!Float.isNaN(fNum4) && fNum4 <= 12.0f) || (Float.isNaN(fNum4) && !Float.isNaN(fNum3) && fNum3 <= 6.0f))) {
            StringBuilder sb = new StringBuilder("油量低");
            if (Float.isNaN(fNum2)) {
                str = "";
            } else {
                str = "，续航 " + Math.round(fNum2) + " km";
            }
            sb.append(str);
            String string = sb.toString();
            linkedHashMap.put("range", string);
            linkedHashMap.put("fuel", string);
        }
        if (vehicleStatus.tyreWarning) {
            linkedHashMap.put("tyre", "胎压异常");
        }
        if (vehicleStatus.anyDoorOpen) {
            linkedHashMap.put("doors", "车门未关");
        } else if (vehicleStatus.hasDoorLockStatus && !vehicleStatus.allDoorsLocked && !zEquals) {
            linkedHashMap.put("doors", "车门未锁");
        }
        if (vehicleStatus.trunkOpen) {
            linkedHashMap.put("trunk", "尾门未关");
        }
        if (vehicleStatus.hoodOpen) {
            linkedHashMap.put("hood", "机盖未关");
        }
        if (vehicleStatus.winState > 0 && !zEquals) {
            linkedHashMap.put("win", vehicleStatus.sunroofOpen ? "天窗未关" : "车窗未关");
        }
        float fNum5 = num(vehicleStatus.distanceToService);
        if (!vehicleStatus.serviceWarning.isEmpty() && !"0".equals(vehicleStatus.serviceWarning)) {
            linkedHashMap.put("svc", "需要保养");
        } else if (!Float.isNaN(fNum5) && fNum5 <= 500.0f) {
            linkedHashMap.put("svc", "快到保养 (" + Math.round(fNum5) + " km)");
        }
        if ("1".equals(vehicleStatus.engineOilPressure)) {
            linkedHashMap.put("oil", "机油压力报警");
        } else if ("1".equals(vehicleStatus.engineOilLevel) || "2".equals(vehicleStatus.engineOilLevel)
                || "3".equals(vehicleStatus.engineOilLevel) || "4".equals(vehicleStatus.engineOilLevel)) {
            linkedHashMap.put("oil", "机油液位异常");
        }
        float fNum6 = num(vehicleStatus.coolantTemp);
        if (!Float.isNaN(fNum6) && fNum6 >= 110.0f) {
            linkedHashMap.put("coolant", "水温过高 " + vehicleStatus.coolantTemp + "°C");
        }
        return linkedHashMap;
    }

    private static String decodeExtTemp(String str) {
        if (str != null) {
            try {
                if (!str.isEmpty() && !"null".equals(str)) {
                    double d = Double.parseDouble(str);
                    if (d == Math.floor(d)) {
                        d = (d * 0.5d) - 40.0d;
                    }
                    return String.valueOf(Math.round(d * 10.0d) / 10.0d);
                }
            } catch (Exception unused) {
            }
        }
        return "";
    }

    private static int level03(String str) {
        try {
            int i = Integer.parseInt(str.trim());
            if (i < 0 || i > 3) {
                return -1;
            }
            return i;
        } catch (Exception unused) {
            return -1;
        }
    }

    private static String saneTemp(String str, double d, double d2) {
        if (str != null) {
            try {
                if (!str.isEmpty() && !"null".equals(str)) {
                    double d3 = Double.parseDouble(str);
                    if (!Double.isNaN(d3) && d3 >= d && d3 <= d2) {
                        return cleanNumber(str);
                    }
                }
            } catch (Exception unused) {
            }
        }
        return "";
    }

    /* JADX WARN: Removed duplicated region for block: B:153:0x03bd  */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
    */
    public static VehicleStatus getVehicleStatus(Context context, String str) throws Exception {
        JSONObject jSONObject;
        int iRound;
        int i;
        int iRound2;
        Session sessionLoadSession = loadSession(context);
        String str2 = (str == null || str.isEmpty()) ? sessionLoadSession.vin : str;
        if (str2.isEmpty() || sessionLoadSession.userId.isEmpty()) {
            getVehicles(context);
            sessionLoadSession = loadSession(context);
            if (str2.isEmpty()) {
                str2 = sessionLoadSession.vin;
            }
        }
        if (str2.isEmpty() || sessionLoadSession.userId.isEmpty()) {
            throw new IllegalStateException("缺少 VIN 或 userId");
        }
        TreeMap treeMap = new TreeMap();
        treeMap.put("latest", "false");
        treeMap.put("target", "more,basic");
        treeMap.put("userId", sessionLoadSession.userId);
        JSONObject jSONObjectOptJSONObject = requestWithAutoRefresh(context, "GET", "/remote-control/vehicle/status/" + str2, treeMap, "", false).optJSONObject("data");
        JSONObject jSONObjectOptJSONObject2 = jSONObjectOptJSONObject != null ? jSONObjectOptJSONObject.optJSONObject("vehicleStatus") : null;
        if (jSONObjectOptJSONObject2 == null) {
            throw new IllegalStateException("未返回 vehicleStatus");
        }
        VehicleStatus vehicleStatus = new VehicleStatus();
        vehicleStatus.vin = str2;
        windowCaps(context, str2);
        JSONObject jSONObjectOptJSONObject3 = jSONObjectOptJSONObject2.optJSONObject("basicVehicleStatus");
        if (jSONObjectOptJSONObject3 != null) {
            vehicleStatus.engineStatus = jSONObjectOptJSONObject3.optString("engineStatus", "");
            vehicleStatus.distanceToEmpty = jSONObjectOptJSONObject3.optString("distanceToEmpty", "");
            vehicleStatus.speed = jSONObjectOptJSONObject3.optString("speed", "");
            JSONObject jSONObjectOptJSONObject4 = jSONObjectOptJSONObject3.optJSONObject("position");
            if (jSONObjectOptJSONObject4 != null) {
                try {
                    vehicleStatus.lat = Double.parseDouble(jSONObjectOptJSONObject4.optString("latitude", "0")) / 3600000.0d;
                    vehicleStatus.lon = Double.parseDouble(jSONObjectOptJSONObject4.optString("longitude", "0")) / 3600000.0d;
                    vehicleStatus.marsCoords = jSONObjectOptJSONObject4.optBoolean("marsCoordinates", false);
                    vehicleStatus.posTrusted = !"false".equalsIgnoreCase(jSONObjectOptJSONObject4.optString("posCanBeTrusted", "true"));
                } catch (Exception unused) {
                }
                vehicleStatus.posTime = jSONObjectOptJSONObject3.optString("updateTime", jSONObjectOptJSONObject2.optString("updateTime", ""));
            }
        }
        JSONObject jSONObjectOptJSONObject5 = jSONObjectOptJSONObject2.optJSONObject("theftNotification");
        String strOptString = jSONObjectOptJSONObject5 != null ? jSONObjectOptJSONObject5.optString("activated", "") : "";
        JSONObject jSONObjectOptJSONObject6 = jSONObjectOptJSONObject2.optJSONObject("additionalVehicleStatus");
        if (jSONObjectOptJSONObject6 != null) {
            JSONObject jSONObjectOptJSONObject7 = jSONObjectOptJSONObject6.optJSONObject("maintenanceStatus");
            if (jSONObjectOptJSONObject7 != null) {
                vehicleStatus.odometer = jSONObjectOptJSONObject7.optString("odometer", "");
                vehicleStatus.distanceToService = jSONObjectOptJSONObject7.optString("distanceToService", "");
                vehicleStatus.daysToService = jSONObjectOptJSONObject7.optString("daysToService", "");
                vehicleStatus.brakeFluidStatus = jSONObjectOptJSONObject7.optString("brakeFluidLevelStatus", "");
                vehicleStatus.washerFluidStatus = jSONObjectOptJSONObject7.optString("washerFluidLevelStatus", "");
                vehicleStatus.tyreFL = formatKpa(jSONObjectOptJSONObject7.optString("tyreStatusDriver", ""));
                vehicleStatus.tyreFR = formatKpa(jSONObjectOptJSONObject7.optString("tyreStatusPassenger", ""));
                vehicleStatus.tyreRL = formatKpa(jSONObjectOptJSONObject7.optString("tyreStatusDriverRear", ""));
                vehicleStatus.tyreRR = formatKpa(jSONObjectOptJSONObject7.optString("tyreStatusPassengerRear", ""));
                String[] tyreTempKeys = {"tyreTempDriver", "tyreTempPassenger", "tyreTempDriverRear", "tyreTempPassengerRear"};
                String[] tyreWarningKeys = {"tyrePreWarningDriver", "tyrePreWarningPassenger", "tyrePreWarningDriverRear", "tyrePreWarningPassengerRear"};
                for (int tyreIndex = 0; tyreIndex < 4; tyreIndex++) {
                    vehicleStatus.tyreTemp[tyreIndex] = cleanNumber(jSONObjectOptJSONObject7.optString(tyreTempKeys[tyreIndex], ""));
                    String warning = jSONObjectOptJSONObject7.optString(tyreWarningKeys[tyreIndex], "");
                    vehicleStatus.tyreState[tyreIndex] = warning.matches("[0-9]+") ? Integer.parseInt(warning) : -1;
                    vehicleStatus.tyreWarn[tyreIndex] = vehicleStatus.tyreState[tyreIndex] > 0 && vehicleStatus.tyreState[tyreIndex] != 3 && vehicleStatus.tyreState[tyreIndex] != 7;
                }
                vehicleStatus.tyreWarning = vehicleStatus.tyreWarn[0] || vehicleStatus.tyreWarn[1] || vehicleStatus.tyreWarn[2] || vehicleStatus.tyreWarn[3];
                JSONObject jSONObjectOptJSONObject8 = jSONObjectOptJSONObject7.optJSONObject("mainBatteryStatus");
                if (jSONObjectOptJSONObject8 != null) {
                    vehicleStatus.batteryVoltage = cleanNumber(jSONObjectOptJSONObject8.optString("voltage", ""));
                    vehicleStatus.batteryChargeLevel = cleanNumber(jSONObjectOptJSONObject8.optString("chargeLevel", ""));
                    vehicleStatus.batteryState = jSONObjectOptJSONObject8.optString("stateOfCharge", "");
                    vehicleStatus.batteryHealth = jSONObjectOptJSONObject8.optString("stateOfHealth", "");
                }
                vehicleStatus.serviceWarning = jSONObjectOptJSONObject7.optString("serviceWarningStatus", "");
            }
            JSONObject jSONObjectOptJSONObject9 = jSONObjectOptJSONObject6.optJSONObject("runningStatus");
            if (jSONObjectOptJSONObject9 != null) {
                vehicleStatus.fuelLevel = jSONObjectOptJSONObject9.optString("fuelLevel", "");
                vehicleStatus.fuelLevelPct = jSONObjectOptJSONObject9.optString("fuelLevelPct", "");
                vehicleStatus.avgSpeed = jSONObjectOptJSONObject9.optString("avgSpeed", "");
                vehicleStatus.avgFuel = jSONObjectOptJSONObject9.optString("aveFuelConsumption", "");
                vehicleStatus.coolantTemp = jSONObjectOptJSONObject9.optString("engineCoolantTemperature", "");
                vehicleStatus.engineOilLevel = jSONObjectOptJSONObject9.optString("engineOilLevelStatus", "");
                vehicleStatus.engineOilPressure = jSONObjectOptJSONObject9.optString("engineOilPressureWarning", "");
                vehicleStatus.engineOilTemp = saneTemp(jSONObjectOptJSONObject9.optString("engineOilTemperature", ""), -40.0d, 250.0d);
                vehicleStatus.engineCoolantLevel = jSONObjectOptJSONObject9.optString("engineCoolantLevelStatus", "");
            }
            JSONObject jSONObjectOptJSONObject10 = jSONObjectOptJSONObject6.optJSONObject("electricVehicleStatus");
            if (jSONObjectOptJSONObject10 != null) {
                vehicleStatus.chargeLevel = cleanNumber(jSONObjectOptJSONObject10.optString("chargeLevel", ""));
                vehicleStatus.electricRange = cleanNumber(jSONObjectOptJSONObject10.optString("distanceToEmptyOnBatteryOnly", ""));
                vehicleStatus.hasElectric = (vehicleStatus.chargeLevel.isEmpty() && vehicleStatus.electricRange.isEmpty()) ? false : true;
                vehicleStatus.charging = jSONObjectOptJSONObject10.optBoolean("isCharging", false) || "true".equals(jSONObjectOptJSONObject10.optString("isCharging"));
                vehicleStatus.plugged = vehicleStatus.charging || jSONObjectOptJSONObject10.optBoolean("isPluggedIn", false) || BLE_AUTH_KEY.equals(jSONObjectOptJSONObject10.optString("bmshChgConnState")) || nonZero(jSONObjectOptJSONObject10.optString("statusOfChargerConnection"));
                if (vehicleStatus.charging) {
                    try {
                        int iRound3 = Math.round(Float.parseFloat(jSONObjectOptJSONObject10.optString("timeToFullyCharged", "")));
                        if (iRound3 > 0 && iRound3 < 1440) {
                            vehicleStatus.chargeMinutes = iRound3;
                        }
                    } catch (Exception unused2) {
                    }
                }
            }
            JSONObject jSONObjectOptJSONObject11 = jSONObjectOptJSONObject6.optJSONObject("climateStatus");
            if (jSONObjectOptJSONObject11 != null) {
                vehicleStatus.interiorTemp = jSONObjectOptJSONObject11.optBoolean("interiorTempValidity", true) ? saneTemp(jSONObjectOptJSONObject11.optString("interiorTemp", ""), -39.5d, 85.0d) : "";
                vehicleStatus.exteriorTemp = jSONObjectOptJSONObject11.optBoolean("exteriorTempValidity", true) ? saneTemp(decodeExtTemp(jSONObjectOptJSONObject11.optString("exteriorTemp", "")), -39.5d, 60.0d) : "";
                StringBuilder sb = new StringBuilder();
                String[] strArr = {"主驾", "副驾", "左后", "右后"};
                String[] strArr2 = {"Driver", "Passenger", "DriverRear", "PassengerRear"};
                int i2 = 0;
                int i3 = 0;
                boolean z = false;
                boolean z2 = false;
                for (int i4 = 4; i2 < i4; i4 = 4) {
                    String str3 = strArr2[i2];
                    int i5 = i3 + 1;
                    String str4 = strArr[i3];
                    String[] strArr3 = strArr;
                    String[] strArr4 = strArr2;
                    String strOptString2 = jSONObjectOptJSONObject11.optString("winStatus" + str3, "");
                    JSONObject jSONObject2 = jSONObjectOptJSONObject5;
                    String strOptString3 = jSONObjectOptJSONObject11.optString("winPos" + str3, "");
                    try {
                        iRound2 = Math.round(Float.parseFloat(strOptString3));
                    } catch (Exception unused3) {
                        iRound2 = 0;
                    }
                    if (iRound2 <= 100 && (!strOptString2.isEmpty() || !strOptString3.isEmpty())) {
                        boolean z3 = "0".equals(strOptString2) || BLE_AUTH_KEY.equals(strOptString2) || iRound2 > 0;
                        vehicleStatus.winPos[i3] = z3 ? 100 : 0;
                        if (z3) {
                            sb.append(sb.length() > 0 ? " · " : "");
                            sb.append(str4);
                            z = true;
                        }
                        z2 = true;
                    }
                    i2++;
                    i3 = i5;
                    strArr = strArr3;
                    strArr2 = strArr4;
                    jSONObjectOptJSONObject5 = jSONObject2;
                }
                jSONObject = jSONObjectOptJSONObject5;
                try {
                    iRound = Math.round(Float.parseFloat(jSONObjectOptJSONObject11.optString("sunroofPos", "0")));
                } catch (Exception unused4) {
                    iRound = 0;
                }
                String strOptString4 = jSONObjectOptJSONObject11.optString("sunroofOpenStatus", "");
                vehicleStatus.sunroofStatus = strOptString4;
                vehicleStatus.sunroofOpen = iRound > 0 || "2".equals(strOptString4);
                if (z2) {
                    if (!vehicleStatus.sunroofOpen) {
                        if (z) {
                            i = BLE_AUTH_KEY.equals(jSONObjectOptJSONObject11.optString("ventilateStatus", "")) ? 1 : 2;
                        } else {
                            i = 0;
                        }
                        vehicleStatus.winState = i;
                    }
                }
                vehicleStatus.winDetail = sb.toString();
                vehicleStatus.seatHeatDrv = level03(jSONObjectOptJSONObject11.optString("drvHeatSts", ""));
                vehicleStatus.seatHeatPass = level03(jSONObjectOptJSONObject11.optString("passHeatingSts", ""));
                vehicleStatus.seatHeatRearLeft = level03(jSONObjectOptJSONObject11.optString("rlHeatingSts", ""));
                vehicleStatus.seatHeatRearRight = level03(jSONObjectOptJSONObject11.optString("rrHeatingSts", ""));
                vehicleStatus.preClimateKnown = jSONObjectOptJSONObject11.has("preClimateActive");
                vehicleStatus.preClimateActive = jSONObjectOptJSONObject11.optBoolean("preClimateActive", false);
            } else {
                jSONObject = jSONObjectOptJSONObject5;
            }
            JSONObject jSONObjectOptJSONObject12 = jSONObjectOptJSONObject6.optJSONObject("drivingSafetyStatus");
            if (jSONObjectOptJSONObject12 != null) {
                String lockDriver = jSONObjectOptJSONObject12.optString("doorLockStatusDriver");
                String lockPassenger = jSONObjectOptJSONObject12.optString("doorLockStatusPassenger");
                String lockDriverRear = jSONObjectOptJSONObject12.optString("doorLockStatusDriverRear");
                String lockPassengerRear = jSONObjectOptJSONObject12.optString("doorLockStatusPassengerRear");
                vehicleStatus.hasDoorLockStatus = isBinaryState(lockDriver) && isBinaryState(lockPassenger)
                        && isBinaryState(lockDriverRear) && isBinaryState(lockPassengerRear);
                vehicleStatus.allDoorsLocked = vehicleStatus.hasDoorLockStatus
                        && BLE_AUTH_KEY.equals(lockDriver) && BLE_AUTH_KEY.equals(lockPassenger)
                        && BLE_AUTH_KEY.equals(lockDriverRear) && BLE_AUTH_KEY.equals(lockPassengerRear);
                String[] lockStates = {lockDriver, lockPassenger, lockDriverRear, lockPassengerRear};
                for (int doorIndex = 0; doorIndex < 4; doorIndex++) vehicleStatus.doorLockState[doorIndex] = binaryState(lockStates[doorIndex]);
                String[] openKeys = {"doorOpenStatusDriver", "doorOpenStatusPassenger", "doorOpenStatusDriverRear", "doorOpenStatusPassengerRear"};
                for (int doorIndex = 0; doorIndex < 4; doorIndex++) {
                    vehicleStatus.doorOpenState[doorIndex] = binaryState(jSONObjectOptJSONObject12.optString(openKeys[doorIndex], ""));
                    vehicleStatus.doorOpen[doorIndex] = vehicleStatus.doorOpenState[doorIndex] == 1;
                }
                vehicleStatus.trunkState = binaryState(jSONObjectOptJSONObject12.optString("trunkOpenStatus", ""));
                vehicleStatus.hoodState = binaryState(jSONObjectOptJSONObject12.optString("engineHoodOpenStatus", ""));
                vehicleStatus.trunkOpen = vehicleStatus.trunkState == 1;
                vehicleStatus.hoodOpen = vehicleStatus.hoodState == 1;
                vehicleStatus.anyDoorOpen = vehicleStatus.doorOpen[0] || vehicleStatus.doorOpen[1] || vehicleStatus.doorOpen[2] || vehicleStatus.doorOpen[3];
                String strOptString5 = jSONObjectOptJSONObject12.optString("vehicleAlarm", "");
                StringBuilder sb2 = new StringBuilder("vehicleAlarm=");
                sb2.append(strOptString5);
                sb2.append(" theft.activated=");
                sb2.append(strOptString);
                sb2.append(" theft.time=");
                sb2.append(jSONObject != null ? jSONObject.optString("time", "") : "");
                String string = sb2.toString();
                if (!string.equals(lastAlarmRaw)) {
                    lastAlarmRaw = string;
                    DebugLog.w("CLOUD", "报警字段(仅记录) " + string);
                }
                vehicleStatus.alarmActive = false;
            }
        }
        vehicleStatus.statusTime = jSONObjectOptJSONObject2.optString("updateTime", "");
        vehicleStatus.issues = issuesOf(vehicleStatus);
        vehicleStatus.abnormalAlert = TextUtils.join(" ", new LinkedHashSet(vehicleStatus.issues.values()));
        StringBuilder sb3 = new StringBuilder();
        if (!vehicleStatus.distanceToEmpty.isEmpty()) {
            sb3.append("续航 ");
            sb3.append(vehicleStatus.distanceToEmpty);
            sb3.append(" km");
        }
        if (!vehicleStatus.fuelLevel.isEmpty()) {
            sb3.append(" · 油量 ");
            sb3.append(vehicleStatus.fuelLevel);
            sb3.append(" L");
        }
        if (!vehicleStatus.odometer.isEmpty()) {
            sb3.append(" · 里程 ");
            sb3.append(vehicleStatus.odometer);
            sb3.append(" km");
        }
        if (!vehicleStatus.interiorTemp.isEmpty()) {
            sb3.append("\n车内 ");
            sb3.append(vehicleStatus.interiorTemp);
            sb3.append("°C");
        }
        if (!vehicleStatus.batteryVoltage.isEmpty()) {
            sb3.append(" · 电瓶 ");
            sb3.append(vehicleStatus.batteryVoltage);
            sb3.append("V");
        }
        sb3.append(vehicleStatus.hasDoorLockStatus ? vehicleStatus.allDoorsLocked ? " · 已落锁" : " · 未全锁" : " · 锁止状态未知");
        if (vehicleStatus.anyDoorOpen || vehicleStatus.trunkOpen) {
            sb3.append("(未关好)");
        }
        if (!vehicleStatus.tyreFL.isEmpty()) {
            sb3.append("\n胎压 ");
            sb3.append(vehicleStatus.tyreFL);
            sb3.append(" / ");
            sb3.append(vehicleStatus.tyreFR);
            sb3.append(" / ");
            sb3.append(vehicleStatus.tyreRL);
            sb3.append(" / ");
            sb3.append(vehicleStatus.tyreRR);
            sb3.append(" kPa");
        }
        vehicleStatus.summaryText = sb3.toString();
        return vehicleStatus;
    }

    private static JSONObject sendRemoteControl(Context context, String str, String str2, String pin) throws Exception {
        Session sessionLoadSession = loadSession(context);
        if (str == null || str.isEmpty()) {
            str = sessionLoadSession.vin;
        }
        if (str.isEmpty() || sessionLoadSession.userId.isEmpty()) {
            getVehicles(context);
            sessionLoadSession = loadSession(context);
            if (str.isEmpty()) {
                str = sessionLoadSession.vin;
            }
        }
        if (str.isEmpty() || sessionLoadSession.userId.isEmpty()) {
            throw new IllegalStateException("缺少 VIN 或 userId");
        }
        boolean v2 = isCarShare20(context, str);
        String prevSession = null;
        String probeService = serviceHintFor(v2, str2);
        if (!v2 && probeService != null) {
            synchronized (lastCmdSessions) {
                prevSession = lastCmdSessions.get(str + ":" + probeService);
            }
        }
        JSONObject jSONObject = RemoteCommands.create(v2, str2, sessionLoadSession.userId, System.currentTimeMillis(), pin, prevSession);
        String serviceId = jSONObject.optString("serviceId");
        DebugLog.w("CLOUD", "控车 " + str2 + " -> " + serviceId + " " + jSONObject.optString("command") + " " + jSONObject.optJSONArray("serviceParameters"));
        JSONObject resp = requestWithAutoRefresh(context, "PUT", "/remote-control/vehicle/telematics/" + str, null, jSONObject.toString(), false);
        JSONObject data = resp.optJSONObject("data");
        String returnedSession = data == null ? "" : data.optString("sessionId", "");
        if (!returnedSession.isEmpty() && !serviceId.isEmpty()) {
            synchronized (lastCmdSessions) {
                if ("start".equals(jSONObject.optString("command"))) {
                    lastCmdSessions.put(str + ":" + serviceId, returnedSession);
                } else {
                    lastCmdSessions.remove(str + ":" + serviceId);
                }
            }
        }
        return resp;
    }

    private static String serviceHintFor(boolean v2, String action) {
        if ("engine_stop".equals(action)) return "RES";
        if ("ac_stop".equals(action)) return v2 ? "RCE_2" : "RCE";
        if ("air_purge_stop".equals(action)) return v2 ? "RCC_2" : "RPC";
        if ("win_close".equals(action) || "roof_close".equals(action)) return v2 ? "RWS_2" : "RWS";
        if ("seat_stop_all".equals(action) || (action.startsWith("seat_") && action.endsWith("_0"))) return v2 ? "RCE_2" : "RSH";
        return null;
    }

    public static JSONObject control(Context context, String action, String pin) throws Exception {
        Session session = loadSession(context);
        if (session.vin.isEmpty()) getVehicles(context);
        session = loadSession(context);
        if (session.vin.isEmpty()) throw new IllegalStateException("请先选择车辆");
        if (!isActionSupported(context, session.vin, action)) {
            throw new IllegalStateException("当前车型不支持此项远程控制");
        }
        VehicleStatus status = getVehicleStatus(context, session.vin);
        if (!status.speed.isEmpty() && num(status.speed) > 0) {
            throw new IllegalStateException("车辆行驶中，禁止远程操作");
        }
        return sendRemoteControl(context, session.vin, action, pin);
    }

    public static JSONArray commandFeedback(Context context, String sessionId) throws Exception {
        if (sessionId == null || !sessionId.matches("[A-Za-z0-9_-]{1,128}")) {
            throw new IllegalArgumentException("无效的车控会话编号");
        }
        Session session = loadSession(context);
        TreeMap<String, String> query = new TreeMap<>();
        query.put("sessionIds", sessionId);
        JSONObject data = requestWithAutoRefresh(context, "GET", "/push-platform/cache/message/" + session.vin,
                query, "", false).optJSONObject("data");
        return data == null ? new JSONArray() : data.optJSONArray("list") == null ? new JSONArray() : data.optJSONArray("list");
    }

    private static boolean isBinaryState(String value) {
        return "0".equals(value) || "1".equals(value);
    }

    private static int binaryState(String value) {
        return isBinaryState(value) ? Integer.parseInt(value) : -1;
    }

    static String batteryState(VehicleStatus status) {
        if ("1".equals(status.batteryState)) return "车辆上报低压报警";
        if ("0".equals(status.batteryState)) return "车辆未上报低压报警";
        return status.batteryVoltage.isEmpty() ? "车辆未上报电瓶数据" : "车辆未上报电瓶报警状态";
    }

    static String tyreState(int state) {
        switch (state) {
            case 0: return "正常";
            case 1: return "胎压低";
            case 2: return "胎压严重偏低";
            case 4: return "胎压高";
            case 5: return "胎压严重偏高";
            case 3:
            case 7: return "未知";
            default: return state < 0 ? "未上报" : "状态码 " + state;
        }
    }

    public static TripLog.Page getTripLogs(Context context, int page) throws Exception {
        if (page < 1 || page > 200) throw new IllegalArgumentException("行程页码无效");
        Session session = loadSession(context);
        if (session.vin.isEmpty() || session.userId.isEmpty()) getVehicles(context);
        session = loadSession(context);
        if (session.vin.isEmpty() || session.userId.isEmpty()) throw new IllegalStateException("请先登录并选择车辆");
        if (needsVehiclePick(context)) throw new IllegalStateException("请先选择当前车辆");
        long end = System.currentTimeMillis();
        String day = new java.text.SimpleDateFormat("yyyy/MM/dd", java.util.Locale.getDefault()).format(new java.util.Date(end));
        String startDay = new java.text.SimpleDateFormat("yyyy/MM/dd", java.util.Locale.getDefault()).format(new java.util.Date(end - 30L * 24 * 60 * 60 * 1000));
        TreeMap<String, String> query = new TreeMap<>();
        query.put("startTime", startDay + " 00:00:00");
        query.put("endTime", day + " 23:59:59");
        query.put("pageSize", "5");
        query.put("pageIndex", String.valueOf(page));
        query.put("direction", "desc");
        query.put("sortField", "startTime");
        query.put("userId", session.userId);
        JSONObject data = requestWithAutoRefresh(context, "GET",
                "/vehicle-history-service/journal-service/vehicle/status/journalLog/" + session.vin,
                query, "", false).optJSONObject("data");
        if (data == null) throw new IllegalStateException("官方接口未返回行程数据");
        return TripLog.parse(data, page, 5);
    }

    static String oilLevel(String state) {
        switch (state) {
            case "0": return "正常";
            case "1": return "偏低";
            case "2": return "严重偏低";
            case "3": return "偏高";
            case "4": return "严重偏高";
            case "7": return "未知";
            default: return state.isEmpty() ? "未上报" : "状态码 " + state;
        }
    }

    static String fluidState(String state, boolean brake) {
        if (state.isEmpty()) return "未上报";
        if ("0".equals(state)) return "正常";
        if ("1".equals(state)) return "液位低";
        if (brake && "2".equals(state)) return "液位严重偏低";
        if (brake && "3".equals(state)) return "液位高";
        return "状态码 " + state;
    }

    private static JSONObject requestWithAutoRefresh(Context context, String str, String str2, TreeMap<String, String> treeMap, String str3, boolean z) throws Exception {
        Session sessionLoadSession = loadSession(context);
        String deviceIdentifier = getDeviceIdentifier(context);
        String strRequestRaw = requestRaw(deviceIdentifier, str, str2, treeMap, str3, sessionLoadSession.token, z);
        JSONObject jSONObject = new JSONObject(strRequestRaw);
        if ("1402".equals(jSONObject.optString("code")) && refreshSession(context)) {
            strRequestRaw = requestRaw(deviceIdentifier, str, str2, treeMap, str3, loadSession(context).token, z);
            jSONObject = new JSONObject(strRequestRaw);
        }
        logCloudResponse(str, str2, jSONObject);
        if (!isOk(jSONObject)) {
            if ("1408".equals(jSONObject.optString("code"))) {
                setKickedOut(context, true);
            }
            throw new IllegalStateException(extractMsg(jSONObject, strRequestRaw));
        }
        setKickedOut(context, false);
        return jSONObject;
    }

    private static Object scrubJson(Object obj, String str) throws Exception {
        if (obj instanceof JSONObject) {
            JSONObject jSONObject = (JSONObject) obj;
            JSONObject jSONObject2 = new JSONObject();
            Iterator<String> itKeys = jSONObject.keys();
            while (itKeys.hasNext()) {
                String next = itKeys.next();
                jSONObject2.put(next, scrubJson(jSONObject.get(next), next));
            }
            return jSONObject2;
        }
        if (obj instanceof JSONArray) {
            JSONArray jSONArray = (JSONArray) obj;
            JSONArray jSONArray2 = new JSONArray();
            for (int i = 0; i < jSONArray.length(); i++) {
                jSONArray2.put(scrubJson(jSONArray.get(i), str));
            }
            return jSONArray2;
        }
        if (str != null && SENSITIVE_KEY.matcher(str).matches() && obj != JSONObject.NULL && !(obj instanceof Boolean)) {
            String strValueOf = String.valueOf(obj);
            if (strValueOf.isEmpty()) {
                return "";
            }
            return "***(" + strValueOf.length() + ")";
        }
        if (!(obj instanceof String)) {
            return obj;
        }
        String str2 = (String) obj;
        if (str2.length() <= 48) {
            return obj;
        }
        return "***(" + str2.length() + ")";
    }

    private static void logCloudResponse(String str, String str2, JSONObject jSONObject) {
        try {
            String strReplaceAll = str2.replaceAll("/[A-Za-z0-9_-]{12,}", "/*").replaceAll("/[0-9]{6,}(?=/|$)", "/*");
            String strValueOf = String.valueOf(scrubJson(jSONObject, null));
            String str3 = str + " " + strReplaceAll;
            String strReplaceAll2 = strValueOf.replaceAll("\"(sessionId|updateTime)\":\"[^\"]*\"", "");
            Map<String, String> map = lastLoggedResp;
            synchronized (map) {
                if (strReplaceAll2.equals(map.get(str3))) {
                    DebugLog.w("CLOUD", "响应 " + str3 + " (与上次相同)");
                    return;
                }
                map.put(str3, strReplaceAll2);
                if (strValueOf.length() > 12000) {
                    strValueOf = strValueOf.substring(0, 12000) + "…(截断，共" + strValueOf.length() + "字)";
                }
                DebugLog.w("CLOUD", "响应 " + str3 + " " + strValueOf);
            }
        } catch (Exception e) {
            DebugLog.w("CLOUD", "响应记录失败 " + e);
        }
    }

    private static String officialNonce() {
        StringBuilder sb = new StringBuilder(UUID.randomUUID().toString());
        SecureRandom secureRandom = new SecureRandom();
        for (int i = 0; i < 7; i++) {
            sb.append("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".charAt(secureRandom.nextInt(36)));
        }
        sb.append(System.currentTimeMillis());
        return sb.substring(sb.length() - 36);
    }

    private static String requestRaw(String str, String str2, String str3, TreeMap<String, String> treeMap, String str4, String str5, boolean z) throws Exception {
        String strValueOf = String.valueOf(System.currentTimeMillis());
        String strOfficialNonce = officialNonce();
        String strSignRequest = signRequest(str3, treeMap, strValueOf, str2, strOfficialNonce, str4 == null ? "" : str4);
        StringBuilder sb = new StringBuilder(BASE_URL);
        sb.append(str3);
        boolean z2 = false;
        if (treeMap != null && !treeMap.isEmpty()) {
            sb.append('?');
            boolean z3 = true;
            for (Map.Entry<String, String> entry : treeMap.entrySet()) {
                if (!z3) {
                    sb.append('&');
                }
                sb.append(URLEncoder.encode(entry.getKey(), "UTF-8"));
                sb.append('=');
                sb.append(URLEncoder.encode(entry.getValue(), "UTF-8"));
                z3 = false;
            }
        }
        HttpURLConnection httpURLConnection = (HttpURLConnection) new URL(sb.toString()).openConnection();
        httpURLConnection.setRequestMethod(str2);
        httpURLConnection.setConnectTimeout(15000);
        httpURLConnection.setReadTimeout(15000);
        httpURLConnection.setRequestProperty("User-Agent", UA);
        httpURLConnection.setRequestProperty("X-APP-ID", APP_ID);
        httpURLConnection.setRequestProperty("Accept", ACCEPT);
        httpURLConnection.setRequestProperty("Connection", "close");
        httpURLConnection.setRequestProperty("X-AGENT-TYPE", "android");
        httpURLConnection.setRequestProperty("X-DEVICE-TYPE", "mobile");
        httpURLConnection.setRequestProperty("X-OPERATOR-CODE", "LYNKCO");
        httpURLConnection.setRequestProperty("X-DEVICE-IDENTIFIER", str);
        httpURLConnection.setRequestProperty("X-ENV-TYPE", "production");
        httpURLConnection.setRequestProperty("Accept-Encoding", "identity");
        httpURLConnection.setRequestProperty("X-VERSION", "lidNew");
        httpURLConnection.setRequestProperty("X-TIMEZONE", TimeZone.getDefault().getID());
        httpURLConnection.setRequestProperty("Accept-Language", "zh-CN");
        httpURLConnection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        httpURLConnection.setRequestProperty("X-api-signature-version", "1.0");
        httpURLConnection.setRequestProperty("X-api-signature-nonce", strOfficialNonce);
        boolean z4 = ("POST".equals(str2) && str3.contains("/auth/account/session/secure")) || str3.contains("/auth/customer");
        if (str5 != null && !str5.isEmpty() && !z4) {
            z2 = true;
        }
        if (z2) {
            httpURLConnection.setRequestProperty("Authorization", str5);
        }
        httpURLConnection.setRequestProperty("PLATFORM", "CMA");
        String str6 = clientId;
        if (str6 == null || str6.isEmpty()) {
            httpURLConnection.setRequestProperty("X-DEVICE-MANUFACTURE", Build.BRAND);
            httpURLConnection.setRequestProperty("X-DEVICE-BRAND", Build.PRODUCT);
            httpURLConnection.setRequestProperty("X-DEVICE-MODEL", Build.MODEL);
            httpURLConnection.setRequestProperty("X-DEVICE-RELEASE-DATE", "");
            httpURLConnection.setRequestProperty("X-AGENT-VERSION", Build.VERSION.RELEASE);
        } else if (!z4) {
            httpURLConnection.setRequestProperty("X-CLIENT-ID", str6);
        }
        httpURLConnection.setRequestProperty("X-SIGNATURE", strSignRequest);
        httpURLConnection.setRequestProperty("X-TIMESTAMP", strValueOf);
        if (z2 && z) {
            httpURLConnection.setRequestProperty("X-AUTH-API", aesCbcEncryptHex(BLE_AUTH_KEY, deriveAesKey(str5), AES_IV));
        }
        if (str4 != null && !str4.isEmpty()) {
            httpURLConnection.setDoOutput(true);
            byte[] bytes = str4.getBytes("UTF-8");
            OutputStream outputStream = httpURLConnection.getOutputStream();
            try {
                outputStream.write(bytes);
                if (outputStream != null) {
                    outputStream.close();
                }
            } finally {
            }
        }
        int responseCode = httpURLConnection.getResponseCode();
        InputStream errorStream = (responseCode < 200 || responseCode >= 400) ? httpURLConnection.getErrorStream() : httpURLConnection.getInputStream();
        if (errorStream == null) {
            return "{\"code\":\"" + responseCode + "\",\"message\":\"HTTP " + responseCode + "\"}";
        }
        BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(errorStream, "UTF-8"));
        StringBuilder sb2 = new StringBuilder();
        while (true) {
            String line = bufferedReader.readLine();
            if (line == null) {
                bufferedReader.close();
                return sb2.toString();
            }
            sb2.append(line);
        }
    }

    private static String signRequest(String str, TreeMap<String, String> treeMap, String str2, String str3, String str4, String str5) throws Exception {
        String str6 = "application/json;responseformat=3\nx-api-signature-nonce:" + str4 + "\nx-api-signature-version:1.0\n";
        StringBuilder sb = new StringBuilder();
        if (treeMap != null && !treeMap.isEmpty()) {
            boolean z = true;
            for (Map.Entry<String, String> entry : treeMap.entrySet()) {
                if (!z) {
                    sb.append('&');
                }
                String strReplace = URLEncoder.encode(entry.getValue(), "UTF-8").replace("+", "%20").replace("*", "%2A").replace("%7E", "~").replace(",", "%2C");
                sb.append(entry.getKey());
                sb.append('=');
                sb.append(strReplace);
                z = false;
            }
        }
        String str7 = str6 + "\n" + ((Object) sb) + "\n" + Base64.encodeToString(MessageDigest.getInstance("MD5").digest(str5.getBytes("UTF-8")), 0) + str2 + "\n" + str3 + "\n" + str;
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(APP_SECRET.getBytes("UTF-8"), "HmacSHA1"));
        return Base64.encodeToString(mac.doFinal(str7.getBytes("UTF-8")), 2);
    }

    private static String deriveAesKey(String str) {
        if (str == null || str.length() < 8) {
            throw new IllegalArgumentException("无效 token");
        }
        return str.substring(str.length() - 8) + AES_KEY_SUFFIX;
    }

    private static String rsaEncryptBase64(String str, String str2) throws Exception {
        PublicKey publicKeyGeneratePublic = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.decode(str2, 0)));
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(1, publicKeyGeneratePublic);
        return Base64.encodeToString(cipher.doFinal(str.getBytes("UTF-8")), 2);
    }

    private static String aesCbcEncryptHex(String str, String str2, String str3) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(1, new SecretKeySpec(str2.getBytes("UTF-8"), "AES"), new IvParameterSpec(str3.getBytes("UTF-8")));
        return toHex(cipher.doFinal(str.getBytes("UTF-8")));
    }

    private static String aesCbcDecryptHex(String str, String str2, String str3) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(2, new SecretKeySpec(str2.getBytes("UTF-8"), "AES"), new IvParameterSpec(str3.getBytes("UTF-8")));
        return new String(cipher.doFinal(fromHex(str)), "UTF-8");
    }

    public static String currentClientId(Context context) {
        try {
            Session sessionLoadSession = loadSession(context);
            if (sessionLoadSession != null && sessionLoadSession.token != null && !sessionLoadSession.token.isEmpty()) {
                String[] strArrSplit = sessionLoadSession.token.split("\\.");
                return strArrSplit.length < 2 ? "" : new JSONObject(new String(Base64.decode(strArrSplit[1], 10), "UTF-8")).optString("clientId", "");
            }
        } catch (Exception unused) {
        }
        return "";
    }

    private static String parseUidFromJwt(String str) {
        try {
            String[] strArrSplit = str.split("\\.");
            return strArrSplit.length < 2 ? "" : new JSONObject(new String(Base64.decode(strArrSplit[1], 9), "UTF-8")).optString("uid", "");
        } catch (Exception unused) {
            return "";
        }
    }

    private static boolean isOk(JSONObject jSONObject) {
        if (jSONObject.optBoolean("success", false)) {
            return true;
        }
        return "1000".equals(jSONObject.optString("code", "")) || jSONObject.optInt("code", -1) == 1000;
    }

    private static String extractMsg(JSONObject jSONObject, String str) {
        String strOptString = jSONObject.optString("message", "");
        String strOptString2 = jSONObject.optString("code", "");
        if (strOptString.isEmpty()) {
            return str.length() > 120 ? str.substring(0, 120) : str;
        }
        if (strOptString2.isEmpty()) {
            return strOptString;
        }
        return strOptString + " (" + strOptString2 + ")";
    }

    private static String cleanNumber(String str) {
        try {
            float f = Float.parseFloat(str.trim());
            return f == ((float) Math.round(f)) ? String.valueOf(Math.round(f)) : String.valueOf(f);
        } catch (Exception unused) {
            return "";
        }
    }

    private static String formatKpa(String str) {
        if (str == null || str.isEmpty()) {
            return "";
        }
        try {
            return String.valueOf(Math.round(Double.parseDouble(str)));
        } catch (Exception unused) {
            return str;
        }
    }

    private static String toHex(byte[] bArr) {
        StringBuilder sb = new StringBuilder(bArr.length * 2);
        for (byte b : bArr) {
            sb.append(String.format("%02x", Integer.valueOf(b & 255)));
        }
        return sb.toString();
    }

    private static byte[] fromHex(String str) {
        int length = str.length();
        byte[] bArr = new byte[length / 2];
        int i = 0;
        while (i < length) {
            int i2 = i + 2;
            bArr[i / 2] = (byte) Integer.parseInt(str.substring(i, i2), 16);
            i = i2;
        }
        return bArr;
    }
}
