package com.asistente.voz;

import android.content.Context;
import java.util.ArrayDeque;

/** Detecta el dedo índice moviéndose: arriba, abajo, izquierda o derecha. */
final class Motion {
    static final String[] KEYS = {"arriba", "abajo", "izquierda", "derecha"};

    private final ArrayDeque<float[]> path = new ArrayDeque<>(); // tiempo, x, y
    private long blockedUntil, reverseUntil;
    private String last = "";

    void reset() { path.clear(); }

    private static float from(float[] p, int i) {
        return (float) Math.hypot(p[i * 2] - p[0], p[i * 2 + 1] - p[1]);
    }

    /** Solo el índice estirado, los otros dedos doblados. */
    static boolean pointing(float[] p) {
        return from(p, 8) > from(p, 6) * 1.15f && from(p, 12) < from(p, 10) * 1.15f
                && from(p, 16) < from(p, 14) * 1.15f && from(p, 20) < from(p, 18) * 1.15f;
    }

    /** height: alto de la imagen. Devuelve la dirección vista por la persona, o null. */
    String add(float[] p, long now, int height) {
        if (!pointing(p)) { path.clear(); return null; }
        path.addLast(new float[]{now % 1_000_000, p[16], p[17]});
        float time = now % 1_000_000;
        while (!path.isEmpty() && (time - path.peekFirst()[0] > 450 || time < path.peekFirst()[0])) path.removeFirst();
        if (now < blockedUntil || path.size() < 2) return null;
        float dx = p[16] - path.peekFirst()[1], dy = p[17] - path.peekFirst()[2];
        float needed = height * 0.13f;
        String direction = null;
        if (Math.abs(dy) > needed && Math.abs(dy) > Math.abs(dx) * 1.4f) direction = dy < 0 ? "arriba" : "abajo";
        // La imagen de la cámara frontal está al revés de como te ves.
        else if (Math.abs(dx) > needed && Math.abs(dx) > Math.abs(dy) * 1.4f) direction = dx < 0 ? "derecha" : "izquierda";
        if (direction == null) return null;
        // Volver el dedo a su lugar no cuenta como el movimiento contrario.
        if (now < reverseUntil && opposite(direction).equals(last)) return null;
        last = direction;
        blockedUntil = now + 700;
        reverseUntil = now + 1600;
        path.clear();
        return direction;
    }

    private static String opposite(String d) {
        return d.equals("arriba") ? "abajo" : d.equals("abajo") ? "arriba"
                : d.equals("izquierda") ? "derecha" : "izquierda";
    }

    static String action(Context c, String direction) {
        String fallback = direction.equals("arriba") ? "siguiente" : direction.equals("abajo") ? "anterior" : "";
        return c.getSharedPreferences("movimientos", Context.MODE_PRIVATE).getString(direction, fallback);
    }

    static void save(Context c, String direction, String action) {
        c.getSharedPreferences("movimientos", Context.MODE_PRIVATE).edit().putString(direction, action).apply();
    }
}
