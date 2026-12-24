package com.asistente.voz;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

/** Sonidos propios, generados por la app. */
final class Sounds {
    private static final int RATE = 22050;

    static void enter() { play(new double[]{147, 220, 294, 440, 587, 880}, 0.16, 1.4); }
    static void exit() { play(new double[]{880, 587, 440, 294, 147}, 0.11, 0.7); }
    static void command() { play(new double[]{988, 1480}, 0.07, 0.18); }

    private static void play(double[] notes, double step, double tail) {
        int length = (int) (RATE * (notes.length * step + tail));
        double[] wave = new double[length];
        for (int n = 0; n < notes.length; n++) {
            int start = (int) (RATE * n * step);
            for (int i = start; i < length; i++) {
                double t = (i - start) / (double) RATE;
                double volume = Math.min(1, t * 60) * Math.exp(-t * 2.6 / Math.max(0.2, tail));
                double a = 2 * Math.PI * notes[n] * t;
                wave[i] += volume * (Math.sin(a) + 0.4 * Math.sin(2.01 * a) + 0.2 * Math.sin(3.02 * a));
            }
        }
        double peak = 1;
        for (double v : wave) peak = Math.max(peak, Math.abs(v));
        short[] data = new short[length];
        for (int i = 0; i < length; i++) {
            double fade = Math.min(1, (length - i) / (RATE * 0.05));
            data[i] = (short) (wave[i] / peak * fade * 22000);
        }
        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(length * 2).build();
        track.write(data, 0, length);
        track.play();
        new Handler(Looper.getMainLooper()).postDelayed(track::release, length * 1000L / RATE + 300);
    }
}
