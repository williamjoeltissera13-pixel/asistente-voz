package com.asistente.voz;

import android.content.Context;
import android.content.SharedPreferences;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;

/** Datos para vincular tus dispositivos: contraseña de administrador, código de grupo y nombre. */
final class Link {
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("vinculo", 0); }

    static boolean hasPassword(Context c) { return prefs(c).contains("hash"); }

    private static String hash(String text, String salt) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            byte[] bytes = d.digest((salt + text).getBytes());
            StringBuilder s = new StringBuilder();
            for (byte b : bytes) s.append(String.format("%02x", b));
            return s.toString();
        } catch (Exception e) {
            return text;
        }
    }

    static void setPassword(Context c, String password) {
        String salt = String.valueOf(new SecureRandom().nextLong());
        prefs(c).edit().putString("salt", salt).putString("hash", hash(password, salt)).apply();
    }

    static boolean checkPassword(Context c, String password) {
        String salt = prefs(c).getString("salt", "");
        return hash(password, salt).equals(prefs(c).getString("hash", ""));
    }

    static String groupKey(Context c) {
        String key = prefs(c).getString("grupo", "");
        if (key.isEmpty()) {
            char[] letters = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
            StringBuilder s = new StringBuilder();
            SecureRandom r = new SecureRandom();
            for (int i = 0; i < 6; i++) s.append(letters[r.nextInt(letters.length)]);
            key = s.toString();
            prefs(c).edit().putString("grupo", key).apply();
        }
        return key;
    }

    static void setGroupKey(Context c, String key) {
        prefs(c).edit().putString("grupo", key.trim().toUpperCase(Locale.ROOT)).apply();
    }

    static String deviceName(Context c) {
        String name = prefs(c).getString("nombre", "");
        if (name.isEmpty()) {
            name = android.os.Build.MODEL;
            prefs(c).edit().putString("nombre", name).apply();
        }
        return name;
    }

    static void setDeviceName(Context c, String name) {
        prefs(c).edit().putString("nombre", name.trim()).apply();
    }

    static boolean linked(Context c) { return prefs(c).getBoolean("activo", false); }
    static void setLinked(Context c, boolean on) { prefs(c).edit().putBoolean("activo", on).apply(); }
}
