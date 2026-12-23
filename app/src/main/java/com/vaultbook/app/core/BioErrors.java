package com.vaultbook.app.core;

/**
 * Maps biometric/keystore failures to user-facing Chinese messages.
 *
 * Kept free of Android imports so the mapping is unit-testable on the JVM.
 *
 * Why IllegalBlockSizeException matters: a keystore key created with
 * setUserAuthenticationRequired(true) (per-use authorization) may only run
 * doFinal() after a successful biometric authentication.  If doFinal() is
 * attempted on an unauthorized cipher, AOSP raises UserNotAuthenticatedException,
 * while some OEM keystores (Honor/Huawei included) abort the GCM operation and
 * surface it as javax.crypto.IllegalBlockSizeException instead.  A truncated
 * or aborted GCM ciphertext produces the same exception class on the JVM.
 */
public final class BioErrors {
    private BioErrors() {}

    public static String describe(Throwable e) {
        if (e == null) return Lang.t(3);
        Throwable cause = e.getCause();
        String cn = simpleName(e);
        String cc = cause == null ? "" : simpleName(cause);
        if ("IllegalBlockSizeException".equals(cn) || "IllegalBlockSizeException".equals(cc)) {
            return Lang.t(4);
        }
        if ("UserNotAuthenticatedException".equals(cn)
                || "KeyPermanentlyInvalidatedException".equals(cn)
                || "UnrecoverableKeyException".equals(cn)
                || "UserNotAuthenticatedException".equals(cc)
                || "KeyPermanentlyInvalidatedException".equals(cc)) {
            return Lang.t(5);
        }
        if ("AEADBadTagException".equals(cn) || "AEADBadTagException".equals(cc)) {
            return Lang.t(6);
        }
        if ("InvalidKeyException".equals(cn) && cause == null) {
            return Lang.t(7);
        }
        String msg = e.getMessage();
        if (msg != null && !msg.isEmpty()) return cn + ": " + msg;
        return cn;
    }

    private static String simpleName(Throwable t) {
        String n = t.getClass().getName();
        int i = n.lastIndexOf('.');
        return i < 0 ? n : n.substring(i + 1);
    }
}
