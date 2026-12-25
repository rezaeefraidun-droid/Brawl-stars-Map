package buda.mappin;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.view.MotionEvent;
import java.io.IOException;
import android.widget.LinearLayout;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int PICK = 1, CAPTURE = 2;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 160, 48, 48);
        add(root, "1. Allow display over other apps", () -> startActivity(new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()))));
        add(root, "2. Pick map picture", () -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, PICK);
        });
        add(root, "3. Tap your spawn", this::pickSpawn);
        slider(root, "Dot speed left/right (uncalibrated)", "speedX");
        slider(root, "Dot speed up/down (uncalibrated)", "speedY");
        add(root, "4. Start tracking", this::show);
        add(root, "Hide map", () -> stopService(new Intent(this, OverlayService.class)));
        setContentView(root);
    }

    private void add(LinearLayout root, String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(v -> action.run());
        root.addView(b);
    }

    private void show() {
        String uri = getPreferences(MODE_PRIVATE).getString("map", null);
        if (!Settings.canDrawOverlays(this) || uri == null) {
            Toast.makeText(this, "Do steps 1 and 2 first", Toast.LENGTH_LONG).show();
            return;
        }
        MediaProjectionManager mp = getSystemService(MediaProjectionManager.class);
        startActivityForResult(Build.VERSION.SDK_INT >= 34
                ? mp.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                : mp.createScreenCaptureIntent(), CAPTURE);
    }

    private void slider(LinearLayout root, String text, String key) {
        TextView label = new TextView(this);
        label.setText(text);
        root.addView(label);
        SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        bar.setProgress(getPreferences(MODE_PRIVATE).getInt(key, 15));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int value, boolean user) {
                getPreferences(MODE_PRIVATE).edit().putInt(key, value).apply();
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });
        root.addView(bar);
    }

    private void pickSpawn() {
        SharedPreferences p = getPreferences(MODE_PRIVATE);
        String uri = p.getString("map", null);
        if (uri == null) {
            Toast.makeText(this, "Pick the map first", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Bitmap map = OverlayService.load(this, Uri.parse(uri));
            MapView view = new MapView(this, map, p.getFloat("x", 0.5f), p.getFloat("y", 0.5f));
            view.setMinimumHeight(900);
            view.setOnTouchListener((v, e) -> {
                if (e.getAction() == MotionEvent.ACTION_UP) {
                    view.place(e.getX(), e.getY());
                    p.edit().putFloat("x", view.x).putFloat("y", view.y).apply();
                }
                return true;
            });
            new AlertDialog.Builder(this).setView(view).setPositiveButton("Done", null).show();
        } catch (IOException | SecurityException e) {
            Toast.makeText(this, "Cannot open that picture, pick it again", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == CAPTURE && result == RESULT_OK && data != null) {
            SharedPreferences p = getPreferences(MODE_PRIVATE);
            Intent i = new Intent(this, OverlayService.class);
            i.setData(Uri.parse(p.getString("map", "")));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.putExtra("capture", data);
            i.putExtra("x", p.getFloat("x", 0.5f));
            i.putExtra("y", p.getFloat("y", 0.5f));
            i.putExtra("speedX", p.getInt("speedX", 15) * 0.0001f);
            i.putExtra("speedY", p.getInt("speedY", 15) * 0.0001f);
            startForegroundService(i);
            return;
        }
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        getPreferences(MODE_PRIVATE).edit().putString("map", uri.toString()).apply();
    }
}
