package com.asistente.voz;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Burbuja flotante que muestra que está escuchando. Tocarla apaga el asistente. */
final class Bubble {
    private final LinearLayout box;
    private final OrbView orb;
    private final TextView text;
    private final WindowManager windows;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hide;

    Bubble(AccessibilityService service, Runnable onTap) {
        float d = service.getResources().getDisplayMetrics().density;
        windows = service.getSystemService(WindowManager.class);
        box = new LinearLayout(service);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        text = new TextView(service);
        text.setTextColor(0xFFFFFFFF);
        text.setTextSize(15);
        text.setPadding((int) (16 * d), (int) (8 * d), (int) (16 * d), (int) (8 * d));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0xDD15151F);
        pill.setCornerRadius(30 * d);
        text.setBackground(pill);
        text.setVisibility(View.GONE);
        hide = () -> text.setVisibility(View.GONE);
        orb = new OrbView(service);
        orb.setOnClickListener(v -> onTap.run());
        box.addView(text);
        box.addView(orb, new LinearLayout.LayoutParams((int) (120 * d), (int) (120 * d)));
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        p.y = (int) (60 * d);
        windows.addView(box, p);
    }

    void show(String message) {
        orb.excite();
        text.setText(message);
        text.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hide);
        handler.postDelayed(hide, 2500);
    }

    /** Solo se ve cuando el asistente está despierto. */
    void visible(boolean on) { box.setVisibility(on ? View.VISIBLE : View.GONE); }

    void remove() {
        handler.removeCallbacks(hide);
        if (box.isAttachedToWindow()) windows.removeView(box);
    }
}
