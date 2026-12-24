package com.asistente.voz;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.TreeSet;

/** Muestra la cámara, copia la pose de tu mano y la guarda con una acción. */
public class GestureActivity extends Activity implements HandCamera.Listener {
    private HandCamera camera;
    private ImageView preview;
    private TextView message;
    private long startAt;
    private int samples;
    private float[] sum;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0F0F1A);
        root.setFitsSystemWindows(true);
        message = new TextView(this);
        message.setTextColor(0xFFFFFFFF);
        message.setTextSize(20);
        message.setGravity(Gravity.CENTER);
        message.setPadding(30, 40, 30, 30);
        message.setText("Poné la mano frente a la cámara y tocá Copiar");
        preview = new ImageView(this);
        Button copy = new Button(this);
        copy.setText("✋ Copiar mi gesto");
        copy.setTextSize(18);
        copy.setOnClickListener(v -> {
            startAt = System.currentTimeMillis() + 3000;
            samples = 0;
            sum = new float[42];
        });
        root.addView(message);
        root.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(copy);
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
            return;
        }
        if (ListenService.instance != null) ListenService.instance.camera(false);
        camera = new HandCamera(this, this);
        camera.start();
    }

    @Override protected void onPause() {
        if (camera != null) camera.stop();
        camera = null;
        startAt = 0;
        super.onPause();
    }

    @Override public void onCameraError() { message.setText("No pude usar la cámara"); }

    @Override public void onFrame(Bitmap image, float[] points) {
        Bitmap view = image.copy(Bitmap.Config.ARGB_8888, true);
        if (points != null) {
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(0xFF35E0E8);
            Canvas canvas = new Canvas(view);
            for (int i = 0; i < points.length; i += 2) canvas.drawCircle(points[i], points[i + 1], 4, dot);
        }
        Matrix mirror = new Matrix();
        mirror.postScale(-1, 1);
        preview.setImageBitmap(Bitmap.createBitmap(view, 0, 0, view.getWidth(), view.getHeight(), mirror, true));

        if (startAt == 0) return;
        long left = startAt - System.currentTimeMillis();
        if (left > 0) { message.setText("Hacé el gesto y quedate quieto… " + (left / 1000 + 1)); return; }
        if (points == null) { message.setText("No veo tu mano"); return; }
        float[] shape = Gestures.shape(points);
        for (int i = 0; i < sum.length; i++) sum[i] += shape[i];
        message.setText("Copiando… " + (++samples) + "/8");
        if (samples < 8) return;
        float[] average = new float[sum.length];
        for (int i = 0; i < sum.length; i++) average[i] = sum[i] / samples;
        startAt = 0;
        message.setText("¡Copiado!");
        ask(average);
    }

    private void ask(float[] shape) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(40, 20, 40, 0);
        EditText name = new EditText(this);
        name.setHint("Nombre del gesto (ej: dos dedos)");
        Spinner action = new Spinner(this);
        action.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, Commands.NAMES));
        TreeSet<String> apps = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo info : getPackageManager().queryIntentActivities(launcher, 0)) {
            apps.add(info.loadLabel(getPackageManager()).toString());
        }
        Spinner app = new Spinner(this);
        app.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, new ArrayList<>(apps)));
        TextView appLabel = new TextView(this);
        appLabel.setText("App (solo si elegiste «Abrir una app»):");
        form.addView(name);
        form.addView(action);
        form.addView(appLabel);
        form.addView(app);
        new AlertDialog.Builder(this).setTitle("¿Qué hace este gesto?").setView(form)
                .setPositiveButton("Guardar", (d, w) -> {
                    String title = name.getText().toString().trim();
                    if (title.isEmpty()) title = "gesto " + (Gestures.actions(this).size() + 1);
                    String chosen = Commands.ACTIONS[action.getSelectedItemPosition()];
                    Gestures.save(this, title,
                            chosen.equals("abrir") ? "abrir:" + app.getSelectedItem() : chosen, shape);
                    Toast.makeText(this, "Gesto guardado", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .setNegativeButton("Cancelar", null).show();
    }
}
