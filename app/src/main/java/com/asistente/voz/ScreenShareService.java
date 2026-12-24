package com.asistente.voz;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;
import android.util.DisplayMetrics;
import java.io.ByteArrayOutputStream;

/** Filma tu pantalla y manda fotos chicas al dispositivo que las pida. */
public class ScreenShareService extends Service {
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private long last;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("pantalla", "Compartiendo pantalla", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "pantalla")
                .setContentTitle("Compartiendo tu pantalla").setSmallIcon(R.drawable.ic_mic).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(3, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(3, n);

        MediaProjectionManager m = getSystemService(MediaProjectionManager.class);
        projection = m.getMediaProjection(intent.getIntExtra("resultCode", 0), intent.getParcelableExtra("data"));
        if (projection == null) { stopSelf(); return START_NOT_STICKY; }

        DisplayMetrics metrics = getResources().getDisplayMetrics();
        int width = 360, height = Math.round(width * (float) metrics.heightPixels / metrics.widthPixels);
        reader = ImageReader.newInstance(width, height, ImageFormat.YUV_420_888, 2);
        display = projection.createVirtualDisplay("sora", width, height, (int) metrics.density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, null);
        reader.setOnImageAvailableListener(this::onFrame, null);
        return START_STICKY;
    }

    private void onFrame(ImageReader source) {
        try (android.media.Image image = source.acquireLatestImage()) {
            long now = System.currentTimeMillis();
            if (image == null || now - last < 450) return; // unos 2 cuadros por segundo
            last = now;
            android.media.Image.Plane plane = image.getPlanes()[0];
            int stride = plane.getRowStride() / plane.getPixelStride();
            Bitmap bitmap = Bitmap.createBitmap(stride, image.getHeight(), Bitmap.Config.ARGB_8888);
            bitmap.copyPixelsFromBuffer(plane.getBuffer());
            if (stride != image.getWidth()) bitmap = Bitmap.createBitmap(bitmap, 0, 0, image.getWidth(), image.getHeight());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, 40, out);
            Relay relay = Relay.get(this);
            if (relay != null) relay.publish("devices/" + Link.deviceName(this) + "/screen/frame", out.toByteArray(), false);
        } catch (Exception ignored) {
        }
    }

    @Override public void onDestroy() {
        if (reader != null) reader.close();
        if (display != null) display.release();
        if (projection != null) projection.stop();
        super.onDestroy();
    }
}
