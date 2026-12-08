package com.skidwaredns.app.model;

import com.skidwaredns.app.config.SkidConfig;

/**
 * Named engine modes for the Home chevron. Each mode flips a small set of
 * .skid flags so Start does the obvious thing.
 */
public final class OperatingModes {

    public static final String[] NAMES = new String[]{
            "DNS-Only",
            "Firewall-Only",
            "DNS+Firewall",
            "VPN",
            "Proxy-Only",
            "Tor",
            "Tor+VPN",
            "Tor+DNS",
            "I2P",
            "I2P+VPN",
            "I2P+DNS",
            "Tor+I2P",
            "Xray",
            "Xray+VPN",
            "Hysteria",
            "Hysteria+VPN",
            "WireGuard",
            "WireGuard+DNS",
            "Mullvad",
            "DNSCrypt",
            "DoT",
            "DoH",
            "Privacy",
            "Anonymous",
            "Security",
            "Lockdown"
    };

    public static final String[] BLURBS = new String[]{
            "DNS capture only",
            "Blocklists + tun, no proxy",
            "Resolve + blocklists",
            "Full-tunnel VPN",
            "Local SOCKS/HTTP, no tun",
            "Embedded Tor, no device tun",
            "Device traffic through Tor",
            "DNS through Tor",
            "Embedded i2pd, no device tun",
            "Device traffic through i2pd",
            "DNS through I2P",
            "Tor and i2pd inside a tun",
            "Embedded Xray (needs Tunnel-Host)",
            "Full-tunnel via Xray",
            "Embedded Hysteria 2 (needs Tunnel-Host)",
            "Full-tunnel via Hysteria 2",
            "WireGuard profile",
            "WireGuard + DNS capture",
            "Mullvad relay + WireGuard",
            "DNSCrypt module + tun",
            "DNS-over-TLS",
            "DNS-over-HTTPS",
            "Tor + I2P + DNSCrypt",
            "Tor+VPN + DNS, no logs path",
            "Firewall + DoH + lockdown",
            "Strict default route + kill-switch"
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
                || eq(m, "Xray+VPN")
                || eq(m, "Hysteria")
                || eq(m, "Hysteria+VPN")
                || eq(m, "WireGuard")
                || eq(m, "WireGuard-VPN")
                || eq(m, "WireGuard+DNS")
                || eq(m, "Mullvad")
                || eq(m, "Mullvad-WG")
                || eq(m, "Mixnet-5Hop")
                || eq(m, "Stealth-DPI")
                || eq(m, "Privacy")
                || eq(m, "Anonymous")
                || eq(m, "Security")
                || eq(m, "Lockdown")
                || eq(m, "Firewall-Only");
    }

    public static void apply(SkidConfig c, String mode) {
        if (c == null || mode == null) return;
        c.mode = mode;
        if (eq(mode, "DNS-Only")) {
            c.onDeviceBlocklistsEnabled = false;
        } else if (eq(mode, "Firewall-Only")) {
            c.onDeviceBlocklistsEnabled = true;
            c.proxyMode = "None";
        } else if (eq(mode, "DNS+Firewall")) {
            c.onDeviceBlocklistsEnabled = true;
        } else if (eq(mode, "VPN") || eq(mode, "VPN+DNS+Firewall")) {
            c.onDeviceBlocklistsEnabled = true;
        } else if (eq(mode, "Proxy-Only")) {
            if ("None".equalsIgnoreCase(c.proxyMode)) c.proxyMode = "SOCKS5";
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
        } else if (eq(mode, "Tor+I2P") || eq(mode, "Tor+DNSCrypt+I2P")) {
            c.torEnabled = true;
            c.i2pEnabled = true;
            c.onDeviceBlocklistsEnabled = true;
        } else if (eq(mode, "Xray") || eq(mode, "Xray+VPN")) {
            c.tunnel = "V2Ray/Xray";
        } else if (eq(mode, "Hysteria") || eq(mode, "Hysteria+VPN")) {
            c.tunnel = "Hysteria2";
            c.hysteriaVersion = 2;
        } else if (eq(mode, "WireGuard") || eq(mode, "WireGuard-VPN") || eq(mode, "WireGuard+DNS")) {
            c.wgEnabled = true;
            c.tunnel = "WireGuard";
        } else if (eq(mode, "Mullvad") || eq(mode, "Mullvad-WG")) {
            c.mullvadEnabled = true;
            c.wgEnabled = true;
            c.tunnel = "WireGuard";
        } else if (eq(mode, "DNSCrypt")) {
            c.dnscryptModuleEnabled = true;
            c.dnsMode = "DNSCrypt";
            c.globalDnsCategory = "Other DNS";
        } else if (eq(mode, "DoT")) {
            c.dnsMode = "DNS-over-TLS";
            c.globalDnsCategory = "Other DNS";
        } else if (eq(mode, "DoH")) {
            c.dnsMode = "Injector-DoH";
            c.globalDnsCategory = "Other DNS";
        } else if (eq(mode, "Privacy")) {
            c.torEnabled = true;
            c.i2pEnabled = true;
            c.dnscryptModuleEnabled = true;
            c.dnsMode = "DNSCrypt";
        } else if (eq(mode, "Anonymous")) {
            c.torEnabled = true;
            c.onDeviceBlocklistsEnabled = true;
            c.dnsMode = "DNSCrypt";
            c.dnscryptModuleEnabled = true;
        } else if (eq(mode, "Security")) {
            c.onDeviceBlocklistsEnabled = true;
            c.dnsMode = "Rethink-DoH";
            c.killSwitch = true;
            c.strictRoute = true;
            c.blockIpv6Leaks = true;
        } else if (eq(mode, "Lockdown")) {
            c.strictRoute = true;
            c.proxyLockdown = true;
            c.killSwitch = true;
            c.blockIpv6Leaks = true;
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
