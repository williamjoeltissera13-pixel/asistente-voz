package com.asistente.voz;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** Gestos guardados: nombre -> acción y forma de la mano. */
final class Gestures {
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("gestos", Context.MODE_PRIVATE);
    }

    /** Deja la forma igual sin importar dónde está la mano ni a qué distancia. */
    static float[] shape(float[] points) {
        float[] out = new float[points.length];
        float size = 1;
        for (int i = 0; i < points.length; i += 2) {
            out[i] = points[i] - points[0];
            out[i + 1] = points[i + 1] - points[1];
            size = Math.max(size, (float) Math.hypot(out[i], out[i + 1]));
        }
        for (int i = 0; i < out.length; i++) out[i] /= size;
        return out;
    }

    static float distance(float[] a, float[] b) {
        float total = 0;
        for (int i = 0; i < a.length; i += 2) total += (float) Math.hypot(a[i] - b[i], a[i + 1] - b[i + 1]);
        return total / (a.length / 2);
    }

    static void save(Context c, String name, String action, float[] shape) {
        StringBuilder text = new StringBuilder(action).append('|');
        for (float value : shape) text.append(value).append(',');
        prefs(c).edit().putString(name, text.toString()).apply();
    }

    static void remove(Context c, String name) { prefs(c).edit().remove(name).apply(); }

    static Map<String, String> actions(Context c) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, ?> e : new TreeMap<>(prefs(c).getAll()).entrySet()) {
            String value = (String) e.getValue();
            result.put(e.getKey(), value.substring(0, value.lastIndexOf('|')));
        }
        return result;
    }

    /** Para el registro: cuál gesto quedó más cerca (menos de 0.27 cuenta). */
    static String closest(Context c, float[] shape) {
        String best = "no tenés gestos guardados";
        float min = Float.MAX_VALUE;
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            String value = (String) e.getValue();
            String[] numbers = value.substring(value.lastIndexOf('|') + 1).split(",");
            float[] saved = new float[shape.length];
            for (int i = 0; i < saved.length; i++) saved[i] = Float.parseFloat(numbers[i]);
            float d = distance(shape, saved);
            if (d < min) {
                min = d;
                best = String.format(java.util.Locale.ROOT, "no coincide (lo más cercano: %s, %.2f)", e.getKey(), d);
            }
        }
        return best;
    }

    /** Devuelve el nombre del gesto que más se parece, o null. */
    static String match(Context c, float[] shape) {
        String best = null;
        float closest = 0.27f;
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            String value = (String) e.getValue();
            String[] numbers = value.substring(value.lastIndexOf('|') + 1).split(",");
            float[] saved = new float[shape.length];
            for (int i = 0; i < saved.length; i++) saved[i] = Float.parseFloat(numbers[i]);
            float d = distance(shape, saved);
            if (d < closest) { closest = d; best = e.getKey(); }
        }
        return best;
    }
}
