package com.asistente.voz;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** Estrella del abismo: un vórtice oscuro con una estrella de cuatro puntas que late. */
final class OrbView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private long activeUntil;

    OrbView(Context c) { super(c); }

    void excite() { activeUntil = System.currentTimeMillis() + 900; }

    private void star(Canvas canvas, float cx, float cy, float size, float angle) {
        float waist = size * 0.13f;
        path.reset();
        path.moveTo(cx, cy - size);
        path.quadTo(cx + waist, cy - waist, cx + size * 0.72f, cy);
        path.quadTo(cx + waist, cy + waist, cx, cy + size);
        path.quadTo(cx - waist, cy + waist, cx - size * 0.72f, cy);
        path.quadTo(cx - waist, cy - waist, cx, cy - size);
        canvas.save();
        canvas.rotate(angle, cx, cy);
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    private void glow(Canvas canvas, float x, float y, float r, int[] colors, float[] stops) {
        paint.setShader(new RadialGradient(x, y, r, colors, stops, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, r, paint);
        paint.setShader(null);
    }

    @Override protected void onDraw(Canvas canvas) {
        long now = System.currentTimeMillis();
        boolean active = now < activeUntil;
        float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy);
        float beat = (float) Math.sin(now / (active ? 110.0 : 450.0));

        glow(canvas, cx, cy, r, new int[]{0xFF000008, 0xF01A0B3D, 0x885B2BD9, 0x0000D4C8},
                new float[]{0f, 0.45f, 0.72f, 1f});

        // Remolino
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        float spin = (now % 36000) / (active ? 3f : 10f);
        for (int i = 0; i < 6; i++) {
            float radius = r * (0.42f + i * 0.08f);
            paint.setStrokeWidth(r * 0.025f);
            paint.setColor((i % 2 == 0) ? 0xAA8A5CFF : 0xAA35E0E8);
            canvas.drawArc(cx - radius, cy - radius * 0.55f, cx + radius, cy + radius * 0.55f,
                    spin + i * 67, 85, false, paint);
        }
        paint.setStyle(Paint.Style.FILL);

        // Polvo de estrellas
        for (int i = 0; i < 9; i++) {
            double a = i * 2.4 + now / 2600.0;
            float d = r * (0.45f + (i % 4) * 0.12f);
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha((int) (130 + 120 * Math.sin(now / 300.0 + i)));
            canvas.drawCircle(cx + (float) Math.cos(a) * d, cy + (float) Math.sin(a) * d, r * 0.018f, paint);
        }
        paint.setAlpha(255);

        float size = r * (0.72f + (active ? 0.16f : 0.06f) * beat);
        paint.setColor(0x6648E8FF);
        star(canvas, cx, cy, size * 0.62f, 45);
        paint.setColor(0xFFFFFFFF);
        star(canvas, cx, cy, size, 0);
        glow(canvas, cx, cy, r * 0.3f, new int[]{0xFFFFFFFF, 0x99BFA8FF, 0x00BFA8FF}, new float[]{0f, 0.35f, 1f});
        postInvalidateDelayed(33);
    }
}
