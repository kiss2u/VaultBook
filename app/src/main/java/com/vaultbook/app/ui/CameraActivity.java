package com.vaultbook.app.ui;

import android.Manifest;
import com.vaultbook.app.core.Lang;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.MeteringRectangle;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.graphics.SurfaceTexture;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vaultbook.app.core.CameraFocus;
import com.vaultbook.app.core.CameraSizes;
import com.vaultbook.app.core.CaptureWait;
import com.vaultbook.app.core.PreviewMatrix;
import com.vaultbook.app.core.qr.QrDecoder;
import com.vaultbook.app.core.qr.YuvFrameDecoder;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class CameraActivity extends BaseActivity {
    private static final int REQ_PERM = 900;
    private TextureView preview;
    private FrameLayout previewParent;
    private SurfaceTexture previewTexture;
    private Surface previewSurface;
    private CameraDevice device;
    private CameraCaptureSession session;
    private HandlerThread thread;
    private Handler handler;
    private ImageReader reader;
    private ImageReader analysisReader;
    private final AtomicBoolean resultSent = new AtomicBoolean(false);
    private String cameraId;
    private Size previewSize;
    private Size analysisSize;
    private Size stillSize;
    private Size previewSizeOverride;
    private Handler main = new Handler(android.os.Looper.getMainLooper());
    private TextView hint;
    private ScanGuideView guide;
    private FocusRingView focusRing;
    private TextView zoomLabel;
    private float zoom = 1f;
    private float maxZoom = 1f;
    private android.graphics.Rect activeArray;
    private Surface analysisSurface;
    private Surface configuredSurface;
    private long lastAfTriggerMs;
    private final AtomicBoolean decoding = new AtomicBoolean(false);
    private long lastDecodeMs;
    private boolean capturing;
    private CaptureWait captureWait;
    /** True when launched only to scan a QR code: no photo is returned, and a
     * failed decode stays in the camera so the user can retry. */
    private boolean qrOnly;
    private int sensorOrientation = 90;
    /** Chosen AF mode for the preview (continuous picture preferred). */
    private int afMode = CameraFocus.CONTINUOUS_PICTURE;
    private MeteringRectangle[] afRegions;
    private MeteringRectangle[] aeRegions;
    /** True while an openCamera() call is in flight: prevents double-open
     * (onResume + SurfaceHolder.surfaceCreated can both fire). */
    private boolean opening;
    /** Set after the one fallback attempt, so a later surface callback cannot
     * start another session on the same device. */
    private volatile boolean fallbackTried;
    /** True between createSession() and its callback: a surface callback and
     * onOpened() must not configure two sessions for the same device. */
    private final AtomicBoolean sessionPending = new AtomicBoolean(false);

    // ---- Pipeline diagnostic state (1.0.28: the visible overlay is removed) ----
    // The on-screen TextView was a 1.0.11 debug leftover (hardcoded "VB1.0.27").
    // The state itself is kept: INIT -> OPENING -> OPENED -> SESSION_CREATING
    // -> CONFIGURED -> STREAMING, plus the failure reason when a step fails.
    private String diagState = "INIT";
    private String diagErr = "";
    private int frameCount;
    private long lastDiagMs;

    @Override public boolean skipAutoLock() { return true; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        qrOnly = getIntent().getBooleanExtra("qrOnly", false);
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_PERM);
        }
        buildUi();
    }

    private void buildUi() {
        // Edge-to-edge: preview under a translucent status bar; top bar pads itself down.
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().getDecorView().setSystemUiVisibility(
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        FrameLayout page = new FrameLayout(this);
        page.setBackgroundColor(Color.BLACK);
        previewParent = page;
        preview = new TextureView(this);
        preview.setOpaque(true);
        preview.setSurfaceTextureListener(new CamTextureListener(this));
        // Center-crop is applied as a transform matrix (setTransform), so the view
        // itself always fills the page; no stretch is possible.
        page.addView(preview, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        preview.setOnTouchListener(new CamTapFocus(this));

        // ---- Top bar: translucent dark, "×" left, centered title ----
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(Color.parseColor("#99000000"));
        int padH = Ui.dp(this, 12);
        top.setPadding(padH, statusBarHeight() + Ui.dp(this, 4), padH, Ui.dp(this, 4));
        TextView close = Ui.text(this, "×", 28, Color.WHITE, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        close.setBackground(Ui.ripple(this, Ui.rounded(this, Color.TRANSPARENT, 50)));
        close.setOnClickListener(v -> finish());
        top.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        TextView title = Ui.text(this, Lang.t(248), 17, Color.WHITE, true);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        top.addView(title, tlp);
        // Spacer matching the close button keeps the title optically centred.
        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topLp.gravity = Gravity.TOP;
        page.addView(top, topLp);

        // ---- Centre scan guide: four rounded corner brackets only ----
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int guideSize = Math.round(screenW * 0.72f);
        int guideTop = Math.max(statusBarHeight() + Ui.dp(this, 72), (screenH - guideSize) / 2 - Ui.dp(this, 48));
        guide = new ScanGuideView(this, Ui.dp(this, 3), Ui.dp(this, 16), Ui.dp(this, 36));
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(guideSize, guideSize);
        glp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        glp.topMargin = guideTop;
        page.addView(guide, glp);

        // ---- Hint under the guide ----
        hint = Ui.text(this, Lang.t(249), 13, Color.WHITE, false);
        hint.setGravity(Gravity.CENTER);
        hint.setShadowLayer(4f, 0f, 1f, Color.parseColor("#99000000"));
        FrameLayout.LayoutParams hintLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        hintLp.topMargin = guideTop + guideSize + Ui.dp(this, 20);
        hint.setPadding(Ui.dp(this, 24), 0, Ui.dp(this, 24), 0);
        page.addView(hint, hintLp);

        focusRing = new FocusRingView(this);
        page.addView(focusRing, new FrameLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72)));
        zoomLabel = pill("1.0×");
        zoomLabel.setVisibility(View.GONE);
        FrameLayout.LayoutParams zlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 40));
        zlp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        zlp.bottomMargin = Ui.dp(this, 108);
        page.addView(zoomLabel, zlp);

        // ---- Bottom pill: image recognition (QR scanner mode only) ----
        if (qrOnly) {
            TextView pick = pill(Lang.t(133));
            pick.setOnClickListener(v -> pickImage());
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 48));
            plp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            plp.bottomMargin = Ui.dp(this, 48);
            page.addView(pick, plp);
        }

        // Document-scan mode (not qrOnly) keeps its shutter.
        if (!qrOnly) {
            TextView shutter = Ui.text(this, "●", 44, Color.WHITE, true);
            shutter.setGravity(Gravity.CENTER);
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 84));
            slp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            slp.bottomMargin = Ui.dp(this, 44);
            shutter.setBackground(Ui.ripple(this, Ui.rounded(this, Color.parseColor("#40FFFFFF"), 42)));
            shutter.setOnClickListener(v -> capture());
            page.addView(shutter, slp);
        }

        page.addOnLayoutChangeListener((v, left, top2, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> applyPreviewMatrix());
        setBody(page);
    }

    private TextView pill(String label) {
        TextView p = Ui.text(this, label, 15, Color.WHITE, false);
        p.setGravity(Gravity.CENTER);
        p.setPadding(Ui.dp(this, 28), 0, Ui.dp(this, 28), 0);
        p.setBackground(Ui.ripple(this, Ui.rounded(this, Color.parseColor("#99000000"), 24)));
        p.setClickable(true);
        p.setFocusable(true);
        return p;
    }

    private int statusBarHeight() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : Ui.dp(this, 24);
    }

    private static final int REQ_IMAGE = 901;

    private void pickImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        try {
            startActivityForResult(i, REQ_IMAGE);
        } catch (Exception e) {
            toast(Lang.t(250));
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_IMAGE || res != RESULT_OK || data == null || data.getData() == null) return;
        final android.net.Uri uri = data.getData();
        toast(Lang.t(196));
        QrImages.decodeQrAsync(this, uri, main, decoded -> {
            if (decoded != null && resultSent.compareAndSet(false, true)) {
                guide.setDone(true);
                deliverQr(decoded);
            } else if (decoded == null) {
                toast(Lang.t(197));
            }
        });
    }

    @Override public void onRequestPermissionsResult(int req, String[] p, int[] res) {
        super.onRequestPermissionsResult(req, p, res);
        if (req != REQ_PERM) return;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
            startCameraWhenReady();
        } else {
            toast(Lang.t(251));
            finish();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        startCameraWhenReady();
    }

    private void startCameraWhenReady() {
        if (readySurface() == null) return;
        openCamera();
    }

    private Surface readySurface() {
        if (preview == null || !preview.isAvailable() || previewTexture == null) return null;
        if (previewSurface == null || !previewSurface.isValid()) {
            previewSurface = new Surface(previewTexture);
        }
        return previewSurface;
    }

    /** TextureView callback: either open the camera or finish a session that
     * was waiting for a valid preview surface. */
    void surfaceReady(SurfaceTexture texture) {
        boolean textureChanged = previewTexture != null && previewTexture != texture;
        previewTexture = texture;
        if (textureChanged && session != null) {
            // Old session is configured with a destroyed surface; submitting
            // requests against it throws "unconfigured Input/Output Surface".
            try { session.close(); } catch (Exception ignored) { }
            session = null;
            configuredSurface = null;
            analysisSurface = null;
            if (previewSurface != null) {
                try { previewSurface.release(); } catch (Exception ignored) { }
                previewSurface = null;
            }
        }
        if (previewSurface == null || !previewSurface.isValid()) {
            previewSurface = new Surface(texture);
        }
        applyPreviewMatrix();
        if (device != null) {
            if (session == null) createSession();
            return;
        }
        startCameraWhenReady();
    }

    void surfaceGone() {
        closeCamera();
        if (previewSurface != null) { try { previewSurface.release(); } catch (Exception ignored) { } }
        previewSurface = null;
        previewTexture = null;
    }

    void openCamera() {
        if (device != null) return;
        if (opening) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            diagErr = "NO_PERM";
            updateDiag();
            return;
        }
        opening = true;
        fallbackTried = false;
        resultSent.set(false);
        setDiagState("OPENING");
        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            if (cm == null) { opening = false; diagErr = "NO_CM"; updateDiag(); toast(Lang.t(252)); return; }
            cameraId = null;
            double bestScore = -2;
            for (String cid : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(cid);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                boolean back = facing != null && facing == CameraCharacteristics.LENS_FACING_BACK;
                Float minFocus = cc.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
                float[] focals = cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                android.graphics.Rect active = cc.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
                double score = CameraFocus.cameraScore(back,
                        cc.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES),
                        minFocus == null ? 0 : minFocus,
                        focals == null || focals.length == 0 ? 0 : focals[0],
                        active == null ? 0 : (long) active.width() * active.height());
                if (score > bestScore) { bestScore = score; cameraId = cid; }
            }
            if (cameraId == null) { opening = false; diagErr = "NO_CAM"; updateDiag(); toast(Lang.t(252)); return; }
            Integer so = cm.getCameraCharacteristics(cameraId).get(CameraCharacteristics.SENSOR_ORIENTATION);
            if (so != null) sensorOrientation = so;
            CameraCharacteristics cc = cm.getCameraCharacteristics(cameraId);
            CameraSizes.Choice sizes = chooseSizes(cc);
            previewSize = previewSizeOverride != null ? previewSizeOverride : androidSize(sizes.preview);
            previewSizeOverride = null;
            analysisSize = androidSize(sizes.analysis);
            stillSize = androidSize(sizes.still);
            int[] afs = cc.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            afMode = CameraFocus.choose(afs);
            afRegions = null;
            aeRegions = null;
            activeArray = cc.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
            Float mz = cc.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
            maxZoom = mz == null ? 1f : mz;
            zoom = 1f;
            if (previewTexture != null) {
                previewTexture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            }
            applyPreviewMatrix();
            if (thread != null) { thread.quitSafely(); thread = null; }
            thread = new HandlerThread("camera");
            thread.start();
            handler = new Handler(thread.getLooper());
            cm.openCamera(cameraId, new CamDeviceCallback(this), handler);
        } catch (CameraAccessException e) {
            opening = false;
            quitThread();
            diagErr = "OPEN_FAIL:" + e.getClass().getSimpleName();
            updateDiag();
            toast(Lang.t(253) + e.getMessage());
        } catch (SecurityException e) {
            opening = false;
            quitThread();
            diagErr = "NO_PERM";
            updateDiag();
            toast(Lang.t(254));
        }
    }

    private void quitThread() {
        if (thread != null) { thread.quitSafely(); thread = null; }
        handler = null;
    }

    /** Each output class has its own supported-size list: SurfaceTexture and
     * JPEG/YUV are separate formats. The preview is picked by aspect first, so
     * the center-crop is small (a 4:3 1920x1440 squeezed into a 3:4 view). */
    private CameraSizes.Choice chooseSizes(CameraCharacteristics cc) {
        StreamConfigurationMap map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        CameraSizes.Size[] preview = plainSizes(map == null ? null : map.getOutputSizes(SurfaceTexture.class));
        CameraSizes.Size[] analysis = plainSizes(map == null ? null : map.getOutputSizes(ImageFormat.YUV_420_888));
        CameraSizes.Size[] still = plainSizes(map == null ? null : map.getOutputSizes(ImageFormat.JPEG));
        CameraSizes.Size best = CameraSizes.previewFor(preview, viewAspect());
        if (best != null && best.width > 0) previewSizeOverride = new Size(best.width, best.height);
        return CameraSizes.choose(preview, analysis, still);
    }

    /** Buffer aspect must match the portrait view (width/height), i.e. 3:4 for
     * a 1060x1413 view. Sensors report sizes in landscape, so the target is
     * the inverse when the display is portrait. */
    private double viewAspect() {
        int w = previewParent == null ? 0 : previewParent.getWidth();
        int h = previewParent == null ? 0 : previewParent.getHeight();
        if (w <= 0 || h <= 0) {
            w = getResources().getDisplayMetrics().widthPixels;
            h = getResources().getDisplayMetrics().heightPixels;
        }
        if (h <= 0) return 4.0 / 3.0;
        int quarter = ((sensorOrientation % 180) + 180) % 180;
        // Buffer is landscape (w/h > 1) for a portrait view rotated by 90.
        return quarter == 90 ? (double) h / w : (double) w / h;
    }

    private static CameraSizes.Size[] plainSizes(Size[] sizes) {
        if (sizes == null) return new CameraSizes.Size[0];
        CameraSizes.Size[] result = new CameraSizes.Size[sizes.length];
        for (int i = 0; i < sizes.length; i++) {
            Size size = sizes[i];
            result[i] = size == null ? null : new CameraSizes.Size(size.getWidth(), size.getHeight());
        }
        return result;
    }

    private static Size androidSize(CameraSizes.Size size) {
        return new Size(size.width, size.height);
    }

    int afMode() { return afMode; }
    MeteringRectangle[] afRegions() { return afRegions; }
    MeteringRectangle[] aeRegions() { return aeRegions; }

    /** Clockwise rotation (degrees) needed to display the sensor image upright
     * at the current display rotation. Same value the still capture uses. */
    int captureRotation() {
        int rotation = getWindowManager().getDefaultDisplay().getRotation();
        return (sensorOrientation - rotation * 90 + 360) % 360;
    }

    CameraDevice device() { return device; }
    CameraCaptureSession session() { return session; }
    Handler cameraHandler() { return handler; }
    ImageReader imageReader() { return reader; }
    void setDevice(CameraDevice d) { device = d; }
    void onDeviceOpened(CameraDevice d) {
        device = d;
        opening = false;
        setDiagState("OPENED");
    }
    void setSession(CameraCaptureSession s) { session = s; }
    void deviceClosed() {
        device = null;
        opening = false;
        setDiagState("CLOSED");
    }
    void toastOnUi(String msg) { runOnUiThread(new ToastTask(this, msg)); }
    void failCapture(String msg) {
        cancelCaptureWait();
        capturing = false;
        toastOnUi(msg);
    }

    private void cancelCaptureWait() {
        CaptureWait wait = captureWait;
        captureWait = null;
        if (wait != null) wait.cancel();
        clearJpegListener();
    }

    private void clearJpegListener() {
        if (reader == null || handler == null) return;
        try { reader.setOnImageAvailableListener(null, handler); } catch (Exception ignored) { }
    }

    /** No visible overlay any more (1.0.28); kept as a no-op so the pipeline
     * call sites stay unchanged and no error path is lost. */
    private void updateDiag() { }

    private void setDiagState(String state) {
        diagState = state;
        // Moving forward clears a stale failure reason (e.g. a NO_PERM shown
        // while the permission dialog was up). Failures set diagErr after
        // the state change, so they are not cleared by this.
        diagErr = "";
        updateDiag();
    }
    private void setDiagErr(String err) { diagErr = err; updateDiag(); }

    /** Called on every live YUV analysis frame. The first frame flips the
     * state to STREAMING — proof the session is producing frames. */
    void onFrame() {
        frameCount++;
        if (frameCount == 1) setDiagState("STREAMING");
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastDiagMs > 1000) { lastDiagMs = now; updateDiag(); }
    }

    /** Decodes a live YUV_420_888 frame in qrOnly mode. The first successful
     * decode wins; the camera is closed and the QR returned to the caller. */
    void onYuvFrame(Image image) {
        onFrame();
        if (!qrOnly || resultSent.get()) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastDecodeMs < 120 || !decoding.compareAndSet(false, true)) return;
        lastDecodeMs = now;
        Image.Plane[] planes = image.getPlanes();
        if (planes == null || planes.length == 0) { decoding.set(false); return; }
        ByteBuffer buffer = planes[0].getBuffer();
        final byte[] y = new byte[buffer.remaining()];
        buffer.get(y);
        final int w = image.getWidth(), h = image.getHeight();
        final int rowStride = planes[0].getRowStride(), pixelStride = planes[0].getPixelStride();
        new Thread(() -> {
            try {
                String qr = YuvFrameDecoder.decode(y, w, h, rowStride, pixelStride);
                if (qr != null && resultSent.compareAndSet(false, true)) {
                    main.post(() -> deliverQr(qr));
                }
            } catch (Throwable ignored) {
            } finally {
                decoding.set(false);
            }
        }, "qr-frame").start();
    }

    private void deliverQr(String qr) {
        if (guide != null) guide.setDone(true);
        closeCamera();
        Intent result = new Intent();
        result.putExtra("qr", qr);
        setResult(RESULT_OK, result);
        finish();
    }

    void onFrameError() { setDiagErr("FRAME_FAIL"); }

    /** Called when the capture session configured successfully. */
    void onSessionConfigured() {
        sessionPending.set(false);
        applyPreviewMatrix();
        setDiagState("CONFIGURED");
    }

    /** Center-crop the preview to the view. The SurfaceTexture transform
     * already makes the content upright; it is only stretched to fill the
     * view, so PreviewMatrix returns a view-space correction with no
     * rotation (1.0.27 rotated twice -> sideways on Joe's device). */
    private void applyPreviewMatrix() {
        main.post(() -> {
            if (preview == null || previewParent == null) return;
            int viewW = preview.getWidth();
            int viewH = preview.getHeight();
            if (viewW <= 0 || viewH <= 0) return;
            int bufferW = previewSize == null ? 0 : previewSize.getWidth();
            int bufferH = previewSize == null ? 0 : previewSize.getHeight();
            if (bufferW <= 0 || bufferH <= 0) return;
            int rotation = (sensorOrientation - getWindowManager().getDefaultDisplay().getRotation() * 90 + 360) % 360;
            double[] m = PreviewMatrix.compute(viewW, viewH, bufferW, bufferH, rotation);
            Matrix matrix = new Matrix();
            matrix.setValues(new float[]{
                    (float) m[0], (float) m[1], (float) m[2],
                    (float) m[3], (float) m[4], (float) m[5],
                    (float) m[6], (float) m[7], (float) m[8]});
            preview.setTransform(matrix);
            updateDiag();
        });
    }

    /** Called when the capture session failed to configure: show the failure.
     * 1.0.14 rollback: no retry (1.0.7 shape). */
    void onSessionConfigureFailed() {
        sessionPending.set(false);
        setDiagErr("CFG_FAIL");
        toastOnUi(Lang.t(255));
    }

    /** Called when the session configured but the repeating preview request
     * could not be submitted (configured, but no frames will ever arrive). */
    void onRepeatingFailed(String msg) {
        setDiagErr("PREVIEW_FAIL");
        toastOnUi(Lang.t(256) + msg);
    }

    void createSession() {
        if (!sessionPending.compareAndSet(false, true)) return;
        if (fallbackTried) {
            sessionPending.set(false);
            return;
        }
        if (device == null || previewSize == null || analysisSize == null || stillSize == null) {
            sessionPending.set(false);
            setDiagErr("SESSION_NO_DEV");
            return;
        }
        Surface surface = readySurface();
        if (surface == null) {
            sessionPending.set(false);
            setDiagErr("NO_SURFACE");
            return;
        }
        try {
            prepareReaders(stillSize, analysisSize, true);
            List<Surface> outputs = new ArrayList<>();
            outputs.add(surface);
            outputs.add(reader.getSurface());
            outputs.add(analysisReader.getSurface());
            setDiagState("SESSION_CREATING");
            device.createCaptureSession(outputs, new CamSessionCallback(this, surface, analysisReader.getSurface()), handler);
        } catch (IllegalArgumentException e) {
            createFallbackSession();
        } catch (Exception e) {
            sessionPending.set(false);
            setDiagErr("SESSION_FAIL:" + e.getClass().getSimpleName());
            toast(Lang.t(257) + e.getMessage());
        }
    }

    private void prepareReaders(Size still, Size analysis, boolean withStill) {
        if (reader != null) { try { reader.close(); } catch (Exception ignored) { } reader = null; }
        if (analysisReader != null) { try { analysisReader.close(); } catch (Exception ignored) { } analysisReader = null; }
        if (withStill) reader = ImageReader.newInstance(still.getWidth(), still.getHeight(), ImageFormat.JPEG, 2);
        analysisReader = ImageReader.newInstance(analysis.getWidth(), analysis.getHeight(), ImageFormat.YUV_420_888, 3);
        analysisReader.setOnImageAvailableListener(new CamFrameListener(this), handler);
    }

    /** One retry only: resize the SurfaceView buffer to the guaranteed-small
     * preview size, then use a small YUV reader. qrOnly skips JPEG entirely. */
    private void createFallbackSession() {
        fallbackTried = true;
        main.post(() -> {
            previewSize = new Size(CameraSizes.FALLBACK_WIDTH, CameraSizes.FALLBACK_HEIGHT);
            if (previewTexture != null) {
                previewTexture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            }
            applyPreviewMatrix();
            Handler cameraHandler = handler;
            if (cameraHandler != null) cameraHandler.post(this::retryFallbackSession);
        });
    }

    private void retryFallbackSession() {
        Surface surface = readySurface();
        if (surface == null) {
            sessionPending.set(false);
            setDiagErr("NO_SURFACE");
            return;
        }
        try {
            Size small = new Size(CameraSizes.FALLBACK_WIDTH, CameraSizes.FALLBACK_HEIGHT);
            prepareReaders(small, small, !qrOnly);
            List<Surface> outputs = new ArrayList<>();
            outputs.add(surface);
            outputs.add(analysisReader.getSurface());
            if (reader != null) outputs.add(reader.getSurface());
            device.createCaptureSession(outputs, new CamSessionCallback(this, surface, analysisReader.getSurface()), handler);
        } catch (Exception e) {
            sessionPending.set(false);
            setDiagErr("SESSION_FAIL:" + e.getClass().getSimpleName());
            toast(Lang.t(257) + e.getMessage());
        }
    }

    // 1.0.19+: SurfaceView handles preview scaling itself. No setTransform,
    // no preview matrix — the 1.0.15/1.0.17 scale paths went black on Joe's
    // phone. Live QR decoding now runs on YUV frames in onYuvFrame().

    private void capture() {
        if (device == null || session == null || reader == null || capturing) return;
        capturing = true;
        final ImageReader still = reader;
        captureWait = new CaptureWait(new CaptureScheduler(handler), new CaptureActions(this, still));
        still.setOnImageAvailableListener(new JpegReadyListener(this, captureWait), handler);
        captureWait.start(2000L);
        try {
            CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            b.addTarget(still.getSurface());
            b.set(CaptureRequest.CONTROL_AF_MODE, afMode);
            b.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START);
            if (afRegions != null) b.set(CaptureRequest.CONTROL_AF_REGIONS, afRegions);
            b.set(CaptureRequest.JPEG_ORIENTATION, captureRotation());
            session.capture(b.build(), new CamCaptureCallback(), handler);
        } catch (Exception e) {
            failCapture(Lang.t(258) + e.getMessage());
        }
    }

    void handleCapture(byte[] jpeg) {
        try {
            Bitmap bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
            if (bmp == null) { failCapture(Lang.t(259)); return; }
            Matrix m = new Matrix();
            m.postRotate(captureRotation());
            Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            Bitmap small = limitForDecode(rotated);
            int[] px = new int[small.getWidth() * small.getHeight()];
            small.getPixels(px, 0, small.getWidth(), 0, 0, small.getWidth(), small.getHeight());
            String qr = QrDecoder.decode(new QrDecoder.Image(small.getWidth(), small.getHeight(), px));
            if (qr == null && qrOnly) {
                // Stay in the camera so the user can re-aim and retry instead of
                // bouncing back to the form with nothing filled in.
                failCapture(Lang.t(260));
                return;
            }
            Intent result = new Intent();
            if (qr != null) result.putExtra("qr", qr);
            if (!qrOnly) {
                // Never put the full-resolution JPEG in the result Intent: it
                // routinely exceeds the ~1MB Binder limit and the result then
                // throws TransactionTooLargeException and never arrives.
                // Pass a temp-file path instead (a few dozen bytes).
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                rotated.compress(Bitmap.CompressFormat.JPEG, 88, bos);
                String path = JpegPass.save(getCacheDir(), bos.toByteArray());
                if (path == null) { failCapture(Lang.t(261)); return; }
                result.putExtra("jpegPath", path);
            }
            if (qr != null && guide != null) guide.setDone(true);
            setResult(RESULT_OK, result);
            finish();
        } catch (Exception e) {
            failCapture(Lang.t(262) + e.getMessage());
        }
    }

    /** Handler-backed timeout for the JPEG wait (runs on the camera thread). */
    private static final class CaptureScheduler implements CaptureWait.Scheduler {
        private final Handler handler;
        CaptureScheduler(Handler handler) { this.handler = handler; }
        public void schedule(long delayMs, Runnable task) { handler.postDelayed(task, delayMs); }
        public void cancel(Runnable task) { handler.removeCallbacks(task); }
    }

    /** One-shot ImageReader listener: the JPEG may land after capture completion. */
    private static final class JpegReadyListener implements ImageReader.OnImageAvailableListener {
        private final CameraActivity activity;
        private final CaptureWait wait;
        JpegReadyListener(CameraActivity activity, CaptureWait wait) {
            this.activity = activity; this.wait = wait;
        }
        public void onImageAvailable(ImageReader reader) {
            if (reader != activity.imageReader()) return;
            wait.imageArrived();
        }
    }

    /** Copies the JPEG off the reader, then hands it to the existing decode path. */
    private static final class CaptureActions implements CaptureWait.Actions {
        private final CameraActivity activity;
        private final ImageReader reader;
        CaptureActions(CameraActivity activity, ImageReader reader) {
            this.activity = activity; this.reader = reader;
        }
        public void onImage() {
            Image img = reader.acquireLatestImage();
            if (img == null) { activity.failCapture(Lang.t(263)); return; }
            try {
                ByteBuffer buf = img.getPlanes()[0].getBuffer();
                byte[] data = new byte[buf.remaining()];
                buf.get(data);
                activity.clearJpegListener();
                activity.runOnUiThread(new CaptureDelivery(activity, data));
            } catch (Exception e) {
                activity.failCapture(Lang.t(263));
            } finally {
                img.close();
            }
        }
        public void onTimeout() { activity.failCapture(Lang.t(263)); }
    }

    /** Downscale to at most 1280 on the long side before QR decode: faster and
     * more robust on noisy camera photos, and it caps the decoder's memory
     * (the decoder allocates several full-frame int arrays per attempt). */
    private static Bitmap limitForDecode(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int max = Math.max(w, h);
        if (max <= 1280) return b;
        float f = 1280f / max;
        return Bitmap.createScaledBitmap(b, Math.round(w * f), Math.round(h * f), true);
    }

    @Override protected void onPause() {
        closeCamera();
        super.onPause();
    }

    /** Re-applies the transform when the layout settles (rotation, insets). */
    void refreshPreviewMatrix() { applyPreviewMatrix(); }

    View previewView() { return preview; }
    float zoom() { return zoom; }

    void setZoom(float z) {
        float clamped = CameraFocus.clampZoom(z, maxZoom);
        if (Math.abs(clamped - zoom) < 0.01f) return;
        zoom = clamped;
        main.post(() -> {
            if (zoomLabel != null) {
                zoomLabel.setText(String.format(java.util.Locale.US, "%.1f×", zoom));
                zoomLabel.setVisibility(zoom > 1.01f ? View.VISIBLE : View.GONE);
            }
        });
        updateRepeating(false);
    }

    /** Repeating preview request. AF_TRIGGER must NOT live here: putting it
     * in the repeating request restarts the AF scan every frame, so focus
     * hunts forever and never locks (1.0.29 monitor-QR blur). */
    private CaptureRequest.Builder previewBuilder(boolean trigger) throws Exception {
        CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
        // Only surfaces the session was configured with. readySurface() may
        // mint a fresh Surface after the picker/surface teardown, and a
        // request targeting it fails as unconfigured.
        if (configuredSurface != null) b.addTarget(configuredSurface);
        if (analysisSurface != null) b.addTarget(analysisSurface);
        b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
        b.set(CaptureRequest.CONTROL_AF_MODE, afMode);
        b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
        if (afRegions != null) b.set(CaptureRequest.CONTROL_AF_REGIONS, afRegions);
        if (aeRegions != null) b.set(CaptureRequest.CONTROL_AE_REGIONS, aeRegions);
        int[] crop = activeArray == null ? null
                : CameraFocus.zoomCrop(activeArray.width(), activeArray.height(), zoom);
        if (crop != null) {
            b.set(CaptureRequest.SCALER_CROP_REGION, new android.graphics.Rect(
                    crop[0] + activeArray.left, crop[1] + activeArray.top,
                    crop[2] + activeArray.left, crop[3] + activeArray.top));
        }
        if (trigger) b.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START);
        return b;
    }

    void startPreview(Surface surface, Surface analysis) {
        configuredSurface = surface;
        analysisSurface = analysis;
        try {
            session.setRepeatingRequest(previewBuilder(false).build(),
                    new PreviewCaptureCallback(this), handler);
            onSessionConfigured();
            triggerAf();
        } catch (Exception e) {
            onRepeatingFailed(e.getMessage());
        }
    }

    private boolean sessionUsable() {
        return device != null && session != null
                && configuredSurface != null && configuredSurface.isValid()
                && analysisSurface != null && analysisSurface.isValid();
    }

    private void updateRepeating(boolean trigger) {
        if (!sessionUsable()) {
            if (device != null && session == null) createSession();
            return;
        }
        try {
            session.setRepeatingRequest(previewBuilder(false).build(),
                    new PreviewCaptureCallback(this), handler);
            if (trigger) triggerAf();
        } catch (Exception ignored) { }
    }

    private void triggerAf() {
        if (!sessionUsable()) return;
        lastAfTriggerMs = android.os.SystemClock.uptimeMillis();
        try {
            session.capture(previewBuilder(true).build(), null, handler);
        } catch (Exception ignored) { }
    }

    /** AF watchdog: if focus stays unlocked, re-trigger periodically. */
    void onAfState(int state) {
        if (!qrOnly || resultSent.get()) return;
        boolean unfocused = state == TotalCaptureResult.CONTROL_AF_STATE_PASSIVE_UNFOCUSED
                || state == TotalCaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED;
        if (!unfocused) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastAfTriggerMs > 2500) triggerAf();
    }

    /** Tap-to-focus: metering regions go into the repeating request (the old
     * code only sent one capture, then the repeating request reverted), the
     * ring shows where focus was requested, then AF is triggered once. */
    void focusAt(float vx, float vy, float px, float py) {
        if (device == null || session == null || activeArray == null) return;
        main.post(() -> {
            if (focusRing == null) return;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) focusRing.getLayoutParams();
            lp.leftMargin = Math.round(px - Ui.dp(this, 36));
            lp.topMargin = Math.round(py - Ui.dp(this, 36));
            focusRing.setLayoutParams(lp);
            focusRing.setVisibility(View.VISIBLE);
            focusRing.animate().alpha(1f).setDuration(80).withEndAction(() ->
                    focusRing.animate().alpha(0f).setStartDelay(600).setDuration(300)
                            .withEndAction(() -> focusRing.setVisibility(View.GONE)).start()).start();
        });
        double[] p = com.vaultbook.app.core.PreviewAspect.metering(vx, vy, sensorOrientation);
        int[] r = CameraFocus.region(p[0], p[1], activeArray.width(), activeArray.height());
        if (r == null) return;
        MeteringRectangle rect = new MeteringRectangle(
                r[0] + activeArray.left, r[1] + activeArray.top, r[2] - r[0], r[3] - r[1],
                MeteringRectangle.METERING_WEIGHT_MAX);
        afRegions = new MeteringRectangle[]{rect};
        aeRegions = new MeteringRectangle[]{rect};
        updateRepeating(true);
    }

    void closeCamera() {
        cancelCaptureWait();
        capturing = false;
        try { if (session != null) session.close(); } catch (Exception ignored) { }
        session = null;
        try { if (device != null) device.close(); } catch (Exception ignored) { }
        device = null;
        try { if (reader != null) reader.close(); } catch (Exception ignored) { }
        reader = null;
        try { if (analysisReader != null) analysisReader.close(); } catch (Exception ignored) { }
        analysisReader = null;
        quitThread();
        opening = false;
        fallbackTried = false;
        sessionPending.set(false);
        frameCount = 0;
        zoom = 1f;
        analysisSurface = null;
        configuredSurface = null;
        diagErr = "";
        setDiagState("CLOSED");
    }
}
