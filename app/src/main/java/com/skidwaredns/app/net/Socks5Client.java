package com.skidwaredns.app.net;

import android.net.VpnService;

import com.skidwaredns.app.config.SkidConfig;
import com.skidwaredns.app.dns.DnsUpstreamResolver;
import com.skidwaredns.app.proxy.SocketStack;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * RFC 1928 / 1929 SOCKS5 client: CONNECT, optional user/pass, remote DNS (ATYP domain).
 */
public final class Socks5Client {

    private Socks5Client() {}

    public static Socket connect(VpnService vpn, SkidConfig cfg,
                                 String proxyHost, int proxyPort,
                                 String destHost, int destPort) throws Exception {
        String user = cfg != null ? cfg.socks5AuthUser : null;
        String pass = cfg != null ? cfg.socks5AuthPass : null;
        return connect(vpn, cfg, proxyHost, proxyPort, destHost, destPort, user, pass);
    }

    public static Socket connect(VpnService vpn, SkidConfig cfg,
                                 String proxyHost, int proxyPort,
                                 String destHost, int destPort,
                                 String user, String pass) throws Exception {
        int tmo = cfg != null ? Math.max(500, cfg.socks5ConnectTimeoutMs) : 8000;
        Socket s = new Socket();
        if (vpn != null && (cfg == null || !cfg.loopbackExperimental)) {
            try { vpn.protect(s); } catch (Exception ignored) {}
        }
        DnsUpstreamResolver.applyTcpSocketTuning(s, cfg);
        s.connect(new InetSocketAddress(proxyHost, proxyPort), tmo);
        s.setSoTimeout(Math.max(tmo, SocketStack.idleTimeoutMs(cfg)));
        handshake(s, destHost, destPort, user, pass);
        return s;
    }

    public static void handshake(Socket s, String destHost, int destPort, String user, String pass)
            throws Exception {
        InputStream in = s.getInputStream();
        OutputStream out = s.getOutputStream();
        boolean auth = user != null && !user.isEmpty();
        if (auth) {
            out.write(new byte[]{0x05, 0x02, 0x00, 0x02});
        } else {
            out.write(new byte[]{0x05, 0x01, 0x00});
        }
        out.flush();
        int ver = in.read();
        int method = in.read();
        if (ver != 0x05) throw new Exception("SOCKS version " + ver);
        if (method == 0x02) {
            byte[] u = (user == null ? "" : user).getBytes(StandardCharsets.UTF_8);
            byte[] p = (pass == null ? "" : pass).getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream authBuf = new ByteArrayOutputStream();
            authBuf.write(0x01);
            authBuf.write(u.length & 0xFF);
            authBuf.write(u);
            authBuf.write(p.length & 0xFF);
            authBuf.write(p);
            out.write(authBuf.toByteArray());
            out.flush();
            if (in.read() != 0x01 || in.read() != 0x00) {
                throw new Exception("SOCKS5 username/password rejected");
            }
        } else if (method != 0x00) {
            throw new Exception("SOCKS5 method " + method + " not offered");
        }

        byte[] host = destHost.getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream req = new ByteArrayOutputStream();
        req.write(0x05);
        req.write(0x01); // CONNECT
        req.write(0x00);
        if (isIpv4(destHost)) {
            req.write(0x01);
            InetAddress a = InetAddress.getByName(destHost);
            req.write(a.getAddress());
        } else {
            req.write(0x03);
            req.write(host.length & 0xFF);
            req.write(host);
        }
        req.write((destPort >>> 8) & 0xFF);
        req.write(destPort & 0xFF);
        out.write(req.toByteArray());
        out.flush();

        byte[] hdr = new byte[4];
        readFully(in, hdr);
        if (hdr[0] != 0x05 || hdr[1] != 0x00) {
            throw new Exception("SOCKS CONNECT failed code=" + (hdr[1] & 0xFF));
        }
        int atyp = hdr[3] & 0xFF;
        if (atyp == 1) {
            skip(in, 4 + 2);
        } else if (atyp == 4) {
            skip(in, 16 + 2);
        } else if (atyp == 3) {
            int n = in.read() & 0xFF;
            skip(in, n + 2);
        }
    }

