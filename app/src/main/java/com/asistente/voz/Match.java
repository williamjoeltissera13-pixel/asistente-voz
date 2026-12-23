package com.asistente.voz;

/** Compara nombres por cómo suenan en castellano. */
final class Match {
    static String sound(String s) {
        String t = Commands.normalize(s).replace(" ", "")
                .replace("whats", "guas").replace("what", "guat").replace("app", "ap")
                .replace("you", "iu").replace("tube", "tub").replace("oo", "u")
                .replace("ph", "f").replace("sh", "ch").replace("w", "gu").replace("k", "c")
                .replace("qu", "c").replace("z", "s").replace("v", "b").replace("y", "i")
                .replace("h", "").replace("ce", "se").replace("ci", "si").replace("tsap", "sap");
        return t.replaceAll("(.)\\1+", "$1");
    }

    /** 1 = iguales, 0 = nada que ver. */
    static double similarity(String a, String b) {
        String x = sound(a), y = sound(b);
        if (x.isEmpty() || y.isEmpty()) return 0;
        int[] row = new int[y.length() + 1];
        for (int j = 0; j <= y.length(); j++) row[j] = j;
        for (int i = 1; i <= x.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= y.length(); j++) {
                int old = row[j];
                int cost = x.charAt(i - 1) == y.charAt(j - 1) ? 0 : 1;
                row[j] = Math.min(Math.min(row[j] + 1, row[j - 1] + 1), diagonal + cost);
                diagonal = old;
            }
        }
        return 1.0 - (double) row[y.length()] / Math.max(x.length(), y.length());
    }
}
