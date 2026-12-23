package com.asistente.voz;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.widget.Toast;
import java.util.Map;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;
import org.vosk.android.StorageService;

/** Escucha el micrófono en forma continua. */
public class ListenService extends Service implements RecognitionListener {
    static boolean running;
    private Model model;
    private SpeechService speech;
    private Bubble bubble;
    private boolean alive;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || "parar".equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if (running) return START_NOT_STICKY;
        running = true;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("voz", "Escuchando", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, ListenService.class).setAction("parar"), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "voz")
                .setContentTitle("Asistente escuchando")
                .setContentText("Tocá acá para apagarlo")
                .setSmallIcon(R.drawable.ic_mic)
                .setContentIntent(stop).setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 30) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        else startForeground(1, n);
        alive = true;
        ControlService control = ControlService.instance;
        if (control == null) { fail("Activá el permiso de Accesibilidad"); return START_NOT_STICKY; }
        bubble = new Bubble(control, this::stopSelf);
        bubble.show("Preparando…");
        StorageService.unpack(this, "model-es", "model", loaded -> {
            if (!alive) { loaded.close(); return; }
            model = loaded;
            try {
                speech = new SpeechService(new Recognizer(model, 16000f), 16000f);
                speech.startListening(this);
                bubble.show("Te escucho");
            } catch (Exception e) {
                fail("No pude usar el micrófono");
            }
        }, e -> fail("No pude preparar el reconocimiento de voz"));
        return START_NOT_STICKY;
    }

    private void fail(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        stopSelf();
    }

    private static String read(String json, String key) {
        try { return new JSONObject(json).optString(key); } catch (Exception e) { return ""; }
    }

    @Override public void onPartialResult(String hypothesis) {
        String text = read(hypothesis, "partial");
        if (!text.isEmpty()) bubble.show(text + "…");
    }

    @Override public void onResult(String hypothesis) {
        String text = Commands.normalize(read(hypothesis, "text"));
        if (!text.isEmpty()) handle(text);
    }

    private void handle(String text) {
        ControlService control = ControlService.instance;
        if (control == null) { fail("Activá el permiso de Accesibilidad"); return; }
        Map<String, String> commands = Commands.all(this);
        String action = commands.get(text);
        if (action == null && text.matches("(abrir|abri|abre) .+")) {
            action = "abrir:" + text.substring(text.indexOf(' ') + 1);
        }
        if (action == null) { bubble.show("Oí: " + text); return; }
        bubble.show("✓ " + text);
        if (action.equals("apagar")) stopSelf();
        else control.run(action);
    }

    @Override public void onFinalResult(String hypothesis) {}
    @Override public void onError(Exception e) { fail("Se cortó el micrófono"); }
    @Override public void onTimeout() {}

    @Override public void onDestroy() {
        running = false;
        alive = false;
        if (speech != null) { speech.stop(); speech.shutdown(); }
        if (model != null) model.close();
        if (bubble != null) bubble.remove();
        super.onDestroy();
    }
}
