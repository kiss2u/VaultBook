package com.vaultbook.app.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Merge between a local vault and a remote vault.
 * Rules: for the same id the newest version (updatedAt/tombstone) wins; ids are unioned;
 * tombstone deletions propagate. Deterministic, so both sides converge.
 */
public final class Merger {
    private Merger() {}

    public static final class Result {
        public VaultDoc merged;
        public int newFromRemote;
        public int localOnly;
        public int conflicts;
        public boolean changed;

        public String summary() {
            if (!changed) return Lang.t(13);
            StringBuilder sb = new StringBuilder();
            sb.append(Lang.t(14)).append(newFromRemote)
              .append(Lang.t(15)).append(localOnly).append(Lang.t(16));
            if (conflicts > 0) sb.append("，").append(conflicts).append(Lang.t(17));
            return sb.toString();
        }
    }

    public static Result merge(VaultDoc local, VaultDoc remote) {
        if (local == null) local = VaultDoc.empty();
        if (remote == null) remote = VaultDoc.empty();
        Result r = new Result();
        VaultDoc out = new VaultDoc();
        out.vaultId = remote.vaultId == null || remote.vaultId.isEmpty() ? local.vaultId : remote.vaultId;

        Map<String, AccountEntry> accounts = new HashMap<>();
        for (AccountEntry a : local.accounts) accounts.put(a.id, a.copy());
        Map<String, Boolean> seenRemote = new HashMap<>();
        for (AccountEntry ra : remote.accounts) {
            seenRemote.put(ra.id, Boolean.TRUE);
            AccountEntry la = accounts.get(ra.id);
            if (la == null) {
                accounts.put(ra.id, ra.copy());
                r.newFromRemote++;
            } else {
                accounts.put(ra.id, newerAccount(la, ra, r));
            }
        }
        List<AccountEntry> acc = new ArrayList<>(accounts.values());
        acc.sort(Comparator.comparingLong((AccountEntry a) -> a.createdAt).thenComparing(a -> a.id));
        out.accounts = acc;
        for (AccountEntry a : local.accounts) if (!seenRemote.containsKey(a.id)) r.localOnly++;

        Map<String, OtpEntry> otps = new HashMap<>();
        for (OtpEntry o : local.otpEntries) otps.put(o.id, OtpEntry.fromJson(o.toJson()));
        Map<String, Boolean> seenRemoteOtp = new HashMap<>();
        for (OtpEntry ro : remote.otpEntries) {
            seenRemoteOtp.put(ro.id, Boolean.TRUE);
            OtpEntry lo = otps.get(ro.id);
            if (lo == null) {
                otps.put(ro.id, OtpEntry.fromJson(ro.toJson()));
                r.newFromRemote++;
            } else {
                otps.put(ro.id, newerOtp(lo, ro, r));
            }
        }
        List<OtpEntry> otp = new ArrayList<>(otps.values());
        otp.sort(Comparator.comparingLong((OtpEntry e) -> e.createdAt).thenComparing(e -> e.id));
        out.otpEntries = otp;
        for (OtpEntry o : local.otpEntries) if (!seenRemoteOtp.containsKey(o.id)) r.localOnly++;

        out.webdav = local.webdav;

        r.changed = !dataEquals(local, out);
        r.merged = out;
        return r;
    }

    public static boolean dataEquals(VaultDoc a, VaultDoc b) {
        Map<String, Object> ma = a.toJson();
        Map<String, Object> mb = b.toJson();
        ma.remove("webdav");
        mb.remove("webdav");
        ma.remove("vaultId");
        mb.remove("vaultId");
        return Json.stringify(ma).equals(Json.stringify(mb));
    }

    private static long stampAccount(AccountEntry a) {
        return Math.max(a.deletedAt, Math.max(a.updatedAt, a.createdAt));
    }

    private static long stampOtp(OtpEntry e) {
        return Math.max(e.deletedAt, Math.max(e.updatedAt, e.createdAt));
    }

    private static AccountEntry newerAccount(AccountEntry la, AccountEntry ra, Result r) {
        long lv = stampAccount(la), rv = stampAccount(ra);
        if (lv == rv) {
            if (!Json.stringify(la.toJson()).equals(Json.stringify(ra.toJson()))) r.conflicts++;
            return la; // keep local on tie for stability
        }
        return rv > lv ? ra : la;
    }

    private static OtpEntry newerOtp(OtpEntry lo, OtpEntry ro, Result r) {
        long lv = stampOtp(lo), rv = stampOtp(ro);
        if (lv == rv) {
            if (!Json.stringify(lo.toJson()).equals(Json.stringify(ro.toJson()))) r.conflicts++;
            return lo;
        }
        return rv > lv ? ro : lo;
    }
}
