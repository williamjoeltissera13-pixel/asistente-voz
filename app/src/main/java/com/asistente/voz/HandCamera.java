package com.asistente.voz;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.List;

/** Cámara frontal + detección de la mano (21 puntos). Procesa unas 5 imágenes por segundo. */
final class HandCamera {
    interface Listener {
        /** points: x,y de los 21 puntos en píxeles de la imagen, o null si no hay mano. */
        void onFrame(Bitmap image, float[] points);
        void onCameraError();
    }

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler work;
    private CameraDevice camera;
    private ImageReader reader;
    private HandLandmarker detector;
    private int rotation;
    private long last;
    private volatile boolean closed;
    volatile String problem = "";

    HandCamera(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
    }

    @SuppressLint("MissingPermission")
    void start() {
        thread = new HandlerThread("mano");
        thread.start();
        work = new Handler(thread.getLooper());
        work.post(() -> {
            try {
                detector = HandLandmarker.createFromOptions(context, HandLandmarker.HandLandmarkerOptions.builder()
                        .setBaseOptions(BaseOptions.builder().setModelAssetPath("hand_landmarker.task").build())
                        .setRunningMode(RunningMode.VIDEO).setNumHands(1).build());
                CameraManager manager = context.getSystemService(CameraManager.class);
                String id = null;
                for (String candidate : manager.getCameraIdList()) {
                    CameraCharacteristics c = manager.getCameraCharacteristics(candidate);
                    Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                    if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) {
                        id = candidate;
                        rotation = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
                        break;
                    }
                }
                reader = ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 2);
                reader.setOnImageAvailableListener(this::process, work);
                manager.openCamera(id, new CameraDevice.StateCallback() {
                    @Override public void onOpened(CameraDevice device) { camera = device; session(); }
                    @Override public void onDisconnected(CameraDevice device) { error(); }
                    @Override public void onError(CameraDevice device, int code) { problem = "código " + code; error(); }
                }, work);
            } catch (Exception e) {
                problem = e.toString();
                error();
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void session() {
        if (closed) { camera.close(); return; }
        try {
            CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(reader.getSurface());
            camera.createCaptureSession(Collections.singletonList(reader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        @Override public void onConfigured(CameraCaptureSession s) {
                            try { s.setRepeatingRequest(request.build(), null, work); } catch (Exception e) { error(); }
                        }
                        @Override public void onConfigureFailed(CameraCaptureSession s) { error(); }
                    }, work);
        } catch (Exception e) {
            problem = e.toString();
            error();
        }
    }

    private void error() {
        main.post(() -> { if (!closed) listener.onCameraError(); });
    }

    private void process(ImageReader source) {
        try (Image image = source.acquireLatestImage()) {
            long now = System.currentTimeMillis();
            if (image == null || closed || now - last < 50) return;
            last = now;
            Bitmap bitmap = upright(image);
            HandLandmarkerResult result = detector.detectForVideo(
                    new BitmapImageBuilder(bitmap).build(), android.os.SystemClock.uptimeMillis());
            float[] points = null;
            if (!result.landmarks().isEmpty()) {
                List<NormalizedLandmark> hand = result.landmarks().get(0);
                points = new float[hand.size() * 2];
                for (int i = 0; i < hand.size(); i++) {
                    points[i * 2] = hand.get(i).x() * bitmap.getWidth();
                    points[i * 2 + 1] = hand.get(i).y() * bitmap.getHeight();
                }
            }
            float[] found = points;
            main.post(() -> { if (!closed) listener.onFrame(bitmap, found); });
        } catch (Exception e) {
            problem = e.toString();
            error();
        }
    }

    /** Convierte la imagen de la cámara a una foto derecha de 320x240. */
    private Bitmap upright(Image image) {
        Image.Plane[] planes = image.getPlanes();
        ByteBuffer y = planes[0].getBuffer(), u = planes[1].getBuffer(), v = planes[2].getBuffer();
        int w = image.getWidth() / 2, h = image.getHeight() / 2;
        int[] pixels = new int[w * h];
        byte[] ys = bytes(y), us = bytes(u), vs = bytes(v);
        int yRow = planes[0].getRowStride(), yStep = planes[0].getPixelStride();
        int uvRow = planes[1].getRowStride(), uvStep = planes[1].getPixelStride();
        for (int row = 0; row < h; row++) {
            for (int col = 0; col < w; col++) {
                int light = ys[row * 2 * yRow + col * 2 * yStep] & 0xFF;
                int chroma = row * uvRow + col * uvStep;
                int cu = (us[chroma] & 0xFF) - 128, cv = (vs[chroma] & 0xFF) - 128;
                int r = clamp(light + (int) (1.402f * cv));
                int g = clamp(light - (int) (0.344f * cu + 0.714f * cv));
                int b = clamp(light + (int) (1.772f * cu));
                pixels[row * w + col] = 0xFF000000 | r << 16 | g << 8 | b;
            }
        }
        Bitmap raw = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
        Matrix turn = new Matrix();
        turn.postRotate(rotation);
        return Bitmap.createBitmap(raw, 0, 0, w, h, turn, true);
    }

    private static byte[] bytes(ByteBuffer buffer) {
        byte[] data = new byte[buffer.remaining()];
        buffer.get(data);
        return data;
    }

    private static int clamp(int value) { return Math.max(0, Math.min(255, value)); }

    void stop() {
        if (closed || work == null) return;
        closed = true;
        work.post(() -> {
            if (camera != null) camera.close();
            if (reader != null) reader.close();
            if (detector != null) detector.close();
            thread.quitSafely();
        });
    }
}
