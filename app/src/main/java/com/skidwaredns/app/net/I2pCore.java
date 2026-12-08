package com.skidwaredns.app.net;

import android.content.Context;
import android.content.Intent;
import android.net.VpnService;

import com.skidwaredns.app.config.SkidConfig;
import com.skidwaredns.app.util.SkidEventBus;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Real I2P client against a local router:
 *  - SAM v3 STREAM (default :7656) with a long-lived SESSION
 *  - HTTP proxy :4444 for .i2p / .b32.i2p (HTTP CONNECT)
 *  - SOCKS :4447 fallback
 * Prefers the in-APK {@link I2pDaemon} (official i2pd Android binary).
 * Purple I2P / I2P Android remain a fallback if that binary is missing.
 */
public final class I2pCore {

    private static final Object LOCK = new Object();
    private static volatile String lastStatus = "I2P idle";
    private static volatile boolean samUp;
    private static volatile String sessionId = "skid";
    private static Socket controlSock;

    private I2pCore() {}

    public static String status() {
        return lastStatus;
    }

    public static boolean isUp() {
        return samUp || lastStatus.indexOf("HTTP") >= 0 || lastStatus.indexOf("SOCKS") >= 0;
    }

    public static void ensure(Context ctx, SkidConfig cfg) {
        if (cfg == null || !cfg.i2pEnabled) {
            samUp = false;
            lastStatus = "I2P off";
            closeControl();
            return;
        }
        int sam = cfg.i2pSamPort > 0 ? cfg.i2pSamPort : 7656;
        int http = cfg.i2pHttpProxyPort > 0 ? cfg.i2pHttpProxyPort : 4444;
        int socks = cfg.i2pSocksProxyPort > 0 ? cfg.i2pSocksProxyPort : 4447;
        if (alive(controlSock) || TorCore.probe("127.0.0.1", sam, 400)) {
            ensureSamSession(null, cfg);
            if (samUp) return;
        }
        if (TorCore.probe("127.0.0.1", http, 400)) {
            lastStatus = "HTTP proxy :" + http;
            tryStartRouter(ctx);
            return;
        }
        if (TorCore.probe("127.0.0.1", socks, 400)) {
            lastStatus = "SOCKS :" + socks;
            return;
        }
        if (ctx != null) {
            lastStatus = "starting embedded i2pd…";
            String started = I2pDaemon.start(ctx, cfg);
            lastStatus = started;
            if (I2pDaemon.waitReady(cfg, 45000)) {
                ensureSamSession(null, cfg);
                if (samUp) return;
                if (TorCore.probe("127.0.0.1", http, 400)) {
                    lastStatus = "embedded i2pd HTTP :" + http
                            + (I2pDaemon.lastLine().length() > 0 ? " · " + I2pDaemon.lastLine() : "");
                    SkidEventBus.logSystem("I2P", "127.0.0.1:" + http, lastStatus);
                    return;
                }
                if (TorCore.probe("127.0.0.1", socks, 400)) {
                    lastStatus = "embedded i2pd SOCKS :" + socks;
                    return;
                }
            }
        }
        tryStartRouter(ctx);
        lastStatus = "no I2P router on :" + sam + "/:" + http + " — embedded i2pd failed";
        SkidEventBus.logSystem("I2P", "127.0.0.1", lastStatus);
    }

    private static void tryStartRouter(Context ctx) {
        if (ctx == null) return;
        String[] pkgs = new String[]{
                "org.purplei2p.i2pd",
                "net.i2p.android",
                "net.i2p.android.router"
        };
        for (int i = 0; i < pkgs.length; i++) {
            try {
                Intent li = ctx.getPackageManager().getLaunchIntentForPackage(pkgs[i]);
                if (li != null) {
                    li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(li);
                    lastStatus = "launching " + pkgs[i];
                    return;
                }
            } catch (Exception ignored) {}
        }
    }

