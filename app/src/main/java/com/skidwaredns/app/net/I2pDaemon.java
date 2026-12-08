package com.skidwaredns.app.net;

import android.content.Context;

import com.skidwaredns.app.config.SkidConfig;
import com.skidwaredns.app.util.SkidEventBus;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.Charset;

/**
 * Runs official Purple I2P {@code i2pd} (packed as {@code libi2pd.so}) as a local router.
 * HTTP proxy :4444, SOCKS :4447, SAM :7656, web console :7070.
 */
public final class I2pDaemon {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static volatile Process process;
    private static volatile String lastLine = "";

    private I2pDaemon() {}

    public static boolean isAlive() {
        return NativeLib.isAlive(process);
    }

    public static String lastLine() {
        return lastLine;
    }

    public static synchronized String start(Context ctx, SkidConfig cfg) {
        if (ctx == null) return "no context";
        if (isAlive() && ready(cfg, 250)) return "already running";
        stop();
        File bin = NativeLib.resolveSo(ctx, "libi2pd.so", "i2pbin", "libi2pd.so");
        if (bin == null) {
            return "libi2pd.so missing — rebuild the APK (build fetches i2pd-android binary zip)";
        }
        File dataDir = ctx.getDir("i2pdata", Context.MODE_PRIVATE);
        if (!dataDir.exists() && !dataDir.mkdirs()) {
            return "cannot create " + dataDir;
        }
        NativeLib.copyAssetTree(ctx, "i2pd/certificates", new File(dataDir, "certificates"));
        File conf = new File(dataDir, "i2pd.conf");
        File tun = new File(dataDir, "tunnels.conf");
        try {
            NativeLib.writeUtf8(conf, buildConf(cfg));
            NativeLib.writeUtf8(tun, "# SkidwareDNS tunnels.conf\n");
        } catch (Exception e) {
            return "i2pd.conf: " + e.getMessage();
        }
        try {
            ProcessBuilder pb = new ProcessBuilder(new String[]{
                    bin.getAbsolutePath(),
                    "--datadir=" + dataDir.getAbsolutePath(),
                    "--conf=" + conf.getAbsolutePath(),
                    "--tunconf=" + tun.getAbsolutePath(),
                    "--log=stdout",
                    "--loglevel=warn"
            });
            pb.directory(dataDir);
            pb.redirectErrorStream(true);
            process = pb.start();
            final Process proc = process;
            new Thread(new Runnable() {
                @Override public void run() { pump(proc); }
            }, "i2pd-daemon-log").start();
            SkidEventBus.logSystem("I2P", "daemon", "started " + bin.getName());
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

    public static boolean waitReady(SkidConfig cfg, long timeoutMs) {
        long deadline = System.currentTimeMillis() + Math.max(1000, timeoutMs);
        while (System.currentTimeMillis() < deadline) {
            if (!isAlive()) return false;
            if (ready(cfg, 250)) return true;
            try { Thread.sleep(400); } catch (InterruptedException ie) { return false; }
        }
        return ready(cfg, 250);
    }

    public static boolean ready(SkidConfig cfg, int timeoutMs) {
        int http = cfg != null && cfg.i2pHttpProxyPort > 0 ? cfg.i2pHttpProxyPort : 4444;
        int socks = cfg != null && cfg.i2pSocksProxyPort > 0 ? cfg.i2pSocksProxyPort : 4447;
        int sam = cfg != null && cfg.i2pSamPort > 0 ? cfg.i2pSamPort : 7656;
        return TorCore.probe("127.0.0.1", http, timeoutMs)
                || TorCore.probe("127.0.0.1", socks, timeoutMs)
                || TorCore.probe("127.0.0.1", sam, timeoutMs);
    }

    private static String buildConf(SkidConfig cfg) {
        boolean ipv6 = cfg != null && cfg.i2pIpv6;
        boolean notransit = cfg == null || cfg.i2pNoTransit;
        boolean floodfill = cfg != null && cfg.i2pFloodfill;
        int http = cfg != null && cfg.i2pHttpProxyPort > 0 ? cfg.i2pHttpProxyPort : 4444;
        int socks = cfg != null && cfg.i2pSocksProxyPort > 0 ? cfg.i2pSocksProxyPort : 4447;
        int sam = cfg != null && cfg.i2pSamPort > 0 ? cfg.i2pSamPort : 7656;
        boolean httpOn = cfg == null || cfg.i2pHttpProxyEnabled;
        boolean socksOn = cfg == null || cfg.i2pSocksProxyEnabled;
        int hops = cfg != null ? cfg.i2pOutboundLength : 3;
        int inHops = cfg != null ? cfg.i2pInboundLength : 3;
        int bw = cfg != null && cfg.i2pBandwidthLimitKbps > 0 ? cfg.i2pBandwidthLimitKbps : 2048;
        String bwTok = bw <= 32 ? "L" : (bw <= 128 ? "O" : (bw <= 512 ? "P" : "X"));
        int transit = cfg != null ? cfg.i2pMaxTransitTunnels : 50;
        if (transit > 250) transit = 50;
        boolean upnp = cfg == null || cfg.i2pUpnp;
        StringBuilder sb = new StringBuilder();
        sb.append("loglevel = warn\n");
        sb.append("ipv4 = true\n");
        sb.append("ipv6 = ").append(ipv6).append("\n");
        sb.append("ssu = false\n");
        sb.append("bandwidth = ").append(bwTok).append("\n");
        sb.append("notransit = ").append(notransit).append("\n");
        sb.append("floodfill = ").append(floodfill).append("\n");
        sb.append("\n[ntcp2]\nenabled = true\n");
        sb.append("\n[ssu2]\nenabled = true\npublished = true\n");
        sb.append("\n[http]\nenabled = true\naddress = 127.0.0.1\nport = 7070\n");
        sb.append("\n[httpproxy]\nenabled = ").append(httpOn).append("\n");
        sb.append("address = 127.0.0.1\nport = ").append(http).append("\n");
        sb.append("inbound.length = ").append(inHops).append("\n");
        sb.append("outbound.length = ").append(hops).append("\n");
        sb.append("keys = proxy-keys.dat\n");
        if (cfg != null && cfg.i2pHttpOutproxyEnabled && cfg.i2pHttpOutproxyAddr != null
                && cfg.i2pHttpOutproxyAddr.trim().length() > 0) {
            sb.append("outproxy = ").append(cfg.i2pHttpOutproxyAddr.trim()).append("\n");
        }
        sb.append("\n[socksproxy]\nenabled = ").append(socksOn).append("\n");
        sb.append("address = 127.0.0.1\nport = ").append(socks).append("\n");
        sb.append("keys = proxy-keys.dat\n");
        sb.append("\n[sam]\nenabled = true\naddress = 127.0.0.1\nport = ").append(sam).append("\n");
        sb.append("\n[precomputation]\nelgamal = false\n");
        sb.append("\n[upnp]\nenabled = ").append(upnp).append("\n");
        sb.append("\n[reseed]\nverify = true\n");
        sb.append("\n[limits]\ntransittunnels = ").append(transit).append("\n");
        sb.append("\n[persist]\nprofiles = false\n");
        return sb.toString();
    }

    private static void pump(Process proc) {
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream(), UTF8));
            String line;
            while ((line = r.readLine()) != null) {
                lastLine = line;
                String lc = line.toLowerCase();
                if (lc.indexOf("error") >= 0 || lc.indexOf("reseed") >= 0
                        || lc.indexOf("listening") >= 0 || lc.indexOf("proxy") >= 0) {
                    SkidEventBus.logSystem("I2P", "daemon", line);
                }
            }
        } catch (Exception ignored) {
        }
    }
}
