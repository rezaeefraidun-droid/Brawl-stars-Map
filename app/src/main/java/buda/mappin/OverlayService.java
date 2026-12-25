package buda.mappin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.ImageDecoder;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.WindowManager;
import android.app.Activity;
import android.content.Context;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import java.nio.ByteBuffer;
import android.widget.Toast;
import java.io.IOException;

public class OverlayService extends Service {
    private MapView view;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread thread;
    private byte[] reference;
    private long last;
    private float speedX, speedY;

    static Bitmap load(Context context, Uri uri) throws IOException {
        // Cap the decoded size so a huge picture cannot exhaust memory.
        return ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(context.getContentResolver(), uri),
                (decoder, info, source) -> {
                    int side = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    decoder.setTargetSampleSize(Math.max(1, side / 1024));
                });
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("map", "Map", NotificationManager.IMPORTANCE_LOW));
        Notification note = new Notification.Builder(this, "map")
                .setSmallIcon(android.R.drawable.ic_dialog_map)
                .setContentTitle("MapPin is showing")
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(1, note);
        }
        if (projection != null) return START_NOT_STICKY;
        if (intent == null || intent.getData() == null || !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            view = new MapView(this, load(this, intent.getData()),
                    intent.getFloatExtra("x", 0.5f), intent.getFloatExtra("y", 0.5f));
        } catch (IOException | SecurityException e) {
            Toast.makeText(this, "Cannot open that picture, pick it again", Toast.LENGTH_LONG).show();
            stopSelf();
            return START_NOT_STICKY;
        }
        speedX = intent.getFloatExtra("speedX", 0);
        speedY = intent.getFloatExtra("speedY", 0);
        getSystemService(WindowManager.class).addView(view, layout());
        startCapture(intent.getParcelableExtra("capture"));
        return START_NOT_STICKY;
    }

    private void startCapture(Intent consent) {
        projection = getSystemService(MediaProjectionManager.class)
                .getMediaProjection(Activity.RESULT_OK, consent);
        thread = new HandlerThread("capture");
        thread.start();
        Handler handler = new Handler(thread.getLooper());
        projection.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                stopSelf();
            }
        }, new Handler(getMainLooper()));
        // A square surface fits both orientations, so rotation needs no resize.
        reader = ImageReader.newInstance(Motion.SIZE, Motion.SIZE, PixelFormat.RGBA_8888, 2);
        reader.setOnImageAvailableListener(this::onFrame, handler);
        display = projection.createVirtualDisplay("mappin", Motion.SIZE, Motion.SIZE,
                getResources().getDisplayMetrics().densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, handler);
    }

    private void onFrame(ImageReader source) {
        byte[] gray;
        try (Image image = source.acquireLatestImage()) {
            if (image == null) return;
            long time = SystemClock.elapsedRealtime();
            if (time - last < 60) return;
            last = time;
            Image.Plane plane = image.getPlanes()[0];
            ByteBuffer pixels = plane.getBuffer();
            gray = new byte[Motion.SIZE * Motion.SIZE];
            for (int y = 0; y < Motion.SIZE; y++) {
                for (int x = 0; x < Motion.SIZE; x++) {
                    // Green channel as brightness.
                    gray[y * Motion.SIZE + x] =
                            pixels.get(y * plane.getRowStride() + x * plane.getPixelStride() + 1);
                }
            }
        }
        // The game is landscape; ignore menus and other apps held upright.
        if (getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE) {
            reference = null;
            return;
        }
        if (reference == null) {
            reference = gray;
            return;
        }
        int[] d = Motion.shift(reference, gray);
        // Keep the old frame until the scroll is big enough to measure.
        if (d != null && Math.abs(d[0]) < 2 && Math.abs(d[1]) < 2) return;
        reference = gray;
        if (d == null) return;
        view.post(() -> {
            // The background scrolls opposite to the way you walk.
            view.x = Math.max(0, Math.min(1, view.x - d[0] * speedX));
            view.y = Math.max(0, Math.min(1, view.y - d[1] * speedY));
            view.invalidate();
        });
    }

    private WindowManager.LayoutParams layout() {
        DisplayMetrics m = getResources().getDisplayMetrics();
        int shortSide = Math.min(m.widthPixels, m.heightPixels);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                shortSide * 30 / 100, shortSide * 45 / 100,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        // Android 12+ blocks touches passing through overlays more opaque than 0.8.
        p.alpha = 0.8f;
        return p;
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (view != null) getSystemService(WindowManager.class).updateViewLayout(view, layout());
    }

    private void remove() {
        if (view != null) getSystemService(WindowManager.class).removeView(view);
        view = null;
    }

    @Override
    public void onDestroy() {
        if (display != null) display.release();
        if (projection != null) projection.stop();
        if (thread != null) {
            thread.quitSafely();
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (reader != null) reader.close();
        remove();
        super.onDestroy();
    }
}
