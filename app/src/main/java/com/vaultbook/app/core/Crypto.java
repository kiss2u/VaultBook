package com.vaultbook.app.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Password-based vault encryption: PBKDF2-HMAC-SHA256 -> AES-256-GCM.
 * The envelope is authenticated (AAD = header fields), so tampering is detectable.
 */
public final class Crypto {
    private Crypto() {}

    public static final String MAGIC = "VBF1";
    public static final int DEFAULT_ITERATIONS = 100_000;
    public static final int SALT_LEN = 16;
    public static final int IV_LEN = 12;
    public static final int TAG_BITS = 128;
    private static final String SCHEME = "PBKDF2-HMAC-SHA256/AES-256-GCM";

    public static final class Envelope {
        public final byte[] salt;
        public final int iterations;
        public final byte[] iv;
        public final byte[] ciphertext;
        public final byte[] header;
        public final long createdAt;

        Envelope(byte[] salt, int iterations, byte[] iv, byte[] ciphertext, byte[] header, long createdAt) {
            this.salt = salt; this.iterations = iterations; this.iv = iv;
            this.ciphertext = ciphertext; this.header = header; this.createdAt = createdAt;
        }

        public byte[] toBytes() {
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                out.write(header); // magic(4) + version(1) + iterations(4) + salt(16) + iv(12) + createdAt(8)
                out.write(ciphertext);
                return out.toByteArray();
            } catch (Exception e) { throw new IllegalStateException(e); }
        }
    }

    public static Envelope seal(char[] password, byte[] plaintext, int iterations) throws Exception {
        SecureRandom rnd = new SecureRandom();
        byte[] salt = new byte[SALT_LEN];
        byte[] iv = new byte[IV_LEN];
        rnd.nextBytes(salt);
        rnd.nextBytes(iv);
        long createdAt = System.currentTimeMillis();
        byte[] header = header(salt, iterations, iv, createdAt);
        SecretKeySpec key = derive(password, salt, iterations);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        c.updateAAD(header);
        byte[] ct = c.doFinal(plaintext);
        Arrays.fill(key.getEncoded(), (byte) 0);
        return new Envelope(salt, iterations, iv, ct, header, createdAt);
    }

    public static byte[] open(char[] password, byte[] envelope) throws Exception {
        if (envelope == null || envelope.length < 33) throw new IllegalArgumentException("文件太短");
        if (!new String(envelope, 0, 4, StandardCharsets.US_ASCII).equals(MAGIC))
            throw new IllegalArgumentException("不是 VaultBook 加密文件");
        int version = envelope[4] & 0xff;
        if (version != 1) throw new IllegalArgumentException("不支持的版本: " + version);
        int iterations = readInt(envelope, 5);
        if (iterations < 10_000 || iterations > 5_000_000) throw new IllegalArgumentException("迭代次数异常");
        byte[] salt = Arrays.copyOfRange(envelope, 9, 9 + SALT_LEN);
        byte[] iv = Arrays.copyOfRange(envelope, 9 + SALT_LEN, 9 + SALT_LEN + IV_LEN);
        int ctStart = 9 + SALT_LEN + IV_LEN + 8;
        long createdAt = readLong(envelope, 9 + SALT_LEN + IV_LEN);
        byte[] header = Arrays.copyOfRange(envelope, 0, ctStart);
        byte[] ct = Arrays.copyOfRange(envelope, ctStart, envelope.length);
        SecretKeySpec key = derive(password, salt, iterations);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        c.updateAAD(header);
        byte[] pt;
        try {
            pt = c.doFinal(ct);
        } catch (javax.crypto.AEADBadTagException e) {
            Arrays.fill(key.getEncoded(), (byte) 0);
            throw new WrongPasswordException();
        }
        Arrays.fill(key.getEncoded(), (byte) 0);
        return pt;
    }

    public static long envelopeCreatedAt(byte[] envelope) {
        if (envelope == null || envelope.length < 41) return 0;
        return readLong(envelope, 9 + SALT_LEN + IV_LEN);
    }

    public static Map<String, Object> inspect(byte[] envelope) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("magic", envelope.length >= 4 ? new String(envelope, 0, 4, StandardCharsets.US_ASCII) : "");
        m.put("version", envelope.length >= 5 ? envelope[4] & 0xff : -1);
        m.put("iterations", envelope.length >= 9 ? readInt(envelope, 5) : 0);
        m.put("createdAt", envelopeCreatedAt(envelope));
        m.put("size", envelope.length);
        return m;
    }

    public static final class WrongPasswordException extends Exception {
        public WrongPasswordException() { super("密码错误或文件已损坏"); }
    }

    private static SecretKeySpec derive(char[] password, byte[] salt, int iterations) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
        try {
            SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] key = f.generateSecret(spec).getEncoded();
            return new SecretKeySpec(key, "AES");
        } finally {
            spec.clearPassword();
        }
    }

    private static byte[] header(byte[] salt, int iterations, byte[] iv, long createdAt) {
        byte[] h = new byte[9 + SALT_LEN + IV_LEN + 8];
        byte[] magic = MAGIC.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(magic, 0, h, 0, 4);
        h[4] = 1;
        writeInt(h, 5, iterations);
        System.arraycopy(salt, 0, h, 9, SALT_LEN);
        System.arraycopy(iv, 0, h, 9 + SALT_LEN, IV_LEN);
        writeLong(h, 9 + SALT_LEN + IV_LEN, createdAt);
        return h;
    }

    public static void writeInt(byte[] b, int off, int v) {
        b[off] = (byte) (v >>> 24); b[off + 1] = (byte) (v >>> 16);
        b[off + 2] = (byte) (v >>> 8); b[off + 3] = (byte) v;
    }

    public static int readInt(byte[] b, int off) {
        return ((b[off] & 0xff) << 24) | ((b[off + 1] & 0xff) << 16)
                | ((b[off + 2] & 0xff) << 8) | (b[off + 3] & 0xff);
    }

    static void writeLong(byte[] b, int off, long v) {
        for (int i = 0; i < 8; i++) b[off + i] = (byte) (v >>> (56 - 8 * i));
    }

    static long readLong(byte[] b, int off) {
        long v = 0;
        for (int i = 0; i < 8; i++) v = (v << 8) | (b[off + i] & 0xff);
        return v;
    }

    public static String schemeName() { return SCHEME; }
}
