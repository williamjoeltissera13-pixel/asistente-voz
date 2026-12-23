package com.asistente.voz;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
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

public class MainActivity extends Activity {
    private LinearLayout list;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 40, 40, 40);

        button(root, "1. Permitir micrófono", () -> {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{
                    Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, 1);
            else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        });
        button(root, "2. Activar Accesibilidad",
                () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        button(root, "3. EMPEZAR A ESCUCHAR", () -> {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                    || ControlService.instance == null) {
                toast("Primero hacé los pasos 1 y 2");
                return;
            }
            startForegroundService(new Intent(this, ListenService.class));
            toast("Escuchando");
        });
        button(root, "Apagar", () -> stopService(new Intent(this, ListenService.class)));
        button(root, "+ Agregar comando", this::addDialog);

        TextView help = new TextView(this);
        help.setText("\nDecí \"abrir\" y el nombre de cualquier app.\nTus comandos (tocá uno para borrarlo):\n");
        root.addView(help);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(root);
        setContentView(scroll);
        refresh();
    }

    private void button(LinearLayout parent, String text, Runnable onClick) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(v -> onClick.run());
        parent.addView(b);
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }

    private void refresh() {
        list.removeAllViews();
        for (Map.Entry<String, String> e : Commands.all(this).entrySet()) {
            button(list, "\"" + e.getKey() + "\"  →  " + describe(e.getValue()), () ->
                    new AlertDialog.Builder(this).setTitle("¿Borrar \"" + e.getKey() + "\"?")
                            .setPositiveButton("Borrar", (d, w) -> { Commands.remove(this, e.getKey()); refresh(); })
                            .setNegativeButton("No", null).show());
        }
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
        EditText app = new EditText(this);
        app.setHint("Nombre de la app (solo para Abrir)");
        form.addView(phrase);
        form.addView(action);
        form.addView(app);
        new AlertDialog.Builder(this).setTitle("Nuevo comando").setView(form)
                .setPositiveButton("Guardar", (d, w) -> {
                    String said = Commands.normalize(phrase.getText().toString());
                    String chosen = Commands.ACTIONS[action.getSelectedItemPosition()];
                    String appName = app.getText().toString().trim();
                    if (said.isEmpty() || (chosen.equals("abrir") && appName.isEmpty())) {
                        toast("Faltan datos, no se guardó");
                        return;
                    }
                    Commands.put(this, said, chosen.equals("abrir") ? "abrir:" + appName : chosen);
                    refresh();
                })
                .setNegativeButton("Cancelar", null).show();
    }
}
