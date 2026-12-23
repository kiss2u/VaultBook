package com.vaultbook.app.ui;

import android.app.Activity;
import com.vaultbook.app.core.Lang;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.UnrecoverableKeyException;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Optional second factor: the vault password is wrapped with an AES-256-GCM
 * AndroidKeyStore key that requires device authentication for every use.
 *
 * Why CryptoObject
 *   The key is generated with setUserAuthenticationRequired(true) and
 *   timeout = 0 (every use needs a fresh authentication).  A keystore cipher
 *   for such a key must be initialized first, handed to BiometricPrompt as a
 *   CryptoObject, and only *after* onAuthenticationSucceeded may doFinal()
 *   run.  Doing doFinal() directly on an unauthorized cipher is rejected by
 *   the keystore: AOSP raises UserNotAuthenticatedException, and some OEM
 *   keystores (Huawei/Honor among them) surface the aborted GCM operation as
 *   javax.crypto.IllegalBlockSizeException.  That was the 1.0.0 bug: enroll()
 *   called init()/doFinal() with no biometric authentication at all.
 *
 * Framework constraints honoured here
 *   - "Only Strong biometrics supported with crypto": a CryptoObject flow may
 *     only allow BIOMETRIC_STRONG (never WEAK, never DEVICE_CREDENTIAL).
 *   - "Can't have both negative button behavior and device credential
 *     enabled": because DEVICE_CREDENTIAL is excluded above, the negative
 *     button (Lang.t(233)) is legal and used as the cancel path.
 *
 * Storage format: "base64(iv):base64(ciphertext)" in SharedPreferences.
 */
public final class Bio {
    private static final String KEY_ALIAS = "vaultbook_bio_wrap_v1";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final int GCM_IV_BITS = 128;

    private Bio() {}

