package dev.link06.carcontrol;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

@SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
final class Car3DView extends FrameLayout {
    private static final String HOST = "hero.lynkkey.local";
    private static final Set<String> SUPPORTED_PAINTS = new HashSet<>(Arrays.asList(
            "森珀绿", "冰川绿", "暮光紫", "落樱粉", "樱花粉", "沙丘米", "银盐白", "薄雾蓝", "极地灰", "极光绿", "Shero紫"));

    interface Listener {
        void onReady(JSONArray paints);
    }

    private final ImageView fallback;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WebView web;
    private Listener listener;
    private boolean ready;
    private boolean locked = true;
    private boolean engine;
    private boolean trunkOpen;
    private int winState;
    private boolean charging;
    private boolean lowWarn;
    private boolean dark = true;
    private String paint = "极光绿";
    private String plateText = "";
    private String plateColor = "blue";
    private String introMode = "drive";
    private boolean introPlayed;
    private JSONObject parts = new JSONObject();

    Car3DView(Context context, String initialPaint, String initialPlate, String initialPlateColor,
              boolean darkTheme, String introMode, Listener listener) {
        super(context);
        this.listener = listener;
        this.dark = darkTheme;
        if (initialPaint != null && SUPPORTED_PAINTS.contains(initialPaint)) this.paint = initialPaint;
        if (initialPlate != null) this.plateText = initialPlate;
        if (initialPlateColor != null && !initialPlateColor.isEmpty()) this.plateColor = initialPlateColor;
        if (introMode != null && !introMode.isEmpty()) this.introMode = introMode;

        fallback = new ImageView(context);
        fallback.setImageResource(R.drawable.hero_base);
        fallback.setScaleType(ImageView.ScaleType.FIT_CENTER);
        fallback.setAlpha(0.75f);
        fallback.setContentDescription("领克06三维车模加载中");
        addView(fallback, new LayoutParams(-1, -1));

        try {
            web = new WebView(context);
            web.setBackgroundColor(Color.TRANSPARENT);
            web.setContentDescription("三维车辆模型，可拖动旋转");
            web.getSettings().setJavaScriptEnabled(true);
            web.getSettings().setAllowFileAccess(false);
            web.getSettings().setAllowContentAccess(false);
            web.getSettings().setDomStorageEnabled(false);
            web.setVerticalScrollBarEnabled(false);
            web.setHorizontalScrollBarEnabled(false);
            web.setOverScrollMode(OVER_SCROLL_NEVER);
            web.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                        || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return false;
            });
            web.addJavascriptInterface(new Object() {
                @JavascriptInterface public void ready(String paintsJson) {
                    main.post(() -> {
                        if (ready || web == null) return;
                        ready = true;
                        DebugLog.w("3D", "CocoKey 3D 车模就绪 paint=" + paint);
                        applyPaint();
                        applyPlate();
                        sync(true);
                        if (!introPlayed) {
                            introPlayed = true;
                            js("Car.intro(" + JSONObject.quote(Car3DView.this.introMode) + ")");
                        }
                        fallback.setVisibility(GONE);
                        web.animate().alpha(1f).setStartDelay(120L).setDuration(300L).start();
                        if (Car3DView.this.listener != null) {
                            JSONArray arr = new JSONArray();
                            try { arr = new JSONArray(paintsJson); } catch (Exception ignored) { }
                            Car3DView.this.listener.onReady(arr);
                        }
                    });
                }

                @JavascriptInterface public void failed(String message) {
                    DebugLog.w("3D", "3D js error: " + message);
                    main.post(() -> {
                        if (!ready) showFallback();
                    });
                }
            }, "HeroHost");
            web.setWebChromeClient(new WebChromeClient() {
                @Override public boolean onConsoleMessage(ConsoleMessage message) {
                    if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        DebugLog.w("3D", "JS: " + message.message() + " @" + message.lineNumber());
                    }
                    return true;
                }
            });
            web.setWebViewClient(new WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                    if (!HOST.equals(request.getUrl().getHost())) {
                        return response("text/plain", 403);
                    }
                    String path = request.getUrl().getPath();
                    if (path == null || path.contains("..") || !path.matches("/[A-Za-z0-9_./-]+")) {
                        return response("text/plain", 403);
                    }
                    try {
                        return new WebResourceResponse(mime(path), null,
                                getContext().getAssets().open("hero3d" + path));
                    } catch (Exception e) {
                        DebugLog.w("3D", "Missing asset: " + path);
                        return response("text/plain", 404);
                    }
                }

                @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    return true;
                }
            });
            web.setAlpha(0f);
            addView(web, new LayoutParams(-1, -1));
            String url = "https://" + HOST + "/car.html?a=38&e=9&drive=0&nointro=1&model=relive"
                    + "&paint=" + Uri.encode(paint)
                    + "&np=1"
                    + "&plate=" + Uri.encode(plateText)
                    + "&plc=" + Uri.encode(plateColor)
                    + "&doorAnim=1";
            web.loadUrl(url);
            main.postDelayed(this::showFallback, 15000);
        } catch (Throwable e) {
            DebugLog.w("3D", "3D init failed: " + e.getMessage());
            showFallback();
        }
    }

    private WebResourceResponse response(String mime, int status) {
        return new WebResourceResponse(mime, "UTF-8", status, status == 403 ? "Forbidden" : "Not Found",
                null, new ByteArrayInputStream(new byte[0]));
    }

    private static String mime(String path) {
        String name = path.toLowerCase(Locale.ROOT);
        if (name.endsWith(".html")) return "text/html";
        if (name.endsWith(".js")) return "text/javascript";
        if (name.endsWith(".json")) return "application/json";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
        return name.endsWith(".glb") ? "model/gltf-binary" : "application/octet-stream";
    }

    private void showFallback() {
        if (ready) return;
        fallback.setVisibility(VISIBLE);
        if (web != null) web.setAlpha(0f);
    }

    private void js(String expr) {
        if (web != null && ready) {
            web.evaluateJavascript("window.Car&&" + expr, null);
        }
    }

    static String matchVehiclePaint(JSONObject vehicle) {
        if (vehicle == null) return "";
        String appearance = vehicle.optString("appearanceName");
        String color = vehicle.optString("colorName");
        if (SUPPORTED_PAINTS.contains(appearance)) return appearance;
        if (SUPPORTED_PAINTS.contains(color)) return color;
        if ("I33 SUPERSONIC GREEN".equalsIgnoreCase(color)) return "极光绿";
        return "";
    }

    void setPaint(String paintName) {
        if (paintName == null || !SUPPORTED_PAINTS.contains(paintName)) return;
        this.paint = paintName;
        applyPaint();
    }

    String getPaint() {
        return paint;
    }

    void setPlate(String text, String color) {
        this.plateText = text == null ? "" : text.trim();
        this.plateColor = "green".equals(color) ? "green" : "blue";
        applyPlate();
    }

    void setTheme(boolean darkTheme) {
        this.dark = darkTheme;
        sync(false);
    }

    void playIntro(String mode) {
        this.introMode = "orbit".equals(mode) ? "orbit" : "drive";
        js("Car.intro(" + JSONObject.quote(this.introMode) + ")");
    }

    void playLock(boolean isLock) {
        this.locked = isLock;
        js(isLock ? "Car.lock()" : "Car.unlock()");
    }

    void playFind() {
        js("Car.find()");
    }

    private void applyPaint() {
        js("Car.paint(" + JSONObject.quote(paint) + ")");
    }

    private void applyPlate() {
        js("Car.plate(" + JSONObject.quote(plateText) + "," + JSONObject.quote(plateColor) + ")");
    }

    void sync(boolean instant) {
        if (web == null || !ready) return;
        try {
            JSONObject state = new JSONObject();
            state.put("locked", locked);
            state.put("win", winState);
            state.put("trunk", trunkOpen);
            state.put("engine", engine);
            state.put("dark", dark);
            state.put("charge", charging);
            state.put("warn", lowWarn);
            state.put("open", parts);
            js("Car.set(" + state + "," + instant + ")");
        } catch (Exception ignored) {
        }
    }

    void update(LynkCloudClient.VehicleStatus status, boolean animateLock) {
        try {
            boolean wasLocked = locked;
            if (status.hasDoorLockStatus) locked = status.allDoorsLocked;
            engine = "engine_running".equals(status.engineStatus);
            trunkOpen = status.trunkOpen;
            winState = status.winState >= 0 ? status.winState : (status.sunroofOpen ? 2 : 0);
            charging = status.charging || status.plugged;
            lowWarn = status.issues != null && (status.issues.containsKey("batt") || status.issues.containsKey("fuel"));
            JSONArray doors = new JSONArray();
            JSONArray windows = new JSONArray();
            for (int i = 0; i < 4; i++) {
                doors.put(status.doorOpen[i]);
                windows.put(status.winPos[i] < 0 ? 0.0 : Math.max(0, Math.min(100, status.winPos[i])) / 100.0);
            }
            parts = new JSONObject().put("d", doors).put("w", windows)
                    .put("t", status.trunkOpen).put("h", status.hoodOpen)
                    .put("r", status.sunroofOpen);
            if (animateLock && ready && status.hasDoorLockStatus && wasLocked != locked) {
                js(locked ? "Car.lock()" : "Car.unlock()");
            }
            sync(false);
        } catch (Exception ignored) {
        }
    }

    void destroy() {
        main.removeCallbacksAndMessages(null);
        listener = null;
        if (web != null) {
            web.removeJavascriptInterface("HeroHost");
            web.destroy();
            web = null;
        }
    }
}
