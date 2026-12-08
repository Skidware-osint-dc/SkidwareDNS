package com.skidwaredns.app.vpn;

import android.net.VpnService;

import com.skidwaredns.app.config.SkidConfig;
import com.skidwaredns.app.firewall.SkidFirewallEngine;
import com.skidwaredns.app.model.OperatingModes;
import com.skidwaredns.app.proxy.SocketStack;
import com.skidwaredns.app.tunnel.TunnelEngine;
import com.skidwaredns.app.util.SkidEventBus;

import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;

/**
 * Userspace NAT for the TUN. Previously non-DNS packets were dropped, so
 * full-tunnel modes black-holed TCP/UDP. IPv4 only (v6 still firewall-logged).
 */
public final class TunNatEngine {

    private static final Random RNG = new Random();
    private static final int MAX_UDP = 256;
    private static final int MAX_TCP = 128;
    private static final int MAX_UDP_FAST = 2048;
    private static final int MAX_TCP_FAST = 1024;

    private final VpnService vpn;
    private final SkidFirewallEngine firewall;
    private final Map<String, UdpFlow> udp = new LinkedHashMap<String, UdpFlow>();
    private final Map<String, TcpFlow> tcp = new LinkedHashMap<String, TcpFlow>();
    private volatile SkidConfig cfg;
    private volatile boolean running;

    public TunNatEngine(VpnService vpn, SkidFirewallEngine firewall) {
        this.vpn = vpn;
        this.firewall = firewall;
    }

    public void start(SkidConfig c) {
        this.cfg = c;
        this.running = true;
    }

    public synchronized void stop() {
        running = false;
        Iterator<UdpFlow> ui = udp.values().iterator();
        while (ui.hasNext()) ui.next().close();
        udp.clear();
        Iterator<TcpFlow> ti = tcp.values().iterator();
        while (ti.hasNext()) ti.next().close();
        tcp.clear();
    }

    public void handle(byte[] pkt, int len, FileOutputStream tunOut, Object writeLock, ExecutorService pool) {
        if (!running || pkt == null || len < 20) return;
        int ver = (pkt[0] >>> 4) & 0x0F;
        if (ver != 4) return;
        int ihl = (pkt[0] & 0x0F) * 4;
        if (ihl < 20 || len < ihl + 8) return;
        int proto = pkt[9] & 0xFF;
        if (proto == 17) handleUdp(pkt, len, ihl, tunOut, writeLock, pool);
        else if (proto == 6) handleTcp(pkt, len, ihl, tunOut, writeLock, pool);
    }

    private void handleUdp(byte[] pkt, int len, int ihl, final FileOutputStream tunOut,
                           final Object writeLock, ExecutorService pool) {
        int srcPort = ((pkt[ihl] & 0xFF) << 8) | (pkt[ihl + 1] & 0xFF);
        int dstPort = ((pkt[ihl + 2] & 0xFF) << 8) | (pkt[ihl + 3] & 0xFF);
        String dstIp = ipv4(pkt, 16);
        SkidFirewallEngine.Verdict v = firewall.evaluateDestination(vpn, dstIp, dstPort, true);
        if (!v.allowed) {
            SkidEventBus.recordDnsEvent("UDP", dstIp + ":" + dstPort, v.matchedRule, 0, true);
            return;
        }
        int payOff = ihl + 8;
        int payLen = len - payOff;
        if (payLen < 0) return;
        byte[] payload = new byte[payLen];
        System.arraycopy(pkt, payOff, payload, 0, payLen);
        final String key = ipv4(pkt, 12) + ":" + srcPort + ">" + dstIp + ":" + dstPort;
        UdpFlow flow;
        synchronized (this) {
            flow = udp.get(key);
            if (flow == null) {
                pruneUdp();
                try {
                    DatagramSocket ds = new DatagramSocket();
                    try { vpn.protect(ds); } catch (Exception ignored) {}
                    SocketStack.applyUdp(ds, cfg);
                    ds.connect(InetAddress.getByName(dstIp), dstPort);
                    flow = new UdpFlow(ds, copy(pkt, 12, 4), copy(pkt, 16, 4), srcPort, dstPort);
                    udp.put(key, flow);
                    final UdpFlow f = flow;
                    pool.execute(new Runnable() {
                        @Override public void run() { udpRecv(f, tunOut, writeLock); }
                    });
                } catch (Exception e) {
                    return;
                }
            }
        }
        try {
            flow.ds.send(new DatagramPacket(payload, payload.length));
            SkidEventBus.udpPacketsHandled.incrementAndGet();
            SkidEventBus.notePacket(payload.length, true);
        } catch (Exception ignored) {}
    }

