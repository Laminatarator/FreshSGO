package ru.sgo.diary;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Camera;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Сканер QR-кода друга. */
public class ScanActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback {

    private static final int REQ_CAMERA = 7;

    private Camera camera;
    private SurfaceView surface;
    /**
     * Только QR-декодер: приложению нужны исключительно QR-коды профиля.
     * MultiFormatReader тянул за собой Aztec/PDF417/DataMatrix/Maxicode/1D —
     * лишние парсеры, которые нам не нужны и только расширяют поверхность.
     */
    private final QRCodeReader reader = new QRCodeReader();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean decoding;
    private boolean finished;

    /** Один фоновый поток на декодирование: кадры не конкурируют за reader. */
    private final java.util.concurrent.ExecutorService decoder =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private byte[] frameBuffer;
    private int previewWidth;
    private int previewHeight;
    private Map<DecodeHintType, Object> hints = java.util.Collections.emptyMap();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.applyWindow(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(Ui.dp(this, 20), Ui.dp(this, 28), Ui.dp(this, 20), 0);
        TextView title = Ui.text(this, "Сканирование QR", 20, 0xFFFFFFFF, true);
        top.addView(title);
        TextView hint = Ui.text(this, "Наведите камеру на QR-код в профиле друга",
                13, 0xFFCCCCCC, false);
        hint.setPadding(0, Ui.dp(this, 6), 0, 0);
        top.addView(hint);
        root.addView(top, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP));

        TextView manual = Ui.text(this, "Ввести ID вручную", 14, 0xFFFFFFFF, true);
        manual.setGravity(Gravity.CENTER);
        manual.setBackground(Ui.round(this, 0x66000000, 14));
        int p = Ui.dp(this, 14);
        manual.setPadding(p, p, p, p);
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        mlp.bottomMargin = Ui.dp(this, 40);
        manual.setLayoutParams(mlp);
        manual.setOnClickListener(v -> askManual());
        root.addView(manual);

        setContentView(root);

        Map<DecodeHintType, Object> h = new EnumMap<>(DecodeHintType.class);
        h.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints = h;

        surface.getHolder().addCallback(this);

        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA && (grantResults.length == 0
                || grantResults[0] != PackageManager.PERMISSION_GRANTED)) {
            Toast.makeText(this, "Без камеры можно только ввести ID вручную", Toast.LENGTH_LONG).show();
        }
    }

    private void askManual() {
        EditText input = new EditText(this);
        input.setHint("ID друга или freshsgo:ID");
        input.setSingleLine(true);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        box.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("Введите ID")
                .setView(box)
                .setPositiveButton("Добавить", (d, w) -> deliver(Qr.parse(input.getText().toString())))
                .setNegativeButton("Отмена", null)
                .show();
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        openCamera(holder);
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (camera != null) {
            try {
                camera.stopPreview();
                camera.setPreviewDisplay(holder);
                camera.startPreview();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        releaseCamera();
    }

    private void openCamera(SurfaceHolder holder) {
        if (camera != null || checkSelfPermission(Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            camera = Camera.open();
            if (camera == null) {
                return;
            }
            camera.setPreviewDisplay(holder);
            Camera.Parameters params = camera.getParameters();
            List<Camera.Size> sizes = params.getSupportedPreviewSizes();
            Camera.Size best = null;
            int target = 1280 * 720;
            for (Camera.Size s : sizes) {
                int diff = Math.abs(s.width * s.height - target);
                if (best == null || diff < Math.abs(best.width * best.height - target)) {
                    best = s;
                }
            }
            if (best != null) {
                params.setPreviewSize(best.width, best.height);
            }
            List<String> focus = params.getSupportedFocusModes();
            if (focus != null && focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            }
            camera.setParameters(params);
            Camera.Size preview = camera.getParameters().getPreviewSize();
            previewWidth = preview.width;
            previewHeight = preview.height;
            camera.setDisplayOrientation(90);
            camera.setPreviewCallback(this);
            camera.startPreview();
        } catch (Exception e) {
            releaseCamera();
            Toast.makeText(this, "Камера недоступна", Toast.LENGTH_LONG).show();
        }
    }

    private void releaseCamera() {
        if (camera != null) {
            try {
                camera.setPreviewCallback(null);
                camera.stopPreview();
                camera.release();
            } catch (Exception ignored) {
            }
            camera = null;
        }
    }

    @Override
    public void onPreviewFrame(byte[] data, Camera cam) {
        if (decoding || data == null || finished) {
            return;
        }
        final int w = previewWidth;
        final int h = previewHeight;
        if (w <= 0 || h <= 0) {
            return;
        }
        decoding = true;
        // Кадр переиспользуется камерой, поэтому копируем его в свой буфер:
        // декодирование идёт в фоновом потоке, чтобы не морозить UI.
        byte[] frame = frameBuffer;
        if (frame == null || frame.length != data.length) {
            frame = new byte[data.length];
            frameBuffer = frame;
        }
        System.arraycopy(data, 0, frame, 0, data.length);
        final byte[] buf = frame;
        decoder.execute(() -> {
            try {
                PlanarYUVLuminanceSource source = new PlanarYUVLuminanceSource(
                        buf, w, h, 0, 0, w, h, false);
                BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
                Result result = reader.decode(bitmap, hints);
                if (result != null) {
                    deliver(Qr.parseScanned(result.getText()));
                }
            } catch (Exception ignored) {
            } finally {
                reader.reset();
                decoding = false;
            }
        });
    }

    private void deliver(long userId) {
        if (userId <= 0) {
            ui.post(() -> Toast.makeText(this, "Это не код FreshSGO", Toast.LENGTH_SHORT).show());
            return;
        }
        if (finished) {
            return;
        }
        finished = true;
        ui.post(() -> {
            setResult(RESULT_OK, new Intent().putExtra("userId", userId));
            finish();
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        releaseCamera();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        decoder.shutdownNow();
        frameBuffer = null;
        previewWidth = 0;
        previewHeight = 0;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (surface != null && surface.getHolder().getSurface() != null
                && surface.getHolder().getSurface().isValid()) {
            openCamera(surface.getHolder());
        }
    }
}
