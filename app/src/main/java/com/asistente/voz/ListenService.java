package com.asistente.voz;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.widget.Toast;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import android.content.pm.ResolveInfo;
import org.json.JSONArray;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;
import org.vosk.android.StorageService;

/** Escucha el micrófono en forma continua. */
public class ListenService extends Service implements RecognitionListener {
    static boolean running;
    private static final long AWAKE_MS = 8000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Model model;
    private SpeechService speech;
    private Bubble bubble;
    private boolean alive, awake;
    private String lastAction = "";
    private long lastTime;
    private Map<String, String> known = new LinkedHashMap<>();
    private final Runnable sleep = () -> listen(false);

    /** Con la pantalla apagada no usa el micrófono, para cuidar la batería. */
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                handler.removeCallbacks(sleep);
                stopMic();
                if (bubble != null) bubble.visible(false);
            } else listen(false);
        }
    };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "parar".equals(intent.getAction())) { turnOff(); return START_NOT_STICKY; }
        if (intent == null && !Commands.enabled(this)) { stopSelf(); return START_NOT_STICKY; }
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
        bubble = new Bubble(control, () -> listen(false));
        bubble.show("Preparando…");
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screen, filter);
        StorageService.unpack(this, "model-es", "model", loaded -> {
            if (!alive) { loaded.close(); return; }
            model = loaded;
            listen(false);
            Toast.makeText(this, "Decí «" + Commands.wakeWord(this) + "»", Toast.LENGTH_LONG).show();
        }, e -> fail("No pude preparar el reconocimiento de voz"));
        return START_STICKY;
    }

    private void turnOff() {
        Commands.setEnabled(this, false);
        stopSelf();
    }

    private void stopMic() {
        if (speech == null) return;
        speech.stop();
        speech.shutdown();
        speech = null;
    }

    private String vocabulary() {
        Set<String> phrases = new LinkedHashSet<>();
        known = new LinkedHashMap<>();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo info : getPackageManager().queryIntentActivities(launcher, 0)) {
            String label = info.loadLabel(getPackageManager()).toString();
            addApp(phrases, label.toLowerCase(new Locale("es")).replaceAll("[^\\p{L} ]", " ").trim(), label);
        }
        // Cómo suenan en castellano los nombres en inglés
        addApp(phrases, "tic toc", "tiktok");
        addApp(phrases, "guasa", "whatsapp");
        addApp(phrases, "guasap", "whatsapp");
        addApp(phrases, "yutub", "youtube");
        for (Map.Entry<String, String> e : Commands.all(this).entrySet()) {
            phrases.add(Commands.spoken(this, e.getKey()));
            known.put(e.getKey(), e.getValue());
        }
        JSONArray list = new JSONArray(phrases);
        list.put("[unk]");
        return list.toString();
    }

    private void addApp(Set<String> phrases, String said, String app) {
        if (said.isEmpty()) return;
        for (String verb : new String[]{"abrir", "abre", "abrí"}) {
            phrases.add(verb + " " + said);
            known.put(Commands.normalize(verb + " " + said), "abrir:" + app);
        }
    }

    private boolean couldContinue(String text) {
        for (String phrase : known.keySet()) if (phrase.startsWith(text + " ")) return true;
        return false;
    }

    private static String clean(String heard) {
        return Commands.normalize(heard.replace("[unk]", " ")).replaceAll(" +", " ");
    }

    /** Dormido solo busca la palabra clave; despierto entiende los comandos. */
    private void listen(boolean wake) {
        handler.removeCallbacks(sleep);
        if (!alive || model == null) return;
        stopMic();
        awake = wake;
        bubble.visible(wake);
        if (!getSystemService(PowerManager.class).isInteractive()) return;
        try {
            Recognizer recognizer = wake ? new Recognizer(model, 16000f, vocabulary())
                    : new Recognizer(model, 16000f, "[\"" + Commands.wakeWord(this) + "\", \"[unk]\"]");
            speech = new SpeechService(recognizer, 16000f);
            speech.startListening(this);
        } catch (Exception e) {
            fail("No pude usar el micrófono");
            return;
        }
        if (wake) {
            bubble.show("Te escucho");
            handler.postDelayed(sleep, AWAKE_MS);
        }
    }

    private void fail(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        stopSelf();
    }

    private static String read(String json, String key) {
        try { return new JSONObject(json).optString(key); } catch (Exception e) { return ""; }
    }

    @Override public void onPartialResult(String hypothesis) {
        String text = clean(read(hypothesis, "partial"));
        if (text.isEmpty()) return;
        if (!awake) { wakeIfHeard(text); return; }
        bubble.show(text + "…");
        // Si ya es un comando exacto, no espera a que termines de hablar.
        String action = known.get(text);
        if (action != null && !couldContinue(text)) {
            act(text, action);
            if (speech != null) speech.reset();
        }
    }

    @Override public void onResult(String hypothesis) {
        String text = clean(read(hypothesis, "text"));
        if (text.isEmpty()) return;
        if (!awake) { wakeIfHeard(text); return; }
        handle(text);
    }

    private void wakeIfHeard(String text) {
        if ((" " + text + " ").contains(" " + Commands.wakeWord(this) + " ")) listen(true);
    }

    private void handle(String text) {
        Map<String, String> commands = known;
        String action = commands.get(text);
        if (action == null && text.matches("(abrir|abri|abre|habre) .+")) {
            action = "abrir:" + text.substring(text.indexOf(' ') + 1);
        }
        if (action == null) {
            double best = 0.78;
            for (Map.Entry<String, String> e : commands.entrySet()) {
                double score = Match.similarity(text, e.getKey());
                if (score > best) { best = score; action = e.getValue(); }
            }
        }
        if (action == null) { bubble.show("Oí: " + text); return; }
        act(text, action);
    }

    private void act(String text, String action) {
        long now = System.currentTimeMillis();
        if (action.equals(lastAction) && now - lastTime < 900) return;
        lastAction = action;
        lastTime = now;
        ControlService control = ControlService.instance;
        if (control == null) { fail("Activá el permiso de Accesibilidad"); return; }
        bubble.show("✓ " + text);
        handler.removeCallbacks(sleep);
        handler.postDelayed(sleep, AWAKE_MS);
        if (action.equals("cerrar")) turnOff();
        else if (action.equals("apagar")) listen(false);
        else control.run(action);
    }

    @Override public void onFinalResult(String hypothesis) {}
    @Override public void onError(Exception e) { fail("Se cortó el micrófono"); }
    @Override public void onTimeout() {}

    @Override public void onDestroy() {
        running = false;
        handler.removeCallbacks(sleep);
        if (alive && bubble != null) unregisterReceiver(screen);
        alive = false;
        stopMic();
        if (model != null) model.close();
        if (bubble != null) bubble.remove();
        super.onDestroy();
    }
}
