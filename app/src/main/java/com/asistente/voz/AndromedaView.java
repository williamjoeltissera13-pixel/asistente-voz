package com.asistente.voz;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** Arranque tipo consola del futuro; después queda un marco fino para ver las apps. */
final class AndromedaView extends View {
    private static final long INTRO = 4200;
    private static final int CYAN = 0xFF35E0FF, VIOLET = 0xFF8A5CFF;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final long born = System.currentTimeMillis();
    private String status = "Te escucho";

    AndromedaView(Context c) { super(c); }

    void status(String text) { status = text; invalidate(); }

    private void line(int color, float width) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(color);
    }

    private void fill(int color) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
    }

    private void glow(Canvas c, float x, float y, float r, int color) {
        fill(0xFFFFFFFF);
        paint.setShader(new RadialGradient(x, y, r, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, paint);
        paint.setShader(null);
    }

    private void star(Canvas c, float x, float y, float s, int color) {
        float n = s * 0.07f;
        path.reset();
        path.moveTo(x, y - s);
        path.quadTo(x + n, y - n, x + s * 0.7f, y);
        path.quadTo(x + n, y + n, x, y + s);
        path.quadTo(x - n, y + n, x - s * 0.7f, y);
        path.quadTo(x - n, y - n, x, y - s);
        fill(color);
        c.drawPath(path, paint);
    }

    private void text(Canvas c, String t, float x, float y, float size, int color, float spacing, Paint.Align align) {
        fill(color);
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(size);
        paint.setLetterSpacing(spacing);
        paint.setTextAlign(align);
        c.drawText(t, x, y, paint);
    }

    private void corners(Canvas c, float w, float h, float d, int color) {
        line(color, 2.5f * d);
        float m = 10 * d, l = 34 * d;
        float[][] at = {{m, m, 1, 1}, {w - m, m, -1, 1}, {m, h - m, 1, -1}, {w - m, h - m, -1, -1}};
        for (float[] p : at) {
            c.drawLine(p[0], p[1], p[0] + l * p[2], p[1], paint);
            c.drawLine(p[0], p[1], p[0], p[1] + l * p[3], paint);
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        long age = System.currentTimeMillis() - born;
        float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
        float beat = (float) Math.sin(age / 240.0);
        if (age >= INTRO) {
            corners(canvas, w, h, d, 0xCC35E0FF);
            float x = 34 * d, y = 66 * d;
            glow(canvas, x, y, 28 * d, 0xCC5B2BD9);
            line(CYAN, 1.5f * d);
            RectF ring = new RectF(x - 20 * d, y - 20 * d, x + 20 * d, y + 20 * d);
            for (int i = 0; i < 3; i++) canvas.drawArc(ring, age / 12f + i * 120, 70, false, paint);
            star(canvas, x, y, (13 + 2 * beat) * d, 0xFFFFFFFF);
            fill(0xCC050816);
            canvas.drawRoundRect(new RectF(w * 0.08f, h - 62 * d, w * 0.92f, h - 16 * d), 8 * d, 8 * d, paint);
            text(canvas, status, w / 2, h - 41 * d, 13 * d, CYAN, 0, Paint.Align.CENTER);
            text(canvas, "SALIR: VOLUMEN ×3", w / 2, h - 24 * d, 10 * d, 0x99FFFFFF, 0.15f, Paint.Align.CENTER);
            postInvalidateDelayed(60);
            return;
        }
        float open = Math.min(1, age / 700f), cx = w / 2, cy = h * 0.4f, r = w * 0.34f * open;
        fill(0xFF02040C);
        canvas.drawRect(0, 0, w, h, paint);
        // Piso en perspectiva
        float horizon = h * 0.66f;
        line(0x5535E0FF, d);
        for (int i = -10; i <= 10; i++) canvas.drawLine(cx + i * w * 0.03f, horizon, cx + i * w * 0.22f, h, paint);
        for (int i = 0; i < 9; i++) {
            float k = ((i + (age % 600) / 600f) / 9f);
            float y = horizon + k * k * (h - horizon);
            canvas.drawLine(0, y, w, y, paint);
        }
        // Estrellas que vienen hacia vos
        for (int i = 0; i < 70; i++) {
            double a = i * 2.39996;
            float k = ((i * 37 % 100) / 100f + age / 2200f) % 1f;
            float far = k * k * h * 0.6f;
            float x = cx + (float) Math.cos(a) * far, y = cy + (float) Math.sin(a) * far;
            line(((int) (k * 220) << 24) | 0x00BFE9FF, (1 + k * 2) * d);
            canvas.drawLine(x, y, x + (float) Math.cos(a) * k * 18 * d, y + (float) Math.sin(a) * k * 18 * d, paint);
        }
        glow(canvas, cx, cy, r * 1.7f, 0x995B2BD9);
        // Anillos técnicos
        for (int i = 0; i < 72; i++) {
            double a = i * Math.PI / 36 + age / 2600.0;
            float in = r * (i % 6 == 0 ? 1.08f : 1.16f);
            line(i % 6 == 0 ? CYAN : 0x6635E0FF, 1.5f * d);
            canvas.drawLine(cx + (float) Math.cos(a) * in, cy + (float) Math.sin(a) * in,
                    cx + (float) Math.cos(a) * r * 1.22f, cy + (float) Math.sin(a) * r * 1.22f, paint);
        }
        float[][] rings = {{1.0f, 4f, 7f, 100}, {0.84f, 1.5f, -5f, 40}, {0.68f, 7f, 11f, 55}};
        for (int i = 0; i < rings.length; i++) {
            float q = r * rings[i][0];
            line(i == 1 ? VIOLET : CYAN, rings[i][1] * d);
            RectF box = new RectF(cx - q, cy - q, cx + q, cy + q);
            for (int k = 0; k < 3; k++) canvas.drawArc(box, age / rings[i][2] + k * 120, rings[i][3], false, paint);
        }
        glow(canvas, cx, cy, r * 0.75f, 0xCC35E0FF);
        float s = r * (0.66f + 0.05f * beat);
        star(canvas, cx, cy, s, 0xFFFFFFFF);
        line(0x99FFFFFF, d);
        canvas.drawLine(cx - w * 0.48f * open, cy, cx + w * 0.48f * open, cy, paint); // destello de lente
        glow(canvas, cx, cy, r * 0.3f, 0xFFFFFFFF);
        // Línea de escaneo
        float scan = (age % 1400) / 1400f * h;
        fill(0xFFFFFFFF);
        paint.setShader(new LinearGradient(0, scan - 40 * d, 0, scan, 0x0035E0FF, 0x5535E0FF, Shader.TileMode.CLAMP));
        canvas.drawRect(0, scan - 40 * d, w, scan, paint);
        corners(canvas, w, h, d, CYAN);
        // Textos de arranque, que aparecen de a uno
        String[] boot = {"> NÚCLEO ........ OK", "> CONTROL TÁCTIL .. BLOQUEADO", "> ENLACE DE VOZ ... ACTIVO"};
        for (int i = 0; i < boot.length; i++) {
            long since = age - 500 - i * 700;
            if (since < 0) continue;
            text(canvas, boot[i].substring(0, (int) Math.min(boot[i].length(), since / 18)),
                    24 * d, 52 * d + i * 20 * d, 12 * d, CYAN, 0, Paint.Align.LEFT);
        }
        text(canvas, "ANDRÓMEDA", cx, h * 0.74f, 34 * d, 0xFFFFFFFF, 0.25f, Paint.Align.CENTER);
        float done = Math.min(1, age / (INTRO - 600f));
        line(0x6635E0FF, d);
        canvas.drawRect(w * 0.15f, h * 0.775f, w * 0.85f, h * 0.775f + 8 * d, paint);
        fill(CYAN);
        canvas.drawRect(w * 0.15f, h * 0.775f, w * (0.15f + 0.7f * done), h * 0.775f + 8 * d, paint);
        text(canvas, done < 1 ? "INICIANDO " + (int) (done * 100) + "%" : "A TUS ÓRDENES",
                cx, h * 0.815f, 14 * d, CYAN, 0.2f, Paint.Align.CENTER);
        postInvalidateDelayed(25);
    }
}
