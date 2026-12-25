package com.asistente.voz;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Lista de comandos: frase -> acción. Se guarda en el celular. */
final class Commands {
    static final String[] ACTIONS = {"siguiente", "anterior", "atras", "inicio", "tocar", "megusta",
            "subir", "bajar", "apagar",
            "cerrar", "recientes", "avisos", "gestos_on", "gestos_off", "descansar",
            "punto_marcar", "punto_tocar", "punto_sacar",
            "leer_mensajes", "leer_chat", "ocupado_si", "ocupado_no", "abrir"};
    static final String[] NAMES = {"Video siguiente", "Video anterior", "Atrás", "Ir a inicio",
            "Pausar / seguir (tocar el centro)", "Me gusta (doble toque)", "Subir volumen",
            "Bajar volumen", "Dormir (esconder la estrella)", "Dormir (apagar la app)", "Apps recientes", "Ver notificaciones",
            "Prender cámara de gestos", "Apagar cámara de gestos", "Descansar (cerrar todo y apagar pantalla)",
            "Marcar o mover el punto", "Tocar donde está el punto", "Sacar el punto",
            "Leer mensajes nuevos", "Leer un chat (después decí el nombre)", "Prender modo ocupado",
            "Apagar modo ocupado", "Abrir una app"};

    private static SharedPreferences prefs(Context c) {
        SharedPreferences p = c.getSharedPreferences("comandos", Context.MODE_PRIVATE);
        // Se borra una sola vez la lista vieja; desde acá cada uno arma la suya.
        if (!p.getBoolean("_vacia", false)) {
            SharedPreferences.Editor edit = p.edit();
            for (String key : p.getAll().keySet()) {
                if (!key.startsWith("_") || key.startsWith("_voz_")) edit.remove(key);
            }
            edit.putBoolean("_vacia", true).apply();
        }
        // Las de mensajes vienen puestas, pero se pueden borrar y cambiar como las demás.
        if (!p.getBoolean("_mensajes", false)) {
            p.edit().putBoolean("_mensajes", true)
                    .putString("lee mensajes", "leer_mensajes").putString("mensajes", "leer_mensajes")
                    .putString("chat", "leer_chat").putString("lee el chat de", "leer_chat")
                    .putString("modo ocupado", "ocupado_si").putString("apaga modo ocupado", "ocupado_no")
                    .apply();
        }
        return p;
    }

    static String wakeWord(Context c) { return prefs(c).getString("_palabra", "sora"); }

    static void setWakeWord(Context c, String word) {
        prefs(c).edit().putString("_palabra", normalize(word)).apply();
    }

    static boolean enabled(Context c) { return prefs(c).getBoolean("_prendido", false); }

    static void setEnabled(Context c, boolean on) { prefs(c).edit().putBoolean("_prendido", on).apply(); }

    /** Guarda las últimas cosas que oyó, para poder ver qué falla. */
    static void log(Context c, String line) {
        String[] lines = (line + "\n" + history(c)).split("\n");
        String kept = String.join("\n", java.util.Arrays.copyOf(lines, Math.min(lines.length, 20)));
        prefs(c).edit().putString("_historial", kept).apply();
    }

    static String history(Context c) { return prefs(c).getString("_historial", ""); }

    static String normalize(String s) {
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9 ]", "").trim();
    }

    static Map<String, String> all(Context c) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, ?> e : new java.util.TreeMap<>(prefs(c).getAll()).entrySet()) {
            if (!e.getKey().startsWith("_")) result.put(e.getKey(), (String) e.getValue());
        }
        return result;
    }

    static void put(Context c, String phrase, String action) {
        prefs(c).edit().putString(normalize(phrase), action)
                .putString("_voz_" + normalize(phrase), phrase.toLowerCase(Locale.ROOT).trim()).apply();
    }

    /** La frase con acentos, como la necesita el reconocimiento de voz. */
    static String spoken(Context c, String key) {
        String fallback = key.equals("atras") ? "atrás" : key.equals("duermete") ? "duérmete" : key;
        return prefs(c).getString("_voz_" + key, fallback);
    }

    static void remove(Context c, String phrase) {
        prefs(c).edit().remove(phrase).apply();
    }
}