    /** Resolve A via DNS-over-TCP to 1.1.1.1 through this SOCKS hop (Tor-safe). */
    public static String resolveA(VpnService vpn, SkidConfig cfg,
                                  String proxyHost, int proxyPort, String qname) throws Exception {
        Socket s = connect(vpn, cfg, proxyHost, proxyPort, "1.1.1.1", 53);
        try {
            byte[] q = buildDnsQuery(qname, 1);
            byte[] framed = new byte[q.length + 2];
            framed[0] = (byte) ((q.length >>> 8) & 0xFF);
            framed[1] = (byte) (q.length & 0xFF);
            System.arraycopy(q, 0, framed, 2, q.length);
            s.getOutputStream().write(framed);
            s.getOutputStream().flush();
            InputStream in = s.getInputStream();
            int hi = in.read();
            int lo = in.read();
            if (hi < 0 || lo < 0) return null;
            int n = (hi << 8) | lo;
            if (n < 12 || n > 4096) return null;
            byte[] resp = new byte[n];
            readFully(in, resp);
            return firstA(resp);
        } finally {
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    private static byte[] buildDnsQuery(String name, int qtype) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int id = (int) (System.nanoTime() & 0xFFFF);
        o.write((id >>> 8) & 0xFF);
        o.write(id & 0xFF);
        o.write(0x01);
        o.write(0x00);
        o.write(0);
        o.write(1);
        o.write(0);
        o.write(0);
        o.write(0);
        o.write(0);
        o.write(0);
        o.write(0);
        String[] labels = name.split("\\.");
        for (int i = 0; i < labels.length; i++) {
            byte[] b = labels[i].getBytes(StandardCharsets.US_ASCII);
            o.write(b.length);
            o.write(b, 0, b.length);
        }
        o.write(0);
        o.write(0);
        o.write(qtype);
        o.write(0);
        o.write(1);
        return o.toByteArray();
    }

    private static String firstA(byte[] dns) {
        if (dns == null || dns.length < 12) return null;
        int qd = ((dns[4] & 0xFF) << 8) | (dns[5] & 0xFF);
        int an = ((dns[6] & 0xFF) << 8) | (dns[7] & 0xFF);
        int i = 12;
        for (int q = 0; q < qd && i < dns.length; q++) {
            while (i < dns.length && dns[i] != 0) {
                if ((dns[i] & 0xC0) == 0xC0) { i += 2; break; }
                i += 1 + (dns[i] & 0xFF);
            }
            if (i < dns.length && dns[i] == 0) i++;
            i += 4;
        }
        for (int a = 0; a < an && i + 12 <= dns.length; a++) {
            if ((dns[i] & 0xC0) == 0xC0) i += 2;
            else {
                while (i < dns.length && dns[i] != 0) i += 1 + (dns[i] & 0xFF);
                i++;
            }
            if (i + 10 > dns.length) break;
            int type = ((dns[i] & 0xFF) << 8) | (dns[i + 1] & 0xFF);
            int rdlen = ((dns[i + 8] & 0xFF) << 8) | (dns[i + 9] & 0xFF);
            i += 10;
            if (type == 1 && rdlen == 4 && i + 4 <= dns.length) {
                return (dns[i] & 0xFF) + "." + (dns[i + 1] & 0xFF) + "."
                        + (dns[i + 2] & 0xFF) + "." + (dns[i + 3] & 0xFF);
            }
            i += rdlen;
        }
        return null;
    }

    private static boolean isIpv4(String s) {
        if (s == null) return false;
        int dots = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '.') dots++;
            else if (c < '0' || c > '9') return false;
        }
        return dots == 3;
    }

    private static void readFully(InputStream in, byte[] buf) throws Exception {
        int o = 0;
        while (o < buf.length) {
            int n = in.read(buf, o, buf.length - o);
            if (n < 0) throw new Exception("SOCKS EOF");
            o += n;
        }
    }

    private static void skip(InputStream in, int n) throws Exception {
        for (int i = 0; i < n; i++) {
            if (in.read() < 0) return;
        }
    }
}
