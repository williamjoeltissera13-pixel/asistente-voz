package com.asistente.voz;

import android.app.Notification;
import android.content.Context;
import android.os.Bundle;
import android.os.Parcelable;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Junta los mensajes que llegan como notificación, para que Sora los lea. No abre ningún chat. */
public class MessageService extends NotificationListenerService {
    static final class Message {
        final String chat, sender, text;
        boolean read;
        Message(String chat, String sender, String text) {
            this.chat = chat;
            this.sender = sender;
            this.text = text;
        }
        /** "Ana: hola", o "Familia, Ana: hola" en un grupo. */
        String spoken() {
            return (sender.isEmpty() || sender.equals(chat) ? chat : chat + ", " + sender) + ": " + text;
        }
    }

    private static final List<String> APPS = Arrays.asList("com.whatsapp", "com.whatsapp.w4b",
            "org.telegram.messenger", "com.google.android.apps.messaging", "com.samsung.android.messaging",
            "com.facebook.orca", "com.instagram.android");
    private static final List<Message> messages = new ArrayList<>();
    private static final List<String> seen = new ArrayList<>();

    static boolean allowed(Context c) {
        String enabled = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(c.getPackageName() + "/");
    }

    /** Los que todavía no se leyeron. */
    static synchronized List<Message> unread() {
        List<Message> result = new ArrayList<>();
        for (Message m : messages) if (!m.read) result.add(m);
        return result;
    }

    /** Los últimos cinco del chat o la persona que más se parezca al nombre. */
    static synchronized List<Message> from(String name) {
        List<Message> result = new ArrayList<>();
        for (Message m : messages) if (matches(m.chat, name) || matches(m.sender, name)) result.add(m);
        return new ArrayList<>(result.subList(Math.max(0, result.size() - 5), result.size()));
    }

    private static boolean matches(String label, String wanted) {
        String full = Commands.normalize(label);
        if (full.isEmpty()) return false;
        if ((" " + full + " ").contains(" " + wanted + " ") || Match.similarity(wanted, full) >= 0.75) return true;
        for (String word : full.split(" +")) if (Match.similarity(wanted, word) >= 0.8) return true;
        return false;
    }

    @Override public void onListenerConnected() {
        StatusBarNotification[] active = getActiveNotifications();
        if (active != null) for (StatusBarNotification n : active) collect(n);
    }

    @Override public void onNotificationPosted(StatusBarNotification posted) {
        List<Message> fresh = collect(posted);
        ListenService listener = ListenService.instance;
        if (listener != null) for (Message m : fresh) listener.arrived(m);
    }

    private List<Message> collect(StatusBarNotification posted) {
        List<Message> fresh = new ArrayList<>();
        Notification n = posted.getNotification();
        if (!APPS.contains(posted.getPackageName()) || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return fresh;
        Bundle extras = n.extras;
        String title = string(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE));
        if (title.isEmpty()) title = string(extras.getCharSequence(Notification.EXTRA_TITLE));
        Parcelable[] list = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (list != null) {
            for (Parcelable item : list) {
                if (!(item instanceof Bundle)) continue;
                Bundle b = (Bundle) item;
                // Sin remitente es un mensaje tuyo.
                if (b.getCharSequence("sender") == null) continue;
                add(fresh, title, string(b.getCharSequence("sender")), string(b.getCharSequence("text")),
                        String.valueOf(b.getLong("time")));
            }
        } else if (Notification.CATEGORY_MESSAGE.equals(n.category)) {
            add(fresh, title, "", string(extras.getCharSequence(Notification.EXTRA_TEXT)), String.valueOf(n.when));
        }
        return fresh;
    }

    private static String string(CharSequence s) { return s == null ? "" : s.toString().trim(); }

    private static synchronized void add(List<Message> fresh, String chat, String sender, String text, String time) {
        if (chat.isEmpty() || text.isEmpty()) return;
        String id = chat + "|" + sender + "|" + text + "|" + time;
        if (seen.contains(id)) return;
        seen.add(id);
        if (seen.size() > 300) seen.remove(0);
        Message m = new Message(chat, sender, text);
        messages.add(m);
        if (messages.size() > 100) messages.remove(0);
        fresh.add(m);
    }
}
