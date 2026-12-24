package dev.link06.carcontrol;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

final class HomeGauges {
    private HomeGauges() {
    }

    static final class Meter extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int track;
        private int fill;
        private float frac = -1f;

        Meter(Context context, int track, int fill) {
            super(context);
            this.track = track;
            this.fill = fill;
        }

        void set(float frac, int fill) {
            this.frac = frac;
            this.fill = fill;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float r = h / 2f;
            paint.setColor(track);
            canvas.drawRoundRect(0f, 0f, w, h, r, r, paint);
            if (frac <= 0f) return;
            paint.setColor(fill);
            canvas.drawRoundRect(0f, 0f, Math.max(h, w * Math.min(1f, frac)), h, r, r, paint);
        }
    }

    static final class Tyres extends View {
        private static final float AXLE_FRONT = 0.2f;
        private static final float AXLE_REAR = 0.81f;
        private static final float CAR_H = 164f;
        private static final String[] NAMES = {"左前", "右前", "左后", "右后"};
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF box = new RectF();
        private final Bitmap car;
        private final float den;
        private final int cText;
        private final int cSub;
        private final int cTyre;
        private final int cWarn;
        private String[] values = {"", "", "", ""};
        private boolean[] warn = new boolean[4];

        Tyres(Context context, int carRes, int cText, int cSub, int cTyre, int cWarn) {
            super(context);
            this.den = context.getResources().getDisplayMetrics().density;
            this.car = BitmapFactory.decodeResource(context.getResources(), carRes);
            this.cText = cText;
            this.cSub = cSub;
            this.cTyre = cTyre;
            this.cWarn = cWarn;
        }

        void set(String[] values, boolean[] warn) {
            if (values != null && values.length == 4) this.values = values;
            if (warn != null && warn.length == 4) this.warn = warn;
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(getDefaultSize(0, widthMeasureSpec), Math.round(den * 180f));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (car == null) return;
            float w = getWidth();
            float h = getHeight();
            float carH = den * CAR_H;
            float carW = (car.getWidth() * carH) / Math.max(1, car.getHeight());
            float left = (w - carW) / 2f;
            float top = (h - carH) / 2f;
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 4; i++) {
                float cy = ((i < 2 ? AXLE_FRONT : AXLE_REAR) * carH) + top;
                float tx = ((i % 2 == 0 ? 0.015f : 0.875f) * carW) + left;
                paint.setColor(warn[i] ? cWarn : cTyre);
                float half = 0.075f * carH;
                canvas.drawRoundRect(tx, cy - half, tx + (0.11f * carW), cy + half, den * 3f, den * 3f, paint);
            }
            paint.setColor(0xFFFFFFFF);
            box.set(left, top, left + carW, top + carH);
            canvas.drawBitmap(car, (Rect) null, box, paint);
            paint.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 4; i++) {
                float x = i % 2 == 0 ? left / 2f : w - (left / 2f);
                float cy = ((i < 2 ? AXLE_FRONT : AXLE_REAR) * carH) + top;
                String val = values[i];
                boolean hasVal = val != null && !val.isEmpty();
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setTextSize(den * 21f);
                paint.setColor(warn[i] ? cWarn : cText);
                canvas.drawText(hasVal ? val : "—", x, cy + (den * 3f), paint);
                paint.setTypeface(Typeface.DEFAULT);
                paint.setTextSize(den * 11.5f);
                paint.setColor(cSub);
                canvas.drawText(NAMES[i] + " kPa", x, cy + (den * 20f), paint);
            }
        }
    }
}
