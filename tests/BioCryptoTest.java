package com.vaultbook.app.core;

import java.security.Key;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.GCMParameterSpec;

/**
 * JVM-side unit test for AES-GCM "random IV" encryption round-trip.
 * Mirrors Bio.enroll() / Bio.decrypt() crypto primitives, minus Keystore dependency.
 * Verifies:
 *  - c.getIV() returns a 12-byte IV after init(ENCRYPT_MODE, key)
 *  - doFinal(plaintext) + doFinal(iv, ct) round-trip equals original
 *  - 12-byte GCMParameterSpec works for decryption
 *  - empty password (0 bytes) round-trip works
 */
public class BioCryptoTest {
    private static int passed = 0;

    public static void main(String[] args) throws Exception {
        roundTrip("abc");
        roundTrip("");
        roundTrip("a-very-long-password-that-is-not-a-multiple-of-16-bytes");
        roundTrip("0123456789abcdef");
        roundTrip("0123456789abcdef0123456789abcdef");
        System.out.println("BioCryptoTest: " + passed + " PASSED");
    }

    private static void roundTrip(String pw) throws Exception {
        SecretKey key = KeyGenerator.getInstance("AES").generateKey();
        Cipher enc = Cipher.getInstance("AES/GCM/NoPadding");
        enc.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = enc.getIV();
        if (iv == null || iv.length != 12) throw new AssertionError("expected 12-byte IV, got " + (iv == null ? "null" : iv.length));
        byte[] pt = pw.getBytes("UTF-8");
        byte[] ct = enc.doFinal(pt);

        Cipher dec = Cipher.getInstance("AES/GCM/NoPadding");
        dec.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
        byte[] out = dec.doFinal(ct);
        if (!new String(out, "UTF-8").equals(pw))
            throw new AssertionError("round-trip mismatch for len " + pw.length());
        passed++;
    }
}
