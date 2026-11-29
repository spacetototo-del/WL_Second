package kr.seko.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.io.ByteArrayOutputStream;

public class CaptureService extends Service {
    static volatile boolean running = false;
    static volatile Bitmap last;
    static long lastT = 0;

    MediaProjection proj;
    VirtualDisplay vd;
    ImageReader ir;
    HandlerThread ht;
    Handler h;

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent in, int flags, int id) {
        if (running || in == null) return START_NOT_STICKY;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("cap", "화면 인식", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
        Notification n = new Notification.Builder(this, "cap")
                .setContentTitle("성록세컨")
                .setContentText("스코어보드 화면 인식 중")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .build();
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(1, n);

        MediaProjectionManager m = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        proj = m.getMediaProjection(in.getIntExtra("code", 0), (Intent) in.getParcelableExtra("data"));
        DisplayMetrics dm = new DisplayMetrics();
        ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
        final int w = dm.widthPixels, hh = dm.heightPixels;
        ht = new HandlerThread("cap");
        ht.start();
        h = new Handler(ht.getLooper());
        proj.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                stopSelf();
            }
        }, h);
        ir = ImageReader.newInstance(w, hh, PixelFormat.RGBA_8888, 2);
        vd = proj.createVirtualDisplay("seko", w, hh, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, ir.getSurface(), null, h);
        ir.setOnImageAvailableListener(r -> {
            Image img = r.acquireLatestImage();
            if (img == null) return;
            try {
                long now = SystemClock.elapsedRealtime();
                if (now - lastT < 1500) return;
                lastT = now;
                Image.Plane p = img.getPlanes()[0];
                int bw = p.getRowStride() / p.getPixelStride();
                Bitmap bm = Bitmap.createBitmap(bw, img.getHeight(), Bitmap.Config.ARGB_8888);
                bm.copyPixelsFromBuffer(p.getBuffer());
                last = (bw == w) ? bm : Bitmap.createBitmap(bm, 0, 0, w, img.getHeight());
            } finally {
                img.close();
            }
        }, h);
        running = true;
        if (MainActivity.inst != null) MainActivity.inst.js("window.onNativeCapture&&onNativeCapture('on')");
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        try {
            if (vd != null) vd.release();
            if (proj != null) proj.stop();
            if (ir != null) ir.close();
            if (ht != null) ht.quit();
        } catch (Exception e) {
        }
        last = null;
        if (MainActivity.inst != null) MainActivity.inst.js("window.onNativeCapture&&onNativeCapture('off')");
        super.onDestroy();
    }

    static String frameBase64(int maxW) {
        Bitmap b = last;
        if (b == null) return "";
        if (maxW > 0 && b.getWidth() > maxW) {
            float s = (float) maxW / b.getWidth();
            b = Bitmap.createScaledBitmap(b, maxW, (int) (b.getHeight() * s), true);
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 88, o);
        return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
    }
}
