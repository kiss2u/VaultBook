package com.vaultbook.app.ui;

import android.hardware.biometrics.BiometricPrompt;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.BiConsumer;

import javax.crypto.Cipher;

/** Decrypts the stored payload with the now-authorized CryptoObject cipher. */
public final class BioDecryptCallback extends BiometricPrompt.AuthenticationCallback {
    private final byte[] ct;
    private final BiConsumer<char[], String> cb;

    public BioDecryptCallback(byte[] ct, BiConsumer<char[], String> cb) {
        this.ct = ct;
        this.cb = cb;
    }

    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
        char[] pw = null;
        try {
            Cipher c = result.getCryptoObject().getCipher();
            byte[] pt = c.doFinal(ct);
            pw = new String(pt, StandardCharsets.UTF_8).toCharArray();
            Arrays.fill(pt, (byte) 0);
            cb.accept(pw, null);
        } catch (Exception e) {
            cb.accept(null, Bio.describe(e));
        }
    }

    @Override public void onAuthenticationError(int code, CharSequence msg) {
        cb.accept(null, String.valueOf(msg));
    }

    @Override public void onAuthenticationFailed() { /* transient: stay on prompt */ }
}