    private void udpRecv(UdpFlow flow, FileOutputStream tunOut, Object writeLock) {
        byte[] buf = new byte[2048];
        DatagramPacket p = new DatagramPacket(buf, buf.length);
        try {
            while (running && flow.ds != null && !flow.ds.isClosed()) {
                flow.ds.setSoTimeout(Math.max(200, SocketStack.udpTimeoutMs(cfg)));
                try {
                    flow.ds.receive(p);
                } catch (java.net.SocketTimeoutException te) {
                    continue;
                }
                byte[] body = new byte[p.getLength()];
                System.arraycopy(p.getData(), p.getOffset(), body, 0, body.length);
                byte[] out = buildUdp4(flow.dstIp, flow.srcIp, flow.dstPort, flow.srcPort, body);
                synchronized (writeLock) {
                    tunOut.write(out);
                    tunOut.flush();
                }
                SkidEventBus.bytesIn.addAndGet(out.length);
                SkidEventBus.notePacket(body.length, false);
            }
        } catch (Exception ignored) {
        } finally {
            flow.close();
        }
    }

    private void handleTcp(byte[] pkt, int len, int ihl, final FileOutputStream tunOut,
                           final Object writeLock, ExecutorService pool) {
        int tcpOff = ihl;
        if (len < tcpOff + 20) return;
        int srcPort = ((pkt[tcpOff] & 0xFF) << 8) | (pkt[tcpOff + 1] & 0xFF);
        int dstPort = ((pkt[tcpOff + 2] & 0xFF) << 8) | (pkt[tcpOff + 3] & 0xFF);
        long seq = u32(pkt, tcpOff + 4);
        long ack = u32(pkt, tcpOff + 8);
        int dataOff = ((pkt[tcpOff + 12] >> 4) & 0xF) * 4;
        int flags = pkt[tcpOff + 13] & 0xFF;
        boolean syn = (flags & 0x02) != 0;
        boolean rst = (flags & 0x04) != 0;
        boolean fin = (flags & 0x01) != 0;
        boolean ackF = (flags & 0x10) != 0;
        int payOff = tcpOff + dataOff;
        int payLen = Math.max(0, len - payOff);
        String dstIp = ipv4(pkt, 16);
        String srcIp = ipv4(pkt, 12);
        final String key = srcIp + ":" + srcPort + ">" + dstIp + ":" + dstPort;

        if (rst) {
            synchronized (this) {
                TcpFlow f = tcp.remove(key);
                if (f != null) f.close();
            }
            return;
        }

        SkidFirewallEngine.Verdict v = firewall.evaluateDestination(vpn, dstIp, dstPort, false);
        if (!v.allowed) {
            SkidEventBus.recordDnsEvent("TCP", dstIp + ":" + dstPort, v.matchedRule, 0, true);
            byte[] rstPkt = buildTcp4(copy(pkt, 16, 4), copy(pkt, 12, 4), dstPort, srcPort,
                    0, seq + 1, 0x14, new byte[0]); // RST+ACK
            try {
                synchronized (writeLock) { tunOut.write(rstPkt); tunOut.flush(); }
            } catch (Exception ignored) {}
            return;
        }

        TcpFlow flow;
        synchronized (this) {
            flow = tcp.get(key);
        }

        if (syn && !ackF) {
            if (flow != null) return;
            synchronized (this) { pruneTcp(); }
            final TcpFlow nf = new TcpFlow();
            nf.srcIp = copy(pkt, 12, 4);
            nf.dstIp = copy(pkt, 16, 4);
            nf.srcPort = srcPort;
            nf.dstPort = dstPort;
            nf.clientNext = seq + 1;
            nf.ourSeq = (RNG.nextInt() & 0x7FFFFFFF) + 1;
            nf.key = key;
            synchronized (this) { tcp.put(key, nf); }
            final SkidConfig c = cfg;
            pool.execute(new Runnable() {
                @Override public void run() {
                    try {
                        Socket sock = TunnelEngine.openOutboundStream(vpn, c, dstIp, dstPort);
                        SocketStack.applyTcp(sock, c);
                        try { sock.setSoTimeout(0); } catch (Exception ignored) {}
                        nf.sock = sock;
                        nf.alive = true;
                        byte[] synAck = buildTcp4(nf.dstIp, nf.srcIp, nf.dstPort, nf.srcPort,
                                nf.ourSeq, nf.clientNext, 0x12, new byte[0]); // SYN+ACK
                        nf.ourSeq++;
                        synchronized (writeLock) { tunOut.write(synAck); tunOut.flush(); }
                        SkidEventBus.tcpStreamsHandled.incrementAndGet();
                        tcpRecv(nf, tunOut, writeLock);
                    } catch (Exception e) {
                        byte[] rstPkt = buildTcp4(nf.dstIp, nf.srcIp, nf.dstPort, nf.srcPort,
                                0, nf.clientNext, 0x14, new byte[0]);
                        try { synchronized (writeLock) { tunOut.write(rstPkt); tunOut.flush(); } }
                        catch (Exception ignored) {}
                        nf.close();
                        synchronized (TunNatEngine.this) { tcp.remove(key); }
                    }
                }
            });
            return;
        }

        if (flow == null || flow.sock == null) return;
        if (payLen > 0 && flow.sock != null) {
            try {
                synchronized (flow) {
                    flow.sock.getOutputStream().write(pkt, payOff, payLen);
                    flow.sock.getOutputStream().flush();
                    flow.clientNext = seq + payLen;
                    byte[] pureAck = buildTcp4(flow.dstIp, flow.srcIp, flow.dstPort, flow.srcPort,
                            flow.ourSeq, flow.clientNext, 0x10, new byte[0]);
                    synchronized (writeLock) { tunOut.write(pureAck); tunOut.flush(); }
                }
                SkidEventBus.notePacket(payLen, true);
            } catch (Exception e) {
                flow.close();
            }
        }
        if (fin) {
            flow.clientNext = seq + 1;
            try {
                byte[] finAck = buildTcp4(flow.dstIp, flow.srcIp, flow.dstPort, flow.srcPort,
                        flow.ourSeq, flow.clientNext, 0x11, new byte[0]);
                synchronized (writeLock) { tunOut.write(finAck); tunOut.flush(); }
            } catch (Exception ignored) {}
            flow.close();
            synchronized (this) { tcp.remove(key); }
        }
    }

