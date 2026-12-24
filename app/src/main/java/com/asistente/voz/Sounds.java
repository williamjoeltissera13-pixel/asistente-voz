package com.asistente.voz;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import java.util.Random;

/** Sonidos robóticos generados por la app: barridos, pulsos y zumbido metálico. */
final class Sounds {
    private static final int RATE = 22050;

    static void enter() {
        double[] w = new double[(int) (RATE * 1.9)];
        sweep(w, 0.00, 0.70, 60, 900, 37, 0.9);       // encendido que sube
        for (int i = 0; i < 9; i++) {                  // datos cargando
            double f = new double[]{1200, 800, 1600, 950, 2000}[i % 5];
            sweep(w, 0.55 + i * 0.065, 0.04, f, f, 0, 0.45);
        }
        sweep(w, 1.20, 0.65, 220, 110, 31, 1.0);       // golpe grave final
        sweep(w, 1.20, 0.50, 1760, 1740, 55, 0.35);
        play(w);
    }

    static void exit() {
        double[] w = new double[(int) (RATE * 0.9)];
        sweep(w, 0.0, 0.75, 800, 45, 43, 0.9);
        play(w);
    }

    static void command() {
        double[] w = new double[(int) (RATE * 0.16)];
        sweep(w, 0.00, 0.05, 1400, 2100, 0, 0.6);
        sweep(w, 0.07, 0.07, 700, 700, 90, 0.7);
        play(w);
    }

    /** Onda cuadrada suavizada con modulación en anillo, que da el tono metálico. */
    private static void sweep(double[] w, double at, double length, double from, double to, double ring, double volume) {
        int start = (int) (at * RATE), n = (int) (length * RATE);
        double phase = 0;
        Random noise = new Random(7);
        for (int i = 0; i < n && start + i < w.length; i++) {
            double p = i / (double) n;
            phase += 2 * Math.PI * (from + (to - from) * p * p) / RATE;
            double tone = Math.tanh(3 * Math.sin(phase)) * 0.8 + 0.2 * Math.sin(phase * 2.5);
            if (ring > 0) tone *= 0.55 + 0.45 * Math.sin(2 * Math.PI * ring * i / RATE);
            double edge = Math.min(1, Math.min(i, n - i) / (RATE * 0.008));
            w[start + i] += volume * edge * (tone + 0.04 * (noise.nextDouble() - 0.5));
        }
    }

    private static void play(double[] wave) {
        double peak = 1;
        for (double v : wave) peak = Math.max(peak, Math.abs(v));
        short[] data = new short[wave.length];
        for (int i = 0; i < wave.length; i++) {
            double echo = i > RATE / 11 ? wave[i - RATE / 11] * 0.25 : 0;
            data[i] = (short) (Math.max(-1, Math.min(1, (wave[i] + echo) / peak)) * 17000);
        }
        // Canal de sonidos del sistema: se oye aunque el video esté en silencio.
        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(data.length * 2).build();
        track.write(data, 0, data.length);
        track.play();
        new Handler(Looper.getMainLooper()).postDelayed(track::release, data.length * 1000L / RATE + 300);
    }
}
