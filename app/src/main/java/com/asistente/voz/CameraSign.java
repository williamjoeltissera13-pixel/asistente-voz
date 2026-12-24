package com.asistente.voz;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

/** Cartel fijo arriba mientras la cámara de gestos está prendida. Tocarlo la apaga. */
final class CameraSign {
    private final TextView text;
    private final WindowManager windows;

    CameraSign(AccessibilityService service, Runnable onTap) {
        float d = service.getResources().getDisplayMetrics().density;
        windows = service.getSystemService(WindowManager.class);
        text = new TextView(service);
        text.setTextColor(0xFFFFFFFF);
        text.setTextSize(14);
        text.setPadding((int) (14 * d), (int) (8 * d), (int) (14 * d), (int) (8 * d));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0xDD14606A);
        pill.setCornerRadius(30 * d);
        text.setBackground(pill);
        text.setOnClickListener(v -> onTap.run());
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.END;
        p.x = (int) (8 * d);
        p.y = (int) (40 * d);
        windows.addView(text, p);
    }

    void show(String message) {
        if (!message.contentEquals(text.getText())) text.setText(message);
    }

    void remove() {
        if (text.isAttachedToWindow()) windows.removeView(text);
    }
}