    private void tcpRecv(TcpFlow flow, FileOutputStream tunOut, Object writeLock) {
        byte[] buf = new byte[1400];
        try {
            InputStream in = flow.sock.getInputStream();
            while (running && flow.alive && flow.sock != null && !flow.sock.isClosed()) {
                int n = in.read(buf);
                if (n < 0) break;
                byte[] body = new byte[n];
                System.arraycopy(buf, 0, body, 0, n);
                byte[] out;
                synchronized (flow) {
                    out = buildTcp4(flow.dstIp, flow.srcIp, flow.dstPort, flow.srcPort,
                            flow.ourSeq, flow.clientNext, 0x18, body); // PSH+ACK
                    flow.ourSeq += n;
                }
                synchronized (writeLock) { tunOut.write(out); tunOut.flush(); }
                SkidEventBus.bytesIn.addAndGet(out.length);
                SkidEventBus.notePacket(n, false);
            }
        } catch (Exception ignored) {
        } finally {
            try {
                byte[] fin = buildTcp4(flow.dstIp, flow.srcIp, flow.dstPort, flow.srcPort,
                        flow.ourSeq, flow.clientNext, 0x11, new byte[0]);
                synchronized (writeLock) { tunOut.write(fin); tunOut.flush(); }
            } catch (Exception ignored) {}
            flow.close();
            synchronized (this) { tcp.remove(flow.key); }
        }
    }

