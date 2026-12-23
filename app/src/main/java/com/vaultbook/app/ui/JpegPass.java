package com.vaultbook.app.ui;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/**
 * Passes JPEG bytes between activities through a temp file instead of an
 * Intent extra. A full-resolution camera JPEG (1920x1080 @ q88) routinely
 * exceeds the ~1MB Binder transaction limit, so putting it in a result
 * Intent throws TransactionTooLargeException and the result never arrives
 * (the caller sees nothing happen). A path string is a few dozen bytes and
 * always fits. All activities here run in the same app/process, so a plain
 * cache-dir path needs no FileProvider. Callers delete the temp file after
 * reading it; the file holds no vault data, only a photo.
 */
public final class JpegPass {
    private JpegPass() {}

    /** Write bytes to a uniquely-named temp file under dir; returns absolute path, or null on failure. */
    public static String save(File dir, byte[] jpeg) {
        if (dir == null || jpeg == null) return null;
        try {
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "vb-jpeg-" + System.nanoTime() + ".jpg");
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(jpeg);
            }
            return f.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }

    /** Read the bytes back; null if the file is missing or unreadable. */
    public static byte[] read(String path) {
        if (path == null) return null;
        try (FileInputStream in = new FileInputStream(new File(path));
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    /** Best-effort delete of a temp file. */
    public static void delete(String path) {
        if (path == null) return;
        try {
            new File(path).delete();
        } catch (Exception ignored) {
        }
    }
}
