package com.asistente.voz;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** La voz de Sora. Avisa cuando terminó de hablar. */
final class Speaker {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable done;
    private final List<String> waiting = new ArrayList<>();
    private final TextToSpeech tts;
    private boolean ready, failed;
    private int pending, next;

    Speaker(Context c, Runnable done) {
        this.done = done;
        tts = new TextToSpeech(c, status -> handler.post(() -> start(status)));
    }

    private void start(int status) {
        if (status != TextToSpeech.SUCCESS) {
            failed = true;
            waiting.clear();
            pending = 0;
            done.run();
            return;
        }
        if (tts.setLanguage(new Locale("es", "AR")) < 0) tts.setLanguage(new Locale("es"));
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(String id) { handler.post(Speaker.this::finished); }
            @Override public void onError(String id) { handler.post(Speaker.this::finished); }
        });
        ready = true;
        for (String text : waiting) speak(text);
        waiting.clear();
    }

    boolean talking() { return pending > 0; }

    void say(String text) {
        if (failed) return;
        pending++;
        if (ready) speak(text); else waiting.add(text);
    }

    private void speak(String text) {
        if (tts.speak(text, TextToSpeech.QUEUE_ADD, null, "s" + next++) != TextToSpeech.SUCCESS) {
            handler.post(this::finished);
        }
    }

    private void finished() {
        if (pending > 0 && --pending == 0) done.run();
    }

    void close() {
        pending = 0;
        tts.shutdown();
    }
}
