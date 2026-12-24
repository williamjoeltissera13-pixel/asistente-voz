package com.asistente.voz;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;

/** Los poderes de Andrómeda: leer la pantalla, numerar botones, tocar y escribir. */
final class Pilot {
    static final class Target {
        AccessibilityNodeInfo node;
        final Rect where = new Rect();
        String label = "";
    }

    private static final String[] WORDS = {"cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete",
            "ocho", "nueve", "diez", "once", "doce", "trece", "catorce", "quince", "dieciseis",
            "diecisiete", "dieciocho", "diecinueve", "veinte"};

    private final AccessibilityService service;
    private final List<Target> shown = new ArrayList<>();
    private View overlay;

    Pilot(AccessibilityService service) { this.service = service; }

    boolean showing() { return overlay != null; }

    static int number(String text) {
        String t = Commands.normalize(text).replaceAll("^(numero|toca|tocar|el|la) ", "");
        if (t.matches("\\d{1,2}")) return Integer.parseInt(t);
        for (int i = 0; i < WORDS.length; i++) if (WORDS[i].equals(t)) return i;
        return -1;
    }

    private static String ownLabel(AccessibilityNodeInfo n) {
        CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
        return t == null ? "" : t.toString();
    }

    private static String label(AccessibilityNodeInfo n, int depth) {
        String text = ownLabel(n);
        for (int i = 0; text.isEmpty() && depth < 4 && i < n.getChildCount(); i++) {
            AccessibilityNodeInfo child = n.getChild(i);
            if (child != null) text = label(child, depth + 1);
        }
        return text;
    }

    private void collect(AccessibilityNodeInfo n, List<Target> out) {
        if (n == null || out.size() >= 60) return;
        if (n.isVisibleToUser() && (n.isClickable() || n.isEditable())) {
            Target t = new Target();
            t.node = n;
            t.label = label(n, 0);
            n.getBoundsInScreen(t.where);
            if (!t.where.isEmpty()) out.add(t);
        }
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out);
    }

    List<Target> scan() {
        List<Target> out = new ArrayList<>();
        collect(service.getRootInActiveWindow(), out);
        return out;
    }

    void showNumbers() {
        hide();
        shown.addAll(scan());
        float d = service.getResources().getDisplayMetrics().density;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        overlay = new View(service) {
            @Override protected void onDraw(Canvas canvas) {
                int[] origin = new int[2];
                getLocationOnScreen(origin);
                paint.setTextSize(13 * d);
                paint.setTextAlign(Paint.Align.CENTER);
                for (int i = 0; i < shown.size(); i++) {
                    Rect r = shown.get(i).where;
                    float x = r.left - origin[0] + 13 * d, y = r.top - origin[1] + 11 * d;
                    paint.setColor(0xEE05101F);
                    canvas.drawRoundRect(x - 13 * d, y - 10 * d, x + 13 * d, y + 10 * d, 6 * d, 6 * d, paint);
                    paint.setColor(0xFF35E0FF);
                    canvas.drawText(String.valueOf(i + 1), x, y + 5 * d, paint);
                }
            }
        };
        service.getSystemService(WindowManager.class).addView(overlay, new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT));
    }

    Target numbered(int n) { return n >= 1 && n <= shown.size() ? shown.get(n - 1) : null; }

    void hide() {
        shown.clear();
        if (overlay != null) service.getSystemService(WindowManager.class).removeView(overlay);
        overlay = null;
    }

    /** El elemento cuyo texto más se parece a lo pedido. */
    Target find(String wanted) {
        String w = Commands.normalize(wanted);
        Target best = null;
        double top = 0.7;
        for (Target t : scan()) {
            String label = Commands.normalize(t.label);
            if (label.isEmpty()) continue;
            double score = label.equals(w) ? 2 : (" " + label + " ").contains(" " + w + " ") ? 1.5
                    : Match.similarity(w, label);
            if (score > top) { top = score; best = t; }
        }
        return best;
    }

    boolean write(String text) {
        AccessibilityNodeInfo field = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (field == null || !field.isEditable()) {
            field = null;
            for (Target t : scan()) if (t.node.isEditable()) { field = t.node; break; }
        }
        if (field == null) return false;
        String before = "";
        boolean hint = android.os.Build.VERSION.SDK_INT >= 26 && field.isShowingHintText();
        if (field.getText() != null && !hint) before = field.getText().toString();
        String all = text.isEmpty() ? "" : (before.isEmpty() ? text : before + " " + text);
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, all);
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }
}