    /** True when a Class-3 (strong) biometric authenticator is enrolled. */
    public static boolean supported(Context c) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            BiometricManager bm = c.getSystemService(BiometricManager.class);
            if (bm == null) return false;
            return bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    == BiometricManager.BIOMETRIC_SUCCESS;
        }
        PackageManager pm = c.getPackageManager();
        KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        return pm != null && km != null && km.isDeviceSecure()
                && pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT);
    }

    /** Returns true when a wrapped password exists and its keystore key is intact. */
    public static boolean hasWrapped(Context c, com.vaultbook.app.io.Prefs prefs) {
        String w = prefs.getString("bio_wrapped", "");
        if (w.isEmpty()) return false;
        try {
            KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
            ks.load(null);
            if (!ks.containsAlias(KEY_ALIAS)) {
                prefs.putString("bio_wrapped", "");
                prefs.setBiometricUnlock(false);
                return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static void forget(com.vaultbook.app.io.Prefs prefs) {
        prefs.putString("bio_wrapped", "");
        prefs.setBiometricUnlock(false);
        try {
            KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
            ks.load(null);
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS);
        } catch (Exception ignored) { }
    }

    static SecretKey keystoreKey() throws Exception { return key(); }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            try {
                return (SecretKey) ks.getKey(KEY_ALIAS, null);
            } catch (UnrecoverableKeyException ignored) {
                // Permanently invalidated after a biometric/credential change:
                // drop the dead entry and mint a fresh key for the new enrol.
                ks.deleteEntry(KEY_ALIAS);
            }
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        KeyGenParameterSpec.Builder b = new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setKeySize(256);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // timeout 0 == authorize each use individually (needs CryptoObject).
            b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG);
        } else {
            b.setInvalidatedByBiometricEnrollment(true);
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                // API 26-27 have no BiometricPrompt+CryptoObject.  A short
                // validity window lets the key work right after the
                // KeyguardManager credential confirmation in fallback().
                // Without this the key demands per-use authorization and
                // doFinal() fails exactly like the reported bug.
                b.setUserAuthenticationValidityDurationSeconds(60);
            }
        }
        kg.init(b.build());
        return kg.generateKey();
    }

    /** Enroll: init the cipher, authenticate via CryptoObject, then wrap. */
    public static void enroll(final Activity a, final char[] password,
                              final Runnable onDone,
                              final java.util.function.Consumer<String> onError) {
        final com.vaultbook.app.io.Prefs prefs = new com.vaultbook.app.io.Prefs(a);
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                SecretKey k = key();
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.ENCRYPT_MODE, k);          // legal; doFinal needs auth
                byte[] iv = c.getIV();
                if (iv == null || iv.length == 0) {
                    fail(onError, Lang.t(234));
                    return;
                }
                prompt(a, Lang.t(235), Lang.t(236), c,
                        new BioEnrollCallback(password, iv,
                                packed -> {
                                    prefs.putString("bio_wrapped", packed);
                                    prefs.setBiometricUnlock(true);
                                }, onDone, onError));
            } catch (Exception e) {
                fail(onError, describe(e));
            }
        });
    }

    /** Unlock: init the cipher with the stored IV, authenticate, then decrypt. */
    public static void decrypt(final Activity a, final java.util.function.BiConsumer<char[], String> cb) {
        final com.vaultbook.app.io.Prefs prefs = new com.vaultbook.app.io.Prefs(a);
        String packed = prefs.getString("bio_wrapped", "");
        if (packed.isEmpty()) { cb.accept(null, Lang.t(237)); return; }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            fallback(a, packed, cb);
            return;
        }
        byte[] iv;
        byte[] ct;
        try {
            String[] parts = splitPacked(packed);
            iv = Base64.decode(parts[0], Base64.NO_WRAP);
            ct = Base64.decode(parts[1], Base64.NO_WRAP);
        } catch (Exception e) {
            prefs.putString("bio_wrapped", "");
            cb.accept(null, Lang.t(238));
            return;
        }
        try {
            SecretKey k = key();
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            try {
                c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(GCM_IV_BITS, iv));
            } catch (android.security.keystore.KeyPermanentlyInvalidatedException e) {
                // Biometric set changed: the wrap can never be opened again.
                forget(prefs);
                cb.accept(null, Lang.t(239));
                return;
            }
            prompt(a, Lang.t(240), Lang.t(241), c,
                    new BioDecryptCallback(ct, cb));
        } catch (Exception e) {
            cb.accept(null, describe(e));
        }
    }

    /** Builds a strong-biometric-only prompt with the cipher bound as CryptoObject. */
    private static void prompt(Activity a, String title, String subtitle, Cipher cipher,
                               BiometricPrompt.AuthenticationCallback callback) {
        BiometricPrompt.Builder b = new BiometricPrompt.Builder(a)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButton(Lang.t(233), a.getMainExecutor(), (d, w) -> { });
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // CryptoObject => strong biometrics only; device credential is illegal here.
            b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG);
        }
        b.build().authenticate(new BiometricPrompt.CryptoObject(cipher),
                new CancellationSignal(), a.getMainExecutor(), callback);
    }

    private static void fail(java.util.function.Consumer<String> onError, String msg) {
        if (onError != null) onError.accept(msg);
    }

    /** API 26-27 path: device-credential confirmation, then unwrap without auth. */
    private static void fallback(Activity a, String packed, java.util.function.BiConsumer<char[], String> cb) {
        KeyguardManager km = (KeyguardManager) a.getSystemService(Context.KEYGUARD_SERVICE);
        if (km == null || !km.isDeviceSecure()) { cb.accept(null, Lang.t(242)); return; }
        android.content.Intent i = km.createConfirmDeviceCredentialIntent(Lang.t(240), Lang.t(243));
        if (i == null) { cb.accept(null, Lang.t(244)); return; }
        pendingFallback = new Object[]{packed, cb};
        pendingActivity = a;
        a.startActivityForResult(i, 4001);
    }

    public static Object[] pendingFallback;
    public static Activity pendingActivity;

    public static void completeFallback(int resultCode) {
        Object[] p = pendingFallback;
        pendingFallback = null;
        if (p == null) return;
        @SuppressWarnings("unchecked")
        java.util.function.BiConsumer<char[], String> cb =
                (java.util.function.BiConsumer<char[], String>) p[1];
        if (resultCode != Activity.RESULT_OK) { cb.accept(null, Lang.t(245)); return; }
        try {
            String[] parts = splitPacked((String) p[0]);
            byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, keystoreKey(), new GCMParameterSpec(GCM_IV_BITS, iv));
            byte[] pt = c.doFinal(Base64.decode(parts[1], Base64.NO_WRAP));
            cb.accept(new String(pt, StandardCharsets.UTF_8).toCharArray(), null);
        } catch (Exception e) {
            cb.accept(null, describe(e));
        }
    }

    private static String[] splitPacked(String packed) {
        int i = packed.indexOf(':');
        if (i < 0) throw new IllegalStateException("bad packed format");
        return new String[]{packed.substring(0, i), packed.substring(i + 1)};
    }

    public static String describe(Exception e) {
        return com.vaultbook.app.core.BioErrors.describe(e);
    }
}