    public static Socket connect(VpnService vpn, SkidConfig cfg, String host, int port) throws Exception {
        String h = host == null ? "" : host.toLowerCase(Locale.US);
        boolean eep = h.endsWith(".i2p");
        if (eep && cfg != null && cfg.i2pHttpProxyEnabled) {
            int hp = cfg.i2pHttpProxyPort > 0 ? cfg.i2pHttpProxyPort : 4444;
            if (TorCore.probe("127.0.0.1", hp, 300)) {
                if (port == 80) return httpPlain(vpn, hp, host);
                return httpConnect(vpn, cfg, hp, host, port);
            }
        }
        if (cfg != null && cfg.i2pSocksProxyEnabled) {
            int sp = cfg.i2pSocksProxyPort > 0 ? cfg.i2pSocksProxyPort : 4447;
            if (TorCore.probe("127.0.0.1", sp, 300)) {
                return Socks5Client.connect(vpn, cfg, "127.0.0.1", sp, host, port);
            }
        }
        return samConnect(vpn, cfg, host, port);
    }

    public static String lookup(SkidConfig cfg, String name) {
        int sam = cfg != null && cfg.i2pSamPort > 0 ? cfg.i2pSamPort : 7656;
        Socket s = null;
        try {
            s = new Socket();
            s.connect(new InetSocketAddress("127.0.0.1", sam), 4000);
            s.setSoTimeout(8000);
            PrintWriter w = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            w.println("HELLO VERSION MIN=3.1 MAX=3.3");
            String hello = r.readLine();
            if (hello == null || hello.toUpperCase(Locale.US).indexOf("RESULT=OK") < 0) {
                return "SAM HELLO failed: " + hello;
            }
            w.println("NAMING LOOKUP NAME=" + name);
            String line = r.readLine();
            lastStatus = line == null ? "LOOKUP empty" : line;
            return lastStatus;
        } catch (Exception e) {
            lastStatus = "LOOKUP " + e.getMessage();
            return lastStatus;
        } finally {
            if (s != null) try { s.close(); } catch (Exception ignored) {}
        }
    }

    private static void ensureSamSession(VpnService vpn, SkidConfig cfg) {
        synchronized (LOCK) {
            if (alive(controlSock) && samUp) {
                lastStatus = "SAM session " + sessionId;
                return;
            }
            closeControl();
            int sam = cfg != null && cfg.i2pSamPort > 0 ? cfg.i2pSamPort : 7656;
            Socket s = null;
            try {
                s = new Socket();
                if (vpn != null) try { vpn.protect(s); } catch (Exception ignored) {}
                s.connect(new InetSocketAddress("127.0.0.1", sam), 3000);
                s.setSoTimeout(8000);
                PrintWriter w = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
                BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                w.println("HELLO VERSION MIN=3.1 MAX=3.3");
                String hello = r.readLine();
                if (hello == null || hello.toUpperCase(Locale.US).indexOf("RESULT=OK") < 0) {
                    s.close();
                    samUp = false;
                    lastStatus = "SAM HELLO " + hello;
                    return;
                }
                int hops = cfg != null ? cfg.i2pOutboundLength : 3;
                int inHops = cfg != null ? cfg.i2pInboundLength : 3;
                sessionId = "skid" + Integer.toHexString((int) (System.nanoTime() & 0xFFFF));
                w.println("SESSION CREATE STYLE=STREAM ID=" + sessionId
                        + " DESTINATION=TRANSIENT inbound.length=" + inHops
                        + " outbound.length=" + hops);
                String cr = r.readLine();
                if (cr != null && cr.toUpperCase(Locale.US).indexOf("RESULT=OK") >= 0) {
                    samUp = true;
                    controlSock = s;
                    s.setSoTimeout(0);
                    lastStatus = "SAM session " + sessionId;
                    SkidEventBus.logSystem("I2P", "SAM", lastStatus);
                    s = null;
                } else {
                    lastStatus = "SAM SESSION " + cr;
                    samUp = false;
                    s.close();
                }
            } catch (Exception e) {
                samUp = false;
                lastStatus = "SAM " + e.getMessage();
                if (s != null) try { s.close(); } catch (Exception ignored) {}
            }
        }
    }

