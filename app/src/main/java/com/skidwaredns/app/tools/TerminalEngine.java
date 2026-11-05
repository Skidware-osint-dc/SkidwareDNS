package com.skidwaredns.app.tools;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.jcraft.jsch.ChannelShell;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;
import com.skidwaredns.app.config.SkidConfig;
import com.skidwaredns.app.dns.DnsPacketCodec;
import com.skidwaredns.app.dns.DnsUpstreamResolver;
import com.skidwaredns.app.net.I2pCore;
import com.skidwaredns.app.net.TorCore;
import com.skidwaredns.app.util.SkidEventBus;
import com.skidwaredns.app.vpn.SkidVpnService;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.Properties;

/**
 * Local CLI plus a real JSch ChannelShell PTY. The buffer survives view rebuilds.
 */
public final class TerminalEngine {

    public interface Listener {
        void onOutput(String fullBuffer);
    }

    private static final TerminalEngine INSTANCE = new TerminalEngine();
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int MAX = 65536;

    private final StringBuilder buf = new StringBuilder();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Listener listener;
    private volatile Session sess;
    private volatile ChannelShell shell;
    private volatile OutputStream shellOut;
    private volatile boolean sshLive;
    private volatile String sshLabel = "";

    public static TerminalEngine get() { return INSTANCE; }

    private TerminalEngine() {
        buf.append("SkidwareDNS terminal\n");
        buf.append("Type help. ssh user@host opens a PTY. Input stays pinned at the bottom.\n\n");
        buf.append("skid> ");
    }

    public void setListener(Listener l) {
        this.listener = l;
        fire();
    }

    public String snapshot() {
        synchronized (buf) { return buf.toString(); }
    }

    public boolean sshLive() { return sshLive; }

    public String prompt() {
        return sshLive ? "" : "skid> ";
    }

