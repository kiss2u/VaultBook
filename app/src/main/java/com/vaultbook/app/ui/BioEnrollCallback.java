package com.vaultbook.app.ui;

import android.hardware.biometrics.BiometricPrompt;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.Consumer;

import javax.crypto.Cipher;

/**
 * Top-level callback for {@link Bio#enroll}: after BiometricPrompt succeeds,
 * the bound keystore cipher is authorized and we perform doFinal on the
 * plaintext password, then hand the packed blob back to the caller via sink.
 */
public final class BioEnrollCallback extends BiometricPrompt.AuthenticationCallback {
    private final char[] password;
    private final byte[] iv;
    private final PackedSink sink;
    private final Runnable onDone;
    private final Consumer<String> onError;

    /** {@link PackedSink} receives the "base64(iv):base64(ct)" blob for persistence. */
    public interface PackedSink { void accept(String packed); }

    public BioEnrollCallback(char[] password, byte[] iv, PackedSink sink,
                             Runnable onDone, Consumer<String> onError) {
        this.password = password;
        this.iv = iv;
        this.sink = sink;
        this.onDone = onDone;
        this.onError = onError;
    }

    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
        try {
            Cipher c = result.getCryptoObject().getCipher();
            byte[] data = new String(password).getBytes(StandardCharsets.UTF_8);
            byte[] ct = c.doFinal(data);
            String packed = android.util.Base64.encodeToString(iv, android.util.Base64.NO_WRAP)
                    + ":" + android.util.Base64.encodeToString(ct, android.util.Base64.NO_WRAP);
            if (sink != null) sink.accept(packed);
            if (onDone != null) onDone.run();
        } catch (Exception e) {
            if (onError != null) onError.accept(Bio.describe(e));
        } finally {
            Arrays.fill(password, (char) 0);
        }
    }

    @Override public void onAuthenticationError(int code, CharSequence msg) {
        Arrays.fill(password, (char) 0);
        if (onError != null) onError.accept(String.valueOf(msg));
    }

    @Override public void onAuthenticationFailed() { /* no-op */ }
}