    private int maxUdp() {
        return (cfg != null && cfg.optimizeTunNat) ? MAX_UDP_FAST : MAX_UDP;
    }

    private int maxTcp() {
        return (cfg != null && cfg.optimizeTunNat) ? MAX_TCP_FAST : MAX_TCP;
    }

    private void pruneUdp() {
        if (udp.size() < maxUdp()) return;
        Iterator<Map.Entry<String, UdpFlow>> it = udp.entrySet().iterator();
        if (it.hasNext()) {
            it.next().getValue().close();
            it.remove();
        }
    }

    private void pruneTcp() {
        if (tcp.size() < maxTcp()) return;
        Iterator<Map.Entry<String, TcpFlow>> it = tcp.entrySet().iterator();
        if (it.hasNext()) {
            it.next().getValue().close();
            it.remove();
        }
    }

    public static boolean wantsForward(SkidConfig cfg) {
        if (cfg == null) return false;
        return OperatingModes.usesDefaultRoute(cfg.mode) || OperatingModes.usesVpnTun(cfg.mode)
                && !"DNS-Only".equalsIgnoreCase(cfg.mode);
    }

    private static byte[] buildUdp4(byte[] srcIp, byte[] dstIp, int srcPort, int dstPort, byte[] payload) {
        int udpLen = 8 + payload.length;
        int total = 20 + udpLen;
        byte[] pkt = new byte[total];
        pkt[0] = 0x45;
        pkt[2] = (byte) ((total >>> 8) & 0xFF);
        pkt[3] = (byte) (total & 0xFF);
        int id = RNG.nextInt(0xFFFF);
        pkt[4] = (byte) ((id >>> 8) & 0xFF);
        pkt[5] = (byte) (id & 0xFF);
        pkt[8] = 64;
        pkt[9] = 17;
        System.arraycopy(srcIp, 0, pkt, 12, 4);
        System.arraycopy(dstIp, 0, pkt, 16, 4);
        checksumIp(pkt);
        pkt[20] = (byte) ((srcPort >>> 8) & 0xFF);
        pkt[21] = (byte) (srcPort & 0xFF);
        pkt[22] = (byte) ((dstPort >>> 8) & 0xFF);
        pkt[23] = (byte) (dstPort & 0xFF);
        pkt[24] = (byte) ((udpLen >>> 8) & 0xFF);
        pkt[25] = (byte) (udpLen & 0xFF);
        System.arraycopy(payload, 0, pkt, 28, payload.length);
        int csum = udpTcpCsum(pkt, 20, udpLen, srcIp, dstIp, 17);
        pkt[26] = (byte) ((csum >>> 8) & 0xFF);
        pkt[27] = (byte) (csum & 0xFF);
        return pkt;
    }

    private static byte[] buildTcp4(byte[] srcIp, byte[] dstIp, int srcPort, int dstPort,
                                    long seq, long ack, int flags, byte[] payload) {
        int tcpLen = 20 + payload.length;
        int total = 20 + tcpLen;
        byte[] pkt = new byte[total];
        pkt[0] = 0x45;
        pkt[2] = (byte) ((total >>> 8) & 0xFF);
        pkt[3] = (byte) (total & 0xFF);
        int id = RNG.nextInt(0xFFFF);
        pkt[4] = (byte) ((id >>> 8) & 0xFF);
        pkt[5] = (byte) (id & 0xFF);
        pkt[8] = 64;
        pkt[9] = 6;
        System.arraycopy(srcIp, 0, pkt, 12, 4);
        System.arraycopy(dstIp, 0, pkt, 16, 4);
        checksumIp(pkt);
        pkt[20] = (byte) ((srcPort >>> 8) & 0xFF);
        pkt[21] = (byte) (srcPort & 0xFF);
        pkt[22] = (byte) ((dstPort >>> 8) & 0xFF);
        pkt[23] = (byte) (dstPort & 0xFF);
        putU32(pkt, 24, seq);
        putU32(pkt, 28, ack);
        pkt[32] = (byte) (5 << 4);
        pkt[33] = (byte) flags;
        pkt[34] = (byte) 0xFF;
        pkt[35] = (byte) 0xFF;
        System.arraycopy(payload, 0, pkt, 40, payload.length);
        int csum = udpTcpCsum(pkt, 20, tcpLen, srcIp, dstIp, 6);
        pkt[36] = (byte) ((csum >>> 8) & 0xFF);
        pkt[37] = (byte) (csum & 0xFF);
        return pkt;
    }

