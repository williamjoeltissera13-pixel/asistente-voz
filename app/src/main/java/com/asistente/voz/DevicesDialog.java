package com.asistente.voz;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Nombre de este celular y clave que comparten tus celulares. */
final class DevicesDialog {
    static void show(Activity a) {
        LinearLayout form = new LinearLayout(a);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(40, 20, 40, 0);
        TextView nameLabel = new TextView(a);
        nameLabel.setText("📱 Nombre de este celular (una palabra):");
        EditText name = new EditText(a);
        name.setHint("tablet");
        name.setText(Remote.name(a));
        TextView codeLabel = new TextView(a);
        codeLabel.setText("🔑 Clave (la MISMA en todos tus celulares, no se la des a nadie):");
        EditText code = new EditText(a);
        code.setText(Remote.code(a).isEmpty() ? Remote.newCode() : Remote.code(a));
        form.addView(nameLabel);
        form.addView(name);
        form.addView(codeLabel);
        form.addView(code);
        new AlertDialog.Builder(a).setTitle("Otros celulares").setView(form)
                .setPositiveButton("✅ Guardar", (d, w) -> {
                    String n = Commands.normalize(name.getText().toString()).replace(" ", "");
                    String k = code.getText().toString().replaceAll("\\s", "").toUpperCase(java.util.Locale.ROOT);
                    if (n.isEmpty() || k.length() < 12) {
                        Toast.makeText(a, "Falta el nombre o la clave es muy corta", Toast.LENGTH_LONG).show();
                        return;
                    }
                    Remote.prefs(a).edit().putString("nombre", n).putString("clave", k).apply();
                    if (ListenService.instance != null) ListenService.instance.link();
                    Toast.makeText(a, "Guardado", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("❌ Desvincular", (d, w) -> {
                    Remote.prefs(a).edit().clear().apply();
                    if (ListenService.instance != null) ListenService.instance.link();
                })
                .setNegativeButton("Cancelar", null).show();
    }
}
