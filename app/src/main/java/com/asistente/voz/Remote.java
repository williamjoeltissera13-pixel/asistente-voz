package com.asistente.voz;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

/**
 * Órdenes entre tus celulares. Pasan por un servidor público, pero cifradas con la
 * clave que comparten tus celulares: sin la clave no se pueden leer ni inventar.
 */
final class Remote {
    interface Listener {
        /** Devuelve la respuesta para el que mandó la orden. */
        String order(String action);
        void answer(String id, String name, String result);
    }

    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("remoto", Context.MODE_PRIVATE); }
    static String name(Context c) { return prefs(c).getString("nombre", ""); }
    static String code(Context c) { return prefs(c).getString("clave", ""); }
    static boolean ready(Context c) { return !name(c).isEmpty() && code(c).length() >= 12; }

    static String newCode() {
        SecureRandom r = new SecureRandom();
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 12; i++) s.append(LETTERS.charAt(r.nextInt(LETTERS.length())));
        return s.toString();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private final Set<String> seen = new HashSet<>();
    private final Listener listener;
    private final String name, topic;
    private final SecretKeySpec key;
    private MqttClient client;
    private volatile boolean closed;

    Remote(Context c, Listener listener) throws Exception {
        this.listener = listener;
        name = name(c);
        key = new SecretKeySpec(sha("clave:" + code(c)), "AES");
        StringBuilder t = new StringBuilder("sora/");
        for (byte b : Arrays.copyOf(sha("tema:" + code(c)), 12)) t.append(String.format("%02x", b));
        topic = t.toString();
        net.execute(this::connect);
    }

    private static byte[] sha(String s) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
    }

    private void connect() {
        if (closed) return;
        try {
            if (client == null) {
                client = new MqttClient("ssl://broker.hivemq.com:8883",
                        "s" + UUID.randomUUID().toString().substring(0, 18), new MemoryPersistence());
                client.setCallback(new MqttCallbackExtended() {
                    @Override public void connectComplete(boolean reconnect, String server) {
                        net.execute(() -> { try { client.subscribe(topic, 1); } catch (Exception ignored) {} });
                    }
                    @Override public void connectionLost(Throwable cause) {}
                    @Override public void messageArrived(String t, MqttMessage m) { receive(m.getPayload()); }
                    @Override public void deliveryComplete(IMqttDeliveryToken token) {}
                });
            }
            MqttConnectOptions options = new MqttConnectOptions();
            options.setCleanSession(true);
            options.setAutomaticReconnect(true);
            client.connect(options);
        } catch (Exception e) {
            main.postDelayed(() -> { if (!closed) net.execute(this::connect); }, 10000);
        }
    }

    /** Manda una orden al celular con ese nombre. Devuelve el número de la orden. */
    String send(String target, String action) {
        String id = UUID.randomUUID().toString();
        publish("orden", id, target, action);
        return id;
    }

    private void publish(String kind, String id, String who, String what) {
        String text = kind + "\n" + id + "\n" + System.currentTimeMillis() + "\n" + who + "\n" + what;
        net.execute(() -> {
            try {
                byte[] iv = new byte[12];
                new SecureRandom().nextBytes(iv);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
                byte[] secret = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
                client.publish(topic, ByteBuffer.allocate(12 + secret.length).put(iv).put(secret).array(), 1, false);
            } catch (Exception ignored) {}
        });
    }

    private void receive(byte[] data) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, data, 0, 12));
            String[] p = new String(cipher.doFinal(data, 12, data.length - 12), StandardCharsets.UTF_8).split("\n", 5);
            // Las órdenes viejas no valen, para que nadie pueda repetirlas.
            if (p.length < 5 || Math.abs(System.currentTimeMillis() - Long.parseLong(p[2])) > 60_000) return;
            main.post(() -> {
                if (closed || !seen.add(p[0] + p[1])) return;
                if (p[0].equals("respuesta")) listener.answer(p[1], p[3], p[4]);
                else if (p[0].equals("orden") && Match.similarity(p[3], Commands.normalize(name)) >= 0.75) {
                    publish("respuesta", p[1], name, listener.order(p[4]));
                }
            });
        } catch (Exception ignored) {
            // No era para nosotros o no tiene la clave.
        }
    }

    void close() {
        closed = true;
        net.execute(() -> {
            try { if (client != null) { client.disconnectForcibly(); client.close(); } } catch (Exception ignored) {}
        });
        net.shutdown();
    }
}
