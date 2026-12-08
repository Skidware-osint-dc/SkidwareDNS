package com.skidwaredns.app.net;

import android.content.Context;

import com.skidwaredns.app.config.SkidConfig;
import com.skidwaredns.app.tunnel.XrayUriAndRouteHelper;
import com.skidwaredns.app.util.SkidEventBus;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.Locale;

/**
 * Runs official XTLS {@code xray} (packed as {@code libxray.so}, arm64-v8a) as a local SOCKS inbound.
 */
public final class XrayDaemon {

    public static final int SOCKS_PORT = 27808;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static volatile Process process;
    private static volatile String lastLine = "";

    private XrayDaemon() {}

    public static boolean isAlive() {
        return NativeLib.isAlive(process);
    }

    public static boolean isSocksUp() {
        return isAlive() && TorCore.probe("127.0.0.1", SOCKS_PORT, 200);
    }

    public static int socksPort() {
        return SOCKS_PORT;
    }

    public static String lastLine() {
        return lastLine;
    }

    public static synchronized String start(Context ctx, SkidConfig cfg) {
        if (ctx == null) return "no context";
        if (cfg == null || cfg.tunnelHost == null || cfg.tunnelHost.trim().length() == 0) {
            return "no Xray server (set Tunnel-Host)";
        }
        if (isAlive() && isSocksUp()) return "already running";
        stop();
        File bin = NativeLib.resolveSo(ctx, "libxray.so", "xraybin", "libxray.so");
        if (bin == null) {
            return "libxray.so missing — arm64-v8a only; rebuild fetches Xray-android-arm64-v8a.zip";
        }
        File dataDir = ctx.getDir("xraydata", Context.MODE_PRIVATE);
        if (!dataDir.exists() && !dataDir.mkdirs()) {
            return "cannot create " + dataDir;
        }
        NativeLib.copyAssetFile(ctx, "xray/geoip.dat", new File(dataDir, "geoip.dat"));
        NativeLib.copyAssetFile(ctx, "xray/geosite.dat", new File(dataDir, "geosite.dat"));
        File conf = new File(dataDir, "config.json");
        try {
            NativeLib.writeUtf8(conf, buildConfig(cfg));
        } catch (Exception e) {
            return "config.json: " + e.getMessage();
        }
        try {
            ProcessBuilder pb = new ProcessBuilder(new String[]{
                    bin.getAbsolutePath(), "run", "-c", conf.getAbsolutePath()
            });
            pb.directory(dataDir);
            pb.redirectErrorStream(true);
            process = pb.start();
            final Process proc = process;
            new Thread(new Runnable() {
                @Override public void run() { pump(proc); }
            }, "xray-daemon-log").start();
            SkidEventBus.logSystem("XRAY", "daemon", "started " + bin.getName());
            return "starting";
        } catch (Exception e) {
            process = null;
            return "exec failed: " + e.getMessage();
        }
    }

    public static synchronized void stop() {
        Process p = process;
        process = null;
        NativeLib.destroyQuiet(p);
    }

    public static boolean waitSocks(long timeoutMs) {
        long deadline = System.currentTimeMillis() + Math.max(500, timeoutMs);
        while (System.currentTimeMillis() < deadline) {
            if (!isAlive()) return false;
            if (isSocksUp()) return true;
            try { Thread.sleep(200); } catch (InterruptedException ie) { return false; }
        }
        return isSocksUp();
    }

