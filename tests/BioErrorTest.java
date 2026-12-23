package com.vaultbook.app.core;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.IvParameterSpec;

/**
 * Regression test for the Honor Magic V2 report:
 * "启用失败：IllegalBlockSizeException".
 *
 * What is verified:
 *  1. IllegalBlockSizeException is the class a crypto provider raises when a
 *     block operation is aborted / not block-aligned — the same class an OEM
 *     keystore surfaces when doFinal() is attempted on a cipher that was never
 *     authorized by biometric authentication (the 1.0.0 enroll() bug).
 *  2. Truncated GCM data raises AEADBadTagException on the standard provider,
 *     which must also be mapped to re-enroll guidance rather than leaking the
 *     raw class name.
 *  3. BioErrors.describe() never returns an empty message.
 *
 * Note: this runs on a plain JVM, so a real unauthenticated keystore cipher
 * cannot be constructed here. The mapping and exception identity are what can
 * be validated off-device; the CryptoObject flow itself needs a biometric
 * device (tested by Joe on the Honor).
 */
public class BioErrorTest {
    private static int passed = 0;

    public static void main(String[] args) throws Exception {
        blockAbortedOperationRaisesIllegalBlockSize();
        truncatedGcmRaisesBadTag();
        messagesAreMapped();
        System.out.println("BioErrorTest: " + passed + " PASSED");
    }

    private static void blockAbortedOperationRaisesIllegalBlockSize() throws Exception {
        SecretKey key = KeyGenerator.getInstance("AES").generateKey();
        Cipher c = Cipher.getInstance("AES/CBC/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new IvParameterSpec(new byte[16]));
        Exception captured = null;
        try {
            // 10 bytes with NoPadding and no buffering: not block-aligned.
            c.doFinal(new byte[10]);
        } catch (Exception e) {
            captured = e;
        }
        if (captured == null) throw new AssertionError("expected a failure");
        if (!"IllegalBlockSizeException".equals(captured.getClass().getSimpleName()))
            throw new AssertionError("expected IllegalBlockSizeException, got " + captured.getClass().getName());
        if (!BioErrors.describe(captured).contains("重新启用"))
            throw new AssertionError("IllegalBlockSizeException must map to re-enroll guidance");
        passed++;
    }

    private static void truncatedGcmRaisesBadTag() throws Exception {
        SecretKey key = KeyGenerator.getInstance("AES").generateKey();
        Cipher enc = Cipher.getInstance("AES/GCM/NoPadding");
        enc.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = enc.getIV();
        byte[] ct = enc.doFinal("0123456789".getBytes("UTF-8"));

        Cipher dec = Cipher.getInstance("AES/GCM/NoPadding");
        dec.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
        byte[] truncated = new byte[ct.length - 5];
        System.arraycopy(ct, 0, truncated, 0, truncated.length);
        Exception captured = null;
        try {
            dec.doFinal(truncated);
        } catch (Exception e) {
            captured = e;
        }
        if (captured == null) throw new AssertionError("expected a failure");
        if (!"AEADBadTagException".equals(captured.getClass().getSimpleName()))
            throw new AssertionError("expected AEADBadTagException, got " + captured.getClass().getName());
        if (!BioErrors.describe(captured).contains("重新启用"))
            throw new AssertionError("AEADBadTagException must map to re-enroll guidance");
        passed++;
    }

    private static void messagesAreMapped() {
        expect(new java.security.InvalidKeyException(), "密钥不可用");
        expect(new java.security.UnrecoverableKeyException(), "重新启用");
        if (BioErrors.describe(null).isEmpty()) throw new AssertionError("null must not yield empty text");
        passed++;
    }

    private static void expect(Exception e, String fragment) {
        String msg = BioErrors.describe(e);
        if (!msg.contains(fragment))
            throw new AssertionError(e.getClass().getSimpleName() + " -> " + msg + " (missing " + fragment + ")");
    }
}
