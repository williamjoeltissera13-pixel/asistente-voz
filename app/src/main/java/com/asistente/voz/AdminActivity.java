package com.asistente.voz;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.LinkedHashMap;
import java.util.Map;

/** Panel protegido por contraseña: ver el estado de tus otros celulares, mandarles órdenes y ver su pantalla. */
public class AdminActivity extends Activity {
    private LinearLayout devices;
    private ImageView viewer;
    private TextView viewerName;
    private String watching;
    private final Map<String, Boolean> online = new LinkedHashMap<>();

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (!Link.hasPassword(this)) { askNewPassword(); return; }
        askPassword();
    }

    private void askNewPassword() {
        EditText field = new EditText(this);
        field.setHint("Elegí una contraseña");
        new AlertDialog.Builder(this).setTitle("Crear contraseña de administrador").setView(field)
                .setCancelable(false)
                .setPositiveButton("Guardar", (d, w) -> {
                    if (field.getText().toString().trim().length() < 4) { askNewPassword(); return; }
                    Link.setPassword(this, field.getText().toString().trim());
                    build();
                })
                .setNegativeButton("Cancelar", (d, w) -> finish()).show();
    }

    private void askPassword() {
        EditText field = new EditText(this);
        field.setHint("Contraseña");
        field.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
        new AlertDialog.Builder(this).setTitle("Administrador").setView(field).setCancelable(false)
                .setPositiveButton("Entrar", (d, w) -> {
                    if (Link.checkPassword(this, field.getText().toString())) build();
                    else { Toast.makeText(this, "Contraseña incorrecta", Toast.LENGTH_SHORT).show(); finish(); }
                })
                .setNegativeButton("Cancelar", (d, w) -> finish()).show();
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0F0F1A);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        title(root, "🛡️ Administrador", 24);

        LinearLayout row = new LinearLayout(this);
        TextView code = new TextView(this);
        code.setText("Código de grupo: " + Link.groupKey(this));
        code.setTextColor(0xFFFFFFFF);
        code.setTextSize(15);
        row.addView(code);
        root.addView(row);
        TextView hint = new TextView(this);
        hint.setText("Poné este mismo código en tus otros celulares, en «Cambiar código».\nEste celular se llama: " + Link.deviceName(this));
        hint.setTextColor(0xFFB8B8D0);
        hint.setTextSize(13);
        hint.setPadding(0, dp(4), 0, dp(12));
        root.addView(hint);

        button(root, "✏️  Cambiar código de grupo", 0xFF2A2A3D, this::changeCode);
        button(root, "🏷️  Cambiar nombre de este celular", 0xFF2A2A3D, this::changeName);
        button(root, Link.linked(this) ? "🔗  Desvincular este celular" : "🔗  Vincular este celular", 0xFF6C3CF0, () -> {
            boolean on = !Link.linked(this);
            Link.setLinked(this, on);
            startService(new Intent(this, LinkService.class).setAction(on ? null : "parar"));
            recreateList();
        });

        title(root, "Tus dispositivos", 16);
        devices = new LinearLayout(this);
        devices.setOrientation(LinearLayout.VERTICAL);
        root.addView(devices);

        viewerName = new TextView(this);
        viewerName.setTextColor(0xFFFFFFFF);
        viewerName.setTextSize(15);
        viewerName.setPadding(0, dp(16), 0, dp(6));
        root.addView(viewerName);
        viewer = new ImageView(this);
        viewer.setAdjustViewBounds(true);
        root.addView(viewer);
        LinearLayout buttons = new LinearLayout(this);
        for (String[] b : new String[][]{{"⬅️", "siguiente"}, {"➡️", "anterior"}, {"🏠", "inicio"}, {"↩️", "atras"}}) {
            Button bt = new Button(this);
            bt.setText(b[0]);
            bt.setOnClickListener(v -> sendCommand(b[1]));
            buttons.addView(bt);
        }
        root.addView(buttons);

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(root);
        setContentView(scroll);

        if (Link.linked(this)) startService(new Intent(this, LinkService.class));
        connect();
    }

    private void title(LinearLayout parent, String text, int size) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(0xFFFFFFFF);
        t.setPadding(0, dp(14), 0, dp(10));
        parent.addView(t);
    }

    private void button(LinearLayout parent, String text, int color, Runnable onClick) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(18));
        b.setBackground(shape);
        b.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, dp(6), 0, dp(6));
        parent.addView(b, p);
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private void changeCode() {
        EditText field = new EditText(this);
        field.setText(Link.groupKey(this));
        new AlertDialog.Builder(this).setTitle("Código de grupo").setView(field)
                .setPositiveButton("Guardar", (d, w) -> {
                    Link.setGroupKey(this, field.getText().toString());
                    Relay.close();
                    recreate();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void changeName() {
        EditText field = new EditText(this);
        field.setText(Link.deviceName(this));
        new AlertDialog.Builder(this).setTitle("Nombre de este celular").setView(field)
                .setPositiveButton("Guardar", (d, w) -> {
                    if (field.getText().toString().trim().isEmpty()) return;
                    Link.setDeviceName(this, field.getText().toString());
                    Relay.close();
                    recreate();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void connect() {
        Relay relay = Relay.get(this);
        if (relay == null) { Toast.makeText(this, "No pude conectar. Revisá internet", Toast.LENGTH_SHORT).show(); return; }
        relay.subscribe("devices/+/status", (topic, data) -> {
            String name = topic.split("/")[1];
            online.put(name, "online".equals(new String(data)));
            runOnUiThread(this::recreateList);
        });
        relay.subscribe("devices/+/screen/frame", (topic, data) -> {
            String name = topic.split("/")[1];
            if (!name.equals(watching)) return;
            Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length);
            if (bitmap != null) runOnUiThread(() -> viewer.setImageBitmap(bitmap));
        });
    }

    private void recreateList() {
        if (devices == null) return;
        devices.removeAllViews();
        online.forEach((name, up) -> {
            if (name.equals(Link.deviceName(this))) return;
            button(devices, (up ? "🟢 " : "⚪ ") + name + (name.equals(watching) ? "  (viendo)" : ""),
                    0xFF1C1C2B, () -> select(name));
        });
    }

    private void select(String name) {
        Relay relay = Relay.get(this);
        if (relay == null) return;
        if (watching != null) relay.publish("devices/" + watching + "/screen/ask", "off", false);
        watching = name;
        viewerName.setText("Viendo: " + name);
        relay.publish("devices/" + name + "/screen/ask", "on", false);
        recreateList();
    }

    private void sendCommand(String action) {
        if (watching == null) { Toast.makeText(this, "Elegí primero un dispositivo", Toast.LENGTH_SHORT).show(); return; }
        Relay relay = Relay.get(this);
        if (relay != null) relay.publish("devices/" + watching + "/cmd", action, false);
    }

    @Override protected void onDestroy() {
        if (watching != null) {
            Relay relay = Relay.get(this);
            if (relay != null) relay.publish("devices/" + watching + "/screen/ask", "off", false);
        }
        super.onDestroy();
    }
}