    private static String buildConfig(SkidConfig cfg) throws Exception {
        String host = cfg.tunnelHost.trim();
        int port = cfg.tunnelPort > 0 ? cfg.tunnelPort : 443;
        String proto = cfg.xrayProtocol == null ? "vless" : cfg.xrayProtocol.toLowerCase(Locale.US);
        String net = XrayUriAndRouteHelper.mapDisplayNetToShort(cfg.xrayNetworkType);
        String sec = cfg.xraySecurity == null ? "none" : cfg.xraySecurity.toLowerCase(Locale.US);
        String sni = (cfg.sni == null || cfg.sni.isEmpty()) ? host : cfg.sni;
        if (cfg.spoofSniEnabled && cfg.spoofSniHost != null && cfg.spoofSniHost.trim().length() > 0) {
            sni = cfg.spoofSniHost.trim();
        }
        String uuid = cfg.xrayUuid == null ? "" : cfg.xrayUuid;
        String srvCipher = (cfg.xrayServerCipher == null || "None".equalsIgnoreCase(cfg.xrayServerCipher))
                ? "auto" : cfg.xrayServerCipher.toLowerCase(Locale.US);

        JSONObject root = new JSONObject();
        JSONObject log = new JSONObject();
        log.put("loglevel", "warning");
        root.put("log", log);

        JSONObject inbound = new JSONObject();
        inbound.put("tag", "socks-in");
        inbound.put("listen", "127.0.0.1");
        inbound.put("port", SOCKS_PORT);
        inbound.put("protocol", "socks");
        JSONObject inSet = new JSONObject();
        inSet.put("udp", true);
        inSet.put("auth", "noauth");
        inbound.put("settings", inSet);
        root.put("inbounds", new JSONArray().put(inbound));

        JSONObject outbound = new JSONObject();
        outbound.put("tag", "proxy");
        outbound.put("protocol", proto);

        JSONObject settings = new JSONObject();
        if ("trojan".equals(proto)) {
            JSONObject server = new JSONObject();
            server.put("address", host);
            server.put("port", port);
            server.put("password", uuid.length() > 0 ? uuid : (cfg.tunnelAuth == null ? "" : cfg.tunnelAuth));
            settings.put("servers", new JSONArray().put(server));
        } else if ("shadowsocks".equals(proto)) {
            JSONObject server = new JSONObject();
            server.put("address", host);
            server.put("port", port);
            server.put("method", srvCipher);
            server.put("password", cfg.tunnelAuth == null ? "" : cfg.tunnelAuth);
            settings.put("servers", new JSONArray().put(server));
        } else if ("socks".equals(proto)) {
            JSONObject server = new JSONObject();
            server.put("address", host);
            server.put("port", port);
            settings.put("servers", new JSONArray().put(server));
        } else {
            JSONObject user = new JSONObject();
            user.put("id", uuid);
            user.put("encryption", "none");
            if ("vmess".equals(proto)) {
                user.put("alterId", cfg.xrayAlterId);
                user.put("security", srvCipher);
            }
            JSONObject vnext = new JSONObject();
            vnext.put("address", host);
            vnext.put("port", port);
            vnext.put("users", new JSONArray().put(user));
            settings.put("vnext", new JSONArray().put(vnext));
        }
        outbound.put("settings", settings);

        JSONObject stream = new JSONObject();
        stream.put("network", net);
        stream.put("security", sec);
        if ("reality".equals(sec)) {
            JSONObject reality = new JSONObject();
            reality.put("serverName", sni);
            reality.put("publicKey", cfg.xrayRealityPubKey == null ? "" : cfg.xrayRealityPubKey);
            reality.put("shortId", cfg.xrayRealityShortId == null ? "" : cfg.xrayRealityShortId);
            reality.put("fingerprint", "chrome");
            stream.put("realitySettings", reality);
        } else if ("tls".equals(sec)) {
            JSONObject tls = new JSONObject();
            tls.put("serverName", sni);
            tls.put("allowInsecure", false);
            stream.put("tlsSettings", tls);
        }
        if ("ws".equals(net) || "websocket".equals(net)) {
            JSONObject ws = new JSONObject();
            ws.put("path", "/");
            ws.put("headers", new JSONObject().put("Host", sni));
            stream.put("wsSettings", ws);
        }
        outbound.put("streamSettings", stream);

        if (cfg.xrayMuxEnabled) {
            JSONObject mux = new JSONObject();
            mux.put("enabled", true);
            mux.put("concurrency", cfg.xrayMuxConcurrency);
            outbound.put("mux", mux);
        }

        JSONObject direct = new JSONObject();
        direct.put("tag", "direct");
        direct.put("protocol", "freedom");

        JSONArray outbounds = new JSONArray();
        outbounds.put(outbound);
        outbounds.put(direct);
        root.put("outbounds", outbounds);
        return root.toString(2);
    }

    private static void pump(Process proc) {
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream(), UTF8));
            String line;
            while ((line = r.readLine()) != null) {
                lastLine = line;
                SkidEventBus.logSystem("XRAY", "daemon", line);
            }
        } catch (Exception ignored) {
        }
    }
}
