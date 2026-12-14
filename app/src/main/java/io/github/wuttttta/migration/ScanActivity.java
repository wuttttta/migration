package io.github.wuttttta.migration;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import android.view.ViewGroup;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Scans one of our QR codes with the back camera and returns its text. Everything happens on
 * the phone: the frames go to the zxing decoder and nowhere else.
 */
public class ScanActivity extends Activity {
    static final String RESULT = "code";
    private static final int ASK_CAMERA = 1;

    private TextureView preview;
    private TextView status;
    private HandlerThread thread;
    private Handler bg;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private Size size;
    private volatile boolean done;

    private final QRCodeReader qr = new QRCodeReader();
    private final Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.scan);
        preview = findViewById(R.id.preview);
        status = findViewById(R.id.status);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        findViewById(R.id.cancel).setOnClickListener(v -> finish());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, ASK_CAMERA);
            return;
        }
        start();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code != ASK_CAMERA) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            start();
        } else {
            status.setText(R.string.no_camera);
        }
    }

    @Override
    protected void onPause() {
        stop();
        super.onPause();
    }

    private void start() {
        if (thread != null) return;
        thread = new HandlerThread("scan");
        thread.start();
        bg = new Handler(thread.getLooper());
        if (preview.isAvailable()) {
            open();
        } else {
            preview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) { open(); }
                @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t, int w, int h) {}
                @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) { return true; }
                @Override public void onSurfaceTextureUpdated(SurfaceTexture t) {}
            });
        }
    }

    private void stop() {
        if (session != null) { session.close(); session = null; }
        if (camera != null) { camera.close(); camera = null; }
        if (reader != null) { reader.close(); reader = null; }
        if (thread != null) { thread.quitSafely(); thread = null; bg = null; }
    }

    @SuppressLint("MissingPermission") // checked in onResume
    private void open() {
        if (thread == null || camera != null) return;
        CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        try {
            String id = backCamera(cm);
            if (id == null) {
                status.setText(R.string.no_camera);
                return;
            }
            StreamConfigurationMap map = cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            size = pickSize(map.getOutputSizes(ImageFormat.YUV_420_888));
            fitPreview();
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 2);
            reader.setOnImageAvailableListener(this::onFrame, bg);
            cm.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice c) { camera = c; startSession(); }
                @Override public void onDisconnected(CameraDevice c) { c.close(); camera = null; }
                @Override public void onError(CameraDevice c, int error) {
                    c.close();
                    camera = null;
                    runOnUiThread(() -> status.setText(R.string.no_camera));
                }
            }, bg);
        } catch (CameraAccessException | RuntimeException e) {
            status.setText(getString(R.string.camera_error, e.getMessage()));
        }
    }

    private static String backCamera(CameraManager cm) throws CameraAccessException {
        String any = null;
        for (String id : cm.getCameraIdList()) {
            Integer facing = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
            if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) return id;
            if (any == null) any = id;
        }
        return any;
    }

    /** The size closest to 1920x1080: sharp enough for dense codes, still quick to decode. */
    private static Size pickSize(Size[] sizes) {
        Size best = sizes[0];
        long target = 1920L * 1080L;
        for (Size s : sizes) {
            long d = Math.abs((long) s.getWidth() * s.getHeight() - target);
            long bd = Math.abs((long) best.getWidth() * best.getHeight() - target);
            if (s.getWidth() <= 1920 && d < bd) best = s;
        }
        return best;
    }

    /** Sizes the preview to the camera's aspect ratio (the sensor is landscape, the screen portrait). */
    private void fitPreview() {
        int w = preview.getWidth();
        if (w <= 0) return;
        int h = (int) ((long) w * size.getWidth() / size.getHeight());
        ViewGroup.LayoutParams lp = preview.getLayoutParams();
        lp.height = h;
        preview.setLayoutParams(lp);
    }

    @SuppressWarnings("deprecation") // the List<Surface> form works on every API from 26
    private void startSession() {
        try {
            SurfaceTexture t = preview.getSurfaceTexture();
            if (t == null || camera == null || reader == null) return;
            t.setDefaultBufferSize(size.getWidth(), size.getHeight());
            Surface view = new Surface(t);
            List<Surface> targets = Arrays.asList(view, reader.getSurface());
            CaptureRequest.Builder req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            for (Surface s : targets) req.addTarget(s);
            req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            camera.createCaptureSession(targets, new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) {
                    if (camera == null) { s.close(); return; }
                    session = s;
                    try {
                        s.setRepeatingRequest(req.build(), null, bg);
                    } catch (CameraAccessException | IllegalStateException ignored) {
                        // closed meanwhile
                    }
                }
                @Override public void onConfigureFailed(CameraCaptureSession s) {
                    runOnUiThread(() -> status.setText(getString(R.string.camera_error, "configure")));
                }
            }, bg);
        } catch (CameraAccessException | IllegalStateException e) {
            runOnUiThread(() -> status.setText(getString(R.string.camera_error, e.getMessage())));
        }
    }

    private byte[] luma;

    private void onFrame(ImageReader r) {
        Image img = r.acquireLatestImage();
        if (img == null) return;
        try {
            if (done) return;
            int w = img.getWidth(), h = img.getHeight();
            Image.Plane y = img.getPlanes()[0];
            ByteBuffer buf = y.getBuffer();
            int stride = y.getRowStride();
            if (luma == null || luma.length != w * h) luma = new byte[w * h];
            for (int row = 0; row < h; row++) {
                buf.position(row * stride);
                buf.get(luma, row * w, w);
            }
            String text = decode(luma, w, h);
            if (text == null) return;
            if (Payload.find(text).isEmpty() && Pastebox.find(text) == null) {
                runOnUiThread(() -> status.setText(R.string.not_ours));
                return;
            }
            done = true;
            runOnUiThread(() -> {
                setResult(RESULT_OK, new Intent().putExtra(RESULT, text));
                finish();
            });
        } catch (RuntimeException ignored) {
            // a frame we couldn't read; the next one will do
        } finally {
            img.close();
        }
    }

    private String decode(byte[] data, int w, int h) {
        PlanarYUVLuminanceSource src = new PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false);
        try {
            Result r = qr.decode(new BinaryBitmap(new HybridBinarizer(src)), hints);
            return r.getText();
        } catch (Exception e) {
            return null;
        } finally {
            qr.reset();
        }
    }
}
