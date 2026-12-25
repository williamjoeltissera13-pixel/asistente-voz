package com.asistente.voz;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.net.Uri;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Arrays;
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

    private AndromedaView shield;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final long[] presses = new long[3];
    private final Runnable block = () -> touchable(true);
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { exitAndromeda(); }
    };

    private Dot dot;

    @Override protected void onServiceConnected() {
        instance = this;
        dot = new Dot(this);
    }

    void hideDot() { if (dot != null) dot.remove(); }

    // ---------- Modo Andrómeda ----------

    private WindowManager.LayoutParams params(boolean touch) {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        if (!touch) flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        return new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags, PixelFormat.TRANSLUCENT);
    }

    private void touchable(boolean on) {
        if (shield != null) getSystemService(WindowManager.class).updateViewLayout(shield, params(on));
    }

    private Pilot pilot;
    private Pilot.Target pending;

    boolean inAndromeda() { return shield != null; }

    void say(String text) { if (shield != null) shield.status(text); }

    /** Para leer la pantalla el bloqueo tiene que dejar de taparla un momento. */
    private void open(Runnable work) {
        handler.removeCallbacks(block);
        touchable(false);
        handler.postDelayed(() -> { if (shield != null) work.run(); }, 300);
        handler.postDelayed(block, 1200);
    }

    private static boolean delicate(String label) {
        return Commands.normalize(label).matches(".*\\b(enviar|envia|send|pagar|paga|pay|comprar|buy|eliminar|borrar|delete|transferir|confirmar)\\b.*");
    }

    private void press(Pilot.Target target) {
        if (!target.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            Path path = new Path();
            path.moveTo(target.where.centerX(), target.where.centerY());
            dispatchGesture(new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(path, 0, 60)).build(), null, null);
        }
        Sounds.command();
    }

    private void choose(Pilot.Target target) {
        pilot.hide();
        if (target == null) { say("No encontré eso"); return; }
        if (delicate(target.label)) {
            pending = target;
            say("Decí «confirmar» o «cancelar»");
            return;
        }
        press(target);
        say("✓ " + (target.label.isEmpty() ? "tocado" : target.label));
    }

    /** Órdenes que solo existen dentro de Andrómeda. Devuelve true si era una. */
    boolean order(String heard) {
        if (shield == null) return false;
        String text = Commands.normalize(heard);
        // Las órdenes del punto se resuelven como comandos comunes.
        String known = Commands.all(this).get(text);
        if (known != null && known.startsWith("punto_")) return false;
        if (text.matches("(escribi|escribe|escribir|escribime) .+")) {
            String words = heard.substring(heard.indexOf(' ') + 1);
            open(() -> say(pilot.write(words) ? "✓ Escrito" : "Primero tocá donde querés escribir"));
        } else if (text.equals("borrar texto") || text.equals("borra todo")) {
            open(() -> say(pilot.write("") ? "✓ Borrado" : "No encontré dónde"));
        } else if (text.equals("numeros") || text.equals("numero")) {
            open(() -> { pilot.showNumbers(); say("Decí un número"); });
        } else if (text.equals("ocultar") || text.equals("cancelar")) {
            pilot.hide();
            pending = null;
            say("Cancelado");
        } else if (text.equals("confirmar") && pending != null) {
            Pilot.Target target = pending;
            pending = null;
            open(() -> { press(target); say("✓ Confirmado"); });
        } else if (pilot.showing() && Pilot.number(text) > 0) {
            Pilot.Target target = pilot.numbered(Pilot.number(text));
            open(() -> choose(target));
        } else if (text.matches("(toca|tocar|apreta|apretar) .+")) {
            String wanted = text.substring(text.indexOf(' ') + 1);
            open(() -> choose(pilot.find(wanted)));
        } else if (text.equals("bajar") || text.equals("baja")) {
            pilot.hide();
            run("siguiente");
        } else if (text.equals("subir") || text.equals("subi")) {
            pilot.hide();
            run("anterior");
        } else return false;
        return true;
    }

    /** Cierra las apps recientes (si el celu muestra el botón), bloquea la pantalla y termina. */
    void goodNight(Runnable done) {
        exitAndromeda();
        performGlobalAction(GLOBAL_ACTION_RECENTS);
        handler.postDelayed(() -> {
            boolean closed = false;
            for (Pilot.Target t : new Pilot(this).scan()) {
                if (Commands.normalize(t.label).matches(".*((cerrar|borrar|limpiar|eliminar) tod|clear all|close all).*")) {
                    closed = t.node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    break;
                }
            }
            Commands.log(this, closed ? "🌙 Cerré las apps" : "🌙 No encontré el botón de cerrar todo");
            handler.postDelayed(() -> {
                performGlobalAction(GLOBAL_ACTION_HOME);
                if (android.os.Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                done.run();
            }, 900);
        }, 1200);
    }

    /** Solo entra si los botones de volumen van a funcionar como salida. */
    boolean enterAndromeda() {
        if (shield != null) return true;
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null || (info.getCapabilities() & AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_FILTER_KEY_EVENTS) == 0) {
            Toast.makeText(this, "Apagá y prendé de nuevo Accesibilidad para Sora", Toast.LENGTH_LONG).show();
            return false;
        }
        performGlobalAction(GLOBAL_ACTION_HOME);
        shield = new AndromedaView(this);
        pilot = new Pilot(this);
        pending = null;
        shield.setOnTouchListener((v, e) -> true);
        getSystemService(WindowManager.class).addView(shield, params(true));
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        Arrays.fill(presses, 0);
        Sounds.enter();
        return true;
    }

    void exitAndromeda() {
        if (shield == null) return;
        handler.removeCallbacks(block);
        pilot.hide();
        getSystemService(WindowManager.class).removeView(shield);
        shield = null;
        unregisterReceiver(screenOff);
        Sounds.exit();
        // Vuelve a esperar el "Sora".
        handler.post(() -> { if (ListenService.instance != null) ListenService.instance.sleepNow(); });
    }

    /** Salida de emergencia: tres toques de volumen en menos de dos segundos. */
    @Override protected boolean onKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (shield == null || (key != KeyEvent.KEYCODE_VOLUME_DOWN && key != KeyEvent.KEYCODE_VOLUME_UP)) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            presses[0] = presses[1];
            presses[1] = presses[2];
            presses[2] = event.getEventTime();
            if (presses[0] > 0 && presses[2] - presses[0] < 2000) exitAndromeda();
        }
        return true;
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}
    @Override public void onDestroy() { exitAndromeda(); hideDot(); instance = null; super.onDestroy(); }

    void run(String action) {
        if (shield == null) { perform(action); return; }
        // Deja pasar el toque del propio asistente y vuelve a bloquear.
        handler.removeCallbacks(block);
        pilot.hide();
        touchable(false);
        Sounds.command();
        handler.postDelayed(() -> perform(action), 80);
        handler.postDelayed(block, 900);
    }

    /** Busca en Google con Chrome (o en YouTube si se pidió ahí). */
    private void search(String words) {
        boolean youtube = words.matches("(?i).+ en youtube$");
        String query = words.replaceAll("(?i) en (youtube|google|chrome|cromo|internet)$", "");
        Uri url = Uri.parse(youtube ? "https://www.youtube.com/results?search_query=" + Uri.encode(query)
                : "https://www.google.com/search?q=" + Uri.encode(query));
        Intent open = new Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .setPackage(youtube ? "com.google.android.youtube" : "com.android.chrome");
        try {
            startActivity(open);
        } catch (Exception e) {
            try {
                startActivity(open.setPackage(null)); // con el navegador que haya
            } catch (Exception other) {
                Toast.makeText(this, "No pude buscar", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void perform(String action) {
        if (action.startsWith("buscar:")) { search(action.substring(7)); return; }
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
            case "punto_marcar":
                if (dot.use()) dot.show(true);
                else Toast.makeText(this, "No pude ver qué app es, probá de nuevo", Toast.LENGTH_SHORT).show();
                break;
            case "punto_sacar": if (dot.use()) dot.forget(); break;
            case "punto_tocar": tapDot(); break;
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

    /** Toca donde está el punto de esta app. En una app sin punto no toca nada. */
    private void tapDot() {
        if (!dot.use() || !dot.saved()) {
            Toast.makeText(this, "No hay punto en esta app. Decí «marcar punto»", Toast.LENGTH_LONG).show();
            return;
        }
        dot.flash(); // se ve dónde toca; el toque lo atraviesa
        Path path = new Path();
        path.moveTo(dot.x(), dot.y());
        dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 60)).build(), null, null);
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