    private static Socket samConnect(VpnService vpn, SkidConfig cfg, String host, int port) throws Exception {
        ensureSamSession(vpn, cfg);
        if (!samUp) throw new Exception("SAM session down: " + lastStatus);
        int sam = cfg != null && cfg.i2pSamPort > 0 ? cfg.i2pSamPort : 7656;
        Socket s = new Socket();
        if (vpn != null) try { vpn.protect(s); } catch (Exception ignored) {}
        s.connect(new InetSocketAddress("127.0.0.1", sam), 5000);
        s.setSoTimeout(20000);
        PrintWriter w = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
        BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        w.println("HELLO VERSION MIN=3.1 MAX=3.3");
        String hello = r.readLine();
        if (hello == null || hello.toUpperCase(Locale.US).indexOf("RESULT=OK") < 0) {
            s.close();
            throw new Exception("SAM HELLO " + hello);
        }
        String dest = host;
        if (port > 0 && port != 80) dest = host;
        w.println("STREAM CONNECT ID=" + sessionId + " DESTINATION=" + dest + " SILENT=false");
        String ok = r.readLine();
        if (ok != null && ok.toUpperCase(Locale.US).indexOf("RESULT=OK") >= 0) {
            lastStatus = "STREAM " + host;
            s.setSoTimeout(0);
            return s;
        }
        s.close();
        throw new Exception("SAM STREAM " + ok);
    }

    private static Socket httpPlain(VpnService vpn, int proxyPort, String host) throws Exception {
        Socket s = new Socket();
        if (vpn != null) try { vpn.protect(s); } catch (Exception ignored) {}
        s.connect(new InetSocketAddress("127.0.0.1", proxyPort), 5000);
        s.setSoTimeout(0);
        lastStatus = "HTTP :" + proxyPort + " " + host;
        return s;
    }

    private static Socket httpConnect(VpnService vpn, SkidConfig cfg, int proxyPort,
                                      String host, int port) throws Exception {
        Socket s = new Socket();
        if (vpn != null) try { vpn.protect(s); } catch (Exception ignored) {}
        s.connect(new InetSocketAddress("127.0.0.1", proxyPort), 5000);
        s.setSoTimeout(12000);
        String req = "CONNECT " + host + ":" + port + " HTTP/1.1\r\nHost: " + host + ":" + port + "\r\n\r\n";
        OutputStream out = s.getOutputStream();
        out.write(req.getBytes(StandardCharsets.US_ASCII));
        out.flush();
        InputStream in = s.getInputStream();
        ByteArrayOutputStream hdr = new ByteArrayOutputStream();
        int prev = 0;
        int n;
        while ((n = in.read()) >= 0) {
            hdr.write(n);
            if (prev == '\r' && n == '\n' && hdr.size() >= 4) {
                byte[] b = hdr.toByteArray();
                if (b.length >= 4 && b[b.length - 4] == '\r' && b[b.length - 3] == '\n'
                        && b[b.length - 2] == '\r' && b[b.length - 1] == '\n') {
                    break;
                }
            }
            prev = n;
            if (hdr.size() > 2048) break;
        }
        String resp = new String(hdr.toByteArray(), StandardCharsets.US_ASCII);
        if (resp.indexOf("200") < 0 && resp.toUpperCase(Locale.US).indexOf("OK") < 0) {
            // I2P HTTP proxy often just starts streaming HTTP for :80 without CONNECT.
            if (port != 80 && port != 443) {
                s.close();
                throw new Exception("I2P HTTP CONNECT " + resp.split("\r\n")[0]);
            }
        }
        s.setSoTimeout(0);
        lastStatus = "HTTP :" + proxyPort + " " + host;
        return s;
    }

    private static boolean alive(Socket s) {
        return s != null && s.isConnected() && !s.isClosed();
    }

    private static void closeControl() {
        synchronized (LOCK) {
            if (controlSock != null) {
                try { controlSock.close(); } catch (Exception ignored) {}
                controlSock = null;
            }
            samUp = false;
        }
    }
}
