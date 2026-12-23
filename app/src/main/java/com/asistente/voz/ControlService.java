package com.asistente.voz;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Path;
import android.media.AudioManager;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

/** Hace las acciones en el celular. */
public class ControlService extends AccessibilityService {
    static ControlService instance;

    @Override protected void onServiceConnected() { instance = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}
    @Override public void onDestroy() { instance = null; super.onDestroy(); }

    void run(String action) {
        AudioManager audio = getSystemService(AudioManager.class);
        if (action.startsWith("abrir:")) { openApp(action.substring(6)); return; }
        switch (action) {
            case "siguiente": swipe(0.75f, 0.25f); break;
            case "anterior": swipe(0.25f, 0.75f); break;
            case "atras": performGlobalAction(GLOBAL_ACTION_BACK); break;
            case "inicio": performGlobalAction(GLOBAL_ACTION_HOME); break;
            case "recientes": performGlobalAction(GLOBAL_ACTION_RECENTS); break;
            case "avisos": performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); break;
            case "tocar": tap(1); break;
            case "megusta": tap(2); break;
            case "subir":
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
                break;
            case "bajar":
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
                break;
        }
    }

    private void swipe(float fromY, float toY) {
        DisplayMetrics m = getResources().getDisplayMetrics();
        Path path = new Path();
        path.moveTo(m.widthPixels / 2f, m.heightPixels * fromY);
        path.lineTo(m.widthPixels / 2f, m.heightPixels * toY);
        dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 250)).build(), null, null);
    }

    private void tap(int times) {
        DisplayMetrics m = getResources().getDisplayMetrics();
        Path path = new Path();
        path.moveTo(m.widthPixels / 2f, m.heightPixels / 2f);
        GestureDescription.Builder gesture = new GestureDescription.Builder();
        for (int i = 0; i < times; i++) {
            gesture.addStroke(new GestureDescription.StrokeDescription(path, i * 150L, 50));
        }
        dispatchGesture(gesture.build(), null, null);
    }

    /** Las apps más usadas van directo, sin adivinar. */
    private String installed(String name) {
        String[][] known = {
                {"tiktok", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go"},
                {"youtube", "com.google.android.youtube"},
                {"whatsapp", "com.whatsapp", "com.whatsapp.w4b"}};
        for (String[] app : known) {
            if (Match.similarity(name, app[0]) < 0.8) continue;
            for (int i = 1; i < app.length; i++) {
                if (getPackageManager().getLaunchIntentForPackage(app[i]) != null) return app[i];
            }
        }
        return null;
    }

    /** Busca la app instalada que más se parezca a lo que se oyó. */
    void openApp(String name) {
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        String found = installed(name);
        double best = found == null ? 0.75 : 2;
        for (ResolveInfo info : getPackageManager().queryIntentActivities(launcher, 0)) {
            double score = Match.similarity(name, info.loadLabel(getPackageManager()).toString());
            if (score > best || (score == 1 && found == null)) {
                best = score;
                found = info.activityInfo.packageName;
            }
        }
        Intent open = found == null ? null : getPackageManager().getLaunchIntentForPackage(found);
        if (open == null) {
            Toast.makeText(this, "No encontré la app: " + name, Toast.LENGTH_SHORT).show();
            return;
        }
        startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