    private static void checksumIp(byte[] pkt) {
        pkt[10] = 0;
        pkt[11] = 0;
        int sum = 0;
        for (int i = 0; i < 20; i += 2) {
            sum += ((pkt[i] & 0xFF) << 8) | (pkt[i + 1] & 0xFF);
        }
        while ((sum >>> 16) != 0) sum = (sum & 0xFFFF) + (sum >>> 16);
        sum = ~sum & 0xFFFF;
        pkt[10] = (byte) ((sum >>> 8) & 0xFF);
        pkt[11] = (byte) (sum & 0xFF);
    }

    private static int udpTcpCsum(byte[] pkt, int off, int len, byte[] src, byte[] dst, int proto) {
        int sum = 0;
        for (int i = 0; i < 4; i += 2) {
            sum += ((src[i] & 0xFF) << 8) | (src[i + 1] & 0xFF);
            sum += ((dst[i] & 0xFF) << 8) | (dst[i + 1] & 0xFF);
        }
        sum += proto;
        sum += len;
        int end = off + len;
        int i = off;
        while (i + 1 < end) {
            sum += ((pkt[i] & 0xFF) << 8) | (pkt[i + 1] & 0xFF);
            i += 2;
        }
        if (i < end) sum += (pkt[i] & 0xFF) << 8;
        while ((sum >>> 16) != 0) sum = (sum & 0xFFFF) + (sum >>> 16);
        return ~sum & 0xFFFF;
    }

    private static String ipv4(byte[] p, int off) {
        return (p[off] & 0xFF) + "." + (p[off + 1] & 0xFF) + "." + (p[off + 2] & 0xFF) + "." + (p[off + 3] & 0xFF);
    }

    private static byte[] copy(byte[] s, int off, int n) {
        byte[] d = new byte[n];
        System.arraycopy(s, off, d, 0, n);
        return d;
    }

    private static long u32(byte[] p, int off) {
        return ((p[off] & 0xFFL) << 24) | ((p[off + 1] & 0xFFL) << 16)
                | ((p[off + 2] & 0xFFL) << 8) | (p[off + 3] & 0xFFL);
    }

    private static void putU32(byte[] p, int off, long v) {
        p[off] = (byte) ((v >>> 24) & 0xFF);
        p[off + 1] = (byte) ((v >>> 16) & 0xFF);
        p[off + 2] = (byte) ((v >>> 8) & 0xFF);
        p[off + 3] = (byte) (v & 0xFF);
    }

    private static final class UdpFlow {
        final DatagramSocket ds;
        final byte[] srcIp;
        final byte[] dstIp;
        final int srcPort;
        final int dstPort;
        UdpFlow(DatagramSocket ds, byte[] srcIp, byte[] dstIp, int srcPort, int dstPort) {
            this.ds = ds;
            this.srcIp = srcIp;
            this.dstIp = dstIp;
            this.srcPort = srcPort;
            this.dstPort = dstPort;
        }
        void close() { try { ds.close(); } catch (Exception ignored) {} }
    }

    private static final class TcpFlow {
        Socket sock;
        byte[] srcIp;
        byte[] dstIp;
        int srcPort;
        int dstPort;
        long clientNext;
        long ourSeq;
        boolean alive;
        String key;
        void close() {
            alive = false;
            if (sock != null) try { sock.close(); } catch (Exception ignored) {}
            sock = null;
        }
    }
}
