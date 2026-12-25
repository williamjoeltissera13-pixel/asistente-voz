package com.asistente.voz;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Map;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.SpeakerModel;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;
import org.vosk.android.StorageService;

/**
 * Dormido: Vosk busca solo la palabra clave, sin internet.
 * Despierto: el reconocimiento de Google entiende los comandos, con el video en silencio.
 */
public class ListenService extends Service implements RecognitionListener, android.speech.RecognitionListener {
    static boolean running;
    static ListenService instance;
    private HandCamera hands;
    private final Motion motion = new Motion();
    private long poseSince;
    private float[] previous;
    private CameraSign sign;
    private long signHold, lastNote;
    private boolean cameraAllowed, cameraOn;
    private String pose = "", done = "";
    private long seenHand;
    private static final long AWAKE_MS = 7000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Model model;
    private SpeakerModel speaker;
    private SpeechService wakeEar;
    private SpeechRecognizer commandEar;
    private Bubble bubble;
    private boolean alive, awake, muted;
    private String lastAction = "";
    private Speaker voice;
    private Remote remote;
    private String waitingId;
    private Runnable noAnswer;
    private long lastTime;
    private final Runnable sleep = this::sleepNow;
    private final Runnable hear = this::hearCommand;

    /** Con la pantalla apagada no usa el micrófono. */
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                stopEars();
                stopHands();
            } else {
                sleepNow();
                if (cameraOn) startHands();
            }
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
                .setContentTitle("Sora está prendida")
                .setContentText("Tocá acá para apagarla")
                .setSmallIcon(R.drawable.ic_mic)
                .setContentIntent(stop).setOngoing(true).build();
        instance = this;
        // La cámara se declara acá, con la app a la vista; si no, Android no deja prenderla después.
        cameraAllowed = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
        if (Build.VERSION.SDK_INT >= 30) {
            int microphone = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            try {
                startForeground(1, n, cameraAllowed
                        ? microphone | ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA : microphone);
            } catch (SecurityException e) {
                cameraAllowed = false;
                startForeground(1, n, microphone);
            }
        } else startForeground(1, n);
        ControlService control = ControlService.instance;
        if (control == null) { fail("Activá el permiso de Accesibilidad"); return START_NOT_STICKY; }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            fail("Falta el reconocimiento de voz de Google");
            return START_NOT_STICKY;
        }
        alive = true;
        voice = new Speaker(this, this::sleepNow);
        link();
        bubble = new Bubble(control, this::sleepNow);
        bubble.show("Preparando…");
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screen, filter);
        StorageService.unpack(this, "model-es", "model", loaded -> {
            if (!alive) { loaded.close(); return; }
            model = loaded;
            try {
                speaker = new SpeakerModel(StorageService.sync(this, "model-spk", "spk"));
            } catch (Exception e) {
                Commands.log(this, "✗ No pude cargar el reconocimiento de tu voz");
            }
            sleepNow();
            Toast.makeText(this, "Decí «" + Commands.wakeWord(this) + "»", Toast.LENGTH_LONG).show();
        }, e -> fail("No pude preparar el reconocimiento de voz"));
        return START_STICKY;
    }

    private void fail(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        stopSelf();
    }

    private void turnOff() {
        Commands.setEnabled(this, false);
        stopSelf();
    }

    private void mute(boolean on) {
        if (on == muted) return;
        getSystemService(AudioManager.class).adjustStreamVolume(AudioManager.STREAM_MUSIC,
                on ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE, 0);
        muted = on;
    }

    private void stopEars() {
        handler.removeCallbacks(sleep);
        handler.removeCallbacks(hear);
        awake = false;
        if (wakeEar != null) { wakeEar.stop(); wakeEar.shutdown(); wakeEar = null; }
        if (commandEar != null) { commandEar.destroy(); commandEar = null; }
        if (bubble != null) bubble.visible(false);
        mute(false);
    }

    private boolean andromedaOn() {
        return ControlService.instance != null && ControlService.instance.inAndromeda();
    }

    void sleepNow() {
        if (voice != null && voice.talking()) return; // no se escucha a sí misma
        stopEars();
        if (!alive || model == null || !getSystemService(PowerManager.class).isInteractive()) return;
        // En Andrómeda escucha de corrido, sin repetir el nombre.
        if (andromedaOn()) { wake(); return; }
        try {
            String word = Commands.wakeWord(this);
            StringBuilder grammar = new StringBuilder("[\"" + word + "\", \"" + word + " " + VoiceId.PHRASE + "\"");
            // Palabras parecidas: si suena una de estas, no la confunde con el nombre.
            for (String other : new String[]{"hora", "ahora", "sola", "solo", "zorro", "toda", "otra", "señora", "soy", "son"}) {
                if (!other.equals(word)) grammar.append(", \"").append(other).append('"');
            }
            grammar.append(", \"[unk]\"]");
            Recognizer recognizer = new Recognizer(model, 16000f, grammar.toString());
            recognizer.setWords(true);
            if (speaker != null) recognizer.setSpeakerModel(speaker);
            wakeEar = new SpeechService(recognizer, 16000f);
            wakeEar.startListening(this);
        } catch (Exception e) {
            fail("No pude usar el micrófono");
        }
    }

    private void wake() {
        stopEars();
        awake = true;
        mute(true);
        if (!andromedaOn()) {
            bubble.visible(true);
            bubble.show("Esperá…");
            handler.postDelayed(sleep, AWAKE_MS);
        }
        handler.postDelayed(hear, 100);
    }

    private void hearCommand() {
        if (!alive || !awake) return;
        if (commandEar == null) {
            commandEar = SpeechRecognizer.createSpeechRecognizer(this);
            commandEar.setRecognitionListener(this);
        }
        commandEar.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-AR")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                // Que escriba las palabras tal como se dicen, sin asteriscos (Android 13+).
                .putExtra("android.speech.extra.MASK_OFFENSIVE_WORDS", false));
    }

    private void stayAwake() {
        if (!awake || andromedaOn()) return;
        handler.removeCallbacks(sleep);
        handler.postDelayed(sleep, AWAKE_MS);
    }

    /** Saca las palabras de relleno: "abrime el tik tok por favor" -> "tik tok". */
    private static String appName(String text) {
        return text.replaceAll("\\b(sora|nora|por favor|abrir|abri|abre|abrime|habre|abris|pone|pon|poneme|quiero|ver|ir a|anda a|el|la)\\b", " ")
                .replaceAll(" +", " ").trim();
    }

    private void again(long delay) {
        handler.removeCallbacks(hear);
        handler.postDelayed(hear, delay);
    }

    // ---------- Palabra clave (Vosk) ----------

    /**
     * En silencio alcanza con el nombre solo. Con un video o música sonando hay que
     * decirlo dos veces seguidas, así el parlante no la despierta.
     */
    private void checkWake(String json, String key, boolean finished) {
        if (awake) return;
        String text = "";
        try { text = new JSONObject(json).optString(key).trim(); } catch (Exception ignored) {}
        String word = Commands.wakeWord(this);
        // "Sora, ejecutá comando Andrómeda" todo junto: acá se puede comprobar la voz.
        if (finished && Commands.normalize(text).contains(word + " ejecuta comando andromeda")) {
            andromeda(json);
            return;
        }
        String said = Commands.normalize(text);
        boolean twice = (" " + said + " ").contains(" " + word + " " + word + " ");
        boolean alone = finished && !text.contains("[unk]") && said.equals(word)
                && !getSystemService(AudioManager.class).isMusicActive();
        if (alone && !sure(json)) alone = false;
        if (twice || alone) wake();
    }

    /** Descarta los "Sora" que el reconocedor oyó con dudas. */
    private static boolean sure(String json) {
        try {
            org.json.JSONArray words = new JSONObject(json).optJSONArray("result");
            if (words == null) return true;
            for (int i = 0; i < words.length(); i++) {
                if (words.getJSONObject(i).optDouble("conf", 1) < 0.85) return false;
            }
        } catch (Exception ignored) {}
        return true;
    }

    @Override public void onResult(String hypothesis) { checkWake(hypothesis, "text", true); }
    @Override public void onPartialResult(String hypothesis) { checkWake(hypothesis, "partial", false); }
    @Override public void onFinalResult(String hypothesis) {}
    @Override public void onError(Exception e) { fail("Se cortó el micrófono"); }
    @Override public void onTimeout() {}

    private void andromeda(String json) {
        ControlService control = ControlService.instance;
        if (control == null) return;
        if (VoiceId.saved(this)) {
            double distance = VoiceId.distance(this, VoiceId.vector(json));
            Commands.log(this, String.format(java.util.Locale.ROOT, "Andrómeda: diferencia de voz %.2f", distance));
            if (distance > VoiceId.LIMIT) {
                Toast.makeText(this, "No reconozco esa voz", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        stopEars();
        control.enterAndromeda();
        handler.postDelayed(sleep, 2500);
    }

    /** La pantalla de grabar la voz necesita el micrófono libre. */
    void pause(boolean on) {
        if (on) stopEars(); else sleepNow();
    }

    // ---------- Comandos (Google) ----------

    private static ArrayList<String> heard(Bundle b) {
        ArrayList<String> list = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return list == null ? new ArrayList<>() : list;
    }

    @Override public void onReadyForSpeech(Bundle params) { if (awake) bubble.show("Te escucho"); }

    @Override public void onPartialResults(Bundle results) {
        ArrayList<String> list = heard(results);
        if (!awake || list.isEmpty()) return;
        String text = Commands.normalize(list.get(0));
        if (text.isEmpty()) return;
        bubble.show(text + "…");
        stayAwake();
        if (andromedaOn()) {
            ControlService.instance.say(text + "…");
            if (text.matches("(escribi|escribe|escribir|escribime|toca|tocar|apreta|subir|bajar)\\b.*")) return;
        }
        // Si ya es un comando exacto, no espera a que termines.
        Map<String, String> commands = Commands.all(this);
        String action = commands.get(text);
        if (action == null || action.equals("leer_chat")) return;
        for (String phrase : commands.keySet()) if (phrase.startsWith(text + " ")) return;
        commandEar.cancel();
        act(text, action);
    }

    @Override public void onResults(Bundle results) {
        if (!awake) return;
        ArrayList<String> list = heard(results);
        Map<String, String> commands = Commands.all(this);
        // Google da varias opciones de lo que pudo oír: se prueban todas.
        if (andromedaOn() && !list.isEmpty()) {
            ControlService control = ControlService.instance;
            if (control.order(list.get(0))) { again(1300); return; }
            control.say("Oí: " + list.get(0));
        }
        for (String option : list) {
            if (toOther(option)) return;
            if (chat(Commands.normalize(option))) return;
        }
        for (String option : list) {
            String text = Commands.normalize(option);
            // "buscá cómo se hace el chocolate": se respeta la frase con acentos.
            if (text.matches("(busca|buscar|buscame|buscando) .+")) {
                String said = option.trim();
                act(text, "buscar:" + said.substring(said.indexOf(' ') + 1));
                return;
            }
            if (text.equals("salir") || (text.contains("andromeda") && text.matches(".*(apaga|sali|cerra|desactiv).*"))) {
                if (ControlService.instance != null) ControlService.instance.exitAndromeda();
                sleepNow();
                return;
            }
            if (text.contains("andromeda")) {
                // Con la voz grabada no se acepta por acá, porque no se puede comprobar quién habla.
                if (!VoiceId.saved(this) && ControlService.instance != null) {
                    stopEars();
                    ControlService.instance.enterAndromeda();
                    handler.postDelayed(sleep, 2500);
                } else {
                    bubble.show("Decilo todo junto, con Sora");
                    again(600);
                }
                return;
            }
            boolean off = text.matches(".*\\b(apaga|apagar|apagá|cerra|cerrar)\\b.*") && text.matches(".*(camara|gesto).*");
            if (off) { act(text, "gestos_off"); return; }
            if (text.matches(".*\\bgestos?\\b.*")) { act(text, "gestos_on"); return; }
            String action = commands.get(text);
            if (action == null && text.matches(".*\\b(abrir|abri|abre|abrime|habre|pone|pon|poneme)\\b.+")) {
                action = "abrir:" + appName(text);
            }
            if (action != null) { act(text, action); return; }
        }
        // Parecido a un comando, o el nombre de una app sin decir "abrir".
        if (!list.isEmpty()) {
            String text = Commands.normalize(list.get(0));
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (String app : new String[]{"tiktok", "youtube", "whatsapp"}) {
                if (Match.similarity(appName(text), app) >= 0.8) { act(text, "abrir:" + app); return; }
            }
            for (ResolveInfo info : getPackageManager().queryIntentActivities(launcher, 0)) {
                String label = info.loadLabel(getPackageManager()).toString();
                if (Match.similarity(appName(text), label) > 0.85) { act(text, "abrir:" + label); return; }
            }
            bubble.show("Oí: " + text);
            Commands.log(this, "Oí «" + text + "» → no es un comando");
        }
        again(600);
    }

    @Override public void onError(int error) {
        if (!awake) return;
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { fail("Falta el permiso de micrófono"); return; }
        if (error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) {
            bubble.show("Sin internet");
        }
        if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
            if (commandEar != null) { commandEar.destroy(); commandEar = null; }
        }
        again(400);
    }

    private void act(String text, String action) {
        long now = System.currentTimeMillis();
        if (action.equals(lastAction) && now - lastTime < 900) { again(300); return; }
        lastAction = action;
        lastTime = now;
        ControlService control = ControlService.instance;
        if (control == null) { fail("Activá el permiso de Accesibilidad"); return; }
        if (action.equals("cerrar")) { turnOff(); return; } // dormir: solo la app
        if (action.equals("descansar")) {
            stopEars();
            control.goodNight(this::sleepNow); // Sora queda lista para cuando desbloquees
            return;
        }
        if (action.equals("apagar")) { sleepNow(); return; }
        if (isMessage(action)) { message(action, null); return; }
        Commands.log(this, "Oí «" + text + "» → " + action);
        // Una orden por cada "Sora": se calla, el video vuelve a sonar
        // y la estrella se esconde para no tapar el deslizamiento.
        stopEars();
        handler.postDelayed(() -> {
            if (!alive) return;
            if (action.equals("gestos_on")) camera(true);
            else if (action.equals("gestos_off")) camera(false);
            else control.run(action);
        }, 200);
        handler.postDelayed(sleep, 800);
    }

    // ---------- Otros celulares ----------

    /** Se conecta (o se desconecta) según lo que esté guardado. */
    void link() {
        if (remote != null) remote.close();
        remote = null;
        if (!Remote.ready(this)) return;
        try {
            remote = new Remote(this, new Remote.Listener() {
                @Override public String order(String action) { return fromOther(action); }
                @Override public void answer(String id, String name, String result) {
                    if (!id.equals(waitingId)) return;
                    waitingId = null;
                    handler.removeCallbacks(noAnswer);
                    talk(result);
                }
            });
        } catch (Exception e) {
            Commands.log(this, "✗ No pude conectar con tus otros celulares");
        }
    }

    private static final String REMOTE_ACTIONS =
            "siguiente|anterior|atras|inicio|tocar|megusta|subir|bajar|recientes|avisos|punto_tocar|(abrir|buscar):.+";

    /** Llegó una orden de otro de tus celulares. */
    private String fromOther(String action) {
        ControlService control = ControlService.instance;
        if (control == null || !action.matches(REMOTE_ACTIONS)) return "No pude hacerlo";
        if (!getSystemService(PowerManager.class).isInteractive()
                || getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()) return "Está bloqueado";
        Commands.log(this, "📲 Orden de otro celular → " + action);
        control.run(action);
        return "Listo";
    }

    /** "en tablet siguiente": manda la orden a ese celular. */
    private boolean toOther(String said) {
        if (remote == null) return false;
        String[] words = said.trim().split(" +", 3);
        if (words.length < 3 || !words[0].equalsIgnoreCase("en")) return false;
        String target = Commands.normalize(words[1]);
        String order = Commands.normalize(words[2]);
        String action = Commands.all(this).get(order);
        if (action == null) {
            String[][] basic = {{"siguiente", "siguiente"}, {"anterior", "anterior"}, {"atras", "atras"},
                    {"inicio", "inicio"}, {"pausa", "tocar"}, {"me gusta", "megusta"}, {"subir volumen", "subir"},
                    {"bajar volumen", "bajar"}, {"toque", "punto_tocar"}, {"punto", "punto_tocar"}};
            for (String[] b : basic) if (order.equals(b[0])) action = b[1];
        }
        if (action == null && order.matches("(abrir|abri|abre|abrime) .+")) action = "abrir:" + appName(order);
        if (action == null && order.matches("(busca|buscar|buscame) .+")) {
            action = "buscar:" + words[2].substring(words[2].indexOf(' ') + 1);
        }
        if (action == null || !action.matches(REMOTE_ACTIONS)) {
            talk("Esa orden no se puede mandar");
            return true;
        }
        stopEars();
        handler.removeCallbacks(noAnswer);
        waitingId = remote.send(target, action);
        noAnswer = () -> { waitingId = null; talk("No contesta " + target); };
        handler.postDelayed(noAnswer, 6000);
        return true;
    }

    // ---------- Mensajes ----------

    private boolean busy() { return getSharedPreferences("mensajes", MODE_PRIVATE).getBoolean("ocupado", false); }

    private void setBusy(boolean on) {
        getSharedPreferences("mensajes", MODE_PRIVATE).edit().putBoolean("ocupado", on).apply();
    }

    /** Deja de escuchar mientras habla; al terminar vuelve sola a esperar "Sora". */
    private void talk(String text) {
        stopEars();
        voice.say(text);
    }

    /** Llegó un mensaje: en modo ocupado se lee enseguida. */
    void arrived(MessageService.Message m) {
        if (!alive || !busy()) return;
        m.read = true;
        talk("Mensaje de " + m.spoken());
    }

    private void read(java.util.List<MessageService.Message> list, String none) {
        if (list.isEmpty()) { talk(none); return; }
        stopEars();
        for (MessageService.Message m : list) {
            m.read = true;
            voice.say(m.spoken());
        }
    }

    /** "chat Ana": una frase de «Leer un chat» seguida del nombre. */
    private boolean chat(String text) {
        for (Map.Entry<String, String> e : Commands.all(this).entrySet()) {
            if (!e.getValue().equals("leer_chat") || !text.startsWith(e.getKey() + " ")) continue;
            message("leer_chat", text.substring(e.getKey().length() + 1));
            return true;
        }
        return false;
    }

    private static boolean isMessage(String action) { return action.matches("leer_mensajes|leer_chat|ocupado_si|ocupado_no"); }

    /** Sin nombre, "leer un chat" lee los nuevos. */
    private void message(String action, String name) {
        if (action.equals("ocupado_no")) { setBusy(false); talk("Modo ocupado apagado"); return; }
        if (!MessageService.allowed(this)) {
            talk("Falta un permiso. En la pantalla que se abre, tocá Asistente de voz y activalo.");
            try {
                ControlService.instance.startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e) {
                Commands.log(this, "✗ No pude abrir el permiso de notificaciones");
            }
            return;
        }
        if (action.equals("ocupado_si")) { setBusy(true); talk("Modo ocupado prendido. Te leo los mensajes cuando lleguen."); }
        else if (name == null) read(MessageService.unread(), "No hay mensajes nuevos");
        else read(MessageService.from(name), "No tengo mensajes de " + name);
    }

    // ---------- Gestos con la mano ----------

    boolean cameraIsOn() { return cameraOn; }

    void camera(boolean on) {
        if (on && !cameraAllowed) {
            toast("Permití la cámara, apagá Sora y volvé a prenderla");
            Commands.log(this, "✗ Falta permitir la cámara y reiniciar Sora");
            return;
        }
        if (on == cameraOn) return;
        cameraOn = on;
        Commands.log(this, on ? "📷 Cámara prendida" : "📷 Cámara apagada");
        if (on) startHands(); else stopHands();
        toast(on ? "✋ Cámara de gestos prendida" : "Cámara apagada");
    }

    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }

    private void stopHands() {
        if (hands != null) hands.stop();
        hands = null;
        if (sign != null) sign.remove();
        sign = null;
    }

    private void startHands() {
        stopHands();
        seenHand = System.currentTimeMillis();
        pose = done = "";
        hands = new HandCamera(this, new HandCamera.Listener() {
            @Override public void onFrame(Bitmap image, float[] points) { hand(points); }
            @Override public void onCameraError() {
                Commands.log(ListenService.this, "✗ Falló la cámara: " + (hands == null ? "" : hands.problem));
                toast("Falló la cámara");
                camera(false);
            }
        });
        hands.start();
        ControlService control = ControlService.instance;
        if (control != null) {
            sign = new CameraSign(control);
        }
    }

    private void hand(float[] points) {
        long now = System.currentTimeMillis();
        if (sign != null && now > signHold) {
            sign.color(points == null ? CameraSign.ON : CameraSign.HAND);
        }
        if (points == null) {
            pose = done = "";
            previous = null;
            motion.reset();
            if (now - seenHand > 5 * 60_000) camera(false); // sin manos: se apaga sola
            return;
        }
        seenHand = now;
        // 1) Movimiento del índice: actúa al instante.
        String direction = motion.add(points, now, 320);
        if (direction != null) {
            pose = "";
            perform("dedo " + direction, Motion.action(this, direction), now);
            return;
        }
        // 2) Pose quieta. Mientras la mano se mueve no cuenta.
        boolean moving = previous != null
                && Math.hypot(points[0] - previous[0], points[1] - previous[1]) > 14;
        previous = points;
        if (moving) { pose = ""; return; }
        float[] shape = Gestures.shape(points);
        String name = Gestures.match(this, shape);
        if (name == null) {
            pose = "";
            if (now - lastNote > 4000) {
                lastNote = now;
                Commands.log(this, "✋ Vi tu mano, pero " + Gestures.closest(this, shape));
            }
            return;
        }
        if (!name.equals(pose)) { pose = name; poseSince = now; }
        // Tiene que verse 3 veces seguidas, y no se repite hasta sacar la mano o cambiar de gesto.
        if (now - poseSince < 250 || name.equals(done)) return;
        done = name;
        perform(name, Gestures.actions(this).get(name), now);
    }

    private void perform(String name, String action, long now) {
        ControlService control = ControlService.instance;
        if (action == null || action.isEmpty() || control == null) return;
        Commands.log(this, "✋ " + name + " → " + action);
        if (sign != null) { sign.color(CameraSign.DONE); signHold = now + 1500; }
        if (isMessage(action)) message(action, null);
        else if (action.equals("gestos_off")) camera(false);
        else if (action.equals("cerrar")) turnOff();
        else if (action.equals("descansar")) { camera(false); control.goodNight(this::sleepNow); }
        else if (action.equals("apagar")) sleepNow();
        else if (!action.equals("gestos_on")) control.run(action);
    }

    @Override public void onDestroy() {
        stopHands();
        if (ControlService.instance != null) {
            ControlService.instance.exitAndromeda();
            ControlService.instance.hideDot();
        }
        instance = null;
        running = false;
        if (alive) unregisterReceiver(screen);
        alive = false;
        stopEars();
        if (model != null) model.close();
        if (speaker != null) speaker.close();
        if (bubble != null) bubble.remove();
        if (voice != null) voice.close();
        if (remote != null) remote.close();
        handler.removeCallbacks(noAnswer);
        super.onDestroy();
    }

    @Override public void onBeginningOfSpeech() { stayAwake(); }
    @Override public void onRmsChanged(float rmsdB) {}
    @Override public void onBufferReceived(byte[] buffer) {}
    @Override public void onEndOfSpeech() {}
    @Override public void onEvent(int eventType, Bundle params) {}
}
