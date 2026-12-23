package com.vaultbook.app.io;

import android.content.Context;
import com.vaultbook.app.core.Lang;
import android.content.SharedPreferences;

import com.vaultbook.app.core.Crypto;
import com.vaultbook.app.core.VaultDoc;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Local encrypted vault file backed by app-private storage. */
public final class Store {
    private final File dir;
    private final SharedPreferences prefs;

    public Store(Context ctx) {
        this.dir = ctx.getFilesDir();
        this.prefs = ctx.getSharedPreferences("vaultbook", Context.MODE_PRIVATE);
    }

    public File vaultFile() { return new File(dir, "vault.vbf"); }
    public File backupFile() { return new File(dir, "vault.backup.vbf"); }

    public boolean vaultExists() { return vaultFile().exists(); }

    public byte[] readEnvelope() {
        try {
            File f = vaultFile();
            if (!f.exists()) return null;
            byte[] b = new byte[(int) f.length()];
            try (FileInputStream in = new FileInputStream(f)) {
                int off = 0;
                while (off < b.length) {
                    int n = in.read(b, off, b.length - off);
                    if (n < 0) break;
                    off += n;
                }
                if (off < b.length) b = Arrays.copyOf(b, off);
            }
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    public void writeEnvelope(byte[] bytes) throws Exception {
        File tmp = new File(dir, "vault.tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(bytes);
            out.getFD().sync();
        }
        File target = vaultFile();
        if (target.exists()) {
            File bak = backupFile();
            if (bak.exists()) bak.delete();
            if (!target.renameTo(bak)) {
                byte[] old = readEnvelopeFile(target);
                if (old != null) writeRaw(backupFile(), old);
                target.delete();
            }
        }
        if (!tmp.renameTo(target)) {
            writeRaw(target, readRaw(tmp));
            tmp.delete();
        }
    }

    public void restoreBackup() throws Exception {
        File bak = backupFile();
        if (!bak.exists()) throw new IllegalStateException(Lang.t(32));
        byte[] b = readRaw(bak);
        File tmp = new File(dir, "vault.restore.tmp");
        writeRaw(tmp, b);
        File target = vaultFile();
        if (target.exists()) target.delete();
        if (!tmp.renameTo(target)) throw new IllegalStateException(Lang.t(33));
    }

    public VaultDoc open(char[] password) throws Exception {
        byte[] env = readEnvelope();
        if (env == null) throw new IllegalStateException(Lang.t(34));
        byte[] plain = Crypto.open(password, env);
        return VaultDoc.fromJsonString(new String(plain, StandardCharsets.UTF_8));
    }

    public void save(char[] password, VaultDoc doc) throws Exception {
        byte[] plain = doc.toJsonString(false).getBytes(StandardCharsets.UTF_8);
        Crypto.Envelope env = Crypto.seal(password, plain, Crypto.DEFAULT_ITERATIONS);
        writeEnvelope(env.toBytes());
        prefs.edit().putLong("lastSaveAt", System.currentTimeMillis()).apply();
    }

    private static byte[] readEnvelopeFile(File f) {
        try {
            byte[] b = new byte[(int) f.length()];
            try (FileInputStream in = new FileInputStream(f)) {
                int off = 0;
                while (off < b.length) {
                    int n = in.read(b, off, b.length - off);
                    if (n < 0) break;
                    off += n;
                }
                return off < b.length ? Arrays.copyOf(b, off) : b;
            }
        } catch (Exception e) { return null; }
    }

    private static byte[] readRaw(File f) throws Exception {
        byte[] b = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int off = 0;
            while (off < b.length) {
                int n = in.read(b, off, b.length - off);
                if (n < 0) break;
                off += n;
            }
            return off < b.length ? Arrays.copyOf(b, off) : b;
        }
    }

    private static void writeRaw(File f, byte[] data) throws Exception {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(data);
            out.getFD().sync();
        }
    }

    public void wipe() {
        vaultFile().delete();
        backupFile().delete();
        new File(dir, "vault.tmp").delete();
        new File(dir, "vault.restore.tmp").delete();
        prefs.edit().clear().apply();
    }

    public long lastSaveAt() { return prefs.getLong("lastSaveAt", 0); }
}
