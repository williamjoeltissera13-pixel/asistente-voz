package com.asistente.voz;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/** Puntito mientras la cámara está prendida: gris = prendida, celeste = ve la mano, verde = hizo la acción. */
final class CameraSign {
    static final int ON = 0x99AAAAAA, HAND = 0xFF35E0E8, DONE = 0xFF3CE36B;
    private final View dot;
    private final GradientDrawable circle = new GradientDrawable();
    private final WindowManager windows;

    CameraSign(AccessibilityService service) {
        float d = service.getResources().getDisplayMetrics().density;
        windows = service.getSystemService(WindowManager.class);
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(ON);
        dot = new View(service);
        dot.setBackground(circle);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                (int) (10 * d), (int) (10 * d), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.END;
        p.x = (int) (6 * d);
        p.y = (int) (34 * d);
        windows.addView(dot, p);
    }

    void color(int color) { circle.setColor(color); }

    void remove() {
        if (dot.isAttachedToWindow()) windows.removeView(dot);
    }
}
