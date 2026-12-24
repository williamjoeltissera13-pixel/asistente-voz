package com.asistente.voz;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

/**
 * Conexión entre tus dispositivos. Usa un servidor público (HiveMQ) como mensajero:
 * no guarda nada, solo pasa los mensajes entre los celulares que usan el mismo código de grupo.
 */
final class Relay {
    private static Relay current;

    private final MqttClient client;
    private final String root;
    private static final class Sub {
        final java.util.regex.Pattern pattern;
        final BiConsumer<String, byte[]> onMessage;
        Sub(java.util.regex.Pattern pattern, BiConsumer<String, byte[]> onMessage) {
            this.pattern = pattern;
            this.onMessage = onMessage;
        }
    }

    private final List<Sub> listeners = new CopyOnWriteArrayList<>();
    Runnable onChange;

    private Relay(String group, String device) throws Exception {
        root = "sora-" + group + "/";
        client = new MqttClient("ssl://broker.hivemq.com:8883", "sora-" + device + "-" + System.currentTimeMillis(),
                new MemoryPersistence());
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(true);
        options.setAutomaticReconnect(true);
        options.setConnectionTimeout(10);
        options.setWill(root + "devices/" + device + "/status", "offline".getBytes(), 1, true);
        client.setCallback(new MqttCallback() {
            @Override public void connectionLost(Throwable cause) { notifyChange(); }
            @Override public void messageArrived(String topic, MqttMessage message) {
                String relative = topic.startsWith(root) ? topic.substring(root.length()) : topic;
                for (Sub s : listeners) {
                    if (s.pattern.matcher(relative).matches()) s.onMessage.accept(relative, message.getPayload());
                }
            }
            @Override public void deliveryComplete(org.eclipse.paho.client.mqttv3.IMqttDeliveryToken token) {}
        });
        client.connect(options);
        client.publish(root + "devices/" + device + "/status", "online".getBytes(), 1, true);
        notifyChange();
    }

    private void notifyChange() { if (onChange != null) onChange.run(); }

    static synchronized Relay get(android.content.Context context) {
        if (current != null && current.client.isConnected()) return current;
        try {
            if (current != null) current.closeQuiet();
            current = new Relay(Link.groupKey(context), Link.deviceName(context));
            return current;
        } catch (Exception e) {
            current = null;
            return null;
        }
    }

    static synchronized void close() {
        if (current != null) current.closeQuiet();
        current = null;
    }

    private void closeQuiet() { try { closeNow(); } catch (Exception ignored) {} }

    /** topic puede tener "+" para cualquier parte, como "devices/+/status". */
    void subscribe(String topic, BiConsumer<String, byte[]> onMessage) {
        try {
            String regex = "\\Q" + topic.replace("+", "\\E[^/]+\\Q") + "\\E";
            listeners.add(new Sub(java.util.regex.Pattern.compile(regex), onMessage));
            client.subscribe(root + topic, 1);
        } catch (Exception ignored) {}
    }

    void publish(String topic, byte[] data, boolean retained) {
        try {
            MqttMessage m = new MqttMessage(data);
            m.setQos(topic.endsWith("/frame") ? 0 : 1);
            m.setRetained(retained);
            client.publish(root + topic, m);
        } catch (Exception ignored) {}
    }

    void publish(String topic, String text, boolean retained) { publish(topic, text.getBytes(), retained); }

    boolean isUp() { return client.isConnected(); }

    void closeNow() throws Exception {
        if (client.isConnected()) client.disconnect();
        client.close();
    }
}
