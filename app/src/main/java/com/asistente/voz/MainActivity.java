package com.asistente.voz;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.os.Build;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Map;
import java.util.ArrayList;
import java.util.TreeSet;
import android.content.pm.ResolveInfo;

public class MainActivity extends Activity {
    private LinearLayout list, gestures;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));

        root.addView(new OrbView(this), new LinearLayout.LayoutParams(-1, dp(170)));
        title(root, "Asistente de voz", 28);

        button(root, "🎙️  1. Permitir micrófono y cámara", 0xFF2A2A3D, () -> {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{
                    Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS,
                    Manifest.permission.CAMERA}, 1);
            else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA}, 1);
        });
        button(root, "✋  2. Activar Accesibilidad", 0xFF2A2A3D,
                () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        button(root, "▶️  3. Empezar a escuchar", 0xFF6C3CF0, () -> {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                    || ControlService.instance == null) {
                toast("Primero hacé los pasos 1 y 2");
                return;
            }
            Commands.setEnabled(this, true);
            startForegroundService(new Intent(this, ListenService.class));
        });
        button(root, "⏹️  Apagar", 0xFF5A2233, () -> {
            Commands.setEnabled(this, false);
            stopService(new Intent(this, ListenService.class));
        });
        button(root, "⭐  Cambiar la palabra para despertarlo", 0xFF3A2A66, this::wakeDialog);
        button(root, "🔋  Dejarlo siempre en segundo plano", 0xFF2A2A3D, () -> {
            if (getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) {
                toast("Ya está permitido");
                return;
            }
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        });
        button(root, "➕  Agregar comando", 0xFF14606A, this::addDialog);
        button(root, "📲  Otros celulares", 0xFF6C3CF0, () -> DevicesDialog.show(this));

        button(root, "👂  Ver lo que oyó y vio Sora", 0xFF2A2A3D, () -> {
            String history = Commands.history(this);
            new AlertDialog.Builder(this).setTitle("Lo último que oyó")
                    .setMessage(history.isEmpty() ? "Todavía nada." : history)
                    .setPositiveButton("Cerrar", null).show();
        });

        title(root, "💬 Decí «abrir» y el nombre de la app", 16);
        title(root, "Tus comandos (tocá uno para borrarlo)", 14);
        button(root, "✋  Nuevo gesto con la mano", 0xFF14606A,
                () -> startActivity(new Intent(this, GestureActivity.class)));
        button(root, "📷  Prender / apagar cámara de gestos", 0xFF14606A, () -> {
            ListenService service = ListenService.instance;
            if (service == null) { toast("Primero tocá Empezar a escuchar"); return; }
            service.camera(!service.cameraIsOn());
        });
        button(root, "🌌  Grabar mi voz para Andrómeda", 0xFF3A2A66,
                () -> startActivity(new Intent(this, VoiceActivity.class)));
        gestures = new LinearLayout(this);
        gestures.setOrientation(LinearLayout.VERTICAL);
        root.addView(gestures);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.setBackgroundColor(0xFF0F0F1A);
        scroll.addView(root);
        setContentView(scroll);
        refresh();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshGestures();
        // Si estaba prendido y el sistema lo cerró, vuelve a arrancar.
        if (Commands.enabled(this) && !ListenService.running && ControlService.instance != null
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startForegroundService(new Intent(this, ListenService.class));
        }
    }

    private void refreshGestures() {
        gestures.removeAllViews();
        for (String direction : Motion.KEYS) {
            String action = Motion.action(this, direction);
            if (action.isEmpty()) continue;
            button(gestures, "☝️ Dedo " + direction + "  →  " + describe(action), 0xFF1C1C2B,
                    () -> startActivity(new Intent(this, GestureActivity.class)));
        }
        for (Map.Entry<String, String> e : Gestures.actions(this).entrySet()) {
            button(gestures, "✋ " + e.getKey() + "  →  " + describe(e.getValue()), 0xFF1C1C2B, () ->
                    new AlertDialog.Builder(this).setTitle("¿Borrar \"" + e.getKey() + "\"?")
                            .setPositiveButton("Borrar", (d, w) -> {
                                Gestures.remove(this, e.getKey());
                                refreshGestures();
                            })
                            .setNegativeButton("No", null).show());
        }
    }

    private void wakeDialog() {
        EditText word = new EditText(this);
        word.setText(Commands.wakeWord(this));
        new AlertDialog.Builder(this).setTitle("Palabra para despertarlo")
                .setMessage("Usá una palabra común en castellano.").setView(word)
                .setPositiveButton("Guardar", (d, w) -> {
                    if (Commands.normalize(word.getText().toString()).isEmpty()) return;
                    Commands.setWakeWord(this, word.getText().toString());
                    stopService(new Intent(this, ListenService.class));
                    Commands.setEnabled(this, false);
                    toast("Guardado. Tocá Empezar a escuchar");
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density); }

    private void title(LinearLayout parent, String text, int size) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(12), 0, dp(12));
        parent.addView(t);
    }

    private void button(LinearLayout parent, String text, int color, Runnable onClick) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setTextColor(0xFFFFFFFF);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(18));
        b.setBackground(shape);
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        b.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, dp(6), 0, dp(6));
        parent.addView(b, p);
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }

    private void refresh() {
        list.removeAllViews();
        for (Map.Entry<String, String> e : Commands.all(this).entrySet()) {
            button(list, icon(e.getValue()) + "  «" + e.getKey() + "»  →  " + describe(e.getValue()), 0xFF1C1C2B, () ->
                    new AlertDialog.Builder(this).setTitle("¿Borrar \"" + e.getKey() + "\"?")
                            .setPositiveButton("Borrar", (d, w) -> { Commands.remove(this, e.getKey()); refresh(); })
                            .setNegativeButton("No", null).show());
        }
    }

    private String icon(String action) {
        if (action.startsWith("abrir:")) return "📱";
        String[] icons = {"⬇️", "⬆️", "↩️", "🏠", "⏯️", "❤️", "🔊", "🔉", "🔇", "🛑", "🗂️", "🔔", "✋", "📷", "🌙", "⚪", "👆", "❌", "💬", "🗨️", "🤫", "🔈"};
        for (int i = 0; i < icons.length; i++) if (Commands.ACTIONS[i].equals(action)) return icons[i];
        return "✨";
    }

    private String describe(String action) {
        if (action.startsWith("abrir:")) return "Abrir " + action.substring(6);
        for (int i = 0; i < Commands.ACTIONS.length; i++) {
            if (Commands.ACTIONS[i].equals(action)) return Commands.NAMES[i];
        }
        return action;
    }

    private void addDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(40, 20, 40, 0);
        EditText phrase = new EditText(this);
        phrase.setHint("Lo que vas a decir");
        Spinner action = new Spinner(this);
        action.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, Commands.NAMES));
        TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo info : getPackageManager().queryIntentActivities(launcher, 0)) {
            names.add(info.loadLabel(getPackageManager()).toString());
        }
        Spinner app = new Spinner(this);
        app.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new ArrayList<>(names)));
        TextView appLabel = new TextView(this);
        appLabel.setText("App (solo si elegiste «Abrir una app»):");
        form.addView(phrase);
        form.addView(action);
        form.addView(appLabel);
        form.addView(app);
        new AlertDialog.Builder(this).setTitle("Nuevo comando").setView(form)
                .setPositiveButton("Guardar", (d, w) -> {
                    String said = phrase.getText().toString().trim();
                    String chosen = Commands.ACTIONS[action.getSelectedItemPosition()];
                    String appName = String.valueOf(app.getSelectedItem());
                    if (Commands.normalize(said).isEmpty() || (chosen.equals("abrir") && appName.isEmpty())) {
                        toast("Faltan datos, no se guardó");
                        return;
                    }
                    Commands.put(this, said, chosen.equals("abrir") ? "abrir:" + appName : chosen);
                    refresh();
                    toast("Guardado");
                })
                .setNegativeButton("Cancelar", null).show();
    }
}
