package com.asistente.voz;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Map;

/** Escucha el micrófono en forma continua. */
public class ListenService extends Service implements RecognitionListener {
    static boolean running;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private final Runnable listen = this::startListening;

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
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentIntent(stop).setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 30) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        else startForeground(1, n);
        startListening();
        return START_NOT_STICKY;
    }

    private void startListening() {
        if (!running) return;
        if (recognizer != null) recognizer.destroy();
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(this);
        recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-AR"));
    }

    private void restart(long delay) {
        handler.removeCallbacks(listen);
        handler.postDelayed(listen, delay);
    }

    @Override public void onResults(Bundle results) {
        ArrayList<String> heard = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (heard != null && !heard.isEmpty()) handle(Commands.normalize(heard.get(0)));
        restart(200);
    }

    private void handle(String text) {
        ControlService control = ControlService.instance;
        if (control == null) {
            Toast.makeText(this, "Activá el permiso de Accesibilidad", Toast.LENGTH_LONG).show();
            return;
        }
        Map<String, String> commands = Commands.all(this);
        String action = commands.get(text);
        if (action == null && text.startsWith("abrir ")) action = "abrir:" + text.substring(6);
        if (action == null && text.startsWith("abri ")) action = "abrir:" + text.substring(5);
        if (action == null) return;
        if (action.equals("apagar")) stopSelf();
        else control.run(action);
    }

    @Override public void onError(int error) {
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            Toast.makeText(this, "Falta el permiso de micrófono", Toast.LENGTH_LONG).show();
            stopSelf();
            return;
        }
        boolean quiet = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
        restart(quiet ? 200 : 2000);
    }

    @Override public void onDestroy() {
        running = false;
        handler.removeCallbacks(listen);
        if (recognizer != null) recognizer.destroy();
        super.onDestroy();
    }

    @Override public void onReadyForSpeech(Bundle params) {}
    @Override public void onBeginningOfSpeech() {}
    @Override public void onRmsChanged(float rmsdB) {}
    @Override public void onBufferReceived(byte[] buffer) {}
    @Override public void onEndOfSpeech() {}
    @Override public void onPartialResults(Bundle partialResults) {}
    @Override public void onEvent(int eventType, Bundle params) {}
}
