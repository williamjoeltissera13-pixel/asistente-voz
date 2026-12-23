package com.asistente.voz;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** Esfera de colores animada. */
final class OrbView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final int[] COLORS = {0xFF7B2FF7, 0xFF00D4C8, 0xFFFF3D8B, 0xFF2F80ED};
    private long activeUntil;

    OrbView(Context c) { super(c); }

    /** La esfera se agita un momento cuando oye algo. */
    void excite() { activeUntil = System.currentTimeMillis() + 900; }

    @Override protected void onDraw(Canvas canvas) {
        long now = System.currentTimeMillis();
        boolean active = now < activeUntil;
        float t = now / (active ? 160f : 700f);
        float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy);
        for (int i = 0; i < COLORS.length; i++) {
            double a = t + i * Math.PI / 2;
            float move = r * (active ? 0.3f : 0.15f);
            float x = cx + (float) Math.cos(a) * move, y = cy + (float) Math.sin(a) * move;
            float size = r * (0.62f + 0.07f * (float) Math.sin(t * 1.3 + i));
            paint.setShader(new RadialGradient(x, y, size,
                    new int[]{COLORS[i], COLORS[i] & 0x99FFFFFF, COLORS[i] & 0x00FFFFFF},
                    new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(x, y, size, paint);
        }
        postInvalidateDelayed(33);
    }
}
