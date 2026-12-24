package dev.link06.carcontrol;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.animation.LinearInterpolator;

final class ActionIconDrawable extends Drawable {
    static final int LOCK = 0;
    static final int UNLOCK = 1;
    static final int TRUNK = 2;
    static final int WIN_DOWN = 3;
    static final int WIN_UP = 4;

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path clip = new Path();
    private final RectF arc = new RectF();
    private final int type;
    private ValueAnimator anim;
    private float progress = 1f;
    private long lastPlayAt;

    ActionIconDrawable(int type) {
        this.type = type;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(0xFFFFFFFF);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFFFFFFFF);
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static float overshoot(float v) {
        if (v >= 1f) return 1f;
        float t = v - 1f;
        return (t * t * ((2.9f * t) + 1.9f)) + 1f;
    }

    private static float smooth(float v) {
        return v * v * (3f - (v * 2f));
    }

    void play() {
        lastPlayAt = SystemClock.uptimeMillis();
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(type == TRUNK ? 760L : (type == WIN_DOWN || type == WIN_UP) ? 980L : 560L);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            progress = (Float) a.getAnimatedValue();
            invalidateSelf();
        });
        anim.start();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height());
        if (s <= 0f) return;
        canvas.save();
        canvas.translate(b.left + ((b.width() - s) * 0.5f), b.top + ((b.height() - s) * 0.5f));
        float scale = s / 24f;
        canvas.scale(scale, scale);
        if (type == LOCK) {
            drawPadlock(canvas, 1f - overshoot(progress), progress);
        } else if (type == UNLOCK) {
            drawPadlock(canvas, overshoot(progress), progress);
        } else if (type == TRUNK) {
            drawTrunk(canvas, overshoot(progress));
        } else {
            drawWindow(canvas, type == WIN_DOWN, progress);
        }
        canvas.restore();
    }

    private void drawPadlock(Canvas canvas, float open, float p) {
        stroke.setStrokeWidth(1.65f);
        stroke.setAlpha(255);
        float pulse = ((float) Math.sin(clamp01((p - 0.35f) / 0.5f) * Math.PI) * 0.07f) + 1f;
        canvas.save();
        canvas.scale(pulse, pulse, 12f, 16f);
        arc.set(4.5f, 11f, 19.5f, 21f);
        canvas.drawRoundRect(arc, 2.5f, 2.5f, stroke);
        fill.setAlpha(255);
        canvas.drawCircle(12f, 16.15f, 1.15f, fill);
        canvas.restore();
        float lift = 1.7f * open;
        float topY = 7.5f - lift;
        float rightEnd = (((0.7f + topY) - 11f) * clamp01(open)) + 11f;
        path.reset();
        path.moveTo(8.5f, 11f);
        path.lineTo(8.5f, topY);
        arc.set(8.5f, 4f - lift, 15.5f, 11f - lift);
        path.arcTo(arc, 180f, 180f);
        path.lineTo(15.5f, Math.min(11f, rightEnd));
        canvas.drawPath(path, stroke);
    }

    private void drawTrunk(Canvas canvas, float open) {
        stroke.setStrokeWidth(1.55f);
        stroke.setAlpha(255);
        path.reset();
        path.moveTo(3.2f, 16.5f);
        path.lineTo(5.5f, 16.5f);
        path.moveTo(9.1f, 16.5f);
        path.lineTo(14.9f, 16.5f);
        path.moveTo(18.5f, 16.5f);
        path.lineTo(20.3f, 16.5f);
        path.cubicTo(21.0f, 16.5f, 21.4f, 15.9f, 21.3f, 15.2f);
        path.lineTo(20.8f, 12.6f);
        path.cubicTo(20.6f, 11.9f, 20.0f, 11.4f, 19.2f, 11.3f);
        path.lineTo(16.2f, 10.8f);
        path.lineTo(13.4f, 7.8f);
        path.cubicTo(12.9f, 7.3f, 12.2f, 7.0f, 11.4f, 7.0f);
        path.lineTo(8.2f, 7.0f);
        path.moveTo(3.2f, 16.5f);
        path.cubicTo(2.6f, 16.5f, 2.3f, 16.0f, 2.4f, 15.4f);
        path.lineTo(2.9f, 12.7f);
        path.cubicTo(3.1f, 12.1f, 3.6f, 11.8f, 4.2f, 11.8f);
        path.lineTo(6.2f, 11.8f);
        canvas.drawPath(path, stroke);
        canvas.drawCircle(7.3f, 16.5f, 1.8f, stroke);
        canvas.drawCircle(16.7f, 16.5f, 1.8f, stroke);
        double rad = Math.toRadians((98.1f * open) + 112.6f);
        float len = (clamp01(open) * -0.9f) + 5.2f;
        canvas.drawLine(8.2f, 7.0f, ((float) Math.cos(rad) * len) + 8.2f, ((float) Math.sin(rad) * len) + 7.0f, stroke);
    }

    private void drawWindow(Canvas canvas, boolean down, float p) {
        stroke.setStrokeWidth(1.55f);
        stroke.setAlpha(255);
        path.reset();
        path.moveTo(5.5f, 19.2f);
        path.lineTo(18.5f, 19.2f);
        arc.set(17f, 16.2f, 20f, 19.2f);
        path.arcTo(arc, 90f, -90f);
        path.lineTo(20f, 6.3f);
        arc.set(17f, 4.8f, 20f, 7.8f);
        path.arcTo(arc, 0f, -90f);
        path.lineTo(11.2f, 4.8f);
        path.cubicTo(10.4f, 4.8f, 9.7f, 5.2f, 9.2f, 5.8f);
        path.lineTo(4.4f, 11.4f);
        path.cubicTo(4.1f, 11.8f, 4.0f, 12.2f, 4.0f, 12.7f);
        path.lineTo(4.0f, 17.7f);
        arc.set(4f, 16.2f, 7f, 19.2f);
        path.arcTo(arc, 180f, -90f);
        path.close();
        canvas.drawPath(path, stroke);
        stroke.setStrokeWidth(1.45f);
        canvas.drawLine(4.3f, 13.2f, 19.7f, 13.2f, stroke);
        float glassAlpha = p >= 1f ? 0f : clamp01(p / 0.14f) * (1f - clamp01((p - 0.8f) / 0.16f));
        float arrowAlpha = p >= 1f ? 1f : Math.max(1f - clamp01(p / 0.14f), clamp01((p - 0.84f) / 0.16f));
        float slide = smooth(clamp01((p - 0.1f) / 0.66f));
        if (glassAlpha > 0.01f) {
            float y = down ? (7f * slide) + 6f : (-7f * slide) + 13f;
            clip.reset();
            clip.moveTo(5.9f, 12.5f);
            clip.lineTo(10.1f, 7.1f);
            clip.lineTo(11.4f, 6.4f);
            clip.lineTo(18.4f, 6.4f);
            clip.lineTo(18.4f, 12.5f);
            clip.close();
            canvas.save();
            canvas.clipPath(clip);
            fill.setAlpha(Math.round(82f * glassAlpha));
            canvas.drawRect(4f, y, 20f, 13.2f, fill);
            stroke.setStrokeWidth(1.3f);
            stroke.setAlpha(Math.round(255f * glassAlpha));
            canvas.drawLine(4f, y, 20f, y, stroke);
            canvas.restore();
        }
        if (arrowAlpha > 0.01f) {
            float dy = (p < 1f ? (1f - arrowAlpha) * 1.2f : 0f) * (down ? 1f : -1f);
            stroke.setStrokeWidth(1.45f);
            stroke.setAlpha(Math.round(255f * arrowAlpha));
            path.reset();
            if (down) {
                path.moveTo(13.2f, 8.2f + dy);
                path.lineTo(13.2f, 11.4f + dy);
                path.moveTo(11.4f, 9.8f + dy);
                path.lineTo(13.2f, 11.6f + dy);
                path.lineTo(15.0f, 9.8f + dy);
            } else {
                path.moveTo(13.2f, 11.6f + dy);
                path.lineTo(13.2f, 8.4f + dy);
                path.moveTo(11.4f, 10.0f + dy);
                path.lineTo(13.2f, 8.2f + dy);
                path.lineTo(15.0f, 10.0f + dy);
            }
            canvas.drawPath(path, stroke);
        }
        stroke.setAlpha(255);
        fill.setAlpha(255);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        stroke.setColorFilter(colorFilter);
        fill.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
