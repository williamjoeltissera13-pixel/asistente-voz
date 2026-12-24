package com.asistente.voz;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.SpeakerModel;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;
import org.vosk.android.StorageService;

/** Graba tres veces la frase para reconocer la voz del dueño. */
public class VoiceActivity extends Activity implements RecognitionListener {
    private TextView message;
    private Model model;
    private SpeakerModel speaker;
    private SpeechService ear;
    private float[] sum;
    private int count;
    private boolean visible;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xFF0F0F1A);
        root.setPadding(50, 50, 50, 50);
        message = new TextView(this);
        message.setTextColor(0xFFFFFFFF);
        message.setTextSize(22);
        message.setGravity(Gravity.CENTER);
        message.setText("Preparando…");
        Button forget = new Button(this);
        forget.setText("Borrar mi voz");
        forget.setOnClickListener(v -> { VoiceId.forget(this); message.setText("Voz borrada"); stopEar(); });
        root.addView(new OrbView(this), new LinearLayout.LayoutParams(-1, 400));
        root.addView(message);
        root.addView(forget);
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            message.setText("Primero permití el micrófono");
            return;
        }
        if (ListenService.instance != null) ListenService.instance.pause(true);
        StorageService.unpack(this, "model-es", "model", loaded -> {
            if (!visible) { loaded.close(); return; }
            try {
                model = loaded;
                speaker = new SpeakerModel(StorageService.sync(this, "model-spk", "spk"));
                Recognizer r = new Recognizer(model, 16000f, "[\"" + VoiceId.PHRASE + "\", \"[unk]\"]");
                r.setSpeakerModel(speaker);
                ear = new SpeechService(r, 16000f);
                sum = null;
                count = 0;
                ear.startListening(this);
                ask();
            } catch (Exception e) {
                message.setText("No pude preparar el micrófono");
            }
        }, e -> message.setText("No pude preparar el reconocimiento"));
    }

    private void ask() { message.setText("Decí: «Ejecutá comando Andrómeda»\n\n" + count + " de 3"); }

    private void stopEar() {
        if (ear != null) { ear.stop(); ear.shutdown(); ear = null; }
    }

    @Override protected void onPause() {
        visible = false;
        stopEar();
        if (model != null) model.close();
        if (speaker != null) speaker.close();
        model = null;
        speaker = null;
        if (ListenService.instance != null) ListenService.instance.pause(false);
        super.onPause();
    }

    @Override public void onResult(String hypothesis) {
        float[] v = VoiceId.vector(hypothesis);
        if (ear == null || v == null || !hypothesis.contains("andr")) return;
        if (sum == null) sum = new float[v.length];
        for (int i = 0; i < v.length; i++) sum[i] += v[i] / 3;
        if (++count < 3) { ask(); return; }
        VoiceId.save(this, sum);
        stopEar();
        message.setText("¡Listo! Guardé tu voz");
    }

    @Override public void onPartialResult(String hypothesis) {}
    @Override public void onFinalResult(String hypothesis) {}
    @Override public void onError(Exception e) { message.setText("Falló el micrófono"); }
    @Override public void onTimeout() {}
}
