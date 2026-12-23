package com.vaultbook.app.ui;

import com.vaultbook.app.core.AccountEntry;
import com.vaultbook.app.core.OtpEntry;
import com.vaultbook.app.core.VaultDoc;

import java.util.Arrays;

public final class Session {
    private android.content.Context context;
    private char[] password = new char[0];
    private VaultDoc vault = VaultDoc.empty();
    private boolean locked = true;
    public long lastInteraction = System.currentTimeMillis();

    public void attach(android.content.Context ctx) { this.context = ctx.getApplicationContext(); }

    public android.content.Context context() { return context; }

    public void unlock(VaultDoc doc, char[] pw) {
        Arrays.fill(this.password, (char) 0);
        this.password = pw.clone();
        this.vault = doc;
        this.locked = false;
        lastInteraction = System.currentTimeMillis();
    }

    public void lock(boolean wipePassword) {
        this.vault = VaultDoc.empty();
        if (wipePassword) Arrays.fill(password, (char) 0);
        this.password = new char[0];
        this.locked = true;
    }

    public boolean isLocked() { return locked; }

    public VaultDoc vaultDoc() { return vault; }

    public AccountEntry findAccount(String id) { return vault.findAccount(id); }
    public OtpEntry findOtp(String id) { return vault.findOtp(id); }

    public void touch() { lastInteraction = System.currentTimeMillis(); }
    public void invalidateLastInteraction() { lastInteraction = 0; }

    public char[] password() { return password; }
}
