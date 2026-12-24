package dev.link06.carcontrol;

import android.Manifest;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int REQ_BLE_PERMS = 101;
    private static final int REQ_BG_LOC = 102;
    private static final int REQ_IMPORT_FILE = 103;
    private static final long HOLD_MS = 500L;
    private static final String DEF_METRICS = "range,fuel,odo,tyre";

    private static final String[][] METRICS = {
            {"range", "续航"}, {"fuel", "油量"}, {"odo", "里程"}, {"tyre", "胎压"},
            {"ev_soc", "电量"}, {"ev_range", "纯电续航"}, {"tin", "车内温度"},
            {"tout", "车外温度"}, {"batt", "蓄电池"}, {"svc", "距保养"},
            {"doors", "车门"}, {"avgfuel", "平均油耗"}, {"coolant", "水温"}
    };

    private static final String[][] PAINTS = {
            {"极光绿", "#2f3f36"}, {"森珀绿", "#a3ada0"}, {"银盐白", "#eeeeea"},
            {"沙丘米", "#c9c2b0"}, {"极地灰", "#5c5f63"}, {"薄雾蓝", "#8f9ba3"},
            {"冰川绿", "#8ca9ad"}, {"落樱粉", "#b59ba2"}, {"樱花粉", "#b898a8"},
            {"暮光紫", "#786b78"}, {"Shero紫", "#a198ae"}
    };

    private static final String[] TOP_PAINTS = {"森珀绿", "暮光紫", "落樱粉", "沙丘米", "银盐白", "极地灰", "极光绿", "Shero紫"};
    private static final int[] TOP_RES = {
            R.drawable.car_top_0, R.drawable.car_top_1, R.drawable.car_top_2, R.drawable.car_top_3,
            R.drawable.car_top_4, R.drawable.car_top_5, R.drawable.car_top_6, R.drawable.car_top_7
    };

    private static final String[][] HOLDABLE = {
            {"lock", "解锁 / 锁车"}, {"engine", "远程启动 / 熄火"}, {"trunk", "尾门"}, {"find", "寻车"}
    };

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Dialog> openDialogs = new ArrayList<>();
    private final Map<String, ActionIconDrawable> animIcons = new HashMap<>();
    private final Map<String, HoldRing> holdRings = new HashMap<>();
    private final Set<String> pendingActions = new HashSet<>();

    private SharedPreferences uiPrefs;
    private SharedPreferences settings;

    // Theme colors (CocoKey 4.4.0)
    private boolean dark = true;
    private int cBg, cPanel, cFill, cText, cSub, cFaint, cLine;
    private int cGood, cWarn, cBad, cBadSoft, cAccent, cOnAccent, cOn, cOnInk;

    // Root views
    private FrameLayout root;
    private LinearLayout col;
    private TextView pullHint;
    private View connDot;
    private TextView tvConn;
    private TextView tvVehicleTitle;
    private ImageView ivLogo;
    private FrameLayout stage;
    private Car3DView car3d;
    private TextView chargeBadge;
    private TextView warnBadge;
    private ImageView ivLock;
    private TextView tvLock;
    private View engDot;
    private TextView tvEngine;
    private LinearLayout cardBox;
    private TextView tvCardUpdated;
    private LinearLayout cardGrid;
    private TextView tvCardHint;
    private LinearLayout controlsBox;
    private TextView tvBleSheetStatus;
    private Switch bleSheetSwitch;

    // Live vehicle state
    private LynkCloudClient.VehicleStatus status = new LynkCloudClient.VehicleStatus();
    private boolean locked = true;
    private boolean engineOn;
    private boolean trunkOpen;
    private boolean acOn;
    private String acMode;
    private int winState;
    private final int[] seatHeat = {0, 0};
    private int acTemp = 22;
    private boolean pendingPassiveEnable;
    private long lastRefreshAt;

    private final Runnable autoRefreshTask = new Runnable() {
        @Override public void run() {
            if (!isFinishing() && !isDestroyed() && isCloudLoggedIn()) {
                refreshStatus(false);
                main.postDelayed(this, 60_000L);
            }
        }
    };

    static boolean isOfficialCaptcha(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
        String host = uri.getHost();
        return host != null && (host.equalsIgnoreCase("captcha4.geely.com")
                || host.toLowerCase(Locale.ROOT).endsWith(".geely.com")
                || host.toLowerCase(Locale.ROOT).endsWith(".geetest.com"));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        uiPrefs = getSharedPreferences("link06_ui", MODE_PRIVATE);
        settings = KeyVault.preferences(this, "link06_settings");
        dark = uiPrefs.getBoolean("dark_theme", true);
        acTemp = clampTemp(uiPrefs.getInt("ac_temp", 22));
        applyPalette();
        applySystemBars();

        root = new FrameLayout(this);
        root.setBackgroundColor(cBg);
        setContentView(root);
        buildHome();
        renderAll();

        BleKeyService.setStatusListener(cmd -> {
            if (isFinishing() || isDestroyed()) return;
            syncBleSnapshot();
            renderConn();
            renderStatus();
            renderControls();
            if (tvBleSheetStatus != null) tvBleSheetStatus.setText(BleKeyService.currentStatus);
            if (cmd == 1 || cmd == 2) {
                if (car3d != null) car3d.playLock(cmd == 1);
            }
        });

        handleIncomingIntent(getIntent());
        if (settings.getBoolean("passive_enabled", false) && KeyProfile.getActive(this).isValid()) {
            if (hasBleCorePermissions()) BleKeyService.connect(this);
        }
        if (isCloudLoggedIn()) {
            refreshStatus(false);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIncomingIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncBleSnapshot();
        renderAll();
        if (isCloudLoggedIn()) {
            main.removeCallbacks(autoRefreshTask);
            long elapsed = SystemClock.elapsedRealtime() - lastRefreshAt;
            main.postDelayed(autoRefreshTask, elapsed > 45_000L ? 400L : 60_000L);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(autoRefreshTask);
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        BleKeyService.setStatusListener(null);
        for (Dialog d : new ArrayList<>(openDialogs)) {
            try { if (d.isShowing()) d.dismiss(); } catch (Exception ignored) { }
        }
        openDialogs.clear();
        if (car3d != null) {
            car3d.destroy();
            car3d = null;
        }
        io.shutdownNow();
        super.onDestroy();
    }

    private void applyPalette() {
        cBg = dark ? 0xFF000000 : 0xFFF2F2F4;
        cPanel = dark ? 0xFF18181B : 0xFFFFFFFF;
        cFill = dark ? 0xFF232327 : 0xFFECECF0;
        cText = dark ? 0xFFF7F7F8 : 0xFF0B0B0D;
        cSub = dark ? 0xFF9A9AA2 : 0xFF73737B;
        cFaint = dark ? 0xFF5F5F67 : 0xFFB0B0B8;
        cLine = dark ? 0x25FFFFFF : 0x14000000;
        cGood = dark ? 0xFF6BD87A : 0xFF17924A;
        cWarn = dark ? 0xFFF59E0B : 0xFFD97706;
        cBad = dark ? 0xFFF87171 : 0xFFDC2626;
        cBadSoft = dark ? 0xFF2A1617 : 0xFFFEE2E2;
        cOn = dark ? 0xFFFFFFFF : 0xFF18181B;
        cOnInk = dark ? 0xFF0B0B0D : 0xFFFFFFFF;
        int accent = deriveAccent(savedPaintColor());
        cAccent = accent;
        cOnAccent = isBright(accent) ? 0xFF0B0B0D : 0xFFFFFFFF;
    }

    private void applySystemBars() {
        Window w = getWindow();
        if (w == null) return;
        w.setStatusBarColor(cBg);
        w.setNavigationBarColor(cBg);
        View decor = w.getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (dark) {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);
    }

    private int savedPaintColor() {
        String p = currentPaint();
        for (String[] pair : PAINTS) {
            if (pair[0].equals(p)) return Color.parseColor(pair[1]);
        }
        return 0xFF6BD87A;
    }

    private int deriveAccent(int base) {
        float[] hsv = new float[3];
        Color.colorToHSV(base, hsv);
        if (hsv[1] < 0.12f) return dark ? 0xFF6BD87A : 0xFF17924A;
        hsv[1] = Math.min(1f, Math.max(0.45f, hsv[1] * 1.15f));
        hsv[2] = dark ? Math.max(0.76f, hsv[2]) : Math.min(0.55f, Math.max(0.32f, hsv[2]));
        return Color.HSVToColor(hsv);
    }

    private static boolean isBright(int color) {
        double lum = (0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color)) / 255.0;
        return lum > 0.58;
    }

    private String currentVin() {
        return LynkCloudClient.loadSession(this).vin;
    }

    private String currentPaint() {
        String saved = uiPrefs.getString("paint_" + currentVin(), "");
        if (!saved.isEmpty()) return saved;
        String matched = Car3DView.matchVehiclePaint(LynkCloudClient.currentVehicle(this));
        return matched.isEmpty() ? "极光绿" : matched;
    }

    private String currentPlate() {
        return uiPrefs.getString("plate_" + currentVin(), "");
    }

    private String currentPlateColor() {
        return uiPrefs.getString("plc_" + currentVin(), "blue");
    }

    private String currentIntro() {
        return uiPrefs.getString("car_intro", "drive");
    }

    private boolean isCloudLoggedIn() {
        return !LynkCloudClient.loadSession(this).token.isEmpty();
    }

    // ---- Pull-to-refresh ScrollView (CocoKey 4.4.0 style) ----
    private final class PullScroll extends ScrollView {
        private final int slop = ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
        private float downY;
        private boolean pulling;
        private boolean busy;

        PullScroll() {
            super(MainActivity.this);
            setFillViewport(true);
            setVerticalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
        }

        private boolean armed() {
            return !busy && getScrollY() == 0 && isCloudLoggedIn();
        }

        private void pull(float dy) {
            float tx = Math.min(dp(86), Math.max(0f, dy * 0.42f));
            col.setTranslationY(tx);
            pullHint.setAlpha(Math.min(1f, tx / dp(56)));
            pullHint.setText(tx >= dp(58) ? "松开刷新" : "下拉刷新车况");
        }

        private void settle() {
            col.animate().translationY(0f).setDuration(240L).setInterpolator(new DecelerateInterpolator()).start();
            pullHint.animate().alpha(0f).setDuration(180L).start();
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                downY = ev.getY();
                pulling = false;
            } else if (act == MotionEvent.ACTION_MOVE && armed() && ev.getY() - downY > slop) {
                pulling = true;
                downY = ev.getY();
                return true;
            }
            return super.onInterceptTouchEvent(ev);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            if (!pulling) {
                if (act == MotionEvent.ACTION_MOVE && armed() && ev.getY() - downY > slop) {
                    pulling = true;
                    downY = ev.getY();
                    return true;
                }
                return super.onTouchEvent(ev);
            }
            if (act == MotionEvent.ACTION_MOVE) {
                pull(ev.getY() - downY);
            } else if (act == MotionEvent.ACTION_UP) {
                pulling = false;
                if (col.getTranslationY() >= dp(58)) {
                    busy = true;
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    pullHint.setText("正在刷新…");
                    col.animate().translationY(dp(38)).setDuration(160L).start();
                    refreshStatus(true);
                    postDelayed(() -> {
                        busy = false;
                        settle();
                    }, 1000L);
                } else {
                    settle();
                }
            } else if (act == MotionEvent.ACTION_CANCEL) {
                pulling = false;
                settle();
            }
            return true;
        }
    }

    private void buildHome() {
        root.removeAllViews();
        root.setBackgroundColor(cBg);

        pullHint = Ui.tv(this, "", 12.5f, cSub, false);
        pullHint.setGravity(Gravity.CENTER);
        pullHint.setAlpha(0f);
        root.addView(pullHint, new FrameLayout.LayoutParams(-1, dp(42)));

        col = Ui.column(this);
        PullScroll scroll = new PullScroll();
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        // 1. Top Header Bar
        LinearLayout topBar = Ui.row(this);
        topBar.setPadding(dp(22), dp(14), dp(12), 0);

        LinearLayout titleCol = Ui.column(this);
        ivLogo = Ui.icon(this, R.drawable.lk_06, cText);
        ivLogo.setContentDescription("06");
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(46), dp(28));
        logoLp.topMargin = dp(4);
        logoLp.bottomMargin = dp(4);
        titleCol.addView(ivLogo, logoLp);

        tvVehicleTitle = Ui.tv(this, "", 22f, cText, true);
        tvVehicleTitle.setSingleLine(true);
        tvVehicleTitle.setEllipsize(TextUtils.TruncateAt.END);
        tvVehicleTitle.setVisibility(View.GONE);
        titleCol.addView(tvVehicleTitle);

        LinearLayout connRow = Ui.row(this);
        connRow.setPadding(0, dp(3), dp(12), dp(4));
        connDot = new View(this);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dotLp.rightMargin = dp(7);
        connRow.addView(connDot, dotLp);
        tvConn = Ui.tv(this, "", 13f, cSub, false);
        tvConn.setSingleLine(true);
        tvConn.setEllipsize(TextUtils.TruncateAt.END);
        connRow.addView(tvConn);
        connRow.setOnClickListener(v -> showBleSheet());
        titleCol.addView(connRow);

        topBar.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));
        topBar.addView(topIconBtn(R.drawable.tb_palette, "车模外观", v -> showAppearanceSheet()));
        topBar.addView(topIconBtn(R.drawable.tb_history, "行程记录", v -> showTripsSheet()));
        topBar.addView(topIconBtn(R.drawable.tb_settings, "设置", v -> showSettingsSheet()));
        col.addView(topBar);

        // 2. Hero 3D Car Stage
        stage = new FrameLayout(this);
        int stageH = Math.max(dp(230), Math.min(dp(300), Math.round(getResources().getDisplayMetrics().heightPixels * 0.31f)));
        if (car3d == null) {
            car3d = new Car3DView(this, currentPaint(), currentPlate(), currentPlateColor(), dark, currentIntro(), paints -> {
                applyPalette();
                renderAll();
            });
        } else if (car3d.getParent() != null) {
            ((android.view.ViewGroup) car3d.getParent()).removeView(car3d);
        }
        stage.addView(car3d, new FrameLayout.LayoutParams(-1, -1));

        chargeBadge = Ui.tv(this, "", 11.5f, cGood, true);
        chargeBadge.setBackground(Ui.rr(this, dark ? 0xD0191B1F : 0xEBFFFFFF, 99));
        chargeBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        chargeBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams cbLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        cbLp.setMargins(dp(20), dp(12), 0, 0);
        stage.addView(chargeBadge, cbLp);

        warnBadge = Ui.tv(this, "", 11.5f, cBad, true);
        warnBadge.setBackground(Ui.rr(this, dark ? 0xD0191B1F : 0xEBFFFFFF, 99));
        warnBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        warnBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams wbLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        wbLp.setMargins(0, dp(12), dp(20), 0);
        stage.addView(warnBadge, wbLp);

        col.addView(stage, new LinearLayout.LayoutParams(-1, stageH));

        // 3. Status Line directly below 3D car
        LinearLayout statusLine = Ui.row(this);
        statusLine.setGravity(Gravity.CENTER);
        statusLine.setPadding(0, 0, 0, dp(12));
        ivLock = Ui.icon(this, R.drawable.tb_lock, cSub);
        LinearLayout.LayoutParams lockIconLp = new LinearLayout.LayoutParams(dp(14), dp(14));
        lockIconLp.rightMargin = dp(6);
        statusLine.addView(ivLock, lockIconLp);
        tvLock = Ui.tv(this, "已锁止", 12.5f, cSub, false);
        statusLine.addView(tvLock);

        View sep = new View(this);
        sep.setBackgroundColor(cLine);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(Math.max(1, dp(1)), dp(11));
        sepLp.leftMargin = dp(12);
        sepLp.rightMargin = dp(12);
        statusLine.addView(sep, sepLp);

        engDot = new View(this);
        LinearLayout.LayoutParams engDotLp = new LinearLayout.LayoutParams(dp(6), dp(6));
        engDotLp.rightMargin = dp(6);
        statusLine.addView(engDot, engDotLp);
        tvEngine = Ui.tv(this, "发动机熄火", 12.5f, cSub, false);
        statusLine.addView(tvEngine);
        col.addView(statusLine);

        // 4. Vehicle Status Card
        cardBox = Ui.column(this);
        cardBox.setPadding(dp(16), dp(12), dp(16), dp(12));
        cardBox.setBackground(Ui.rr(this, cPanel, 22));

        LinearLayout cardHeader = Ui.row(this);
        cardHeader.addView(Ui.tv(this, "车况数据", 11.5f, cSub, true));
        tvCardUpdated = Ui.tv(this, "", 10.5f, cFaint, false);
        tvCardUpdated.setPadding(dp(8), 0, dp(4), 0);
        tvCardUpdated.setSingleLine(true);
        tvCardUpdated.setEllipsize(TextUtils.TruncateAt.END);
        cardHeader.addView(tvCardUpdated, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView btnMetrics = Ui.tv(this, "自定义", 11.5f, cSub, true);
        btnMetrics.setPadding(dp(8), dp(4), dp(10), dp(4));
        btnMetrics.setOnClickListener(v -> showMetricPickerSheet());
        cardHeader.addView(btnMetrics);

        cardHeader.addView(Ui.tv(this, "完整车况", 11.5f, cSub, true));
        ImageView chev = Ui.icon(this, R.drawable.tb_chevron_right, cSub);
        cardHeader.addView(chev, new LinearLayout.LayoutParams(dp(13), dp(13)));
        cardBox.addView(cardHeader);

        cardGrid = Ui.column(this);
        cardGrid.setPadding(0, dp(8), 0, 0);
        cardBox.addView(cardGrid);

        tvCardHint = Ui.tv(this, "点击登录领克账号以查看实时车况与云端控车", 12.5f, cSub, false);
        tvCardHint.setPadding(0, dp(8), 0, dp(2));
        cardBox.addView(tvCardHint);

        cardBox.setOnClickListener(v -> {
            if (isCloudLoggedIn()) showFullStatusSheet();
            else showLoginSheet();
        });
        Ui.spring(cardBox);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.setMargins(dp(16), 0, dp(16), dp(14));
        col.addView(cardBox, cardLp);

        // 5. Quick Controls Header & Buttons
        LinearLayout ctrlHeader = Ui.row(this);
        ctrlHeader.setPadding(dp(20), 0, dp(18), dp(10));
        ctrlHeader.addView(Ui.tv(this, "快捷控车", 12f, cFaint, true), new LinearLayout.LayoutParams(0, -2, 1f));

        TextView btnHold = Ui.tv(this, "防误触", 11.5f, cSub, true);
        btnHold.setCompoundDrawablePadding(dp(5));
        Drawable tune = getDrawable(R.drawable.tb_tune).mutate();
        tune.setTint(cSub);
        tune.setBounds(0, 0, dp(13), dp(13));
        btnHold.setCompoundDrawables(tune, null, null, null);
        btnHold.setPadding(dp(11), dp(5), dp(11), dp(5));
        btnHold.setBackground(Ui.rrStroke(this, cPanel, cLine, 99));
        btnHold.setOnClickListener(v -> showHoldConfigSheet());
        Ui.spring(btnHold);
        ctrlHeader.addView(btnHold);
        col.addView(ctrlHeader);

        controlsBox = Ui.column(this);
        controlsBox.setPadding(0, 0, 0, dp(24));
        col.addView(controlsBox);
    }

    private View topIconBtn(int iconRes, String desc, View.OnClickListener click) {
        FrameLayout btn = new FrameLayout(this);
        btn.addView(Ui.icon(this, iconRes, cText), new FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER));
        btn.setContentDescription(desc);
        btn.setOnClickListener(click);
        Ui.spring(btn);
        btn.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        return btn;
    }

    private void renderAll() {
        renderHeader();
        renderConn();
        renderStatus();
        renderCard();
        renderControls();
    }

    private void renderHeader() {
        JSONObject vehicle = LynkCloudClient.currentVehicle(this);
        String plate = currentPlate();
        if (!plate.isEmpty()) {
            ivLogo.setVisibility(View.GONE);
            tvVehicleTitle.setVisibility(View.VISIBLE);
            tvVehicleTitle.setText(plate);
        } else if (vehicle != null && !LynkCloudClient.isLynk06(vehicle)) {
            ivLogo.setVisibility(View.GONE);
            tvVehicleTitle.setVisibility(View.VISIBLE);
            tvVehicleTitle.setText(LynkCloudClient.vehicleLabel(vehicle));
        } else {
            ivLogo.setVisibility(View.VISIBLE);
            tvVehicleTitle.setVisibility(View.GONE);
        }
    }

    private void renderConn() {
        boolean bleReady = BleKeyService.isReady;
        boolean passiveOn = settings.getBoolean("passive_enabled", false);
        int dotColor = bleReady ? cGood : (passiveOn ? cWarn : cFaint);
        connDot.setBackground(Ui.rr(this, dotColor, 99));
        String bleLabel = bleReady ? "蓝牙已连接" : (passiveOn ? BleKeyService.currentStatus : "蓝牙未开启");
        String cloudLabel = isCloudLoggedIn() ? "云端在线" : "云端未登录";
        tvConn.setText(bleLabel + " · " + cloudLabel);
    }

    private void renderStatus() {
        ivLock.setImageResource(locked ? R.drawable.tb_lock : R.drawable.tb_lock_open);
        ivLock.setColorFilter(locked ? cSub : cAccent);
        tvLock.setText(locked ? "已锁止" : "已解锁");
        tvLock.setTextColor(locked ? cSub : cAccent);

        engDot.setBackground(Ui.rr(this, engineOn ? cGood : cFaint, 99));
        tvEngine.setText(engineOn ? "发动机运转中" : "发动机熄火");
        tvEngine.setTextColor(engineOn ? cText : cSub);

        if (status.charging || status.plugged) {
            chargeBadge.setVisibility(View.VISIBLE);
            String txt = status.charging ? "充电中" : "已插枪";
            if (status.chargeMinutes > 0) txt += " · 约" + status.chargeMinutes + "分钟";
            chargeBadge.setText(txt);
        } else {
            chargeBadge.setVisibility(View.GONE);
        }

        if (status.issues != null && !status.issues.isEmpty()) {
            warnBadge.setVisibility(View.VISIBLE);
            warnBadge.setText("⚠ " + status.abnormalAlert);
        } else {
            warnBadge.setVisibility(View.GONE);
        }
    }

    private void renderCard() {
        boolean loggedIn = isCloudLoggedIn();
        cardGrid.setVisibility(loggedIn ? View.VISIBLE : View.GONE);
        tvCardHint.setVisibility(loggedIn ? View.GONE : View.VISIBLE);

        boolean hasIssues = loggedIn && status.issues != null && !status.issues.isEmpty();
        if (!loggedIn) {
            tvCardUpdated.setText("");
        } else if (hasIssues) {
            tvCardUpdated.setText("⚠ " + status.abnormalAlert);
        } else {
            tvCardUpdated.setText(formatStatusTime(status.statusTime));
        }
        tvCardUpdated.setTextColor(hasIssues ? cBad : cFaint);
        cardBox.setBackground(hasIssues ? Ui.rrStroke(this, cBadSoft, (cBad & 0xFFFFFF) | 0x55000000, 22) : Ui.rr(this, cPanel, 22));

        cardGrid.removeAllViews();
        if (!loggedIn) return;

        List<String> ids = metricIds();
        int cols = ids.size() <= 4 ? ids.size() : (ids.size() <= 6 ? 3 : 4);
        int i = 0;
        while (i < ids.size()) {
            LinearLayout row = Ui.row(this);
            if (i > 0) row.setPadding(0, dp(10), 0, 0);
            int end = Math.min(ids.size(), i + cols);
            for (int j = i; j < end; j++) {
                row.addView(buildMetricCell(ids.get(j)), new LinearLayout.LayoutParams(0, -2, 1f));
            }
            for (int j = end; j < i + cols; j++) {
                row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
            }
            cardGrid.addView(row, new LinearLayout.LayoutParams(-1, -2));
            i += cols;
        }
    }

    private View buildMetricCell(String id) {
        LinearLayout cell = Ui.column(this);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView lbl = Ui.tv(this, metricLabel(id), 10.5f, cFaint, false);
        lbl.setGravity(Gravity.CENTER);
        cell.addView(lbl, new LinearLayout.LayoutParams(-2, -2));

        if ("tyre".equals(id)) {
            boolean anyVal = !status.tyreFL.isEmpty() || !status.tyreFR.isEmpty() || !status.tyreRL.isEmpty() || !status.tyreRR.isEmpty();
            String label = !anyVal ? "—" : (status.tyreWarning ? "异常" : "正常");
            int col = !anyVal ? cText : (status.tyreWarning ? cBad : cGood);
            TextView tvTyre = Ui.tv(this, label, 14.5f, col, true);
            tvTyre.setGravity(Gravity.CENTER);
            cell.addView(tvTyre, new LinearLayout.LayoutParams(-2, -2));
            if (anyVal) {
                TextView tvSub = Ui.tv(this, status.tyreFL + "/" + status.tyreFR + " kPa", 9.5f, cFaint, false);
                tvSub.setGravity(Gravity.CENTER);
                cell.addView(tvSub, new LinearLayout.LayoutParams(-2, -2));
            }
            return cell;
        }

        CharSequence val = "—";
        int color = cText;
        switch (id) {
            case "range": val = withUnit(stripDotZero(status.distanceToEmpty), "km"); break;
            case "fuel": val = withUnit(stripDotZero(status.fuelLevel), "L"); break;
            case "odo": val = withUnit(stripDotZero(status.odometer), "km"); break;
            case "ev_soc": val = withUnit(stripDotZero(status.chargeLevel), "%"); break;
            case "ev_range": val = withUnit(stripDotZero(status.electricRange), "km"); break;
            case "tin": val = withUnit(stripDotZero(status.interiorTemp), "°C"); break;
            case "tout": val = withUnit(stripDotZero(status.exteriorTemp), "°C"); break;
            case "batt":
                val = withUnit(status.batteryVoltage, "V");
                if (status.issues != null && status.issues.containsKey("batt")) color = cBad;
                break;
            case "svc": val = withUnit(stripDotZero(status.distanceToService), "km"); break;
            case "avgfuel": val = withUnit(status.avgFuel, "L/100"); break;
            case "coolant": val = withUnit(stripDotZero(status.coolantTemp), "°C"); break;
            case "doors":
                val = !status.hasDoorLockStatus ? "—" : (status.anyDoorOpen ? "未关好" : "全关");
                if (status.anyDoorOpen) color = cBad;
                break;
        }
        TextView tvVal = Ui.tv(this, "", 14.5f, color, true);
        tvVal.setGravity(Gravity.CENTER);
        tvVal.setSingleLine(true);
        tvVal.setText(val);
        cell.addView(tvVal, new LinearLayout.LayoutParams(-2, -2));

        if ("range".equals(id)) {
            float frac = parseFuelFraction();
            HomeGauges.Meter meter = new HomeGauges.Meter(this, cFill, (frac >= 0f && frac < 0.15f) ? cWarn : cAccent);
            meter.set(frac, (frac >= 0f && frac < 0.15f) ? cWarn : cAccent);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(42), dp(3));
            mlp.topMargin = dp(5);
            cell.addView(meter, mlp);
        }
        return cell;
    }

    private static String stripDotZero(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    private float parseFuelFraction() {
        try {
            if (!status.fuelLevelPct.isEmpty()) {
                return Math.max(0f, Math.min(1f, Float.parseFloat(status.fuelLevelPct) / 100f));
            }
            if (!status.fuelLevel.isEmpty()) {
                return Math.max(0f, Math.min(1f, Float.parseFloat(status.fuelLevel) / 51f));
            }
        } catch (Exception ignored) { }
        return -1f;
    }

    private CharSequence withUnit(String val, String unit) {
        if (val == null || val.isEmpty()) return "—";
        SpannableString s = new SpannableString(val + " " + unit);
        s.setSpan(new RelativeSizeSpan(0.65f), val.length(), s.length(), 33);
        s.setSpan(new ForegroundColorSpan(cSub), val.length(), s.length(), 33);
        return s;
    }

    private void renderControls() {
        controlsBox.removeAllViews();
        animIcons.clear();
        holdRings.clear();

        // Focus Row (3 large circular controls)
        LinearLayout focusRow = Ui.row(this);
        focusRow.setPadding(dp(12), 0, dp(12), dp(12));
        focusRow.addView(buildControlItem("lock", locked ? "解锁" : "锁车", !locked, true), new LinearLayout.LayoutParams(0, -2, 1f));
        focusRow.addView(buildControlItem("engine", engineOn ? "熄火" : "启动", engineOn, true), new LinearLayout.LayoutParams(0, -2, 1f));
        focusRow.addView(buildControlItem("trunk", "尾门", trunkOpen, true), new LinearLayout.LayoutParams(0, -2, 1f));
        controlsBox.addView(focusRow);

        // Secondary Row (capability-aware)
        List<String[]> minor = new ArrayList<>();
        minor.add(new String[]{"window", winState == 2 ? "车窗开" : winState == 1 ? "通风中" : "车窗"});
        minor.add(new String[]{"ac", acOn ? (acTemp + "°C") : "空调"});
        minor.add(new String[]{"find", "寻车"});
        minor.add(new String[]{"ble", BleKeyService.isReady ? "蓝牙已连" : "蓝牙钥匙"});

        String vin = currentVin();
        JSONObject caps = LynkCloudClient.cachedCapabilities(this, vin);
        if (caps != null && (isCapOn(caps, "remote_open_pm25_purification") || isCapOn(caps, "remote_purification"))) {
            minor.add(new String[]{"purge", "空气净化"});
        }
        if (caps != null && isCapOn(caps, "remote_control_skylight_2")) {
            minor.add(new String[]{"roof", "天窗"});
        }

        int i = 0;
        while (i < minor.size()) {
            LinearLayout row = Ui.row(this);
            row.setPadding(dp(8), i == 0 ? 0 : dp(10), dp(8), 0);
            int end = Math.min(minor.size(), i + 4);
            for (int j = i; j < end; j++) {
                String id = minor.get(j)[0];
                String label = minor.get(j)[1];
                boolean on = isControlOn(id);
                row.addView(buildControlItem(id, label, on, false), new LinearLayout.LayoutParams(0, -2, 1f));
            }
            for (int j = end; j < i + 4; j++) {
                row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
            }
            controlsBox.addView(row);
            i += 4;
        }
    }

    private boolean isControlOn(String id) {
        if ("lock".equals(id)) return !locked;
        if ("engine".equals(id)) return engineOn;
        if ("trunk".equals(id)) return trunkOpen;
        if ("window".equals(id)) return winState > 0;
        if ("ac".equals(id)) return acOn;
        if ("ble".equals(id)) return BleKeyService.isReady;
        return false;
    }

    private View buildControlItem(String id, String label, boolean on, boolean focus) {
        LinearLayout box = Ui.column(this);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(4), dp(2), dp(4), dp(2));

        int circleSize = dp(focus ? 60 : 48);
        FrameLayout circle = new FrameLayout(this);
        boolean busy = pendingActions.contains(id);
        int bgColor = busy ? cWarn : (on ? cOn : cFill);
        int iconTint = (busy || on) ? cOnInk : cText;
        circle.setBackground(Ui.rr(this, bgColor, 99));

        int iconSize = dp(focus ? 26 : 22);
        ImageView iv = new ImageView(this);
        ActionIconDrawable anim = createAnimIcon(id);
        if (anim != null) {
            anim.setColorFilter(new android.graphics.PorterDuffColorFilter(iconTint, android.graphics.PorterDuff.Mode.SRC_IN));
            iv.setImageDrawable(anim);
            animIcons.put(id, anim);
        } else {
            iv.setImageResource(staticIconRes(id));
            iv.setColorFilter(iconTint);
        }
        circle.addView(iv, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));

        if (needsHold(id)) {
            HoldRing ring = new HoldRing(on ? cOnInk : cAccent);
            holdRings.put(id, ring);
            circle.addView(ring, new FrameLayout.LayoutParams(-1, -1));
        }

        box.addView(circle, new LinearLayout.LayoutParams(circleSize, circleSize));
        TextView tv = Ui.tv(this, busy ? "执行中" : label, focus ? 12.5f : 11.5f, on ? cText : cSub, focus);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, dp(6), 0, 0);
        tv.setSingleLine(true);
        box.addView(tv, new LinearLayout.LayoutParams(-2, -2));

        attachPressable(box, id, label);
        return box;
    }

    private static boolean isCapOn(JSONObject caps, String key) {
        JSONObject o = caps.optJSONObject(key);
        return o != null && o.optBoolean("on", false);
    }

    private ActionIconDrawable createAnimIcon(String id) {
        if ("lock".equals(id)) return new ActionIconDrawable(locked ? ActionIconDrawable.UNLOCK : ActionIconDrawable.LOCK);
        if ("trunk".equals(id)) return new ActionIconDrawable(ActionIconDrawable.TRUNK);
        if ("window".equals(id)) return new ActionIconDrawable(winState > 0 ? ActionIconDrawable.WIN_UP : ActionIconDrawable.WIN_DOWN);
        return null;
    }

    private int staticIconRes(String id) {
        switch (id) {
            case "engine": return R.drawable.tb_power_settings_new;
            case "ac": return R.drawable.tb_ac_unit;
            case "find": return R.drawable.tb_campaign;
            case "ble": return R.drawable.tb_bluetooth;
            case "purge": return R.drawable.tb_sparkles;
            case "roof": return R.drawable.tb_win_open;
            default: return R.drawable.tb_car;
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void attachPressable(View view, String id, String label) {
        final float[] down = new float[2];
        final boolean[] active = {false};
        final boolean[] fired = {false};
        final Runnable holdFire = () -> {
            if (!active[0]) return;
            fired[0] = true;
            active[0] = false;
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            HoldRing ring = holdRings.get(id);
            if (ring != null) ring.done();
            onControlActivated(id, true);
        };

        view.setOnTouchListener((v, ev) -> {
            int act = ev.getActionMasked();
            boolean hold = needsHold(id);
            HoldRing ring = holdRings.get(id);
            if (act == MotionEvent.ACTION_DOWN) {
                active[0] = true;
                fired[0] = false;
                down[0] = ev.getRawX();
                down[1] = ev.getRawY();
                v.animate().cancel();
                v.animate().scaleX(0.93f).scaleY(0.93f).setDuration(85L).start();
                if (hold) {
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    if (ring != null) ring.fill(HOLD_MS);
                    main.postDelayed(holdFire, HOLD_MS);
                }
            } else if (act == MotionEvent.ACTION_MOVE) {
                if (active[0] && Math.hypot(ev.getRawX() - down[0], ev.getRawY() - down[1]) > dp(20)) {
                    active[0] = false;
                    main.removeCallbacks(holdFire);
                    if (ring != null) ring.cancel();
                }
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                main.removeCallbacks(holdFire);
                v.animate().cancel();
                v.animate().scaleX(1f).scaleY(1f).setDuration(240L).setInterpolator(new OvershootInterpolator(2.0f)).start();
                if (hold) {
                    if (!fired[0]) {
                        if (ring != null) ring.cancel();
                        if (act == MotionEvent.ACTION_UP && active[0]) {
                            toast("按住 0.5 秒执行" + label);
                        }
                    }
                } else if (act == MotionEvent.ACTION_UP && active[0]) {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    onControlActivated(id, false);
                }
                active[0] = false;
            }
            return true;
        });
    }

    private void onControlActivated(String id, boolean alreadyHeld) {
        ActionIconDrawable anim = animIcons.get(id);
        if (anim != null) anim.play();
        switch (id) {
            case "window": showWindowSheet(); return;
            case "ac": showAcSheet(); return;
            case "find": showFindSheet(); return;
            case "ble": showBleSheet(); return;
            case "purge": showPurgeSheet(); return;
            case "roof": showRoofSheet(); return;
        }
        if ("lock".equals(id)) {
            boolean wantUnlock = locked;
            String title = wantUnlock ? "确认解锁车辆？" : "确认锁定车辆？";
            String sub = BleKeyService.matchesVehicle(currentVin()) ? "将通过已连接的蓝牙钥匙执行" : "将通过领克云端下发远程指令";
            Runnable exec = () -> executeLockOrUnlock(wantUnlock);
            if (alreadyHeld) exec.run();
            else showConfirm(title, sub, wantUnlock ? "解锁" : "锁车", exec);
        } else if ("engine".equals(id)) {
            boolean wantStart = !engineOn;
            String title = wantStart ? "确认远程启动发动机？" : "确认远程熄火？";
            String sub = wantStart ? "将在安全驻车状态下启动发动机（10 分钟自动关闭）" : "将通过领克云端关闭发动机";
            Runnable exec = () -> sendCloudAction("engine", wantStart ? "engine_start_10" : "engine_stop", wantStart ? "远程启动" : "远程熄火");
            if (alreadyHeld) exec.run();
            else showConfirm(title, sub, wantStart ? "启动" : "熄火", exec);
        } else if ("trunk".equals(id)) {
            Runnable exec = () -> {
                if (BleKeyService.matchesVehicle(currentVin())) {
                    BleKeyService.command(this, 5);
                    toast("已通过蓝牙发送开尾门指令");
                } else {
                    sendCloudAction("trunk", "trunk_open", "开启尾门");
                }
            };
            if (alreadyHeld) exec.run();
            else showConfirm("确认开启尾门？", "请确认车尾周围留有足够开启空间", "开启尾门", exec);
        }
    }

    private void executeLockOrUnlock(boolean unlock) {
        if (BleKeyService.matchesVehicle(currentVin())) {
            BleKeyService.command(this, unlock ? 2 : 1);
            toast(unlock ? "已通过蓝牙发送解锁指令" : "已通过蓝牙发送锁车指令");
            return;
        }
        sendCloudAction("lock", unlock ? "unlock" : "lock", unlock ? "解锁" : "锁车");
    }

    private void sendCloudAction(String uiKey, String action, String label) {
        if (!isCloudLoggedIn()) {
            toast("请先登录领克云端账号");
            showLoginSheet();
            return;
        }
        pendingActions.add(uiKey);
        renderControls();
        io.execute(() -> {
            try {
                JSONObject resp = LynkCloudClient.control(this, action, null);
                JSONObject data = resp.optJSONObject("data");
                String sid = data == null ? "" : data.optString("sessionId", "");
                main.post(() -> {
                    pendingActions.remove(uiKey);
                    if ("lock".equals(action) || "unlock".equals(action)) {
                        locked = "lock".equals(action);
                        if (car3d != null) car3d.playLock(locked);
                    } else if (action.startsWith("find_")) {
                        if (car3d != null) car3d.playFind();
                    } else if (action.startsWith("ac_start") || "ac_cool".equals(action) || "ac_warm".equals(action)) {
                        acOn = true;
                        acMode = "ac_cool".equals(action) ? "cool" : "ac_warm".equals(action) ? "warm" : null;
                    } else if ("ac_stop".equals(action)) {
                        acOn = false;
                        acMode = null;
                    } else if ("win_close".equals(action)) {
                        winState = 0;
                    } else if ("win_ventilate".equals(action)) {
                        winState = 1;
                    } else if ("win_open".equals(action)) {
                        winState = 2;
                    } else if (action.startsWith("engine_start")) {
                        engineOn = true;
                    } else if ("engine_stop".equals(action)) {
                        engineOn = false;
                    }
                    renderStatus();
                    renderControls();
                    toast(label + "指令已下发");
                    if (!sid.isEmpty()) pollFeedback(sid, label);
                    main.postDelayed(() -> refreshStatus(false), 4000L);
                });
            } catch (Exception e) {
                main.post(() -> {
                    pendingActions.remove(uiKey);
                    renderControls();
                    toastLong(label + "失败：" + e.getMessage());
                });
            }
        });
    }

    private void pollFeedback(String sessionId, String label) {
        main.postDelayed(() -> io.execute(() -> {
            try {
                JSONArray list = LynkCloudClient.commandFeedback(this, sessionId);
                if (list.length() > 0) {
                    JSONObject item = list.optJSONObject(0);
                    String statusTxt = item == null ? "" : item.optString("status", item.optString("message", ""));
                    if (!statusTxt.isEmpty()) {
                        DebugLog.w("CLOUD", label + " 回执: " + statusTxt);
                    }
                }
            } catch (Exception ignored) { }
        }), 3000L);
    }

    // ---- CocoKey 4.4.0 Bottom Sheets ----

    private LinearLayout sheetBody(String title, String sub) {
        LinearLayout body = Ui.column(this);
        body.setPadding(dp(20), dp(10), dp(20), dp(20));
        body.setBackground(Ui.rr(this, cPanel, 32));

        View handle = new View(this);
        handle.setBackground(Ui.rr(this, cLine, 99));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(36), dp(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = dp(16);
        body.addView(handle, hlp);

        TextView tvTitle = Ui.tv(this, title, 20f, cText, true);
        tvTitle.setPadding(dp(4), 0, 0, dp(sub.isEmpty() ? 16 : 6));
        body.addView(tvTitle);
        if (!sub.isEmpty()) {
            TextView tvSub = Ui.tv(this, sub, 13.5f, cSub, false);
            tvSub.setPadding(dp(4), 0, dp(4), dp(16));
            body.addView(tvSub);
        }
        return body;
    }

    private Dialog openSheet(View body) {
        Dialog d = Ui.showSheet(this, body);
        openDialogs.add(d);
        d.setOnDismissListener(dialog -> {
            openDialogs.remove(d);
            if (tvBleSheetStatus != null && !d.isShowing()) {
                tvBleSheetStatus = null;
                bleSheetSwitch = null;
            }
        });
        return d;
    }

    private TextView pillBtn(String text, boolean accent) {
        TextView btn = Ui.tv(this, text, 15.5f, accent ? cOnAccent : cText, true);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(Ui.rr(this, accent ? cAccent : cFill, 99));
        Ui.spring(btn);
        return btn;
    }

    private void showConfirm(String title, String msg, String okText, Runnable onOk) {
        LinearLayout body = sheetBody(title, msg);
        LinearLayout row = Ui.row(this);
        final Dialog[] dlg = new Dialog[1];
        TextView cancel = pillBtn("取消", false);
        TextView ok = pillBtn(okText, true);
        cancel.setOnClickListener(v -> { if (dlg[0] != null) dlg[0].dismiss(); });
        ok.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (dlg[0] != null) dlg[0].dismiss();
            onOk.run();
        });
        row.addView(cancel, new LinearLayout.LayoutParams(0, dp(52), 1f));
        LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(0, dp(52), 1.4f);
        okLp.leftMargin = dp(10);
        row.addView(ok, okLp);
        body.addView(row);
        dlg[0] = openSheet(body);
    }

    // 1. Window 3-segment Sliding Pill Sheet (exact CocoKey 4.4.0 style)
    private void showWindowSheet() {
        LinearLayout body = sheetBody("车窗", "四个车窗一起控制");
        FrameLayout track = new FrameLayout(this);
        track.setBackground(Ui.rr(this, cFill, 34));
        track.setPadding(dp(5), dp(5), dp(5), dp(5));

        View indicator = new View(this);
        indicator.setBackground(Ui.rr(this, cOn, 29));
        track.addView(indicator);

        LinearLayout iconsRow = Ui.row(this);
        LinearLayout labelsRow = Ui.row(this);
        labelsRow.setPadding(dp(5), dp(10), dp(5), dp(6));

        int[] icons = {R.drawable.tb_win_closed, R.drawable.tb_win_vent, R.drawable.tb_win_open};
        String[] labels = {"全关", "通风", "打开"};
        String[] actions = {"win_close", "win_ventilate", "win_open"};
        ImageView[] ivs = new ImageView[3];
        TextView[] tvs = new TextView[3];
        int[] sel = {Math.max(0, Math.min(2, winState))};

        Runnable paint = () -> {
            for (int i = 0; i < 3; i++) {
                boolean active = i == sel[0];
                ivs[i].setColorFilter(active ? cOnInk : cSub);
                tvs[i].setTextColor(active ? cText : cSub);
                tvs[i].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            }
        };

        for (int i = 0; i < 3; i++) {
            final int idx = i;
            FrameLayout cell = new FrameLayout(this);
            ivs[i] = Ui.icon(this, icons[i], cSub);
            cell.addView(ivs[i], new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
            cell.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                sel[0] = idx;
                indicator.animate().translationX(indicator.getWidth() * idx).setDuration(300L)
                        .setInterpolator(new DecelerateInterpolator(2.0f)).start();
                paint.run();
                sendCloudAction("window", actions[idx], "车窗" + labels[idx]);
            });
            iconsRow.addView(cell, new LinearLayout.LayoutParams(0, -1, 1f));

            tvs[i] = Ui.tv(this, labels[i], 13.5f, cSub, false);
            tvs[i].setGravity(Gravity.CENTER);
            labelsRow.addView(tvs[i], new LinearLayout.LayoutParams(0, -2, 1f));
        }

        track.addView(iconsRow, new FrameLayout.LayoutParams(-1, -1));
        track.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int w = ((r - l) - dp(10)) / 3;
            if (w > 0 && (indicator.getLayoutParams() == null || indicator.getLayoutParams().width != w)) {
                indicator.setLayoutParams(new FrameLayout.LayoutParams(w, -1));
                indicator.setTranslationX(w * sel[0]);
            }
        });
        paint.run();

        body.addView(track, new LinearLayout.LayoutParams(-1, dp(64)));
        body.addView(labelsRow);
        openSheet(body);
    }

    // 2. AC & Collapsible Seat Heating Sheet (exact CocoKey 4.4.0 style)
    private void showAcSheet() {
        LinearLayout body = sheetBody("空调", "设定温度后远程开启");
        final Dialog[] dlg = new Dialog[1];

        LinearLayout tempRow = Ui.row(this);
        tempRow.setGravity(Gravity.CENTER);
        tempRow.setPadding(0, dp(4), 0, dp(16));

        TextView tvTemp = Ui.tv(this, acTemp + "°", 58f, cText, true);
        tvTemp.setGravity(Gravity.CENTER);
        tvTemp.setMinWidth(dp(145));

        SeekBar seek = new SeekBar(this);
        seek.setMax(15);
        seek.setProgress(acTemp - 17);
        seek.setProgressTintList(ColorStateList.valueOf(cAccent));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(cFill));
        seek.setThumbTintList(ColorStateList.valueOf(cAccent));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                acTemp = clampTemp(progress + 17);
                tvTemp.setText(acTemp + "°");
                uiPrefs.edit().putInt("ac_temp", acTemp).apply();
            }
        });

        View btnMinus = roundIconBtn(R.drawable.tb_remove, v -> {
            acTemp = clampTemp(acTemp - 1);
            seek.setProgress(acTemp - 17);
            tvTemp.setText(acTemp + "°");
            uiPrefs.edit().putInt("ac_temp", acTemp).apply();
        });
        View btnPlus = roundIconBtn(R.drawable.tb_add, v -> {
            acTemp = clampTemp(acTemp + 1);
            seek.setProgress(acTemp - 17);
            tvTemp.setText(acTemp + "°");
            uiPrefs.edit().putInt("ac_temp", acTemp).apply();
        });

        tempRow.addView(btnMinus, new LinearLayout.LayoutParams(dp(50), dp(50)));
        tempRow.addView(tvTemp);
        tempRow.addView(btnPlus, new LinearLayout.LayoutParams(dp(50), dp(50)));
        body.addView(tempRow);
        body.addView(seek, new LinearLayout.LayoutParams(-1, dp(44)));

        // Rapid cool / warm pills
        LinearLayout modeRow = Ui.row(this);
        modeRow.setPadding(0, dp(6), 0, dp(12));
        TextView btnCool = pillBtn("急速降温", false);
        TextView btnWarm = pillBtn("急速升温", false);
        btnCool.setOnClickListener(v -> {
            if (dlg[0] != null) dlg[0].dismiss();
            sendCloudAction("ac", "ac_cool", "急速降温");
        });
        btnWarm.setOnClickListener(v -> {
            if (dlg[0] != null) dlg[0].dismiss();
            sendCloudAction("ac", "ac_warm", "急速升温");
        });
        modeRow.addView(btnCool, new LinearLayout.LayoutParams(0, dp(48), 1f));
        LinearLayout.LayoutParams warmLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        warmLp.leftMargin = dp(10);
        modeRow.addView(btnWarm, warmLp);
        body.addView(modeRow);

        // Collapsible front seat heating (if supported)
        if (LynkCloudClient.isActionSupported(this, currentVin(), "seat_front-left_3")) {
            LinearLayout seatHeader = Ui.row(this);
            seatHeader.setPadding(dp(16), 0, dp(16), 0);
            seatHeader.setBackground(Ui.rr(this, cFill, 24));
            seatHeader.addView(Ui.icon(this, R.drawable.tb_seat_heat_left, cText), new LinearLayout.LayoutParams(dp(20), dp(20)));
            TextView tvSeat = Ui.tv(this, "前排座椅加热", 15f, cText, true);
            tvSeat.setPadding(dp(10), 0, 0, 0);
            seatHeader.addView(tvSeat, new LinearLayout.LayoutParams(0, -2, 1f));
            ImageView arrow = Ui.icon(this, R.drawable.tb_chevron_down, cSub);
            seatHeader.addView(arrow, new LinearLayout.LayoutParams(dp(18), dp(18)));

            LinearLayout seatPanel = Ui.column(this);
            seatPanel.setVisibility(View.GONE);
            seatPanel.setPadding(0, dp(8), 0, dp(8));
            seatPanel.addView(seatControlRow("主驾", "front-left", 0, dlg));
            seatPanel.addView(seatControlRow("副驾", "front-right", 1, dlg));

            seatHeader.setOnClickListener(v -> {
                boolean show = seatPanel.getVisibility() != View.VISIBLE;
                seatPanel.setVisibility(show ? View.VISIBLE : View.GONE);
                arrow.setRotation(show ? 180f : 0f);
            });
            LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(-1, dp(50));
            shLp.bottomMargin = dp(10);
            body.addView(seatHeader, shLp);
            body.addView(seatPanel);
        }

        // Start / Stop AC primary action row
        LinearLayout actionRow = Ui.row(this);
        TextView btnStop = pillBtn("关闭空调", false);
        TextView btnStart = pillBtn("开启 " + acTemp + "°C", true);
        btnStop.setOnClickListener(v -> {
            if (dlg[0] != null) dlg[0].dismiss();
            sendCloudAction("ac", "ac_stop", "关闭空调");
        });
        btnStart.setOnClickListener(v -> {
            if (dlg[0] != null) dlg[0].dismiss();
            sendCloudAction("ac", "ac_start_" + acTemp + "_10", "开启空调 " + acTemp + "°C");
        });
        actionRow.addView(btnStop, new LinearLayout.LayoutParams(0, dp(52), 1f));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(0, dp(52), 1.4f);
        stLp.leftMargin = dp(10);
        actionRow.addView(btnStart, stLp);
        body.addView(actionRow);

        dlg[0] = openSheet(body);
    }

    private View seatControlRow(String label, String pos, int idx, Dialog[] dlg) {
        LinearLayout row = Ui.row(this);
        row.setPadding(dp(6), dp(4), dp(6), dp(4));
        row.addView(Ui.tv(this, label, 14f, cSub, true), new LinearLayout.LayoutParams(dp(48), -2));
        String[] lvls = {"关", "1档", "2档", "3档"};
        for (int lv = 0; lv <= 3; lv++) {
            final int level = lv;
            TextView pill = Ui.tv(this, lvls[lv], 13f, seatHeat[idx] == lv ? cOnAccent : cText, true);
            pill.setGravity(Gravity.CENTER);
            pill.setBackground(Ui.rr(this, seatHeat[idx] == lv ? cAccent : cFill, 99));
            pill.setOnClickListener(v -> {
                seatHeat[idx] = level;
                if (dlg[0] != null) dlg[0].dismiss();
                sendCloudAction("ac", "seat_" + pos + "_" + level, label + "座椅加热" + lvls[level]);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
            lp.leftMargin = dp(6);
            row.addView(pill, lp);
        }
        return row;
    }

    private void showFindSheet() {
        LinearLayout body = sheetBody("寻车", "选择寻车提示方式");
        final Dialog[] dlg = new Dialog[1];
        LinearLayout grp = settingsGroup(body, "");
        String vin = currentVin();
        settingsRow(grp, R.drawable.tb_campaign, "鸣笛闪灯", "推荐", () -> {
            dlg[0].dismiss();
            if (BleKeyService.matchesVehicle(vin)) {
                BleKeyService.command(this, 6);
                if (car3d != null) car3d.playFind();
                toast("已通过蓝牙发送寻车指令");
            } else {
                sendCloudAction("find", "find_horn_light", "鸣笛闪灯");
            }
        });
        if (LynkCloudClient.isActionSupported(this, vin, "find_light")) {
            settingsRow(grp, R.drawable.tb_sparkles, "只闪灯", "安静模式", () -> {
                dlg[0].dismiss();
                sendCloudAction("find", "find_light", "闪灯寻车");
            });
        }
        if (LynkCloudClient.isActionSupported(this, vin, "find_horn")) {
            settingsRow(grp, R.drawable.tb_campaign, "只鸣笛", "", () -> {
                dlg[0].dismiss();
                sendCloudAction("find", "find_horn", "鸣笛寻车");
            });
        }
        dlg[0] = openSheet(body);
    }

    private void showPurgeSheet() {
        LinearLayout body = sheetBody("空气净化", "远程开启或关闭座舱 PM2.5 净化");
        final Dialog[] dlg = new Dialog[1];
        LinearLayout row = Ui.row(this);
        TextView stop = pillBtn("关闭净化", false);
        TextView start = pillBtn("开启净化", true);
        stop.setOnClickListener(v -> { dlg[0].dismiss(); sendCloudAction("purge", "air_purge_stop", "关闭空气净化"); });
        start.setOnClickListener(v -> { dlg[0].dismiss(); sendCloudAction("purge", "air_purge_start", "开启空气净化"); });
        row.addView(stop, new LinearLayout.LayoutParams(0, dp(52), 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1.4f);
        lp.leftMargin = dp(10);
        row.addView(start, lp);
        body.addView(row);
        dlg[0] = openSheet(body);
    }

    private void showRoofSheet() {
        LinearLayout body = sheetBody("天窗", "远程开启或关闭天窗");
        final Dialog[] dlg = new Dialog[1];
        LinearLayout row = Ui.row(this);
        TextView close = pillBtn("关闭天窗", false);
        TextView open = pillBtn("开启天窗", true);
        close.setOnClickListener(v -> { dlg[0].dismiss(); sendCloudAction("roof", "roof_close", "关闭天窗"); });
        open.setOnClickListener(v -> { dlg[0].dismiss(); sendCloudAction("roof", "roof_open", "开启天窗"); });
        row.addView(close, new LinearLayout.LayoutParams(0, dp(52), 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1.4f);
        lp.leftMargin = dp(10);
        row.addView(open, lp);
        body.addView(row);
        dlg[0] = openSheet(body);
    }

    // 3. Full Vehicle Status Sheet (with CocoKey 4.4.0 HomeGauges.Tyres top-down 06!)
    private void showFullStatusSheet() {
        LinearLayout body = sheetBody("完整车况", formatStatusTime(status.statusTime));

        HomeGauges.Tyres tyres = new HomeGauges.Tyres(this, topCarResForPaint(currentPaint()), cText, cSub, cGood, cBad);
        tyres.set(new String[]{status.tyreFL, status.tyreFR, status.tyreRL, status.tyreRR}, status.tyreWarn);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.bottomMargin = dp(14);
        body.addView(tyres, tlp);

        LinearLayout grp1 = settingsGroup(body, "车辆状态");
        infoRow(grp1, "门锁状态", status.hasDoorLockStatus ? (status.allDoorsLocked ? "全部已锁" : "未完全上锁") : "未知");
        infoRow(grp1, "车门 / 尾门 / 机盖", (status.anyDoorOpen ? "有车门未关" : "全关") + " · "
                + (status.trunkOpen ? "尾门开" : "尾门关") + " · " + (status.hoodOpen ? "机盖开" : "机盖关"));
        infoRow(grp1, "车窗", status.winDetail.isEmpty() ? (winState == 0 ? "全关" : winState == 1 ? "通风" : "未全关") : status.winDetail);
        infoRow(grp1, "蓄电池", (status.batteryVoltage.isEmpty() ? "—" : status.batteryVoltage + " V") + " · " + LynkCloudClient.batteryState(status));

        LinearLayout grp2 = settingsGroup(body, "里程与维保");
        infoRow(grp2, "总里程", status.odometer.isEmpty() ? "—" : status.odometer + " km");
        infoRow(grp2, "剩余续航 / 油量", (status.distanceToEmpty.isEmpty() ? "—" : status.distanceToEmpty + " km")
                + " · " + (status.fuelLevel.isEmpty() ? "—" : status.fuelLevel + " L"));
        infoRow(grp2, "平均油耗 / 车速", (status.avgFuel.isEmpty() ? "—" : status.avgFuel + " L/100km")
                + " · " + (status.avgSpeed.isEmpty() ? "—" : status.avgSpeed + " km/h"));
        infoRow(grp2, "车内 / 车外温度", (status.interiorTemp.isEmpty() ? "—" : status.interiorTemp + "°C")
                + " / " + (status.exteriorTemp.isEmpty() ? "—" : status.exteriorTemp + "°C"));
        infoRow(grp2, "机油 / 冷却液 / 水温", LynkCloudClient.oilLevel(status.engineOilLevel) + " · "
                + LynkCloudClient.fluidState(status.engineCoolantLevel, false) + " · "
                + (status.coolantTemp.isEmpty() ? "—" : status.coolantTemp + "°C"));
        infoRow(grp2, "距下次保养", (status.distanceToService.isEmpty() ? "—" : status.distanceToService + " km")
                + (status.daysToService.isEmpty() ? "" : " / " + status.daysToService + " 天"));

        TextView btnRef = pillBtn("立即刷新车况", true);
        final Dialog[] dlg = new Dialog[1];
        btnRef.setOnClickListener(v -> {
            dlg[0].dismiss();
            refreshStatus(true);
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, dp(50));
        rlp.topMargin = dp(12);
        body.addView(btnRef, rlp);
        dlg[0] = openSheet(body);
    }

    // 4. BLE Key & Proximity Unlock / Walk-Away Lock Sheet (with Bug 1 fixed!)
    private void showBleSheet() {
        LinearLayout body = sheetBody("蓝牙钥匙与无感进入", "靠近解锁、离车上锁由车端 DK1.5 模块结合蓝牙信号自动执行。");
        final Dialog[] dlg = new Dialog[1];

        KeyProfile key = KeyProfile.getActive(this);
        LinearLayout statusBox = Ui.column(this);
        statusBox.setPadding(dp(16), dp(14), dp(16), dp(14));
        statusBox.setBackground(Ui.rr(this, cFill, 20));
        tvBleSheetStatus = Ui.tv(this, BleKeyService.currentStatus, 15f, BleKeyService.isReady ? cGood : cText, true);
        statusBox.addView(tvBleSheetStatus);
        TextView tvKeyInfo = Ui.tv(this, key.isValid()
                ? "已就绪 · VIN " + maskVin(key.vin) + " · Key " + key.dkId
                : "本机尚未同步 DK1.5 蓝牙钥匙", 12.5f, cSub, false);
        tvKeyInfo.setPadding(0, dp(4), 0, 0);
        statusBox.addView(tvKeyInfo);
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(-1, -2);
        sblp.bottomMargin = dp(12);
        body.addView(statusBox, sblp);

        // Passive Entry Switch Row
        LinearLayout peRow = Ui.row(this);
        peRow.setPadding(dp(16), dp(12), dp(14), dp(12));
        peRow.setBackground(Ui.rr(this, cFill, 20));
        LinearLayout peText = Ui.column(this);
        peText.addView(Ui.tv(this, "靠近解锁 / 离车上锁", 15.5f, cText, true));
        peText.addView(Ui.tv(this, "后台保持蓝牙钥匙连接并自动开启车端 PE 开关", 12f, cSub, false));
        peRow.addView(peText, new LinearLayout.LayoutParams(0, -2, 1f));

        Switch sw = new Switch(this);
        bleSheetSwitch = sw;
        sw.setChecked(settings.getBoolean("passive_enabled", false));
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!buttonView.isPressed()) return;
            if (isChecked) {
                enablePassiveEntry();
            } else {
                settings.edit().putBoolean("passive_enabled", false).apply();
                BleKeyService.disconnect(this);
                renderConn();
                toast("已关闭靠近解锁与离车上锁");
            }
        });
        peRow.addView(sw);
        LinearLayout.LayoutParams pelp = new LinearLayout.LayoutParams(-1, -2);
        pelp.bottomMargin = dp(12);
        body.addView(peRow, pelp);

        // Key Management Group
        LinearLayout grp = settingsGroup(body, "钥匙管理");
        settingsRow(grp, R.drawable.tb_cloud, "从领克云端同步蓝牙钥匙", isCloudLoggedIn() ? "推荐" : "需先登录", () -> {
            if (!isCloudLoggedIn()) {
                dlg[0].dismiss();
                showLoginSheet();
                return;
            }
            dlg[0].dismiss();
            syncDigitalKeyFromCloud();
        });
        settingsRow(grp, R.drawable.tb_key, "导入本地 JSON 钥匙文件", "", () -> {
            dlg[0].dismiss();
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("*/*");
            startActivityForResult(pick, REQ_IMPORT_FILE);
        });
        if (key.isValid()) {
            settingsRow(grp, R.drawable.tb_refresh, "立即重连蓝牙钥匙", "", () -> {
                if (!settings.getBoolean("passive_enabled", false)) {
                    enablePassiveEntry();
                } else if (hasBleCorePermissions()) {
                    BleKeyService.connect(this);
                    toast("正在扫描连接车辆蓝牙");
                } else {
                    enablePassiveEntry();
                }
            });
            settingsRow(grp, R.drawable.tb_remove, "清除本机蓝牙钥匙", "仅删除本机缓存", () -> {
                dlg[0].dismiss();
                showConfirm("清除本机蓝牙钥匙？", "清除后需重新从云端同步或导入 JSON 才能使用蓝牙控车。", "清除", () -> {
                    settings.edit().putBoolean("passive_enabled", false).apply();
                    BleKeyService.disconnect(this);
                    KeyProfile.clear(this);
                    renderConn();
                    toast("已清除本机蓝牙钥匙");
                });
            });
        }
        dlg[0] = openSheet(body);
    }

    private void enablePassiveEntry() {
        if (!KeyProfile.getActive(this).isValid()) {
            if (bleSheetSwitch != null) bleSheetSwitch.setChecked(false);
            toast("请先同步或导入 DK1.5 蓝牙钥匙");
            return;
        }
        if (!hasBleCorePermissions()) {
            pendingPassiveEnable = true;
            requestBleCorePermissions();
            return;
        }
        activatePassiveNow();
        if (Build.VERSION.SDK_INT >= 29
                && checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ_BG_LOC);
        }
    }

    private void activatePassiveNow() {
        pendingPassiveEnable = false;
        settings.edit().putBoolean("passive_enabled", true).apply();
        if (bleSheetSwitch != null) bleSheetSwitch.setChecked(true);
        BleKeyService.connect(this);
        renderConn();
        toast("已启用靠近解锁 / 离车上锁，正在连接车辆");
    }

    private boolean hasBleCorePermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestBleCorePermissions() {
        List<String> req = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
                req.add(Manifest.permission.BLUETOOTH_SCAN);
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                req.add(Manifest.permission.BLUETOOTH_CONNECT);
        }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            req.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            req.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!req.isEmpty()) {
            requestPermissions(req.toArray(new String[0]), REQ_BLE_PERMS);
        } else {
            activatePassiveNow();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_BLE_PERMS) {
            if (pendingPassiveEnable && hasBleCorePermissions()) {
                activatePassiveNow();
                if (Build.VERSION.SDK_INT >= 29
                        && checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ_BG_LOC);
                }
            } else if (pendingPassiveEnable) {
                pendingPassiveEnable = false;
                if (bleSheetSwitch != null) bleSheetSwitch.setChecked(false);
                toastLong("需要授予蓝牙（附近设备）权限才能启用无感进入");
            }
        } else if (requestCode == REQ_BG_LOC) {
            if (checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                toast("未授后台定位：亮屏正常，锁屏后台感应可能受系统限制");
            }
        }
    }

    // 5. Car Appearance & 3D Model Sheet (CocoKey 4.4.0 style: 11 paints + custom 3D blue/green plate + intro!)
    private void showAppearanceSheet() {
        LinearLayout body = sheetBody("车模与外观", "领克 06 Relive 实时三维车模");
        final Dialog[] dlg = new Dialog[1];

        body.addView(Ui.tv(this, "车漆颜色", 12.5f, cSub, true));
        String curPaint = currentPaint();
        LinearLayout paintGrid = Ui.column(this);
        paintGrid.setPadding(0, dp(8), 0, dp(14));
        int i = 0;
        while (i < PAINTS.length) {
            LinearLayout row = Ui.row(this);
            if (i > 0) row.setPadding(0, dp(8), 0, 0);
            for (int j = i; j < i + 4; j++) {
                if (j < PAINTS.length) {
                    final String name = PAINTS[j][0];
                    final int hex = Color.parseColor(PAINTS[j][1]);
                    boolean selected = name.equals(curPaint);
                    LinearLayout item = Ui.column(this);
                    item.setGravity(Gravity.CENTER_HORIZONTAL);
                    View dot = new View(this);
                    dot.setBackground(selected ? Ui.rrStroke(this, hex, cAccent, 99) : Ui.rrStroke(this, hex, cLine, 99));
                    item.addView(dot, new LinearLayout.LayoutParams(dp(34), dp(34)));
                    TextView lbl = Ui.tv(this, name, 11f, selected ? cAccent : cSub, selected);
                    lbl.setPadding(0, dp(4), 0, 0);
                    item.addView(lbl);
                    item.setOnClickListener(v -> {
                        uiPrefs.edit().putString("paint_" + currentVin(), name).apply();
                        if (car3d != null) car3d.setPaint(name);
                        applyPalette();
                        renderAll();
                        dlg[0].dismiss();
                        toast("车漆已切换为 " + name);
                    });
                    row.addView(item, new LinearLayout.LayoutParams(0, -2, 1f));
                } else {
                    row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
                }
            }
            paintGrid.addView(row);
            i += 4;
        }
        body.addView(paintGrid);

        // Custom 3D License Plate
        body.addView(Ui.tv(this, "三维车牌", 12.5f, cSub, true));
        LinearLayout plateRow = Ui.row(this);
        plateRow.setPadding(0, dp(8), 0, dp(12));
        EditText etPlate = styledInput("例如 浙A·06666（留空隐藏）", currentPlate());
        plateRow.addView(etPlate, new LinearLayout.LayoutParams(0, dp(46), 1f));

        final String[] plc = {currentPlateColor()};
        TextView btnPlc = Ui.tv(this, "green".equals(plc[0]) ? "绿牌" : "蓝牌", 13.5f, 0xFFFFFFFF, true);
        btnPlc.setGravity(Gravity.CENTER);
        btnPlc.setBackground(Ui.rr(this, "green".equals(plc[0]) ? 0xFF16A34A : 0xFF1D4ED8, 14));
        btnPlc.setOnClickListener(v -> {
            plc[0] = "green".equals(plc[0]) ? "blue" : "green";
            btnPlc.setText("green".equals(plc[0]) ? "绿牌" : "蓝牌");
            btnPlc.setBackground(Ui.rr(this, "green".equals(plc[0]) ? 0xFF16A34A : 0xFF1D4ED8, 14));
        });
        LinearLayout.LayoutParams plcLp = new LinearLayout.LayoutParams(dp(64), dp(46));
        plcLp.leftMargin = dp(8);
        plateRow.addView(btnPlc, plcLp);

        TextView btnApplyPlate = pillBtn("应用", true);
        btnApplyPlate.setOnClickListener(v -> {
            String txt = etPlate.getText().toString().trim().toUpperCase(Locale.ROOT);
            uiPrefs.edit().putString("plate_" + currentVin(), txt).putString("plc_" + currentVin(), plc[0]).apply();
            if (car3d != null) car3d.setPlate(txt, plc[0]);
            renderHeader();
            dlg[0].dismiss();
            toast(txt.isEmpty() ? "已恢复默认车牌" : "车牌已更新为 " + txt);
        });
        LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(dp(72), dp(46));
        apLp.leftMargin = dp(8);
        plateRow.addView(btnApplyPlate, apLp);
        body.addView(plateRow);

        // Intro animation + theme
        LinearLayout grp = settingsGroup(body, "显示效果");
        String intro = currentIntro();
        settingsRow(grp, R.drawable.tb_play, "入场动画", "orbit".equals(intro) ? "镜头环绕" : "光影入场", () -> {
            String next = "orbit".equals(currentIntro()) ? "drive" : "orbit";
            uiPrefs.edit().putString("car_intro", next).apply();
            dlg[0].dismiss();
            if (car3d != null) car3d.playIntro(next);
            toast("入场动画：" + ("orbit".equals(next) ? "镜头环绕" : "光影入场"));
        });
        settingsRow(grp, R.drawable.tb_sparkles, "外观主题", dark ? "深色 OLED" : "浅色", () -> {
            dark = !dark;
            uiPrefs.edit().putBoolean("dark_theme", dark).apply();
            dlg[0].dismiss();
            applyPalette();
            applySystemBars();
            if (car3d != null) car3d.setTheme(dark);
            buildHome();
            renderAll();
        });

        dlg[0] = openSheet(body);
    }

    // 6. Settings Sheet
    private void showSettingsSheet() {
        LinearLayout body = sheetBody("设置", "Link06 · 领克直连");
        final Dialog[] dlg = new Dialog[1];

        LynkCloudClient.Session sess = LynkCloudClient.loadSession(this);
        LinearLayout grp1 = settingsGroup(body, "账号与车辆");
        settingsRow(grp1, R.drawable.tb_cloud, "领克云端账号", isCloudLoggedIn() ? maskAccount(sess.account) : "未登录", () -> {
            dlg[0].dismiss();
            showLoginSheet();
        });
        JSONArray vehicles = LynkCloudClient.cachedVehicles(this);
        if (vehicles.length() > 0) {
            JSONObject cur = LynkCloudClient.currentVehicle(this);
            settingsRow(grp1, R.drawable.tb_car, "当前车辆", cur == null ? "选择车辆" : LynkCloudClient.vehicleLabel(cur), () -> {
                dlg[0].dismiss();
                showVehiclePickerSheet();
            });
        }

        LinearLayout grp2 = settingsGroup(body, "控车与钥匙");
        settingsRow(grp2, R.drawable.tb_bluetooth, "蓝牙钥匙与无感进入",
                settings.getBoolean("passive_enabled", false) ? "已开启" : "未开启", () -> {
                    dlg[0].dismiss();
                    showBleSheet();
                });
        settingsRow(grp2, R.drawable.tb_palette, "车模外观与车牌", currentPaint(), () -> {
            dlg[0].dismiss();
            showAppearanceSheet();
        });
        settingsRow(grp2, R.drawable.tb_tune, "长按防误触", holdSummary(), () -> {
            dlg[0].dismiss();
            showHoldConfigSheet();
        });
        settingsRow(grp2, R.drawable.tb_info, "车辆支持能力（只读）", "查看 TSP 能力表", () -> {
            dlg[0].dismiss();
            showCapabilitiesSheet();
        });

        if (isCloudLoggedIn()) {
            TextView logout = pillBtn("退出云端登录", false);
            logout.setTextColor(cBad);
            logout.setOnClickListener(v -> {
                dlg[0].dismiss();
                showConfirm("退出云端账号？", "将清除本机登录令牌，本地蓝牙钥匙不受影响。", "退出", () -> {
                    LynkCloudClient.clearSession(this);
                    status = new LynkCloudClient.VehicleStatus();
                    renderAll();
                    toast("已退出登录");
                });
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(50));
            lp.topMargin = dp(12);
            body.addView(logout, lp);
        }

        dlg[0] = openSheet(body);
    }

    private void showLoginSheet() {
        LinearLayout body = sheetBody("登录领克账号", "直连领克官方接口，凭据仅加密保存在本机。");
        final Dialog[] dlg = new Dialog[1];

        EditText etAccount = styledInput("手机号 / 领克账号", LynkCloudClient.loadSession(this).account);
        etAccount.setInputType(InputType.TYPE_CLASS_TEXT);
        body.addView(etAccount, marginBottom(dp(48), dp(10)));

        EditText etPwd = styledInput("密码（或右侧获取短信验证码）", "");
        etPwd.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        body.addView(etPwd, marginBottom(dp(48), dp(10)));

        final String[] smsCertify = {""};
        LinearLayout smsRow = Ui.row(this);
        EditText etSms = styledInput("短信验证码", "");
        etSms.setInputType(InputType.TYPE_CLASS_NUMBER);
        smsRow.addView(etSms, new LinearLayout.LayoutParams(0, dp(48), 1f));
        TextView btnSendSms = pillBtn("发验证码", false);
        btnSendSms.setOnClickListener(v -> {
            String phone = etAccount.getText().toString().trim();
            if (phone.length() < 6) {
                toast("请先输入手机号");
                return;
            }
            sendSmsWithGeeTest(phone, smsCertify);
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(106), dp(48));
        slp.leftMargin = dp(8);
        smsRow.addView(btnSendSms, slp);
        body.addView(smsRow, marginBottom(-2, dp(14)));

        LinearLayout btnRow = Ui.row(this);
        TextView btnSmsLogin = pillBtn("验证码登录", false);
        TextView btnPwdLogin = pillBtn("密码登录", true);
        btnPwdLogin.setOnClickListener(v -> {
            String acc = etAccount.getText().toString().trim();
            String pwd = etPwd.getText().toString();
            if (acc.isEmpty() || pwd.isEmpty()) {
                toast("请输入账号和密码");
                return;
            }
            toast("正在登录…");
            io.execute(() -> {
                try {
                    LynkCloudClient.loginWithPassword(this, acc, pwd);
                    LynkCloudClient.getVehicles(this);
                    main.post(() -> {
                        if (dlg[0] != null) dlg[0].dismiss();
                        toast("登录成功");
                        onLoginSuccess();
                    });
                } catch (Exception e) {
                    main.post(() -> toastLong("登录失败：" + e.getMessage()));
                }
            });
        });
        btnSmsLogin.setOnClickListener(v -> {
            String phone = etAccount.getText().toString().trim();
            String code = etSms.getText().toString().trim();
            if (phone.isEmpty() || code.isEmpty()) {
                toast("请输入手机号和验证码");
                return;
            }
            toast("正在验证登录…");
            io.execute(() -> {
                try {
                    if (!smsCertify[0].isEmpty()) {
                        LynkCloudClient.loginWithAppServicesSms(this, phone, code, smsCertify[0]);
                    } else {
                        LynkCloudClient.loginWithSmsCode(this, phone, code);
                    }
                    LynkCloudClient.getVehicles(this);
                    main.post(() -> {
                        if (dlg[0] != null) dlg[0].dismiss();
                        toast("登录成功");
                        onLoginSuccess();
                    });
                } catch (Exception e) {
                    main.post(() -> toastLong("验证码登录失败：" + e.getMessage()));
                }
            });
        });
        btnRow.addView(btnSmsLogin, new LinearLayout.LayoutParams(0, dp(52), 1f));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, dp(52), 1.2f);
        plp.leftMargin = dp(10);
        btnRow.addView(btnPwdLogin, plp);
        body.addView(btnRow);

        dlg[0] = openSheet(body);
    }

    private void sendSmsWithGeeTest(String phone, String[] certifyOut) {
        toast("正在拉取官方安全验证…");
        io.execute(() -> {
            try {
                JSONObject cfg = LynkCloudClient.fetchGeeTestConfig();
                main.post(() -> {
                    CaptchaDialog dialog = new CaptchaDialog(this, cfg, result -> {
                        String lot = result.getString("lot_number");
                        String out = result.getString("captcha_output");
                        String pass = result.getString("pass_token");
                        String gen = result.getString("gen_time");
                        io.execute(() -> {
                            try {
                                String cert = LynkCloudClient.validateGeeTestAndSendSms(phone, lot, out, pass, gen);
                                certifyOut[0] = cert == null ? "" : cert;
                                main.post(() -> toast("验证码已发送"));
                            } catch (Exception e) {
                                main.post(() -> toastLong("发送失败：" + e.getMessage()));
                            }
                        });
                    });
                    dialog.show();
                });
            } catch (Exception e) {
                main.post(() -> toastLong("拉取验证码失败：" + e.getMessage()));
            }
        });
    }

    private void onLoginSuccess() {
        JSONObject vehicle = LynkCloudClient.currentVehicle(this);
        String matched = Car3DView.matchVehiclePaint(vehicle);
        if (!matched.isEmpty() && uiPrefs.getString("paint_" + currentVin(), "").isEmpty()) {
            if (car3d != null) car3d.setPaint(matched);
            applyPalette();
        }
        renderAll();
        refreshStatus(true);
    }

    private void showVehiclePickerSheet() {
        LinearLayout body = sheetBody("切换车辆", "选择要控制的车辆");
        final Dialog[] dlg = new Dialog[1];
        LinearLayout grp = settingsGroup(body, "");
        JSONArray list = LynkCloudClient.cachedVehicles(this);
        String activeVin = currentVin();
        for (int i = 0; i < list.length(); i++) {
            JSONObject v = list.optJSONObject(i);
            if (v == null) continue;
            String vin = v.optString("vin");
            settingsRow(grp, R.drawable.tb_car, LynkCloudClient.vehicleLabel(v),
                    vin.equalsIgnoreCase(activeVin) ? "当前" : maskVin(vin), () -> {
                        LynkCloudClient.selectVehicle(this, v);
                        dlg[0].dismiss();
                        if (car3d != null) {
                            car3d.setPaint(currentPaint());
                            car3d.setPlate(currentPlate(), currentPlateColor());
                        }
                        applyPalette();
                        renderAll();
                        refreshStatus(true);
                    });
        }
        dlg[0] = openSheet(body);
    }

    private void showMetricPickerSheet() {
        LinearLayout body = sheetBody("首页车况", "最多选 8 项，按点选顺序排列");
        List<String> selected = metricIds();
        List<TextView> chips = new ArrayList<>();
        Runnable repaint = () -> {
            for (int i = 0; i < METRICS.length; i++) {
                int pos = selected.indexOf(METRICS[i][0]);
                TextView tv = chips.get(i);
                tv.setText(pos >= 0 ? (pos + 1) + " · " + METRICS[i][1] : METRICS[i][1]);
                tv.setTextColor(pos >= 0 ? cAccent : cText);
                tv.setBackground(pos >= 0 ? Ui.rrStroke(this, cFill, cAccent, 99) : Ui.rr(this, cFill, 99));
            }
        };
        LinearLayout row = null;
        for (int i = 0; i < METRICS.length; i++) {
            if (i % 3 == 0) {
                row = Ui.row(this);
                row.setPadding(0, 0, 0, dp(8));
                body.addView(row);
            }
            final String id = METRICS[i][0];
            TextView chip = Ui.tv(this, METRICS[i][1], 13.5f, cText, true);
            chip.setGravity(Gravity.CENTER);
            Ui.spring(chip);
            chip.setOnClickListener(v -> {
                if (selected.contains(id)) {
                    if (selected.size() <= 1) return;
                    selected.remove(id);
                } else {
                    if (selected.size() >= 8) {
                        toast("最多 8 项");
                        return;
                    }
                    selected.add(id);
                }
                uiPrefs.edit().putString("home_metrics", TextUtils.join(",", selected)).apply();
                repaint.run();
                renderCard();
            });
            chips.add(chip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
            if (i % 3 != 2) lp.rightMargin = dp(8);
            row.addView(chip, lp);
        }
        repaint.run();
        openSheet(body);
    }

    private void showHoldConfigSheet() {
        LinearLayout body = sheetBody("长按防误触", "设为“长按”的按键需按住 0.5 秒、圆环走满才执行，直接跳过弹窗确认。");
        LinearLayout list = Ui.column(this);
        body.addView(list);
        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            list.removeAllViews();
            for (String[] item : HOLDABLE) {
                boolean on = needsHold(item[0]);
                LinearLayout row = Ui.row(this);
                row.setPadding(dp(16), dp(10), dp(12), dp(10));
                row.setBackground(Ui.rr(this, cFill, 20));
                row.addView(Ui.tv(this, item[1], 15f, cText, false), new LinearLayout.LayoutParams(0, -2, 1f));
                TextView badge = Ui.tv(this, on ? "长按" : "点按确认", 12.5f, on ? cOnInk : cSub, true);
                badge.setGravity(Gravity.CENTER);
                badge.setBackground(Ui.rr(this, on ? cOn : cPanel, 99));
                row.addView(badge, new LinearLayout.LayoutParams(dp(78), dp(34)));
                row.setOnClickListener(v -> {
                    toggleHold(item[0]);
                    rebuild[0].run();
                    renderControls();
                });
                list.addView(row, marginBottom(-2, dp(8)));
            }
        };
        rebuild[0].run();
        openSheet(body);
    }

    private void showCapabilitiesSheet() {
        LinearLayout body = sheetBody("车辆能力清单", "来自领克官方 capability 接口（只读）");
        JSONObject caps = LynkCloudClient.cachedCapabilities(this, currentVin());
        if (caps == null || caps.length() == 0) {
            body.addView(Ui.tv(this, "尚未拉取车辆能力，下拉刷新首页车况后将自动同步。", 13.5f, cSub, false));
        } else {
            StringBuilder supported = new StringBuilder();
            StringBuilder unsupported = new StringBuilder();
            Iterator<String> it = caps.keys();
            while (it.hasNext()) {
                String k = it.next();
                JSONObject o = caps.optJSONObject(k);
                if (o == null) continue;
                String entry = k + (o.optString("show").isEmpty() ? "" : "(" + o.optString("show") + ")");
                if (o.optBoolean("on", false)) {
                    if (supported.length() > 0) supported.append("、");
                    supported.append(entry);
                } else {
                    if (unsupported.length() > 0) unsupported.append("、");
                    unsupported.append(entry);
                }
            }
            body.addView(Ui.tv(this, "已启用", 13f, cGood, true));
            TextView tv1 = Ui.tv(this, supported.length() == 0 ? "无" : supported.toString(), 12f, cText, false);
            tv1.setPadding(0, dp(4), 0, dp(12));
            body.addView(tv1);
            body.addView(Ui.tv(this, "未启用", 13f, cSub, true));
            TextView tv2 = Ui.tv(this, unsupported.length() == 0 ? "无" : unsupported.toString(), 12f, cSub, false);
            tv2.setPadding(0, dp(4), 0, 0);
            body.addView(tv2);
        }
        openSheet(body);
    }

    private void showTripsSheet() {
        if (!isCloudLoggedIn()) {
            toast("请先登录领克云端账号");
            showLoginSheet();
            return;
        }
        LinearLayout body = sheetBody("近 30 天行程", "来自领克官方行程日志");
        LinearLayout list = Ui.column(this);
        TextView loading = Ui.tv(this, "正在读取行程…", 13.5f, cSub, false);
        list.addView(loading);
        body.addView(list);
        openSheet(body);

        loadTripPage(list, 1);
    }

    private void loadTripPage(LinearLayout container, int page) {
        io.execute(() -> {
            try {
                TripLog.Page p = LynkCloudClient.getTripLogs(this, page);
                main.post(() -> {
                    if (page == 1) container.removeAllViews();
                    if (p.records.isEmpty() && page == 1) {
                        container.addView(Ui.tv(this, "近 30 天暂无行程记录", 14f, cSub, false));
                        return;
                    }
                    SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                    for (TripLog t : p.records) {
                        LinearLayout card = Ui.column(this);
                        card.setPadding(dp(14), dp(12), dp(14), dp(12));
                        card.setBackground(Ui.rr(this, cFill, 18));
                        String time = t.startTime > 0 ? fmt.format(new Date(t.startTime)) : "—";
                        String dist = Double.isNaN(t.distance) ? "—" : String.format(Locale.ROOT, "%.1f km", t.distance);
                        String fuel = Double.isNaN(t.fuel) ? "" : String.format(Locale.ROOT, " · %.2f L", t.fuel);
                        String spd = Double.isNaN(t.averageSpeed) ? "" : String.format(Locale.ROOT, " · 均速 %.0f", t.averageSpeed);
                        card.addView(Ui.tv(this, time + "   " + dist + fuel + spd, 14f, cText, true));
                        String route = (t.startAddress.isEmpty() ? "起点未知" : t.startAddress) + " → "
                                + (t.endAddress.isEmpty() ? "终点未知" : t.endAddress);
                        TextView tvRoute = Ui.tv(this, route, 12f, cSub, false);
                        tvRoute.setPadding(0, dp(4), 0, 0);
                        card.addView(tvRoute);
                        container.addView(card, marginBottom(-2, dp(8)));
                    }
                    if (p.hasMore()) {
                        TextView more = pillBtn("加载更多行程", false);
                        more.setOnClickListener(v -> {
                            container.removeView(more);
                            loadTripPage(container, page + 1);
                        });
                        container.addView(more, new LinearLayout.LayoutParams(-1, dp(44)));
                    }
                });
            } catch (Exception e) {
                main.post(() -> {
                    container.removeAllViews();
                    container.addView(Ui.tv(this, "行程加载失败：" + e.getMessage(), 13.5f, cBad, false));
                });
            }
        });
    }

    // ---- Cloud & Key Operations ----

    private void refreshStatus(boolean feedback) {
        if (!isCloudLoggedIn()) return;
        lastRefreshAt = SystemClock.elapsedRealtime();
        io.execute(() -> {
            try {
                String vin = currentVin();
                if (vin.isEmpty()) {
                    LynkCloudClient.getVehicles(this);
                    vin = currentVin();
                }
                if (LynkCloudClient.cachedCapabilities(this, vin) == null) {
                    try { LynkCloudClient.refreshCapabilities(this, vin); } catch (Exception ignored) { }
                }
                LynkCloudClient.VehicleStatus fresh = LynkCloudClient.getVehicleStatus(this, vin);
                if (BleKeyService.matchesVehicle(vin)) {
                    fresh = BleKeyService.snapshot(fresh);
                }
                final LynkCloudClient.VehicleStatus result = fresh;
                main.post(() -> {
                    status = result;
                    if (result.hasDoorLockStatus) locked = result.allDoorsLocked;
                    engineOn = "engine_running".equals(result.engineStatus);
                    trunkOpen = result.trunkOpen;
                    if (result.winState >= 0) winState = result.winState;
                    if (result.preClimateKnown) acOn = result.preClimateActive;
                    if (result.seatHeatDrv >= 0) seatHeat[0] = result.seatHeatDrv;
                    if (result.seatHeatPass >= 0) seatHeat[1] = result.seatHeatPass;
                    if (car3d != null) car3d.update(result, false);
                    renderAll();
                    if (feedback) toast("车况已刷新");
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (feedback) toastLong("刷新失败：" + e.getMessage());
                });
            }
        });
    }

    private void syncBleSnapshot() {
        if (BleKeyService.hasVehicleStatus && BleKeyService.matchesVehicle(currentVin())) {
            status = BleKeyService.snapshot(status);
            locked = BleKeyService.carAllLocked;
            trunkOpen = status.trunkOpen;
            if (status.winState >= 0) winState = status.winState;
            if (car3d != null) car3d.update(status, false);
        }
    }

    private void syncDigitalKeyFromCloud() {
        toast("正在同步 DK1.5 蓝牙钥匙…");
        io.execute(() -> {
            try {
                LynkCloudClient.FetchedKey fk = LynkCloudClient.fetchDigitalKey(this, null, null);
                KeyProfile.saveCustomProfile(this, fk.vin, fk.mobileId, fk.txKey, fk.idKey, fk.dkHex);
                main.post(() -> {
                    toast("蓝牙钥匙同步成功");
                    renderConn();
                    if (settings.getBoolean("passive_enabled", false) && hasBleCorePermissions()) {
                        BleKeyService.connect(this);
                    }
                });
            } catch (Exception e) {
                main.post(() -> toastLong("钥匙同步失败：" + e.getMessage()));
            }
        });
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction()) || intent.getData() == null) return;
        importKeyUri(intent.getData());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_IMPORT_FILE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            importKeyUri(data.getData());
        }
    }

    private void importKeyUri(Uri uri) {
        io.execute(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IllegalStateException("无法打开文件");
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0 && out.size() < 65536) out.write(buf, 0, n);
                JSONObject o = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
                KeyProfile.saveCustomProfile(this, o.optString("vin"), o.optString("mobileId"),
                        o.optString("txKey"), o.optString("idKey"), o.optString("digitalKey", o.optString("dkHex")));
                main.post(() -> {
                    toast("蓝牙钥匙导入成功");
                    renderConn();
                });
            } catch (Exception e) {
                main.post(() -> toastLong("钥匙导入失败：" + e.getMessage()));
            }
        });
    }

    // ---- Small UI Helpers ----

    private LinearLayout settingsGroup(LinearLayout parent, String title) {
        if (!title.isEmpty()) {
            TextView lbl = Ui.tv(this, title, 12f, cSub, true);
            lbl.setPadding(dp(6), dp(8), 0, dp(6));
            parent.addView(lbl);
        }
        LinearLayout grp = Ui.column(this);
        grp.setBackground(Ui.rr(this, cFill, 20));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(8);
        parent.addView(grp, lp);
        return grp;
    }

    private void settingsRow(LinearLayout group, int iconRes, String title, String value, Runnable onClick) {
        if (group.getChildCount() > 0) {
            View div = new View(this);
            div.setBackgroundColor(cLine);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, 1);
            dlp.leftMargin = dp(48);
            group.addView(div, dlp);
        }
        LinearLayout row = Ui.row(this);
        row.setPadding(dp(14), dp(14), dp(12), dp(14));
        row.addView(Ui.icon(this, iconRes, cText), new LinearLayout.LayoutParams(dp(20), dp(20)));
        TextView tvTitle = Ui.tv(this, title, 15f, cText, false);
        tvTitle.setPadding(dp(12), 0, dp(8), 0);
        row.addView(tvTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        if (!value.isEmpty()) {
            TextView tvVal = Ui.tv(this, value, 13f, cSub, false);
            tvVal.setPadding(0, 0, dp(4), 0);
            row.addView(tvVal);
        }
        row.addView(Ui.icon(this, R.drawable.tb_chevron_right, cFaint), new LinearLayout.LayoutParams(dp(16), dp(16)));
        row.setOnClickListener(v -> onClick.run());
        group.addView(row);
    }

    private void infoRow(LinearLayout group, String label, String val) {
        if (group.getChildCount() > 0) {
            View div = new View(this);
            div.setBackgroundColor(cLine);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, 1);
            dlp.leftMargin = dp(14);
            group.addView(div, dlp);
        }
        LinearLayout row = Ui.row(this);
        row.setPadding(dp(14), dp(11), dp(14), dp(11));
        row.addView(Ui.tv(this, label, 13.5f, cSub, false), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView tvVal = Ui.tv(this, val, 13.5f, cText, true);
        tvVal.setGravity(Gravity.END);
        row.addView(tvVal);
        group.addView(row);
    }

    private EditText styledInput(String hint, String value) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value);
        et.setTextSize(15f);
        et.setTextColor(cText);
        et.setHintTextColor(cFaint);
        et.setSingleLine(true);
        et.setPadding(dp(14), 0, dp(14), 0);
        et.setBackground(Ui.rr(this, cFill, 14));
        return et;
    }

    private View roundIconBtn(int iconRes, View.OnClickListener click) {
        FrameLayout btn = new FrameLayout(this);
        btn.setBackground(Ui.rr(this, cFill, 99));
        btn.addView(Ui.icon(this, iconRes, cText), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        btn.setOnClickListener(click);
        Ui.spring(btn);
        return btn;
    }

    private List<String> metricIds() {
        List<String> list = new ArrayList<>();
        for (String id : uiPrefs.getString("home_metrics", DEF_METRICS).split(",")) {
            if (!metricLabel(id).isEmpty() && !list.contains(id) && list.size() < 8) list.add(id);
        }
        if (list.isEmpty()) list.addAll(Arrays.asList(DEF_METRICS.split(",")));
        return list;
    }

    private static String metricLabel(String id) {
        for (String[] pair : METRICS) if (pair[0].equals(id)) return pair[1];
        return "";
    }

    private static int topCarResForPaint(String paint) {
        for (int i = 0; i < TOP_PAINTS.length; i++) {
            if (TOP_PAINTS[i].equals(paint)) return TOP_RES[i];
        }
        return R.drawable.car_top_6;
    }

    private boolean needsHold(String id) {
        String raw = uiPrefs.getString("hold_ids", "");
        return !raw.isEmpty() && ("," + raw + ",").contains("," + id + ",");
    }

    private void toggleHold(String id) {
        StringBuilder sb = new StringBuilder();
        for (String[] item : HOLDABLE) {
            boolean keep = item[0].equals(id) ? !needsHold(id) : needsHold(item[0]);
            if (keep) {
                if (sb.length() > 0) sb.append(',');
                sb.append(item[0]);
            }
        }
        uiPrefs.edit().putString("hold_ids", sb.toString()).apply();
    }

    private String holdSummary() {
        StringBuilder sb = new StringBuilder();
        for (String[] item : HOLDABLE) {
            if (needsHold(item[0])) {
                if (sb.length() > 0) sb.append("、");
                sb.append(item[1].split(" / ")[0]);
            }
        }
        return sb.length() == 0 ? "点按确认" : sb.toString();
    }

    private static int clampTemp(int t) {
        return Math.max(17, Math.min(32, t));
    }

    private static String formatStatusTime(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        try {
            long ts = Long.parseLong(raw.trim());
            if (ts < 100_000_000_000L) ts *= 1000L;
            return new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date(ts));
        } catch (Exception ignored) {
            return raw;
        }
    }

    private static String maskVin(String vin) {
        if (vin == null || vin.length() < 8) return "";
        return vin.substring(0, 4) + "…" + vin.substring(vin.length() - 4);
    }

    private static String maskAccount(String acc) {
        if (acc == null || acc.length() < 6) return acc == null ? "" : acc;
        return acc.substring(0, 3) + "****" + acc.substring(acc.length() - 4);
    }

    private LinearLayout.LayoutParams marginBottom(int h, int bottomPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, h);
        lp.bottomMargin = bottomPx;
        return lp;
    }

    private int dp(int v) {
        return Ui.dp(this, v);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private void toastLong(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    // ---- Animated 0.5s HoldRing (CocoKey 4.4.0 style) ----
    private final class HoldRing extends View {
        private final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int color;
        private float progress;
        private ValueAnimator anim;

        HoldRing(int color) {
            super(MainActivity.this);
            this.color = color;
            pt.setStyle(Paint.Style.STROKE);
            pt.setStrokeCap(Paint.Cap.ROUND);
            pt.setStrokeWidth(getResources().getDisplayMetrics().density * 2.5f);
        }

        void fill(long ms) {
            animateTo(1f, Math.max(1L, Math.round(ms * (1f - progress))), new LinearInterpolator());
        }

        void cancel() {
            animateTo(0f, 180L, new DecelerateInterpolator());
        }

        void done() {
            progress = 1f;
            invalidate();
            postDelayed(() -> animateTo(0f, 240L, new DecelerateInterpolator()), 200L);
        }

        private void animateTo(float to, long ms, android.animation.TimeInterpolator interp) {
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(progress, to);
            anim.setDuration(ms);
            anim.setInterpolator(interp);
            anim.addUpdateListener(a -> {
                progress = (Float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            float pad = (pt.getStrokeWidth() / 2f) + dp(1);
            RectF rect = new RectF(pad, pad, getWidth() - pad, getHeight() - pad);
            pt.setColor((color & 0xFFFFFF) | 0x38000000);
            canvas.drawOval(rect, pt);
            if (progress > 0f) {
                pt.setColor(color);
                canvas.drawArc(rect, -90f, progress * 360f, false, pt);
            }
        }
    }
}
