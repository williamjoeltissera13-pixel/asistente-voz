package com.asistente.voz;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/** Mantiene este celular vinculado: avisa que está prendido, recibe órdenes y pedidos de ver pantalla. */
public class LinkService extends Service {
    static boolean running;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable retry = this::connect;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "parar".equals(intent.getAction())) { Link.setLinked(this, false); stopSelf(); return START_NOT_STICKY; }
        if (running) return START_STICKY;
        running = true;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("link", "Vinculado", NotificationManager.IMPORTANCE_MIN));
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, LinkService.class).setAction("parar"), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "link")
                .setContentTitle("Vinculado con tus dispositivos")
                .setSmallIcon(R.drawable.ic_mic).setContentIntent(stop).setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(2, n);
        connect();
        return START_STICKY;
    }

    private void connect() {
        handler.removeCallbacks(retry);
        Relay relay = Relay.get(this);
        if (relay == null) { handler.postDelayed(retry, 8000); return; }
        String device = Link.deviceName(this);
        relay.subscribe("devices/" + device + "/cmd", (topic, data) -> {
            String action = new String(data);
            ControlService control = ControlService.instance;
            if (control != null) control.run(action);
        });
        relay.subscribe("devices/" + device + "/screen/ask", (topic, data) -> {
            boolean on = "on".equals(new String(data));
            Intent service = new Intent(this, ScreenShareService.class);
            if (on) startActivity(new Intent(this, ProjectionRequestActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            else stopService(service);
        });
        handler.postDelayed(retry, 25000); // chequea la conexión cada tanto
    }

    @Override public void onDestroy() {
        running = false;
        handler.removeCallbacks(retry);
        if (!Link.linked(this)) Relay.close();
        super.onDestroy();
    }
}
