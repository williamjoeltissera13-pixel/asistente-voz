package com.asistente.voz;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;

/** Pantalla invisible: solo pide el permiso de Android para compartir pantalla y arranca el servicio. */
public class ProjectionRequestActivity extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        MediaProjectionManager m = getSystemService(MediaProjectionManager.class);
        startActivityForResult(m.createScreenCaptureIntent(), 1);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (resultCode == RESULT_OK && data != null) {
            Intent service = new Intent(this, ScreenShareService.class)
                    .putExtra("resultCode", resultCode).putExtra("data", data);
            startForegroundService(service);
        }
        finish();
    }
}
