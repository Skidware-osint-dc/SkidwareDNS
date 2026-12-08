package com.skidwaredns.app.net;

import android.content.Context;

import com.skidwaredns.app.config.SkidConfig;
import com.skidwaredns.app.util.SkidEventBus;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.Charset;

/**
 * Runs official HyNetworks {@code hysteria} (packed as {@code libhysteria.so}) as a local SOCKS client.
 */
public final class HysteriaDaemon {

    public static final int SOCKS_PORT = 27809;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static volatile Process process;
    private static volatile String lastLine = "";

    private HysteriaDaemon() {}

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
            return "no Hysteria server (set Tunnel-Host)";
        }
        if (isAlive() && isSocksUp()) return "already running";
        stop();
        File bin = NativeLib.resolveSo(ctx, "libhysteria.so", "hybin", "libhysteria.so");
        if (bin == null) {
            return "libhysteria.so missing — rebuild fetches hysteria-android-arm64 / armv7";
        }
        File dataDir = ctx.getDir("hydata", Context.MODE_PRIVATE);
        if (!dataDir.exists() && !dataDir.mkdirs()) {
            return "cannot create " + dataDir;
        }
        File conf = new File(dataDir, "client.yaml");
        try {
            NativeLib.writeUtf8(conf, buildYaml(cfg));
        } catch (Exception e) {
            return "client.yaml: " + e.getMessage();
        }
        try {
            ProcessBuilder pb = new ProcessBuilder(new String[]{
                    bin.getAbsolutePath(), "client", "-c", conf.getAbsolutePath()
            });
            pb.directory(dataDir);
            pb.redirectErrorStream(true);
            process = pb.start();
            final Process proc = process;
            new Thread(new Runnable() {
                @Override public void run() { pump(proc); }
            }, "hysteria-daemon-log").start();
            SkidEventBus.logSystem("HY2", "daemon", "started " + bin.getName());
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
            try { Thread.sleep(250); } catch (InterruptedException ie) { return false; }
        }
        return isSocksUp();
    }

    private static String buildYaml(SkidConfig cfg) {
        String host = cfg.tunnelHost.trim();
        int port = cfg.tunnelPort > 0 ? cfg.tunnelPort : 443;
        String sni = (cfg.sni == null || cfg.sni.isEmpty()) ? host : cfg.sni;
        if (cfg.spoofSniEnabled && cfg.spoofSniHost != null && cfg.spoofSniHost.trim().length() > 0) {
            sni = cfg.spoofSniHost.trim();
        }
        String auth = cfg.tunnelAuth == null || cfg.tunnelAuth.isEmpty() ? "skid-hy2-secret" : cfg.tunnelAuth;
        String alpn = cfg.hysteriaAlpn == null || cfg.hysteriaAlpn.isEmpty() ? "h3" : cfg.hysteriaAlpn;
        long winBytes = Math.max(1L, cfg.hysteriaQuicRcvWinMb) * 1024L * 1024L;
        StringBuilder sb = new StringBuilder();
        sb.append("server: ").append(yamlQuote(host + ":" + port)).append("\n");
        if (cfg.hysteriaPortHopRange != null && cfg.hysteriaPortHopRange.trim().length() > 0) {
            sb.append("ports: ").append(yamlQuote(cfg.hysteriaPortHopRange.trim())).append("\n");
            sb.append("hopInterval: ").append(cfg.hysteriaHopIntervalSec).append("s\n");
        }
        sb.append("auth: ").append(yamlQuote(auth)).append("\n");
        sb.append("bandwidth:\n");
        sb.append("  up: ").append(cfg.hysteriaUpMbps).append(" mbps\n");
        sb.append("  down: ").append(cfg.hysteriaDownMbps).append(" mbps\n");
        sb.append("tls:\n");
        sb.append("  sni: ").append(yamlQuote(sni)).append("\n");
        sb.append("  alpn: [").append(yamlQuote(alpn)).append("]\n");
        sb.append("  insecure: ").append(cfg.hysteriaAllowInsecure).append("\n");
        if (cfg.hysteriaCertificates != null && cfg.hysteriaCertificates.trim().length() > 0
                && !"-".equals(cfg.hysteriaCertificates.trim())) {
            sb.append("  ca: ").append(yamlQuote(cfg.hysteriaCertificates.trim())).append("\n");
        }
        sb.append("quic:\n");
        sb.append("  initStreamReceiveWindow: ").append(winBytes).append("\n");
        sb.append("  initConnReceiveWindow: ").append(winBytes * 2).append("\n");
        sb.append("  disablePathMTUDiscovery: ").append(cfg.hysteriaDisableMtuDiscovery).append("\n");
        if (cfg.hysteriaObfsPassword != null && cfg.hysteriaObfsPassword.trim().length() > 0) {
            sb.append("obfs:\n  type: salamander\n  salamander:\n    password: ");
            sb.append(yamlQuote(cfg.hysteriaObfsPassword.trim())).append("\n");
        }
        sb.append("socks5:\n  listen: 127.0.0.1:").append(SOCKS_PORT).append("\n");
        return sb.toString();
    }

    private static String yamlQuote(String s) {
        if (s == null) return "\"\"";
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static void pump(Process proc) {
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream(), UTF8));
            String line;
            while ((line = r.readLine()) != null) {
                lastLine = line;
                SkidEventBus.logSystem("HY2", "daemon", line);
            }
        } catch (Exception ignored) {
        }
    }
}