    public void submit(final Context ctx, final SkidConfig cfg, final String raw) {
        if (raw == null) return;
        if (sshLive) {
            String t = raw.trim();
            if (".q".equals(t) || "skid:disconnect".equals(t)) {
                disconnect();
                return;
            }
            sendSsh(raw.endsWith("\n") || raw.endsWith("\r") ? raw : (raw + "\r"));
            return;
        }
        final String line = raw.trim();
        append("" + line + "\n");
        if (line.length() == 0) {
            append("skid> ");
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                handleLocal(ctx, cfg, line);
            }
        }, "skid-term").start();
    }

    public void disconnect() {
        sshLive = false;
        if (shell != null) try { shell.disconnect(); } catch (Exception ignored) {}
        if (sess != null) try { sess.disconnect(); } catch (Exception ignored) {}
        shell = null;
        sess = null;
        shellOut = null;
        sshLabel = "";
        append("\n[disconnected]\nskid> ");
    }

    public void clear() {
        synchronized (buf) { buf.setLength(0); }
        if (!sshLive) append("skid> ");
        else fire();
    }

    private void handleLocal(Context ctx, SkidConfig cfg, String line) {
        String[] parts = line.split("\\s+", 3);
        String cmd = parts[0].toLowerCase();
        try {
            if ("help".equals(cmd) || "?".equals(cmd)) {
                append("help               this list\n");
                append("status             engine / tor / i2p\n");
                append("dns <name>         resolve via current DNS core\n");
                append("tor [start|newnym] Orbot SOCKS / SIGNAL NEWNYM\n");
                append("i2p [lookup name]  SAM / HTTP / SOCKS status\n");
                append("ssh [user@host[:port]]  JSch PTY (password from Tools SSH)\n");
                append(".q                 leave a PTY (also skid:disconnect)\n");
                append("disconnect         close PTY from local prompt\n");
                append("clear              wipe scrollback\n");
            } else if ("clear".equals(cmd)) {
                clear();
                return;
            } else if ("status".equals(cmd)) {
                append("engine  " + SkidEventBus.getState() + "  " + SkidEventBus.getStatusLine() + "\n");
                append("profile " + SkidEventBus.getActiveProfileName() + "\n");
                append("dns     " + SkidVpnService.describeDnsSelection(cfg) + "\n");
                append("tor     " + TorCore.status() + "\n");
                append("i2p     " + I2pCore.status() + "\n");
                append("ssh     " + (sshLive ? sshLabel : "idle") + "\n");
            } else if ("dns".equals(cmd)) {
                if (parts.length < 2) {
                    append("usage: dns example.com\n");
                } else {
                    byte[] q = DnsPacketCodec.buildWireQuery(parts[1], 1);
                    DnsUpstreamResolver.UpstreamResult r = DnsUpstreamResolver.resolve(null, cfg, q);
                    String ans = r.wireResponse != null
                            ? DnsPacketCodec.extractAnswerSummary(r.wireResponse) : "(fail)";
                    append(ans + "  via " + r.protocolUsed
                            + (r.error != null ? "  " + r.error : "")
                            + "  " + r.latencyMs + "ms\n");
                }
            } else if ("tor".equals(cmd)) {
                String sub = parts.length > 1 ? parts[1].toLowerCase() : "status";
                if ("start".equals(sub) || "ensure".equals(sub)) {
                    TorCore.ensure(ctx, cfg);
                    append(TorCore.status() + "\n");
                } else if ("newnym".equals(sub) || "nym".equals(sub)) {
                    append(TorCore.newNym(null, cfg) + "\n");
                } else {
                    append(TorCore.status() + "\n");
                }
            } else if ("newnym".equals(cmd)) {
                append(TorCore.newNym(null, cfg) + "\n");
            } else if ("i2p".equals(cmd)) {
                if (parts.length > 1 && "lookup".equalsIgnoreCase(parts[1]) && parts.length > 2) {
                    append(I2pCore.lookup(cfg, parts[2]) + "\n");
                } else {
                    I2pCore.ensure(ctx, cfg);
                    append(I2pCore.status() + "\n");
                }
            } else if ("ssh".equals(cmd)) {
                openSsh(cfg, parts.length > 1 ? parts[1] : null);
                return;
            } else if ("disconnect".equals(cmd) || "exit".equals(cmd)) {
                append("not connected\n");
            } else {
                append("unknown: " + cmd + "  (help)\n");
            }
        } catch (Exception e) {
            append("error: " + e.getMessage() + "\n");
        }
        if (!sshLive) append("skid> ");
    }

    private void openSsh(SkidConfig cfg, String spec) {
        String host = cfg != null ? cfg.toolsSshHost : "";
        int port = cfg != null ? cfg.toolsSshPort : 22;
        String user = cfg != null ? cfg.toolsSshUser : "root";
        String pass = cfg != null ? cfg.toolsSshPass : "";
        if (spec != null && spec.length() > 0) {
            String s = spec.trim();
            int at = s.lastIndexOf('@');
            if (at > 0) {
                user = s.substring(0, at);
                s = s.substring(at + 1);
            }
            int colon = s.lastIndexOf(':');
            if (colon > 0) {
                host = s.substring(0, colon);
                try { port = Integer.parseInt(s.substring(colon + 1)); } catch (Exception ignored) {}
            } else {
                host = s;
            }
        }
        if (host == null || host.trim().isEmpty()) {
            append("usage: ssh user@host[:port]  (set Tools SSH password first)\n");
            append("skid> ");
            return;
        }
        append("connecting " + user + "@" + host + ":" + port + " …\n");
        Session s = null;
        ChannelShell ch = null;
        try {
            JSch jsch = new JSch();
            s = jsch.getSession(user, host.trim(), ToolNet.clampPort(port, 22));
            s.setPassword(pass == null ? "" : pass);
            Properties p = new Properties();
            p.put("StrictHostKeyChecking", "no");
            p.put("PreferredAuthentications", "password,keyboard-interactive");
            s.setConfig(p);
            s.setTimeout(15000);
            s.connect(15000);
            String fp = s.getHostKey() == null ? "?" : s.getHostKey().getFingerPrint(jsch);
            append("host-key " + fp + "\n");
            ch = (ChannelShell) s.openChannel("shell");
            ch.setPty(true);
            ch.setPtyType("xterm");
            ch.setPtySize(80, 24, 640, 480);
            final InputStream in = ch.getInputStream();
            OutputStream out = ch.getOutputStream();
            ch.connect(8000);
            this.sess = s;
            this.shell = ch;
            this.shellOut = out;
            this.sshLive = true;
            this.sshLabel = user + "@" + host + ":" + port;
            s = null;
            ch = null;
            SkidEventBus.logSystem("SSH", sshLabel, "PTY open");
            final InputStream rin = in;
            new Thread(new Runnable() {
                @Override public void run() { pump(rin); }
            }, "skid-pty").start();
        } catch (Exception e) {
            append("SSH failed: " + e.getMessage() + "\n");
            append("skid> ");
            if (ch != null) try { ch.disconnect(); } catch (Exception ignored) {}
            if (s != null) try { s.disconnect(); } catch (Exception ignored) {}
        }
    }

    private void pump(InputStream in) {
        byte[] b = new byte[2048];
        try {
            while (sshLive) {
                int n = in.read(b);
                if (n < 0) break;
                append(new String(b, 0, n, UTF8));
            }
        } catch (Exception ignored) {
        } finally {
            if (sshLive) disconnect();
        }
    }

    private void sendSsh(String data) {
        OutputStream o = shellOut;
        if (o == null) return;
        try {
            o.write(data.getBytes(UTF8));
            o.flush();
        } catch (Exception e) {
            append("\n[write failed] " + e.getMessage() + "\n");
            disconnect();
        }
    }

    private void append(String s) {
        synchronized (buf) {
            buf.append(s);
            if (buf.length() > MAX) {
                buf.delete(0, buf.length() - MAX);
            }
        }
        fire();
    }

    private void fire() {
        final Listener l = listener;
        if (l == null) return;
        final String snap = snapshot();
        main.post(new Runnable() {
            @Override public void run() { l.onOutput(snap); }
        });
    }
}
