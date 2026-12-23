package com.vaultbook.app.core;

import java.util.LinkedHashMap;
import java.util.Map;

public class WebDavConfig {
    public String url = "";
    public String username = "";
    public String password = "";
    public String remotePath = "vaultbook/vault.vbf";
    public boolean syncOnOpen = false;
    public boolean wifiOnly = false;
    public long lastSyncAt = 0;
    public String remoteEtag = "";
    public boolean enabled = false;

    public boolean configured() { return !url.trim().isEmpty() && !remotePath.trim().isEmpty(); }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("url", url);
        m.put("username", username);
        m.put("password", password);
        m.put("remotePath", remotePath);
        m.put("syncOnOpen", syncOnOpen);
        m.put("wifiOnly", wifiOnly);
        m.put("lastSyncAt", lastSyncAt);
        m.put("remoteEtag", remoteEtag);
        m.put("enabled", enabled);
        return m;
    }

    public static WebDavConfig fromJson(Map<String, Object> m) {
        WebDavConfig c = new WebDavConfig();
        c.url = Json.str(m, "url", "");
        c.username = Json.str(m, "username", "");
        c.password = Json.str(m, "password", "");
        c.remotePath = Json.str(m, "remotePath", "vaultbook/vault.vbf");
        c.syncOnOpen = Json.bool(m, "syncOnOpen", false);
        c.wifiOnly = Json.bool(m, "wifiOnly", false);
        c.lastSyncAt = Json.lng(m, "lastSyncAt", 0);
        c.remoteEtag = Json.str(m, "remoteEtag", "");
        c.enabled = Json.bool(m, "enabled", false);
        return c;
    }
}
