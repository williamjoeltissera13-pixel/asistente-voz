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
            "punto_marcar", "punto_tocar", "punto_sacar", "abrir"};
    static final String[] NAMES = {"Video siguiente", "Video anterior", "Atrás", "Ir a inicio",
            "Pausar / seguir (tocar el centro)", "Me gusta (doble toque)", "Subir volumen",
            "Bajar volumen", "Dormir (esconder la estrella)", "Dormir (apagar la app)", "Apps recientes", "Ver notificaciones",
            "Prender cámara de gestos", "Apagar cámara de gestos", "Descansar (cerrar todo y apagar pantalla)",
            "Marcar o mover el punto", "Tocar donde está el punto", "Sacar el punto", "Abrir una app"};

    private static SharedPreferences prefs(Context c) {
        SharedPreferences p = c.getSharedPreferences("comandos", Context.MODE_PRIVATE);
        if (!p.getBoolean("_listo", false)) {
            p.edit().putBoolean("_listo", true)
                    .putString("siguiente", "siguiente").putString("cambiar video", "siguiente")
                    .putString("anterior", "anterior").putString("atras", "atras")
                    .putString("inicio", "inicio").putString("pausa", "tocar")
                    .putString("me gusta", "megusta").putString("subir volumen", "subir")
                    .putString("bajar volumen", "bajar").putString("dejar de escuchar", "apagar").putString("chau", "apagar").putString("duerme", "cerrar").putString("duermete", "cerrar")
                    .putString("videos", "abrir:tiktok").putString("mensajes", "abrir:whatsapp")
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
        result.put("fuera", "apagar"); // también para quien actualiza
        for (String word : new String[]{"duerme", "duermete", "dormir", "a dormir"}) result.put(word, "cerrar");
        for (String word : new String[]{"descansa", "descansar", "a descansar"}) result.put(word, "descansar");
        for (String word : new String[]{"marcar punto", "marca el punto", "mover punto", "mover el punto"}) result.put(word, "punto_marcar");
        for (String word : new String[]{"punto", "toque", "toca el punto"}) result.put(word, "punto_tocar");
        for (String word : new String[]{"sacar punto", "saca el punto"}) result.put(word, "punto_sacar");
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
