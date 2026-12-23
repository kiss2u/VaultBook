package com.vaultbook.app.ui;

import android.hardware.biometrics.BiometricPrompt;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.util.function.BiConsumer;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;

/** Top-level biometric authentication callback (kept out of an anonymous class for d8). */
public final class BioAuthCallback extends BiometricPrompt.AuthenticationCallback {
    private final String packed;
    private final BiConsumer<char[], String> cb;

    public BioAuthCallback(String packed, BiConsumer<char[], String> cb) {
        this.packed = packed;
        this.cb = cb;
    }

    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            if (result.getCryptoObject() != null && result.getCryptoObject().getCipher() != null) {
                c = result.getCryptoObject().getCipher();
            }
            String[] parts = packed.split(":");
            byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
            if (result.getCryptoObject() == null || result.getCryptoObject().getCipher() == null) {
                c.init(Cipher.DECRYPT_MODE, Bio.keystoreKey(), new GCMParameterSpec(128, iv));
            }
            byte[] pt = c.doFinal(Base64.decode(parts[1], Base64.NO_WRAP));
            cb.accept(new String(pt, StandardCharsets.UTF_8).toCharArray(), null);
        } catch (Exception e) {
            cb.accept(null, Bio.describe(e));
        }
    }

    @Override public void onAuthenticationError(int code, CharSequence msg) {
        cb.accept(null, String.valueOf(msg));
    }
}
