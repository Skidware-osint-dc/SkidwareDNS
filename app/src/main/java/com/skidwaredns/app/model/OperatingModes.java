package com.skidwaredns.app.model;

import com.skidwaredns.app.config.SkidConfig;

/**
 * Named engine modes for the Home chevron. Each mode flips a small set of
 * .skid flags so Start does the obvious thing.
 */
public final class OperatingModes {

    public static final String[] NAMES = new String[]{
            "DNS+Firewall",
            "DNS-Only",
            "VPN",
            "Tor",
            "Tor+VPN",
            "Tor+DNS",
            "I2P",
            "I2P+VPN",
            "I2P+DNS",
            "Tor+I2P",
            "Xray",
            "Hysteria",
            "WireGuard",
            "Lockdown"
    };

    public static final String[] BLURBS = new String[]{
            "Resolve + blocklists, no full-tunnel",
            "DNS capture only",
            "Full-tunnel VPN, DNS and firewall",
            "Embedded Tor daemon, no device tun",
            "Device traffic through embedded Tor",
            "DNS through Tor, no full-tunnel",
            "Embedded i2pd, no device tun",
            "Device traffic through embedded i2pd",
            "DNS through I2P, no full-tunnel",
            "Tor and i2pd together inside a tun",
            "Embedded Xray SOCKS (needs Tunnel-Host)",
            "Embedded Hysteria 2 (needs Tunnel-Host)",
            "WireGuard profile as the tunnel",
            "Strict default route + proxy lockdown"
    };

    private OperatingModes() {}

    public static boolean usesVpnTun(String mode) {
        if (mode == null) return true;
        String m = mode.trim();
        return !eq(m, "Tor")
                && !eq(m, "I2P")
                && !eq(m, "I2P-Only")
                && !eq(m, "Proxy-Only")
                && !eq(m, "SSH-Tunnel");
    }

    public static boolean usesDefaultRoute(String mode) {
        if (mode == null) return false;
        String m = mode.trim();
        return eq(m, "VPN")
                || eq(m, "VPN+DNS+Firewall")
                || eq(m, "Tor+VPN")
                || eq(m, "Tor+DNSCrypt+VPN")
                || eq(m, "I2P+VPN")
                || eq(m, "Tor+I2P")
                || eq(m, "Tor+DNSCrypt+I2P")
                || eq(m, "Xray")
                || eq(m, "Hysteria")
                || eq(m, "WireGuard")
                || eq(m, "WireGuard-VPN")
                || eq(m, "Mullvad-WG")
                || eq(m, "Mixnet-5Hop")
                || eq(m, "Stealth-DPI")
                || eq(m, "Lockdown")
                || eq(m, "Firewall-Only");
    }

    public static void apply(SkidConfig c, String mode) {
        if (c == null || mode == null) return;
        c.mode = mode;
        if (eq(mode, "DNS-Only")) {
            c.onDeviceBlocklistsEnabled = false;
            c.torEnabled = false;
            c.i2pEnabled = false;
        } else if (eq(mode, "DNS+Firewall")) {
            c.onDeviceBlocklistsEnabled = true;
        } else if (eq(mode, "VPN") || eq(mode, "VPN+DNS+Firewall")) {
            c.onDeviceBlocklistsEnabled = true;
        } else if (eq(mode, "Tor")) {
            c.torEnabled = true;
        } else if (eq(mode, "Tor+VPN") || eq(mode, "Tor+DNSCrypt+VPN")) {
            c.torEnabled = true;
            c.onDeviceBlocklistsEnabled = true;
        } else if (eq(mode, "Tor+DNS")) {
            c.torEnabled = true;
            c.onDeviceBlocklistsEnabled = true;
        } else if (eq(mode, "I2P") || eq(mode, "I2P-Only")) {
            c.i2pEnabled = true;
            c.proxyMode = "I2P-Tunnel";
        } else if (eq(mode, "I2P+VPN")) {
            c.i2pEnabled = true;
            c.onDeviceBlocklistsEnabled = true;
        } else if (eq(mode, "I2P+DNS")) {
            c.i2pEnabled = true;
            c.onDeviceBlocklistsEnabled = true;
        } else if (eq(mode, "Tor+I2P") || eq(mode, "Tor+DNSCrypt+I2P")) {
            c.torEnabled = true;
            c.i2pEnabled = true;
            c.onDeviceBlocklistsEnabled = true;
        } else if (eq(mode, "Xray")) {
            c.tunnel = "V2Ray/Xray";
        } else if (eq(mode, "Hysteria")) {
            c.tunnel = "Hysteria2";
            c.hysteriaVersion = 2;
        } else if (eq(mode, "WireGuard") || eq(mode, "WireGuard-VPN") || eq(mode, "Mullvad-WG")) {
            c.wgEnabled = true;
            c.tunnel = "WireGuard";
        } else if (eq(mode, "Lockdown")) {
            c.strictRoute = true;
            c.proxyLockdown = true;
            c.onDeviceBlocklistsEnabled = true;
            if ("None".equalsIgnoreCase(c.proxyMode)) c.proxyMode = "SOCKS5";
        }
    }

    public static String blurb(String mode) {
        for (int i = 0; i < NAMES.length; i++) {
            if (eq(NAMES[i], mode)) return BLURBS[i];
        }
        return "";
    }

    private static boolean eq(String a, String b) {
        return a != null && b != null && a.equalsIgnoreCase(b);
    }
}
