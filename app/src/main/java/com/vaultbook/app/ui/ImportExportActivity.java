package com.vaultbook.app.ui;

import android.content.Intent;
import com.vaultbook.app.core.Lang;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vaultbook.app.R;
import com.vaultbook.app.core.Crypto;
import com.vaultbook.app.core.Merger;
import com.vaultbook.app.core.OtpEntry;
import com.vaultbook.app.core.Totp;
import com.vaultbook.app.core.VaultDoc;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Encrypted backup export/import plus otpauth / QR export. */
public class ImportExportActivity extends BaseActivity {
    private static final int REQ_EXPORT_VAULT = 701;
    private static final int REQ_EXPORT_BUNDLE = 702;
    private static final int REQ_EXPORT_URIS = 703;
    private static final int REQ_EXPORT_QR = 704;
    private static final int REQ_IMPORT_FILE = 705;

    private LinearLayout otpPicker;
    private TextView stats;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
    }

    private void build() {
        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Ui.bg(this));
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));
        TextView back = Ui.iconButton(this, R.drawable.ic_back);
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        bar.addView(topTitle(Lang.t(269)));
        page.addView(bar);

        LinearLayout body = Ui.column(this);
        body.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 36));

        VaultDoc doc = app.getSession().vaultDoc();
        stats = Ui.text(this, doc.accountCount() + Lang.t(270) + doc.otpCount() + Lang.t(271)
                + app.attachments().listNames().size() + Lang.t(272)
                + UiFormat.bytes(app.attachments().totalBytes()) + "）", 13, Ui.text2(this), false);
        stats.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 14));
        body.addView(stats);

        body.addView(section(Lang.t(273)));
        body.addView(action(Lang.t(274), Lang.t(275),
                v -> exportVault()));
        body.addView(action(Lang.t(276), Lang.t(277),
                v -> exportBundle()));
        body.addView(action(Lang.t(278), Lang.t(279),
                v -> exportUris()));
        body.addView(Ui.caption(this, Lang.t(280)));

        body.addView(section(Lang.t(281)));
        body.addView(action(Lang.t(282), Lang.t(283),
                v -> startActivityForResult(intentOpen("application/octet-stream"), REQ_IMPORT_FILE)));
        body.addView(Ui.caption(this, Lang.t(284)));

        body.addView(section(Lang.t(285)));
        body.addView(Ui.caption(this, Lang.t(286)));
        otpPicker = Ui.column(this);
        body.addView(otpPicker);
        rebuildPicker();

        page.addView(Ui.scroll(this, body));
        setBody(page);
    }

    private void rebuildPicker() {
        if (otpPicker == null) return;
        otpPicker.removeAllViews();
        List<OtpEntry> items = app.getSession().vaultDoc().visibleOtps();
        if (items.isEmpty()) {
            otpPicker.addView(Ui.caption(this, Lang.t(287)));
            return;
        }
        for (OtpEntry e : items) {
            LinearLayout row = Ui.row(this);
            row.setBackground(Ui.ripple(this, Ui.rounded(this, Ui.surface(this), 12)));
            LinearLayout.LayoutParams lp = Ui.match(Ui.dp(this, 52));
            lp.bottomMargin = Ui.dp(this, 6);
            row.setLayoutParams(lp);
            row.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
            TextView t = Ui.text(this, e.displayTitle(), 14, Ui.text(this), false);
            t.setLayoutParams(Ui.lp(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(t);
            TextView q = Ui.text(this, Lang.t(288), 13, Ui.primary(this), true);
            row.addView(q);
            row.setOnClickListener(v -> showQr(e));
            otpPicker.addView(row);
        }
    }

    private TextView section(String s) {
        TextView t = Ui.text(this, s, 12, Ui.text2(this), true);
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 22), 0, Ui.dp(this, 8));
        return t;
    }

    private View action(String title, String sub, View.OnClickListener onClick) {
        LinearLayout card = Ui.column(this);
        card.setBackground(Ui.ripple(this, Ui.rounded(this, Ui.surface(this), 14)));
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(this, 6);
        card.setLayoutParams(lp);
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        TextView t = Ui.text(this, title, 15, Ui.text(this), true);
        card.addView(t);
        TextView s = Ui.text(this, sub, 12, Ui.text2(this), false);
        s.setPadding(0, Ui.dp(this, 3), 0, 0);
        card.addView(s);
        card.setOnClickListener(onClick);
        return card;
    }

    private Intent intentCreate(String name, String mime) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        i.putExtra(Intent.EXTRA_TITLE, name);
        return i;
    }

    private Intent intentOpen(String mime) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        return i;
    }

    private String stamp() {
        return new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(new java.util.Date());
    }

    private void exportVault() {
        startActivityForResult(intentCreate("vault-" + stamp() + ".vbf", "application/octet-stream"), REQ_EXPORT_VAULT);
    }

    private void exportBundle() {
        startActivityForResult(intentCreate("vault-full-" + stamp() + ".vbz", "application/zip"), REQ_EXPORT_BUNDLE);
    }

    private void exportUris() {
        Dialogs.confirm(this, Lang.t(289), Lang.t(290),
                Lang.t(291), true, () -> startActivityForResult(
                        intentCreate("otpauth-" + stamp() + ".txt", "text/plain"), REQ_EXPORT_URIS));
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (req == REQ_EXPORT_VAULT) {
                writeUri(uri, currentEnvelope());
                toast(Lang.t(292));
            } else if (req == REQ_EXPORT_BUNDLE) {
                writeUri(uri, makeBundle());
                toast(Lang.t(293));
            } else if (req == REQ_EXPORT_URIS) {
                writeUri(uri, urisText().getBytes(StandardCharsets.UTF_8));
                toast(Lang.t(294));
            } else if (req == REQ_EXPORT_QR) {
                final String text = qrText;
                Dialogs.askPassword(this, Lang.t(295), pw -> {
                    if (!PasswordOk(pw)) { toast(Lang.t(296)); return; }
                    try {
                        Bitmap b = QrBitmap.render(text, 900);
                        ByteArrayOutputStream bos = new ByteArrayOutputStream();
                        b.compress(Bitmap.CompressFormat.PNG, 100, bos);
                        writeUri(uri, bos.toByteArray());
                        toast(Lang.t(297));
                    } catch (Exception e) {
                        toast(Lang.t(221) + e.getMessage());
                    }
                });
            } else if (req == REQ_IMPORT_FILE) {
                importFile(uri);
            }
        } catch (Exception e) {
            toast(Lang.t(298) + e.getMessage());
        }
    }

    private boolean PasswordOk(char[] pw) {
        try {
            VaultDoc d = app.store.open(pw);
            return d != null;
        } catch (Exception e) {
            return false;
        }
    }

    private byte[] currentEnvelope() throws Exception {
        byte[] plain = app.getSession().vaultDoc().toJsonString(false).getBytes(StandardCharsets.UTF_8);
        return Crypto.seal(app.getSession().password(), plain, Crypto.DEFAULT_ITERATIONS).toBytes();
    }

    private byte[] makeBundle() throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bos)) {
            zip.putNextEntry(new ZipEntry("vault.vbf"));
            zip.write(currentEnvelope());
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("manifest.txt"));
            zip.write(("VaultBook full backup\nattachments are encrypted independently\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (String name : app.attachments().listNames()) {
                byte[] raw = app.attachments().rawEnvelope(name);
                if (raw == null) continue;
                zip.putNextEntry(new ZipEntry("attachments/" + name));
                zip.write(raw);
                zip.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    private String urisText() {
        StringBuilder sb = new StringBuilder();
        sb.append("# VaultBook otpauth export (PLAINTEXT)\n");
        for (OtpEntry e : app.getSession().vaultDoc().visibleOtps()) {
            sb.append(Totp.toUri(e)).append('\n');
        }
        return sb.toString();
    }

    private void importFile(Uri uri) throws Exception {
        byte[] all = readUri(uri);
        String name = uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment();
        if (all.length > 4 && all[0] == 'P' && all[1] == 'K') {
            importBundle(all);
            return;
        }
        importEnvelopeBytes(all);
    }

    private void importBundle(byte[] zipBytes) throws Exception {
        final byte[][] vaultRef = new byte[1][];
        java.util.List<byte[][]> atts = new java.util.ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String n = e.getName();
                if (n.equals("vault.vbf")) vaultRef[0] = readAll(zip);
                else if (n.startsWith("attachments/") && n.endsWith(".vba")) {
                    String base = n.substring("attachments/".length());
                    if (base.contains("/") || base.contains("..")) continue;
                    atts.add(new byte[][]{base.getBytes(StandardCharsets.UTF_8), readAll(zip)});
                }
                zip.closeEntry();
            }
        }
        final byte[] vault = vaultRef[0];
        if (vault == null) throw new IllegalArgumentException(Lang.t(299));
        Dialogs.askPassword(this, Lang.t(300), pw -> {
            try {
                VaultDoc imported = VaultDoc.fromJsonString(new String(Crypto.open(pw, vault), StandardCharsets.UTF_8));
                int n = 0;
                for (byte[][] a : atts) {
                    if (app.attachments().putRaw(new String(a[0], StandardCharsets.UTF_8), a[1])) n++;
                }
                mergeImported(imported, n + Lang.t(301));
            } catch (Crypto.WrongPasswordException e) {
                toast(Lang.t(296));
            } catch (Exception e) {
                toast(Lang.t(302) + e.getMessage());
            }
        });
    }

    private void importEnvelopeBytes(byte[] envelope) throws Exception {
        if (envelope == null || envelope.length < 8) throw new IllegalArgumentException(Lang.t(303));
        Dialogs.askPassword(this, Lang.t(304), pw -> {
            try {
                VaultDoc imported = VaultDoc.fromJsonString(new String(Crypto.open(pw, envelope), StandardCharsets.UTF_8));
                mergeImported(imported, "");
            } catch (Crypto.WrongPasswordException e) {
                toast(Lang.t(296));
            } catch (Exception e) {
                toast(Lang.t(302) + e.getMessage());
            }
        });
    }

    private void mergeImported(VaultDoc imported, String extra) {
        Merger.Result r = Merger.merge(app.getSession().vaultDoc(), imported);
        VaultDoc merged = r.merged;
        merged.webdav = app.getSession().vaultDoc().webdav;
        try {
            app.store.save(app.getSession().password(), merged);
        } catch (Exception e) {
            toast(Lang.t(221) + e.getMessage());
            return;
        }
        app.getSession().unlock(merged, app.getSession().password());
        app.requestReSync(3000);
        Dialogs.info(this, Lang.t(305), r.summary() + (extra.isEmpty() ? "" : Lang.t(306) + extra));
        stats.setText(merged.accountCount() + Lang.t(270) + merged.otpCount() + Lang.t(307));
        rebuildPicker();
    }

    private byte[] readUri(Uri uri) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException(Lang.t(308));
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        }
    }

    private void writeUri(Uri uri, byte[] data) throws Exception {
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) throw new IOException(Lang.t(309));
            out.write(data);
            out.flush();
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    private String qrText;

    private void showQr(OtpEntry e) {
        qrText = Totp.toUri(e);
        Bitmap b = QrBitmap.render(qrText, 640);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(b);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout wrap = Ui.column(this);
        int p = Ui.dp(this, 20);
        wrap.setPadding(p, Ui.dp(this, 8), p, Ui.dp(this, 8));
        TextView t = Ui.text(this, e.displayTitle(), 17, Ui.text(this), true);
        t.setGravity(android.view.Gravity.CENTER);
        wrap.addView(t);
        wrap.addView(Ui.space(this, 10));
        wrap.addView(iv, Ui.matchWrap());
        TextView uriText = Ui.caption(this, qrText);
        uriText.setTextIsSelectable(true);
        uriText.setPadding(0, Ui.dp(this, 10), 0, 0);
        wrap.addView(uriText);
        TextView save = Ui.ghostButton(this, Lang.t(310));
        LinearLayout.LayoutParams slp = Ui.match(Ui.dp(this, 48));
        slp.topMargin = Ui.dp(this, 10);
        save.setLayoutParams(slp);
        save.setOnClickListener(v -> startActivityForResult(
                intentCreate("otpauth-" + stamp() + ".png", "image/png"), REQ_EXPORT_QR));
        wrap.addView(save);
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(this).setView(wrap)
                .setPositiveButton(Lang.t(189), null).create();
        d.show();
        Dialogs.paint(d, false);
    }
}
