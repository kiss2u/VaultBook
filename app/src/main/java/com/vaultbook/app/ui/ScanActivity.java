package com.vaultbook.app.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vaultbook.app.R;
import com.vaultbook.app.core.ScanFx;

import java.io.ByteArrayOutputStream;

/**
 * Preview + tuning for the "scanner" look used on photos of printed recovery
 * keys / backup sheets / cards: flat lighting, white paper, black ink, auto-crop.
 */
public class ScanActivity extends BaseActivity {
    private byte[] sourceJpeg;
    private Bitmap source;
    private Bitmap current;
    private ImageView preview;
    private TextView status;
    private float contrast = 0.18f;
    private boolean soften = true;
    private boolean autoCrop = true;
    private int rotation = 0;
    private boolean busy;
    private CropOverlay overlay;
    private ScanFx.Rect cropRect;
    private ScanFx.ScreenDecision screenDecision;
    private boolean cropResetPending, rerunRequested;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Temp-file path first (see JpegPass): full-resolution JPEG bytes in an
        // Intent extra exceed the ~1MB Binder limit and the result never arrives.
        String jpegPath = getIntent().getStringExtra("jpegPath");
        byte[] jpeg = jpegPath != null ? JpegPass.read(jpegPath) : getIntent().getByteArrayExtra("jpeg");
        if (jpegPath != null) JpegPass.delete(jpegPath);
        String uri = getIntent().getStringExtra("uri");
        try {
            if (jpeg != null) {
                sourceJpeg = jpeg;
                source = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
            } else if (uri != null) {
                Bitmap bmp = QrImages.decode(this, Uri.parse(uri));
                if (bmp != null) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, bos);
                    sourceJpeg = bos.toByteArray();
                    source = bmp;
                }
            }
        } catch (Throwable ignored) { }
        if (source == null) { toast("无法读取照片"); finish(); return; }
        source = limit(source, 1600);
        screenDecision = ScanFx.detectScreen(pixels(source), source.getWidth(), source.getHeight());
        build();
        process();
    }

    private void build() {
        LinearLayout page = Ui.column(this);
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));
        TextView back = Ui.iconButton(this, R.drawable.ic_back);
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        bar.addView(topTitle("扫描增强"));
        TextView done = Ui.text(this, "完成", 15, Ui.primary(this), true);
        done.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        done.setOnClickListener(v -> saveScan());
        bar.addView(done);
        page.addView(bar);

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.parseColor("#22000000"));
        LinearLayout.LayoutParams flp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        flp.leftMargin = Ui.dp(this, 16);
        flp.rightMargin = Ui.dp(this, 16);
        frame.setLayoutParams(flp);
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setAdjustViewBounds(false);
        frame.addView(preview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlay = new CropOverlay(this);
        overlay.setListener(rect -> { cropRect = rect; scheduleProcess(); });
        frame.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        page.addView(frame);

        status = Ui.caption(this, "处理中…");
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 2));
        page.addView(status);

        LinearLayout controls = Ui.row(this);
        controls.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6));
        TextView autoChip = chip(autoCrop ? "自动裁切 开" : "自动裁切 关", () -> { });
        autoChip.setOnClickListener(v -> {
            autoCrop = !autoCrop;
            autoChip.setText(autoCrop ? "自动裁切 开" : "自动裁切 关");
            cropRect = null;
            cropResetPending = true;
            process();
        });
        controls.addView(autoChip);
        LinearLayout.LayoutParams m1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 36));
        m1.leftMargin = Ui.dp(this, 8);
        controls.addView(addChip(chip(soften ? "边缘柔和 开" : "边缘柔和 关", () -> {
            soften = !soften; process();
        }), m1));
        LinearLayout.LayoutParams m2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 36));
        m2.leftMargin = Ui.dp(this, 8);
        controls.addView(addChip(chip("旋转 90°", () -> {
            rotation += 90;
            cropRect = null;
            cropResetPending = true;
            process();
        }), m2));
        page.addView(controls);

        LinearLayout contrastRow = Ui.row(this);
        contrastRow.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 2));
        contrastRow.addView(Ui.caption(this, "对比强度"));
        android.widget.SeekBar sb = new android.widget.SeekBar(this);
        sb.setMax(100);
        sb.setProgress((int) (contrast * 100));
        sb.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sb.setOnSeekBarChangeListener(new SimpleSeekBarListener(new ContrastUpdater(this)));
        contrastRow.addView(sb);
        page.addView(contrastRow);

        LinearLayout buttons = Ui.row(this);
        buttons.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 18));
        TextView saveOriginal = Ui.ghostButton(this, "存原图");
        saveOriginal.setLayoutParams(Ui.lp(0, Ui.dp(this, 48), 1f));
        saveOriginal.setOnClickListener(v -> saveOriginal());
        buttons.addView(saveOriginal);
        TextView save = Ui.primaryButton(this, "保存扫描件");
        LinearLayout.LayoutParams slp = Ui.lp(0, Ui.dp(this, 48), 1f);
        slp.leftMargin = Ui.dp(this, 10);
        save.setLayoutParams(slp);
        save.setOnClickListener(v -> saveScan());
        buttons.addView(save);
        page.addView(buttons);

        setBody(page);
    }

    private TextView chip(String text, Runnable onClick) {
        TextView t = Ui.text(this, text, 12, Ui.text(this), false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        t.setBackground(Ui.ripple(this, Ui.stroked(this, Ui.surfaceHigh(this), Ui.divider(this), 18, 1)));
        t.setOnClickListener(v -> onClick.run());
        t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 36)));
        return t;
    }

    private TextView addChip(TextView t, LinearLayout.LayoutParams lp) { t.setLayoutParams(lp); return t; }

    private android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());

    void scheduleProcess() {
        handler.removeCallbacks(pendingJob);
        handler.postDelayed(pendingJob, 180);
    }
    private final Runnable pendingJob = this::process;

    void setContrast(float c) { contrast = c; }

    private void process() {
        if (busy || source == null) {
            if (busy) rerunRequested = true; // a crop drag landed while scan-fx was working
            return;
        }
        busy = true;
        status.setText("处理中…");
        final int rot = rotation;
        final float c = contrast;
        final boolean s = soften, crop = autoCrop;
        final ScanFx.Rect requestedCrop = cropRect;
        new Thread(() -> {
            try {
                Bitmap base = rot == 0 ? source : rotate(source, rot);
                int w = base.getWidth(), h = base.getHeight();
                ScanFx.Result r = ScanFx.enhance(pixels(base), w, h, c, s, crop,
                        requestedCrop, screenDecision);
                Bitmap out = Bitmap.createBitmap(r.argb, r.width, r.height, Bitmap.Config.ARGB_8888);
                runOnUiThread(() -> {
                    busy = false;
                    current = out;
                    preview.setImageBitmap(out);
                    boolean cropUnchanged = cropRect == requestedCrop;
                    ScanFx.Rect shown = r.appliedCrop != null ? r.appliedCrop
                            : new ScanFx.Rect(0, 0, w - 1, h - 1);
                    if (cropResetPending || cropRect == null) {
                        cropRect = shown;
                        cropResetPending = false;
                    }
                    if (cropUnchanged) overlay.configure(cropRect, shown, w, h);
                    status.setText("黑白扫描 · " + out.getWidth() + " × " + out.getHeight()
                            + (r.cropped ? " · 已裁切" : "")
                            + (requestedCrop != null ? " · 手动裁切" : ""));
                    if (rerunRequested) { rerunRequested = false; scheduleProcess(); }
                });
            } catch (Throwable t) {
                runOnUiThread(() -> { busy = false; status.setText("处理失败：" + t.getMessage()); });
            }
        }, "scan-fx").start();
    }

    private static Bitmap rotate(Bitmap b, int deg) {
        Matrix m = new Matrix();
        m.postRotate(deg);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    private static Bitmap limit(Bitmap b, int max) {
        if (b.getWidth() <= max && b.getHeight() <= max) return b;
        float f = Math.min((float) max / b.getWidth(), (float) max / b.getHeight());
        return Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * f), Math.round(b.getHeight() * f), true);
    }

    private static int[] pixels(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        return px;
    }

    private void saveScan() {
        if (current == null) { toast("还在处理，请稍等"); return; }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        current.compress(Bitmap.CompressFormat.JPEG, 88, bos);
        returnJpeg(bos.toByteArray());
    }

    private void saveOriginal() {
        if (sourceJpeg == null) { toast("没有原图"); return; }
        returnJpeg(sourceJpeg);
    }

    private void returnJpeg(byte[] jpeg) {
        // Temp-file path, never the bytes: a full-resolution JPEG in a result
        // Intent throws TransactionTooLargeException and the result never arrives.
        String path = JpegPass.save(getCacheDir(), jpeg);
        if (path == null) { toast("保存失败，请重试"); return; }
        Intent i = new Intent();
        i.putExtra("jpegPath", path);
        setResult(RESULT_OK, i);
        finish();
    }
}
