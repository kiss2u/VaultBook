package com.vaultbook.app.io;

import android.content.Context;
import com.vaultbook.app.core.Lang;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import com.vaultbook.app.core.Crypto;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Encrypted attachment store for photos (ID cards, backup sheets, printed recovery codes).
 * Files live in app-private storage, encrypted with a random key wrapped by the vault
 * password, so they never appear in the gallery and stay unreadable without unlock.
 */
public final class Attachments {
    private final Context ctx;
    private final File dir;

    public Attachments(Context ctx) {
        this.ctx = ctx;
        this.dir = new File(ctx.getFilesDir(), "attachments");
        if (!dir.exists()) dir.mkdirs();
    }

    /** Attachment envelope header: magic "VBA1" + salt(16) + iv(12) + iterations(4). */
    private static final String MAGIC = "VBA1";

    public String saveFromUri(Uri uri, char[] password, String kind) throws Exception {
        Bitmap bmp = decodeSampled(uri, 1600);
        if (bmp == null) throw new IllegalArgumentException(Lang.t(26));
        return saveBitmap(bmp, password, kind);
    }

    public String saveBitmap(Bitmap bmp, char[] password, String kind) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        int max = 1400;
        Bitmap scaled = bmp;
        if (bmp.getWidth() > max || bmp.getHeight() > max) {
            float f = Math.min((float) max / bmp.getWidth(), (float) max / bmp.getHeight());
            scaled = Bitmap.createScaledBitmap(bmp, Math.round(bmp.getWidth() * f), Math.round(bmp.getHeight() * f), true);
        }
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, bos);
        String name = System.currentTimeMillis() + "-" + Integer.toHexString(new SecureRandom().nextInt()) + ".vba";
        File f = new File(dir, name);
        byte[] env = seal(password, bos.toByteArray());
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(env);
            out.getFD().sync();
        }
        return name;
    }

    public Bitmap load(String name, char[] password) {
        try {
            File f = new File(dir, name);
            if (!f.exists()) return null;
            byte[] env = readAll(f);
            byte[] plain = open(password, env);
            return BitmapFactory.decodeByteArray(plain, 0, plain.length);
        } catch (Exception e) {
            return null;
        }
    }

    public boolean exists(String name) { return new File(dir, name).exists(); }

    public void delete(String name) {
        if (name == null) return;
        new File(dir, name).delete();
    }

    public void deleteAll() {
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) f.delete();
    }

    /** All attachment names currently stored (encrypted envelopes on disk). */
    public java.util.List<String> listNames() {
        java.util.List<String> out = new java.util.ArrayList<>();
        File[] files = dir.listFiles();
        if (files != null) {
            java.util.Arrays.sort(files);
            for (File f : files) if (f.isFile() && f.getName().endsWith(".vba")) out.add(f.getName());
        }
        return out;
    }

    /** Raw encrypted envelope bytes (still encrypted) — used for the full backup zip. */
    public byte[] rawEnvelope(String name) throws Exception {
        File f = new File(dir, name);
        if (!f.exists()) return null;
        return readAll(f);
    }

    /** Restores an encrypted envelope taken from a backup zip. The name is sanitised. */
    public boolean putRaw(String name, byte[] envelope) throws Exception {
        if (name == null || envelope == null) return false;
        String base = new File(name).getName();
        if (base.isEmpty() || !base.endsWith(".vba")) return false;
        try (FileOutputStream out = new FileOutputStream(new File(dir, base))) {
            out.write(envelope);
            out.getFD().sync();
        }
        return true;
    }

    public long totalBytes() {
        long sum = 0;
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) sum += f.length();
        return sum;
    }

    private static byte[] seal(char[] password, byte[] plain) throws Exception {
        SecureRandom rnd = new SecureRandom();
        byte[] salt = new byte[16];
        byte[] iv = new byte[12];
        rnd.nextBytes(salt);
        rnd.nextBytes(iv);
        int iterations = 40_000; // attachments are small; keep unlock fast
        byte[] header = new byte[4 + 16 + 12 + 4];
        System.arraycopy(MAGIC.getBytes(StandardCharsets.US_ASCII), 0, header, 0, 4);
        for (int i = 0; i < 16; i++) header[4 + i] = salt[i];
        for (int i = 0; i < 12; i++) header[20 + i] = iv[i];
        Crypto.writeInt(header, 32, iterations);

        javax.crypto.spec.PBEKeySpec spec = new javax.crypto.spec.PBEKeySpec(password, salt, iterations, 256);
        javax.crypto.SecretKeyFactory kf = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        byte[] key = kf.generateSecret(spec).getEncoded();
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, iv));
        c.updateAAD(header);
        byte[] ct = c.doFinal(plain);
        Arrays.fill(key, (byte) 0);
        byte[] out = new byte[header.length + ct.length];
        System.arraycopy(header, 0, out, 0, header.length);
        System.arraycopy(ct, 0, out, header.length, ct.length);
        return out;
    }

    private static byte[] open(char[] password, byte[] env) throws Exception {
        if (env.length < 36) throw new IllegalArgumentException(Lang.t(27));
        byte[] salt = Arrays.copyOfRange(env, 4, 20);
        byte[] iv = Arrays.copyOfRange(env, 20, 32);
        int iterations = Crypto.readInt(env, 32);
        byte[] header = Arrays.copyOfRange(env, 0, 36);
        byte[] ct = Arrays.copyOfRange(env, 36, env.length);
        javax.crypto.spec.PBEKeySpec spec = new javax.crypto.spec.PBEKeySpec(password, salt, iterations, 256);
        javax.crypto.SecretKeyFactory kf = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        byte[] key = kf.generateSecret(spec).getEncoded();
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        c.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, iv));
        c.updateAAD(header);
        byte[] pt = c.doFinal(ct);
        Arrays.fill(key, (byte) 0);
        return pt;
    }

    private Bitmap decodeSampled(Uri uri, int maxDim) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        int sample = 1;
        while (bounds.outWidth / (sample * 2) >= maxDim && bounds.outHeight / (sample * 2) >= maxDim) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(in, null, opts);
        }
    }

    private static byte[] readAll(File f) throws Exception {
        byte[] b = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int off = 0;
            while (off < b.length) {
                int n = in.read(b, off, b.length - off);
                if (n < 0) break;
                off += n;
            }
        }
        return b;
    }
}
