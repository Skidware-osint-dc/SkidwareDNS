package com.skidwaredns.app.net;

import android.content.Context;

import com.skidwaredns.app.config.SkidConfig;
import com.skidwaredns.app.util.SkidEventBus;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.nio.charset.Charset;

/**
 * Runs Guardian Project {@code libtor.so} as a local Tor daemon (SOCKS + control).
 * The .so is packed into the APK at build time from Maven Central
 * {@code info.guardianproject:tor-android}. Same UID as this app, so VpnService
 * already excludes us from the TUN (no bootstrap loop).
 */
public final class TorDaemon {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static volatile Process process;
    private static volatile File dataDir;
    private static volatile String lastLine = "";

    private TorDaemon() {}

    public static boolean isAlive() {
        Process p = process;
        if (p == null) return false;
        try {
            p.exitValue();
            return false;
        } catch (IllegalThreadStateException running) {
            return true;
        }
    }

    public static String lastLine() {
        return lastLine;
    }

    public static synchronized String start(Context ctx, SkidConfig cfg) {
        if (ctx == null) return "no context";
        if (isAlive() && TorCore.probe("127.0.0.1", socksPort(cfg), 300)) {
            return "already running";
        }
        stop();
        File bin = resolveBinary(ctx);
        if (bin == null) {
            return "libtor.so missing — rebuild the APK (build fetches tor-android AAR)";
        }
        dataDir = ctx.getDir("tordata", Context.MODE_PRIVATE);
        if (!dataDir.exists() && !dataDir.mkdirs()) {
            return "cannot create " + dataDir;
        }
        File torrc = new File(dataDir, "torrc");
        try {
            writeTorrc(torrc, cfg, dataDir);
        } catch (Exception e) {
            return "torrc: " + e.getMessage();
        }
        try {
            ProcessBuilder pb = new ProcessBuilder(new String[]{
                    bin.getAbsolutePath(), "-f", torrc.getAbsolutePath(), "--quiet"
            });
            pb.directory(dataDir);
            pb.redirectErrorStream(true);
            process = pb.start();
            final Process proc = process;
            new Thread(new Runnable() {
                @Override public void run() { pump(proc); }
            }, "tor-daemon-log").start();
            SkidEventBus.logSystem("TOR", "daemon", "started " + bin.getName());
            return "starting";
        } catch (Exception e) {
            process = null;
            return "exec failed: " + e.getMessage();
        }
    }

    public static synchronized void stop() {
        Process p = process;
        process = null;
        if (p == null) return;
        try { p.destroy(); } catch (Exception ignored) {}
        try { Thread.sleep(200); } catch (InterruptedException ignored) {}
        try { p.destroy(); } catch (Exception ignored) {}
    }

    public static boolean waitSocks(SkidConfig cfg, long timeoutMs) {
        int port = socksPort(cfg);
        long deadline = System.currentTimeMillis() + Math.max(1000, timeoutMs);
        while (System.currentTimeMillis() < deadline) {
            if (!isAlive()) return false;
            if (TorCore.probe("127.0.0.1", port, 250)) return true;
            try { Thread.sleep(350); } catch (InterruptedException ie) { return false; }
        }
        return TorCore.probe("127.0.0.1", port, 250);
    }

    private static int socksPort(SkidConfig cfg) {
        if (cfg != null && cfg.orbotSocksPort > 0) return cfg.orbotSocksPort;
        if (cfg != null && cfg.torSocksPort > 0) return cfg.torSocksPort;
        return 9050;
    }

    private static int controlPort(SkidConfig cfg) {
        if (cfg != null && cfg.orbotControlPort > 0) return cfg.orbotControlPort;
        return 9051;
    }

    private static void writeTorrc(File torrc, SkidConfig cfg, File dir) throws Exception {
        int socks = socksPort(cfg);
        int ctrl = controlPort(cfg);
        FileWriter w = new FileWriter(torrc);
        try {
            w.write("DataDirectory " + dir.getAbsolutePath() + "\n");
            w.write("SocksPort 127.0.0.1:" + socks + " IsolateDestAddr IsolateClientProtocol\n");
            w.write("ControlPort 127.0.0.1:" + ctrl + "\n");
            w.write("CookieAuthentication 0\n");
            w.write("AvoidDiskWrites 1\n");
            w.write("SafeLogging 1\n");
            w.write("Log notice stdout\n");
            w.write("DormantCanceledByStartup 1\n");
            if (cfg != null && cfg.torClientUseIpv4) w.write("ClientUseIPv4 1\n");
            if (cfg != null && !cfg.torClientUseIpv6) w.write("ClientUseIPv6 0\n");
            if (cfg != null && cfg.torExitNodes != null && cfg.torExitNodes.trim().length() > 0) {
                w.write("ExitNodes " + cfg.torExitNodes.trim() + "\n");
            }
            if (cfg != null && cfg.torExcludeExitNodes != null && cfg.torExcludeExitNodes.trim().length() > 0) {
                w.write("ExcludeExitNodes " + cfg.torExcludeExitNodes.trim() + "\n");
            }
            if (cfg != null && cfg.torStrictNodes) w.write("StrictNodes 1\n");
            if (cfg != null && cfg.torFascistFirewall) w.write("FascistFirewall 1\n");
            if (cfg != null && cfg.torConnectionPadding) w.write("ConnectionPadding 1\n");
            if (cfg != null && cfg.torReducedConnectionPadding) w.write("ReducedConnectionPadding 1\n");
            if (cfg != null && cfg.torAvoidDiskWrites) w.write("AvoidDiskWrites 1\n");
        } finally {
            w.close();
        }
    }

    private static File resolveBinary(Context ctx) {
        File packed = new File(ctx.getApplicationInfo().nativeLibraryDir, "libtor.so");
        if (!packed.exists()) return null;
        File dest = new File(ctx.getDir("torbin", Context.MODE_PRIVATE), "libtor.so");
        try {
            if (!dest.exists() || dest.length() != packed.length()) {
                copyFile(packed, dest);
            }
            dest.setReadable(true, true);
            dest.setExecutable(true, true);
            if (dest.exists() && dest.canExecute()) return dest;
        } catch (Exception ignored) {}
        if (packed.canExecute()) return packed;
        return packed.exists() ? packed : null;
    }

    private static void copyFile(File src, File dst) throws Exception {
        FileInputStream in = new FileInputStream(src);
        try {
            FileOutputStream out = new FileOutputStream(dst);
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
    }

    private static void pump(Process proc) {
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream(), UTF8));
            String line;
            while ((line = r.readLine()) != null) {
                lastLine = line;
                if (line.indexOf("Bootstrapped") >= 0 || line.indexOf("[err]") >= 0) {
                    SkidEventBus.logSystem("TOR", "daemon", line);
                }
            }
        } catch (Exception ignored) {
        }
    }
}
