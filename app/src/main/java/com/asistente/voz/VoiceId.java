package com.asistente.voz;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

/** Compara la voz con la que grabó el dueño. Es aproximado, no es una cerradura. */
final class VoiceId {
    static final String PHRASE = "ejecuta comando andrómeda";
    static final double LIMIT = 0.6;

    static float[] vector(String json) {
        try {
            JSONArray a = new JSONObject(json).getJSONArray("spk");
            float[] v = new float[a.length()];
            for (int i = 0; i < v.length; i++) v[i] = (float) a.getDouble(i);
            return v;
        } catch (Exception e) {
            return null;
        }
    }

    static boolean saved(Context c) { return c.getSharedPreferences("voz", 0).contains("v"); }

    static void save(Context c, float[] v) {
        StringBuilder s = new StringBuilder();
        for (float x : v) s.append(x).append(',');
        c.getSharedPreferences("voz", 0).edit().putString("v", s.toString()).apply();
    }

    static void forget(Context c) { c.getSharedPreferences("voz", 0).edit().clear().apply(); }

    /** 0 = igual; más grande = otra voz. */
    static double distance(Context c, float[] v) {
        String[] s = c.getSharedPreferences("voz", 0).getString("v", "").split(",");
        if (v == null || s.length != v.length) return 2;
        double dot = 0, a = 0, b = 0;
        for (int i = 0; i < v.length; i++) {
            double x = Float.parseFloat(s[i]);
            dot += x * v[i];
            a += x * x;
            b += v[i] * v[i];
        }
        return 1 - dot / Math.sqrt(a * b);
    }
}
