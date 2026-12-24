package com.asistente.voz;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Pantalla de Andrómeda: primero la estrella a pantalla completa, después solo un borde y una estrella chica. */
final class AndromedaView extends View {
    private static final long INTRO = 3500;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final long born = System.currentTimeMillis();

    AndromedaView(Context c) { super(c); }

    private void star(Canvas c, float x, float y, float size, float angle, int color) {
        float waist = size * 0.1f;
        path.reset();
        path.moveTo(x, y - size);
        path.quadTo(x + waist, y - waist, x + size * 0.72f, y);
        path.quadTo(x + waist, y + waist, x, y + size);
        path.quadTo(x - waist, y + waist, x - size * 0.72f, y);
        path.quadTo(x - waist, y - waist, x, y - size);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.save();
        c.rotate(angle, x, y);
        c.drawPath(path, paint);
        c.restore();
    }

    private void glow(Canvas c, float x, float y, float r, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        paint.setShader(new RadialGradient(x, y, r, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, paint);
        paint.setShader(null);
    }

    @Override protected void onDraw(Canvas canvas) {
        long age = System.currentTimeMillis() - born;
        float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
        float beat = (float) Math.sin(age / 260.0);
        if (age < INTRO) {
            float grow = Math.min(1, age / 900f), r = w * 0.45f * grow, cx = w / 2, cy = h * 0.45f;
            canvas.drawColor(0xFF04020D);
            glow(canvas, cx, cy, r * 1.5f, 0xAA5B2BD9);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * d);
            paint.setColor(0xFF534AB7);
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI / 12 + age / 3000.0;
                float far = r * (i % 2 == 0 ? 1.5f : 1.3f);
                canvas.drawLine(cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r,
                        cx + (float) Math.cos(a) * far, cy + (float) Math.sin(a) * far, paint);
            }
            int[] colors = {0xFF7F77DD, 0xFF1D9E75, 0xFF35E0E8};
            for (int i = 0; i < 3; i++) {
                canvas.save();
                canvas.rotate(age / (9f - i * 2) + i * 60, cx, cy);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3 * d);
                paint.setColor(colors[i]);
                canvas.drawArc(new RectF(cx - r, cy - r * 0.38f, cx + r, cy + r * 0.38f), 0, 290, false, paint);
                canvas.restore();
            }
            float size = r * (0.95f + 0.08f * beat);
            star(canvas, cx, cy, size * 0.6f, 45 + age / 40f, 0xFF5DCAA5);
            star(canvas, cx, cy, size, 0, 0xFFFFFFFF);
            glow(canvas, cx, cy, r * 0.4f, 0xFFFFFFFF);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFFFFFFF);
            for (int i = 0; i < 40; i++) {
                float x = (i * 97 % 101) / 101f * w, y = (i * 53 % 89) / 89f * h;
                canvas.drawCircle(x, y, d * (1 + (float) Math.abs(Math.sin(age / 400.0 + i))), paint);
            }
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(32 * d);
            paint.setLetterSpacing(0.3f);
            canvas.drawText("ANDRÓMEDA", cx, h * 0.8f, paint);
            paint.setTextSize(15 * d);
            paint.setColor(0xFF9FE1CB);
            canvas.drawText("A tus órdenes", cx, h * 0.85f, paint);
            postInvalidateDelayed(30);
        } else {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((4 + beat) * d);
            paint.setColor(0xAA7F77DD);
            canvas.drawRoundRect(new RectF(2 * d, 2 * d, w - 2 * d, h - 2 * d), 24 * d, 24 * d, paint);
            float x = 34 * d, y = 62 * d;
            glow(canvas, x, y, 26 * d, 0xCC5B2BD9);
            star(canvas, x, y, (18 + 2 * beat) * d, 0, 0xFFFFFFFF);
            paint.setTextSize(11 * d);
            paint.setLetterSpacing(0f);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(0xFFFFFFFF);
            canvas.drawText("Salir: volumen ×3", w / 2, h - 10 * d, paint);
            postInvalidateDelayed(80);
        }
    }
}
