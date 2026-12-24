package dev.link06.carcontrol;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class Ui {
    // Kept for CaptchaDialog compatibility
    static final int BG = 0xFF000000;
    static final int CARD = 0xFF18181B;
    static final int CARD_2 = 0xFF232327;
    static final int TEXT = 0xFFF7F7F8;
    static final int MUTED = 0xFF9A9AA2;
    static final int ACCENT = 0xFF6BD87A;
    static final int WARN = 0xFFF59E0B;
    static final int DANGER = 0xFFF87171;
    static final int OUTLINE = 0x25FFFFFF;

    private Ui() {
    }

    static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context context, String value, float size, int color) {
        return tv(context, value, size, color, false);
    }

    static TextView tv(Context context, String value, float size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    static TextView title(Context context, String value) {
        return tv(context, value, 22, TEXT, true);
    }

    static TextView button(Context context, String value) {
        TextView view = tv(context, value, 15.5f, TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(context, 48));
        view.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        view.setBackground(clickable(CARD_2, 99, OUTLINE));
        view.setClickable(true);
        view.setFocusable(true);
        spring(view);
        return view;
    }

    static TextView primary(Context context, String value) {
        TextView view = button(context, value);
        view.setTextColor(0xFF0B0B0D);
        view.setBackground(clickable(ACCENT, 99, ACCENT));
        return view;
    }

    static ImageView icon(Context context, int res, int color) {
        ImageView view = new ImageView(context);
        view.setImageResource(res);
        view.setColorFilter(color);
        return view;
    }

    static LinearLayout column(Context context) {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    static LinearLayout row(Context context) {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.HORIZONTAL);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    static GradientDrawable rr(Context context, int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(context, radiusDp));
        return d;
    }

    static GradientDrawable rrStroke(Context context, int fill, int stroke, int radiusDp) {
        GradientDrawable d = rr(context, fill, radiusDp);
        d.setStroke(Math.max(1, dp(context, 1)), stroke);
        return d;
    }

    static GradientDrawable round(int color, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius * android.content.res.Resources.getSystem().getDisplayMetrics().density);
        if (stroke != 0) d.setStroke(1, stroke);
        return d;
    }

    static StateListDrawable clickable(int color, int radius, int stroke) {
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_pressed}, round(0xFF2E2E34, radius, stroke));
        d.addState(new int[]{}, round(color, radius, stroke));
        return d;
    }

    @SuppressLint("ClickableViewAccessibility")
    static void spring(View view) {
        view.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().cancel();
                v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(85L).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().cancel();
                v.animate().scaleX(1f).scaleY(1f).setDuration(240L)
                        .setInterpolator(new OvershootInterpolator(2.0f)).start();
            }
            return false;
        });
    }

    static final class MaxScroll extends ScrollView {
        private final int maxH;

        MaxScroll(Context context, int maxH) {
            super(context);
            this.maxH = maxH;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int mode = MeasureSpec.getMode(heightMeasureSpec);
            int size = mode == MeasureSpec.UNSPECIFIED ? maxH : Math.min(maxH, MeasureSpec.getSize(heightMeasureSpec));
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(size, MeasureSpec.AT_MOST));
        }
    }

    static Dialog showSheet(Activity activity, View body) {
        Dialog dialog = new Dialog(activity, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout wrapper = new FrameLayout(activity);
        int pad = dp(activity, 8);
        wrapper.setPadding(pad, 0, pad, pad);
        View content = body;
        if (!(body instanceof ScrollView)) {
            MaxScroll scroll = new MaxScroll(activity, Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.88f));
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            scroll.addView(body, new FrameLayout.LayoutParams(-1, -2));
            content = scroll;
        }
        wrapper.addView(content, new FrameLayout.LayoutParams(-1, -2));
        dialog.setContentView(wrapper);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setGravity(Gravity.BOTTOM);
            window.getDecorView().setPadding(0, 0, 0, 0);
            window.setLayout(activity.getResources().getDisplayMetrics().widthPixels, -2);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.dimAmount = 0.55f;
            lp.windowAnimations = android.R.style.Animation_InputMethod;
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setAttributes(lp);
        }
        return dialog;
    }
}
