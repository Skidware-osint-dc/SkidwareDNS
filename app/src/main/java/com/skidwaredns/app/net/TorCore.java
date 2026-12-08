package com.skidwaredns.app.net;

import android.content.Context;
import android.content.Intent;
import android.net.VpnService;

import com.skidwaredns.app.config.SkidConfig;
import com.skidwaredns.app.util.SkidEventBus;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Tor engine: prefer an already-up SOCKS (Orbot), otherwise start the
 * in-APK {@link TorDaemon} ({@code libtor.so} from Guardian Project).
 */
public final class TorCore {

    public static final String ORBOT_PKG = "org.torproject.android";
    public static final String ORBOT_START = "org.torproject.android.intent.action.START";
    public static final String ORBOT_STATUS = "org.torproject.android.intent.action.STATUS";

    private static volatile String lastStatus = "Tor idle";
    private static volatile boolean socksUp;

    private TorCore() {}

    public static String status() {
        return lastStatus + (socksUp ? "  SOCKS up" : "  SOCKS down");
    }

    public static boolean isSocksUp() {
        return socksUp;
    }

    public static void ensure(Context ctx, SkidConfig cfg) {
        if (cfg == null || !cfg.torEnabled) {
            socksUp = false;
            lastStatus = "Tor off";
            return;
        }
        String host = cfg.orbotSocksHost == null || cfg.orbotSocksHost.isEmpty()
                ? "127.0.0.1" : cfg.orbotSocksHost.trim();
        int port = cfg.orbotSocksPort > 0 ? cfg.orbotSocksPort : (cfg.torSocksPort > 0 ? cfg.torSocksPort : 9050);
        if (probe(host, port, 400)) {
            socksUp = true;
            lastStatus = "SOCKS " + host + ":" + port;
            return;
        }
        if (ctx != null) {
            lastStatus = "starting embedded tor…";
            String started = TorDaemon.start(ctx, cfg);
            lastStatus = started;
            if (TorDaemon.waitSocks(cfg, 45000)) {
                socksUp = true;
                lastStatus = "embedded tor SOCKS " + host + ":" + port
                        + (TorDaemon.lastLine().length() > 0 ? " · " + TorDaemon.lastLine() : "");
                SkidEventBus.logSystem("TOR", host + ":" + port, lastStatus);
                if (cfg.torNewnymOnStart) newNym(null, cfg);
                return;
            }
        }
        if (cfg.orbotStartOnConnect && ctx != null) {
            startOrbot(ctx);
            lastStatus = "Starting Orbot…";
            long deadline = System.currentTimeMillis() + 15000;
            while (System.currentTimeMillis() < deadline) {
                if (probe(host, port, 400)) {
                    socksUp = true;
                    lastStatus = "Orbot SOCKS " + host + ":" + port;
                    SkidEventBus.logSystem("TOR", host + ":" + port, "SOCKS ready");
                    if (cfg.torNewnymOnStart) newNym(null, cfg);
                    return;
                }
                try { Thread.sleep(400); } catch (InterruptedException ie) { break; }
            }
        }
        socksUp = probe(host, port, 600);
        lastStatus = socksUp ? ("SOCKS " + host + ":" + port)
                : ("no SOCKS on " + host + ":" + port + " — embedded tor failed, Orbot not installed");
        SkidEventBus.logSystem("TOR", host + ":" + port, lastStatus);
    }

    public static void startOrbot(Context ctx) {
        if (ctx == null) return;
        try {
            Intent i = new Intent(ORBOT_START);
            i.setPackage(ORBOT_PKG);
            i.putExtra("org.torproject.android.intent.extra.PACKAGE_NAME", ctx.getPackageName());
            ctx.sendBroadcast(i);
        } catch (Exception ignored) {}
        try {
            Intent svc = ctx.getPackageManager().getLaunchIntentForPackage(ORBOT_PKG);
            if (svc != null) {
                svc.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(svc);
            }
        } catch (Exception ignored) {}
    }

    public static Socket connect(VpnService vpn, SkidConfig cfg, String host, int port) throws Exception {
        String ph = cfg != null && cfg.orbotSocksHost != null && !cfg.orbotSocksHost.isEmpty()
                ? cfg.orbotSocksHost.trim() : "127.0.0.1";
        int pp = cfg != null && cfg.orbotSocksPort > 0 ? cfg.orbotSocksPort
                : (cfg != null && cfg.torSocksPort > 0 ? cfg.torSocksPort : 9050);
        String user = cfg != null ? cfg.socks5AuthUser : null;
        String pass = cfg != null ? cfg.socks5AuthPass : null;
        if (cfg != null && (cfg.torIsolateUid || cfg.torIsolateDestAddr || cfg.torIsolateDestPort)) {
            // Tor treats the SOCKS username as a stream-isolation key.
            String key = host;
            if (cfg.torIsolateDestPort) key = host + ":" + port;
            user = "skid-" + Integer.toHexString(key.hashCode());
            if (pass == null || pass.isEmpty()) pass = "x";
        }
        Socket s = Socks5Client.connect(vpn, cfg, ph, pp, host, port, user, pass);
        socksUp = true;
        SkidEventBus.tcpStreamsHandled.incrementAndGet();
        return s;
    }

    public static String resolve(VpnService vpn, SkidConfig cfg, String qname) {
        try {
            String ph = cfg != null && cfg.orbotSocksHost != null && !cfg.orbotSocksHost.isEmpty()
                    ? cfg.orbotSocksHost.trim() : "127.0.0.1";
            int pp = cfg != null && cfg.orbotSocksPort > 0 ? cfg.orbotSocksPort
                    : (cfg != null && cfg.torSocksPort > 0 ? cfg.torSocksPort : 9050);
            return Socks5Client.resolveA(vpn, cfg, ph, pp, qname);
        } catch (Exception e) {
            return null;
        }
    }

    public static String newNym(VpnService vpn, SkidConfig cfg) {
        String host = cfg != null && cfg.orbotSocksHost != null && !cfg.orbotSocksHost.isEmpty()
                ? cfg.orbotSocksHost.trim() : "127.0.0.1";
        int port = cfg != null && cfg.orbotControlPort > 0 ? cfg.orbotControlPort : 9051;
        Socket s = null;
        try {
            s = new Socket();
            if (vpn != null) try { vpn.protect(s); } catch (Exception ignored) {}
            s.connect(new InetSocketAddress(host, port), 3000);
            s.setSoTimeout(4000);
            PrintWriter w = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.US_ASCII), true);
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII));
            w.println("AUTHENTICATE \"\"");
            String line = r.readLine();
            if (line == null || line.indexOf("250") < 0) {
                lastStatus = "control AUTH failed: " + line;
                return lastStatus;
            }
            w.println("SIGNAL NEWNYM");
            line = r.readLine();
            w.println("QUIT");
            lastStatus = (line != null && line.indexOf("250") >= 0) ? "NEWNYM ok" : ("NEWNYM " + line);
            SkidEventBus.logSystem("TOR", "NEWNYM", lastStatus);
            return lastStatus;
        } catch (Exception e) {
            lastStatus = "control :" + port + " " + e.getMessage();
            return lastStatus;
        } finally {
            if (s != null) try { s.close(); } catch (Exception ignored) {}
        }
    }

    public static boolean probe(String host, int port, int timeoutMs) {
        Socket s = null;
        try {
            s = new Socket();
            s.connect(new InetSocketAddress(host, port), timeoutMs);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (s != null) try { s.close(); } catch (Exception ignored) {}
        }
    }
}
