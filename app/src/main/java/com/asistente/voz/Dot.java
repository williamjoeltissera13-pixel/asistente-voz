package com.asistente.voz;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/** Punto blanco que marca dónde tocar. Cada app guarda el suyo y solo sirve ahí. */
final class Dot {
    private static final int FIXED = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;

    private final AccessibilityService service;
    private final WindowManager windows;
    private View view;
    private String app = ""; // la app del punto que se está usando

    Dot(AccessibilityService service) {
        this.service = service;
        windows = service.getSystemService(WindowManager.class);
    }

    private SharedPreferences prefs() { return service.getSharedPreferences("punto", Context.MODE_PRIVATE); }

    /** Elige la app que está en pantalla. Devuelve false si no se pudo saber cuál es. */
    boolean use() {
        android.view.accessibility.AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) return false;
        app = root.getPackageName().toString();
        return true;
    }

    boolean saved() { return prefs().contains("x:" + app); }

    /** Borra el punto de la app elegida. */
    void forget() {
        remove();
        prefs().edit().remove("x:" + app).remove("y:" + app).apply();
    }

    /** Centro del punto, en coordenadas de la pantalla. */
    float x() { return prefs().getFloat("x:" + app, 0); }
    float y() { return prefs().getFloat("y:" + app, 0); }

    /** Muestra el punto. Con "mover" se puede arrastrar; al soltarlo queda fijo. */
    void show(boolean move) {
        remove();
        float density = service.getResources().getDisplayMetrics().density;
        int size = (int) ((move ? 56 : 24) * density);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(move ? 0xFFFFFFFF : 0x99FFFFFF);
        circle.setStroke((int) (2 * density), 0x99000000);
        view = new View(service);
        view.setBackground(circle);

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                move ? FIXED : FIXED | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        android.util.DisplayMetrics m = service.getResources().getDisplayMetrics();
        p.x = (int) (prefs().getFloat("x:" + app, m.widthPixels / 2f) - size / 2f);
        p.y = (int) (prefs().getFloat("y:" + app, m.heightPixels / 2f) - size / 2f);

        if (move) view.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int startX, startY;

            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = p.x;
                        startY = p.y;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        p.x = startX + (int) (e.getRawX() - downX);
                        p.y = startY + (int) (e.getRawY() - downY);
                        windows.updateViewLayout(v, p);
                        break;
                    case MotionEvent.ACTION_UP:
                        // Posición real en pantalla (tiene en cuenta la muesca de la cámara).
                        int[] at = new int[2];
                        v.getLocationOnScreen(at);
                        prefs().edit().putFloat("x:" + app, at[0] + v.getWidth() / 2f)
                                .putFloat("y:" + app, at[1] + v.getHeight() / 2f).apply();
                        v.post(() -> { if (view == v) flash(); });
                        break;
                }
                return true;
            }
        });
        windows.addView(view, p);
    }

    /** Se ve un momento, para saber dónde está, y se esconde solo. */
    void flash() {
        show(false);
        View shown = view;
        shown.postDelayed(() -> { if (view == shown) remove(); }, 900);
    }

    void remove() {
        if (view != null) windows.removeView(view);
        view = null;
    }
}
