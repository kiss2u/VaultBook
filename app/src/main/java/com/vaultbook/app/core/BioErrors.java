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
        if (e == null) return "未知错误";
        Throwable cause = e.getCause();
        String cn = simpleName(e);
        String cc = cause == null ? "" : simpleName(cause);
        if ("IllegalBlockSizeException".equals(cn) || "IllegalBlockSizeException".equals(cc)) {
            return "密钥未获授权，请重新启用生物识别解锁";
        }
        if ("UserNotAuthenticatedException".equals(cn)
                || "KeyPermanentlyInvalidatedException".equals(cn)
                || "UnrecoverableKeyException".equals(cn)
                || "UserNotAuthenticatedException".equals(cc)
                || "KeyPermanentlyInvalidatedException".equals(cc)) {
            return "生物识别信息已变更，请重新启用";
        }
        if ("AEADBadTagException".equals(cn) || "AEADBadTagException".equals(cc)) {
            return "解密失败，请重新启用生物识别";
        }
        if ("InvalidKeyException".equals(cn) && cause == null) {
            return "密钥不可用，请重新启用生物识别解锁";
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
