package dev.link06.carcontrol;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

final class PullRefreshScrollView extends ScrollView {
    interface OnRefreshListener {
        void onRefresh();
    }

    private final LinearLayout container;
    private final LinearLayout header;
    private final TextView label;
    private final ProgressBar progress;
    private final int trigger;
    private final int touchSlop;
    private float initialY;
    private boolean pulling;
    private boolean refreshing;
    private OnRefreshListener listener;

    PullRefreshScrollView(Context context) {
        super(context);
        trigger = Ui.dp(context, 64);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        header = Ui.row(context);
        header.setGravity(android.view.Gravity.CENTER);
        progress = new ProgressBar(context, null, android.R.attr.progressBarStyleSmall);
        progress.setVisibility(GONE);
        header.addView(progress, new LinearLayout.LayoutParams(Ui.dp(context, 24), Ui.dp(context, 24)));
        label = Ui.text(context, "下拉获取最新车况", 12, Ui.MUTED);
        label.setPadding(Ui.dp(context, 6), 0, 0, 0);
        header.addView(label);
        container = Ui.column(context);
        container.addView(header, new LinearLayout.LayoutParams(-1, 0));
        super.addView(container, new LayoutParams(-1, -2));
    }

    @Override public void addView(android.view.View child) {
        container.addView(child);
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    void setOnRefreshListener(OnRefreshListener listener) {
        this.listener = listener;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            initialY = event.getY();
            pulling = false;
        }
        return super.onInterceptTouchEvent(event);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            initialY = event.getY();
            pulling = false;
        }
        if (refreshing) return true;
        if (pulling || (event.getActionMasked() == MotionEvent.ACTION_MOVE && getScrollY() == 0
                && event.getY() - initialY > touchSlop && !canScrollVertically(-1))) {
            pulling = true;
            int height = Math.max(0, Math.min(trigger * 2, Math.round((event.getY() - initialY) * 0.55f)));
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                setHeaderHeight(height);
                label.setText(height >= trigger ? "松开刷新车况" : "下拉获取最新车况");
                return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                boolean refresh = event.getActionMasked() == MotionEvent.ACTION_UP && height >= trigger && listener != null;
                pulling = false;
                if (refresh) {
                    setRefreshing(true);
                    listener.onRefresh();
                } else setHeaderHeight(0);
                return true;
            }
        }
        return super.onTouchEvent(event);
    }

    void setRefreshing(boolean value) {
        refreshing = value;
        progress.setVisibility(value ? VISIBLE : GONE);
        label.setText(value ? "正在读取官方最新车况" : "下拉获取最新车况");
        setHeaderHeight(value ? trigger : 0);
    }

    private void setHeaderHeight(int height) {
        ViewGroup.LayoutParams params = header.getLayoutParams();
        params.height = height;
        header.setLayoutParams(params);
    }
}
