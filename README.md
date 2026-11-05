# SkidwareDNS

**v6.1.0-skid** · `versionCode 610` · Android 7+ (API 24) · target SDK 34 · [GPL-3.0-or-later](./LICENSE)

[![Build APK](https://github.com/Skidware-osint-dc/SkidwareDNS/actions/workflows/build-apk.yml/badge.svg)](https://github.com/Skidware-osint-dc/SkidwareDNS/actions/workflows/build-apk.yml)

A local Android VPN, encrypted DNS router, firewall, and tunnel forge in **one APK**. Traffic stays on the device unless you turn on a tunnel. Profiles are plain-text **`.skid`** files you can export, share, and re-import.

Package: `com.skidwaredns.app`  
Official APKs are built and signed by [GitHub Actions](https://github.com/Skidware-osint-dc/SkidwareDNS/actions/workflows/build-apk.yml) — download from [Releases](https://github.com/Skidware-osint-dc/SkidwareDNS/releases) or the latest workflow run (artifact **SkidwareDNS-signed**).

---

## What it is

SkidwareDNS is a **on-device** control plane for DNS, firewalling, and tunnels. You tap **START**, Android shows the system VPN consent sheet, and (depending on mode) we create a local TUN. DNS queries and optionally IP packets hit our engine first. A `.skid` profile decides whether each name is allowed, which resolver speaks DoH/DoT/DNSCrypt, whether SOCKS/WireGuard/SSH/Tor/I2P is in the path, and how TCP/UDP/TLS sockets are tuned.

The Home chart is live **allowed vs blocked** from that path. Stats is the same counters as tiles. Configure is every knob in one searchable hub. SKID is the raw profile. Tools are LAN utilities that happen to live in the same APK so you are not sideloading six other apps.

It is **not**:

- a hosted VPN provider, a cloud account, or a “Skidware network”
- a wrapper around someone else’s APK
- a root / iptables firewall — we only see what the VPN framework gives us
- a full Tor, i2pd, Xray, or Hysteria **binary**. Those screens write settings and talk to **local** SOCKS/HTTP (Orbot `:9050`, i2pd `:4444`, …) when those apps are actually running
- a guarantee of anonymity. A DNS+Firewall mode does not hide your IP. A mis-set profile can leak. See [Security](#security-model--concerns) and [Q&A](#qa)

Nothing is uploaded by the app itself. Blocklists, logs, PCAP, and `.skid` profiles stay on the phone (until you export them).

---

## Install

1. Download the signed APK from [Releases](https://github.com/Skidware-osint-dc/SkidwareDNS/releases) or [Actions](https://github.com/Skidware-osint-dc/SkidwareDNS/actions) (or build it — see [Building](#building)). **v6.0.1+ uses a new signing certificate** — uninstall any older SkidwareDNS first; Android will not update over the leaked v5/v6.0.0 key.
2. Allow install from the source you used.
3. Open the app. The **first-run intro** (six screens) explains DNS, modes, tunnels, and tools. Skip anytime; replay it from **Configure → Settings → Replay first-run intro**.
4. Pick a mode on Home (chevron next to **START**), then tap **START**. Android will ask for the VPN consent dialog.

Min SDK 24 (Android 7). Target 34.

---

## Five tabs

| Tab | What you get |
| --- | --- |
| **Home** | Protection state, live **allowed vs blocked** spark chart (tap a series to inspect), 6-line recent log, live ↑/↓ bytes (B / KB / MB / GB) and packet count, START / STOP / PAUSE, **15 operating modes** |
| **Stats** | Larger live chart, six tiles (DNS OK, blocked, TCP, UDP, bytes, RTT), mode + stack badges, flush DNS cache / reset counters, full telemetry dump |
| **SKID** | `.skid` Config Studio — 23 built-in presets, raw editor, import / export / share |
| **Configure** | Searchable hub: Mullvad, NymVPN, HTTP Injector, privacy stack, **Tools**, **Open Port 1–64000**, **Stack Lab**, HTTPS/TLS, DNS, firewall, apps, network, settings |
| **Logs** | Packet / debug log and PCAP export |

Bottom nav: Home · Stats · SKID · Configure · Logs.

---

## Operating modes (15)

The Home chevron sets `Mode=` and a small set of flags so **START** does the obvious thing.

| Mode | VPN tun | Default route | Intent |
| --- | --- | --- | --- |
| DNS+Firewall | yes | no | Resolve + blocklists, no full-tunnel |
| DNS-Only | yes | no | DNS capture only |
| Firewall-Only | yes | yes | Blocklists + tun, no proxy |
| VPN+DNS+Firewall | yes | yes | Full-tunnel |
| Proxy-Only | **no** | no | Local SOCKS/HTTP only |
| WireGuard-VPN | yes | yes | WireGuard profile as the tunnel |
| Mullvad-WG | yes | yes | Mullvad relay + WireGuard |
| SSH-Tunnel | **no** | no | SSH SOCKS jump |
| Tor+DNSCrypt+VPN | yes | yes | Tor + DNSCrypt inside a tun |
| Tor+DNSCrypt+I2P | yes | yes | Tor + DNSCrypt + I2P |
| I2P-Only | **no** | no | Purple I2P proxies |
| Mixnet-5Hop | yes | yes | Nym 5-hop mixnet |
| Stealth-DPI | yes | yes | Full-tunnel + always DPI desync |
| Lockdown | yes | yes | Strict default route + proxy lockdown |
| LAN-Tools | **no** | no | Local FTP / Open Port / scanners |

---

## Features

### DNS & firewall

- DoH / DoT / DNSCrypt / ODoH-style resolver selection, DNS booster cache, split DNS, leak prevention
- On-device blocklist packs, per-domain / per-port / per-app rules, bypass / torify UIDs
- Universal rules: block on lock, metered, LAN, newly installed apps, non-DNS UDP, unknown DNS
- Firewall bubble banner when a rule fires
- LBox DNS templates, cloaking / forwarding / whitelist / IP blacklist

### Tunnels & privacy

- **WireGuard** profile (endpoint, keys, AllowedIPs, DNS, listen port, keepalive, MTU, PSK)
- **Mullvad** — 23 pinned relays (Tallinn 100G DAITA, Zurich, Sofia, London, Copenhagen, Helsinki, Nicosia, Tel Aviv, Zurich SSH/V2Ray bridge), live API sync, true multihop (`EntryIPv4:ExitMultihopPort`), DAITA padding, SOCKS5 `:1080`
- **NymVPN** — Auto / Anonymous / Fastest / Random profiles, mixnet sliders (continuous traffic, cover, packet mixing), QUIC + AmneziaWG obfuscation, stealth API cover domains
- **HTTP Injector / Tunnel Forge** — SSH + UDPGW, V2Ray/Xray (VMess/VLESS/Trojan/SS/SOCKS/WG) with 8 transports + Reality, Hysteria 1/2, Shadowsocks 2022, custom HTTP payload, share URI import (`vless://`, `vmess://`, `trojan://`, `ss://`, `hy2://`)
- **Tor / Orbot** — `TorCore` starts Orbot, waits for SOCKS, CONNECT with stream isolation, control-port `SIGNAL NEWNYM`. `.onion` answers Fake-IP then SOCKS ATYP domain. No Tor binary in the APK.
- **Purple I2P** — `I2pCore` SAM v3 STREAM (kept SESSION), HTTP `:4444`, SOCKS `:4447`. `.i2p` Fake-IP + name lookup. No i2pd binary in the APK.
- Jump hosts, MASQUE, JA3 presets, Fake-IP `198.18.0.0/15`, DPI desync / TLS record split / mixed-case SNI

### Stack Lab (v6.0)

Configure → **Stack Lab** (hub tile). Extra knobs that persist as `.skid` keys and apply where the platform allows:

| Group | Settings |
| --- | --- |
| **TCP** | SO_LINGER, keepalive probes, SACK, timestamps, TIME_WAIT reuse, FIN timeout, pacing, SYN backlog |
| **UDP** | DF, GRO, hairpin NAT, multicast TTL, NAT table size, connect timeout |
| **Socket** | linger, SO_PRIORITY, SO_MARK, dual-stack, SO_BINDTODEVICE |
| **SOCKS5 / HTTP CONNECT** | user/pass, UDP ASSOCIATE, remote DNS, connect timeout |
| **WireGuard** | private key, AllowedIPs, DNS, listen port, keepalive, MTU, PSK |
| **Tor & Orbot** | SOCKS/HTTP/control ports, VPN mode, start-on-connect, NEWNYM, circuit timeout |
| **I2P** | inbound/outbound length & quantity, hidden mode |
| **VPN & network** | always-on hint, block IPv6, Happy Eyeballs + delay, captive-portal bypass, prefer Wi-Fi |
| **TLS / HTTPS** | max TLS, 1.3-only, OCSP stapling, strict pin, GREASE, ECH, HTTP/3 alt-svc, trust system CAs |

Linger and TLS 1.3-only are applied on real sockets via `SocketStack`.

### Tools hub (v5.7 / v6.1) — LAN utilities, one APK

Reimplemented in Java. Not a copy of those projects, and not GPLv3 code from them.

| Screen | Inspired by | What it does here |
| --- | --- | --- |
| **FTPS / file share** | [drweb86/dotnet-ftps-server](https://github.com/drweb86/dotnet-ftps-server) | Password FTP on `:2121` (PASV, UTF-8). TLS/AUTH not bundled. |
| **Network scanner** | [usamaiqb/network-scanner](https://github.com/usamaiqb/network-scanner) | This `/24` TCP sweep + mDNS + SSDP. No root. |
| **Shellwave SSH** | [LordOfPolls/Shellwave](https://github.com/LordOfPolls/Shellwave) | Banner, password exec, SFTP ls (JSch 0.1.55). One-shot, not a PTY. |
| **Terminal** | — | Pinned input (not a wrapping ScrollView). Local CLI (`help`, `dns`, `tor`, `i2p`) plus JSch `ChannelShell` PTY. Type `.q` to leave a PTY. |
| **Knock on Ports** | [impalex/knockonports](https://github.com/impalex/knockonports) | TCP/UDP knockd sequences with delay. ICMP skipped (needs root). |
| **Port checker** | [CodeDead/Advanced-PortChecker-android](https://github.com/CodeDead/Advanced-PortChecker-android) | TCP/UDP range on one host (max 4096). Catalog names attached. |
| **Folder mirror** | [He11PC/android-mirror](https://github.com/He11PC/android-mirror) | One-way copy: local, `ftp://`, `sftp:`, `http://`. No SMB/NFS. |

Settings persist as `Tools-*` keys. Only scan / knock / check hosts you own.

### Open Port 1–64000 (v5.6)

Binds TCP/UDP **1–64000** on this device’s LAN IP. Catalog names 6000+ services from [IANA](https://www.iana.org/assignments/service-names-port-numbers/service-names-port-numbers.xhtml), [IpCisco](https://ipcisco.com/lesson/network-ports/), and [Wikipedia’s TCP/UDP port list](https://en.wikipedia.org/wiki/List_of_TCP_and_UDP_port_numbers). Other ports get an RFC 6335 range note. Not a proxy: accepted clients get a banner, then the socket closes.

Jump chips include **WG 51820**. Bind Device-IP / `0.0.0.0` / loopback. Opened ports persist as `OPEN LISTEN PORTS []`.

### UI

- AMOLED matte + sky `#6AD2FF`
- Lucide-style vector icons (`SkidIcons`, 78 glyphs, 2.25px stroke)
- Accent-tinted wells, card wash, sky selected tab
- Hub tiles stagger-fade; Stats / Home cards fade in; first-run overlay

---

## `.skid` config format

Human-readable. Two shapes:

```
# comments and === section banners ===
DNS SERVERS [https://sky.rethinkdns.com/rec, tls://1dot1dot1dot1.cloudflare-dns.com]
FIREWALL RULES [BLOCK_DOMAIN:doubleclick.net, BLOCK_PORT:445]

Mode=DNS+Firewall
Name=RDNS-Stealth-Core
TCP-NoDelay=true
HTTPS-MinTLS=TLS 1.2
WG-Keepalive-Sec=25
```

- Bracket arrays: `KEY [a, b, c]`
- Directives: `Key-Name=value` (booleans `true`/`false`, ints, strings)
- Parser normalizes keys (strips non-alphanumerics, lowercases) so `TCP-NoDelay` and `tcpnodelay` match
- Unknown keys are ignored; empty values keep defaults
- Round-trip is lossless for known keys (`SkidConfigParser.serialize` ↔ `parse`)

Import from Files / Share (`.skid` intent filter) or the SKID tab. Export / share from the same place. Active profile is stored in `SharedPreferences` as `active_skid_raw`.

---

## Built-in profiles (`configs/`)

| File | Profile |
| --- | --- |
| `rdns_fortress.skid` | RethinkDNS Security + DNS Booster + DPI Auto |
| `skidwareproxy_dpi_desync.skid` | WireGuard + Flood WG + Hybrid DPI Desync |
| `invizible_tor_dnscrypt.skid` | Tor + DNSCrypt Onion Shield |
| `hysteria_tls_obfs.skid` | Hysteria + ControlD DoT + TLS/SSL (Obfs) |
| `xray_http_payload.skid` | Xray WebSocket + HTTP payload forge |
| `dnstt_ssh_stealth.skid` | SSH over DNS (DNSTT SlowDNS) |
| `nym_strongswan_mixnet.skid` | Nym 5-hop + strongSwan IKEv2 |
| `lbox_tls_record_frag.skid` | LBox templates + gVisor + TLS record fragment |
| `invizible_full_trimodule.skid` | DNSCrypt + Tor + Purple I2P + ARP MITM |
| `megaproxy_masque_jumphost.skid` | HTTPS jump + MASQUE-H3 + JA3 + UID check |
| `lumine_hysteria2_fakeip.skid` | Fake-IP `198.18.0.0/15` + Hysteria2 |
| `injector_ssh_http_payload.skid` | HTTP Proxy → SSH + UDPGW + header replacer |
| `injector_xray_vless_reality_xhttp.skid` | Xray VLESS + XHTTP + Reality |
| `injector_hysteria2_quicwin_hop.skid` | Hysteria2 + 16 MB QUIC window + port hop |
| `injector_ss2022_blake3_doh_quad9.skid` | Shadowsocks 2022-blake3 + Quad9 DoH |
| `nymvpn_anonymous_mixnet_690ms.skid` | Nym Anonymous 5-hop (~690 ms) |
| `nymvpn_anticensorship_quic_stealth.skid` | Nym QUIC + AmneziaWG + stealth API |
| `mullvad_tallinn_100g_daita.skid` | Tallinn `ee-tll-wg-101` 100G DAITA |
| `mullvad_zurich_to_tallinn_multihop.skid` | Zurich → Tallinn WG multihop |
| `mullvad_zurich_bridge_ssh_v2ray.skid` | Zurich SSH/V2Ray bridge |
| `mullvad_sofia_daita.skid` | Sofia `bg-sof-wg-001` DAITA |
| `mullvad_london_100g.skid` | London `gb-lon-wg-101` 100G |
| `mullvad_copenhagen_to_sofia_multihop.skid` | Copenhagen → Sofia multihop |

---

## Architecture

```
app/src/main/java/com/skidwaredns/app/
  ui/          MainActivity, ConfigureScreens, StackLab, Tools, Open Port,
               Mullvad / Nym / Injector / InviZible screens, LiveChartView,
               OnboardingScreens, SkidIcons, UiFactory
  vpn/         SkidVpnService, Quick Settings tile, boot / shell-script receiver
  dns/         packet codec, upstream resolver, DNSCrypt list manager
  firewall/    SkidFirewallEngine
  proxy/       SocketStack, local proxy, OpenPortEngine, PortCatalog
  tunnel/      WireGuard / Mullvad / Nym / Xray / Hysteria helpers
  tools/       FTP, LAN scan, SSH (JSch), knock, port-check, mirror
  config/      SkidConfig model, parser/serializer, store + presets
  model/       OperatingModes, DnsPresets
  util/        SkidEventBus, PCAP, TLS SNI inspector, diagnostics
```

- **Language:** Java 8 source, no Kotlin, no lambdas in UI (anonymous classes)
- **VPN:** `android.net.VpnService` TUN; some modes skip the tun entirely
- **Sockets:** `SocketStack.applyTcp` / `applyUdp` / `openTls` on every listener and outbound
- **SSH:** `app/libs/jsch-0.1.55.jar` (jcraft). Do **not** swap in JSch 0.2.x — d8 NPEs on `Channel$1`
- **Verify:** `tools/verify/VerifySkidV51.java` — host-JVM checks (197 as of v6.0)

---

## How the engine works

1. **Consent.** `VpnService.prepare()` — if the user has not granted VPN, we do not start.
2. **TUN (most modes).** Android gives us a file descriptor. We read IP packets, parse DNS on UDP 53/5353/853 (and remap 53→DoH when that flag is on), run `SkidFirewallEngine`, and either drop, answer locally, or **NAT-forward** TCP/UDP through `TunNatEngine` (userspace SYN/ACK + UDP NAT). DNS-Only still black-holes non-DNS. Full-tunnel modes no longer drop everything that is not DNS.
3. **No TUN (Proxy-Only, I2P-Only, SSH-Tunnel, LAN-Tools).** We do **not** capture device traffic. We only bind local SOCKS/HTTP or run Tools. Apps must be pointed at `127.0.0.1:10808` themselves.
4. **Sockets.** Outbound TCP/UDP/TLS go through `SocketStack` (buffers, nodelay, linger, SNI, ALPN, optional pin). Listeners default to **loopback** (`Bind-Loopback-Only=true`) so the proxy is not on the LAN unless you turn that off.
5. **Tunnels.** WireGuard/Mullvad/Hysteria/Xray settings are stored in `.skid` and used to **configure** the path. There is no magic remote Skidware server.
6. **Modes.** The Home chevron is a preset of flags (`OperatingModes.apply`). Lockdown turns on strict default route + proxy lockdown. LAN-Tools does not take the VPN.

If Orbot is not running, “Tor+DNSCrypt+VPN” will not make you a Tor user — `TorCore` broadcasts Orbot START, waits for SOCKS, and CONNECT/NEWNYM against `:9050`/`:9051`. Same for I2P (`I2pCore` SAM v3 / HTTP `:4444` / SOCKS `:4447`). We still **do not ship** a Tor or i2pd binary. Always check Home / Stats after START.

---

## Security model & concerns

This is a **local lab / privacy tool**, not a hardened appliance. An honest pass over the tree (v6.1.0) found the following. We document them instead of pretending they are not there.

| Severity | Issue | Where | What it means |
| --- | --- | --- | --- |
| **Critical (historical)** | Release JKS + password `skidware1337` were in git | history of this repo | Anyone with a clone can still sign malware Android will treat as an **update** to v5.x / v6.0.0. **v6.0.1 rotated the cert.** Uninstall old builds. The old key is burned forever (history was not rewritten). |
| **High if enabled** | Exported `SHELL_SCRIPT_CONTROL` receiver, **no custom permission** | `SkidAutomationReceiver`, `AndroidManifest` | Any app on the phone can `am broadcast` start/stop VPN and flip DNSCrypt/Tor/I2P **if** you turned **Enable script control** on. Default is **off**. Leave it off unless you trust every app + ADB. |
| **High** | `ACTION_VIEW` / `ACTION_SEND` **auto-applies** a `.skid` | `MainActivity.handleIncomingSkidIntent` | Another app (or a shared text) can replace your live profile: DNS, SOCKS, WireGuard keys, firewall off. There is **no confirm dialog**. Do not open random `.skid` files. |
| **High** | `android:allowBackup="true"` | manifest | `adb backup` can dump SharedPreferences: WG private key, SSH/FTP/SOCKS passwords, `.skid` body. Treat the phone like it holds VPN credentials. |
| **Medium** | Cleartext HTTP + **user CAs** trusted | `network_security_config.xml` | User-installed CAs can MITM HTTPS the app makes (list downloads, HTTP Injector, mirror PUT). Cleartext is allowed for LAN FTP/tools. |
| **Medium** | FTP default `skid` / `skid`, **no TLS** | `FtpsServerEngine`, `Tools-Ftps-*` | Password is on the wire on your LAN. Change it. Do not expose `:2121` past this Wi-Fi. |
| **Medium** | SSH `StrictHostKeyChecking=no` | `SshSessionEngine` | Shellwave will talk to a MITM host. Fingerprint is only logged, not enforced. |
| **Medium** | Open Port / FTP / scan bind the **LAN IP** | `OpenPortEngine`, Tools | Those are servers/scanners on *this* network. Only against hosts you own. |
| **Low** | `.skid` import has **no size cap** | `importSkidUri` | A huge file can OOM the app. |
| **Low** | `QUERY_ALL_PACKAGES` | manifest | Needed to list apps for per-app firewall. Play policy and privacy scanners will flag it. |
| **Info** | Default proxy is loopback | `bindLoopbackOnly` | Good. Turning it off publishes SOCKS to the LAN. |
| **Info** | PCAP / on-device logs | Logs tab | They contain names you resolved. Do not share exports. |

**What we do reasonably well**

- No Skidware backend; no account; no analytics in this tree
- `VpnService` is exported only with `BIND_VPN_SERVICE` (system)
- Quick Settings tile requires `BIND_QUICK_SETTINGS_TILE`
- Script control is opt-in
- Local SOCKS/HTTP default to 127.0.0.1
- FTP CWD/RETR/STOR is constrained with `canonicalPath` under the share root
- Official APKs from Actions use a key that is **not** in the tree
- GPL-3.0 so you can audit this source

**What we are not**

We do not ship a kernel kill-switch. IPv6, captive-portal bypass, “Happy Eyeballs”, and DNS-only modes can all **leak** if you expected full-tunnel. Tor/I2P/Xray are **integrations**, not embedded daemons.

---

## Q&A

### Is my traffic leaving this phone?

Only if **you** configured a tunnel, proxy, or upstream DNS. START in DNS+Firewall still talks to whatever resolvers are in the profile (Cloudflare, Quad9, Rethink, …) — that *is* network use, but it is not “Skidware collecting data.” Packet payloads of other apps are not uploaded.

### Does this hide my IP?

**Only** in modes that actually put a tunnel or Tor/I2P proxy on the path **and** those daemons/relays are up. DNS+Firewall, DNS-Only, Firewall-Only, Proxy-Only, and LAN-Tools do **not** hide your IP. Check the Home header: PROTECTED vs NOT PROTECTED, and the SOCKS/WG/Tor badges on Stats.

### Why is there a VPN icon if I only wanted adblock?

Android’s only supported way for a normal app to intercept DNS is `VpnService`. We may not add a default route (see `OperatingModes.usesDefaultRoute`). The key icon still appears. That is a platform limitation, not a full-tunnel.

### Are Tor / I2P / Xray / Hysteria “built in”?

Settings **and protocol clients** are built in (`TorCore` SOCKS+NEWNYM, `I2pCore` SAM/HTTP/SOCKS, `TunNatEngine` userspace NAT). The **router binaries** are not. Install Orbot for `:9050`, i2pd for Purple I2P, etc. If those ports are closed, those modes do nothing useful.

### Can I trust a `.skid` I got from a friend / Telegram?

Treat it like a VPN config + password dump. It can contain WireGuard private keys, SSH passwords, SOCKS creds, and it can **disable** the firewall. The app currently **applies VIEW/SEND imports immediately**. Open only files you generated, or paste into SKID studio and read before save.

### Why did you rotate the signing key?

The old `skidwaredns-release.jks` was committed. Malware signed with it would look like an official update on phones that still have v5–v6.0.0. v6.0.1+ uses a new cert from GitHub Actions secrets. **Uninstall**, then install from Releases/Actions. Do not install random “SkidwareDNS.apk” from mirrors — compare the cert on the Actions artifact.

### Can other apps on my phone control SkidwareDNS?

- **VPN start via VpnService:** no (system permission).
- **Script broadcasts:** yes, if you enabled script control.
- **Share/.skid VIEW:** yes, they can push a profile if they can start our activity with a VIEW/SEND intent.
- **Backup:** yes, if they have `adb backup` or a backup agent on an unlocked device.

### Is the FTP / Open Port / scanner safe on public Wi-Fi?

No. Default FTP is `skid`/`skid` without TLS. Open Port banners whoever connects. The scanner probes *your* `/24`. Use them on a LAN you own, then **stop** the server.

### Does SSH verify the server?

Not yet. JSch is `StrictHostKeyChecking=no`. The fingerprint is printed in the result for you to check by eye. Do not type production passwords into Shellwave on untrusted networks.

### Where are secrets stored?

Android `SharedPreferences` (`skidwaredns_prefs`) plus files under the app directory (`skid_profiles/`). That is app-private storage, but **backup is on**, and `.skid` **export is plaintext**. Do not commit exports to git or email them.

### Why `QUERY_ALL_PACKAGES`?

Per-app allow/deny/torify needs the installed-app list. We do not send that list anywhere. Play Protect and some ROMs will warn anyway.

### Can I review the APK you published?

Yes. CI is public. Workflow [build-apk.yml](.github/workflows/build-apk.yml) builds from this tree. Compare `versionCode 610` / `6.1.0-skid`. Reproducible-build bit-identity is **not** claimed (SDK zip timestamps), but you can run `./build_apk.sh` and `apksigner verify --print-certs`.

### Is this legal? Can I scan the internet?

Use it only on networks and hosts you own or have permission to test. Open Port, LAN scan, knock, and port-check will talk to whatever you type. That can be a crime on someone else’s gear. The license is GPL-3.0; the law in your country still applies.

### I found a vulnerability. What now?

Open a GitHub issue, or a PR that **fixes** the row in the table above (confirm dialog on `.skid` import, `allowBackup=false`, permission on the receiver, SSH host-key prompt, FTP TLS). Do not file a “0-day” that is already listed here.

---

## Building

### GitHub Actions (official)

Every push to `main`, every pull request, and every `v*` tag runs [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml):

1. Temurin JDK 21
2. Android **build-tools 34.0.0** + **android-34**
3. `./build_apk.sh` (`versionCode 610` / `6.1.0-skid`)
4. Uploads **SkidwareDNS-unsigned** always, **SkidwareDNS-signed** when repo secrets are present
5. On a `v*` tag, attaches the signed APK to the GitHub Release

Signing secrets (repo **Settings → Secrets and variables → Actions**), never in git:

| Secret | Purpose |
| --- | --- |
| `SIGNING_KEYSTORE_BASE64` | Base64 of the PKCS12/JKS file |
| `SIGNING_STORE_PASSWORD` | Keystore password |
| `SIGNING_KEY_PASSWORD` | Key password (often the same) |
| `SIGNING_KEY_ALIAS` | Alias, default `skidkey` |

Forks and pull requests from forks do not get those secrets, so they produce an unsigned APK only.

### Local

Needs Android SDK **build-tools 34.0.0**, **android-34**, and JDK 21 to sign.

```bash
export ANDROID_SDK_ROOT=/path/to/sdk
export JAVA_HOME=/path/to/jdk-21
./build_apk.sh
# without secrets → SkidwareDNS-unsigned.apk

export SKID_KEYSTORE=/secure/path/release.jks
export SKID_STOREPASS='…'
export SKID_KEYPASS='…'
export SKID_KEY_ALIAS=skidkey
./build_apk.sh
# → SkidwareDNS.apk (v2+v3)
```

`build_apk.sh` will **not** generate a keystore into the tree.

Host verification (after compiling app classes against `android.jar`):

```bash
java -cp <verify>:<classes>:<android.jar> VerifySkidV51 ./configs
# PASS: VerifySkidV51 (197 checks)
```

### Signing key rotation (read this)

The old `skidwaredns-release.jks` and password `skidware1337` were committed to this repository. **That certificate is burned.** Anyone with a clone can still sign malware that Android will treat as an update to v5.x / v6.0.0 installs.

v6.0.1+ is signed with a **new** key that lives only in GitHub Actions secrets. Uninstall the old app, then install the Actions/Release APK. Do not reuse the leaked JKS.

---

## Permissions

| Permission | Why |
| --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | DNS, tunnels, LAN tools |
| `BIND_VPN_SERVICE` | Local TUN |
| `FOREGROUND_SERVICE` / `SPECIAL_USE`, `POST_NOTIFICATIONS` | Persistent VPN notification |
| `QUERY_ALL_PACKAGES` | Per-app firewall / split tunnel list |
| `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Optional autostart |
| `VIBRATE` | Connect haptic |

---

## Disclaimer

SkidwareDNS is a **local** privacy / lab tool. Use it only on networks and hosts you own or have permission to test. Open Port, LAN scan, knock, and port-check will talk to whatever address you type. Tunnel settings (WireGuard keys, SSH passwords, `.skid` exports) are secrets — treat exported profiles like credentials.

This project is **not** affiliated with Mullvad, Nym, the Tor Project, I2P, RethinkDNS, InviZible, Evozi, or the GitHub apps the Tools hub is inspired by.

---

## Changelog

### v6.1.0 — Cores + terminal (`610` / `6.1.0-skid`)

Userspace TUN NAT (`TunNatEngine`) so full-tunnel modes forward TCP/UDP instead of black-holing non-DNS. Real Tor/I2P **clients** against Orbot/i2pd (`TorCore`, `I2pCore`, `Socks5Client`) — still no bundled binaries. DNS Fake-IP for `.onion`/`.i2p` plus optional Tor remote A. Tools → **Terminal**: pinned input, local CLI, JSch ChannelShell PTY.

### v6.0.1 — CI signing (`601` / `6.0.1-skid`)

Release keystore removed from git. GitHub Actions compiles and signs the APK. New certificate (leaked `skidware1337` JKS is retired).

### v6.0 — Stack Lab (`600` / `6.0.0-skid`)

Configure → **Stack Lab**: TCP / UDP / socket / SOCKS5 / WireGuard / Tor / Orbot / I2P / VPN / TLS extras. Stats tab: live chart + six tiles + badges. First-run intro (6 pages). Fade / stagger / pulse motion.

### v5.9 — Live home (`590`)

Home allowed-vs-blocked chart, mini logs, live bytes B–GB, 15 operating modes, EventBus history ring, icon stroke 2.25px.

### v5.8 — Icons & chrome (`580`)

Lucide-style icons, tinted wells, card wash, sky selected tab.

### v5.7 — Tools hub (`570`)

FTP, LAN scan, SSH, knock, port-check, folder mirror in one APK.

### v5.6 — Open Port 1–64000 (`560`)

Bind catalog 1–64000 on device LAN IP (IANA + IpCisco + Wikipedia).

### v5.4 — Socket Stack (`540`)

Shared `SocketStack` handlers, HTTPS/TLS screen, Ports policy, congestion / keepalive / cork.

### v5.3 — Icon, switches, more Mullvad (`530`)

Hexagon-U launcher, vector icons everywhere, sky switches, 14 extra Mullvad relays (23 total).

### v5.2 — UI cleanup (`520`)

Home ACTIVE ROUTE + 2×3 tools; Configure becomes searchable collapsible groups.

### v5.1 — Mullvad suite (`510`)

Pinned relay directory, 100G Tallinn DAITA, Zurich multihop, SSH/V2Ray bridge.

### v5.0 — NymVPN (`500`)

Profiles, mixnet tuning estimator, QUIC / AmneziaWG / stealth API.

### v4.x — HTTP Injector

SSH + UDPGW, Xray, Hysteria, Shadowsocks 2022, payload forge, share URIs.

### v3.x — Privacy stack

LBox templates, DNSCrypt + Tor + Purple I2P, MegaProxy, Lumine Fake-IP, Hysteria 1/2.

---

## License

[GNU General Public License v3.0 or later](./LICENSE)

Copyright (C) 2026 Skidware-osint-dc

SkidwareDNS is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the [GNU General Public License](./LICENSE) for more details.

**Third-party notes**

- Tools hub screens (FTP, LAN scan, SSH, knock, port-check, mirror) were reimplemented in Java. They are not copies of those projects.
- JSch 0.1.55 (`app/libs/jsch-0.1.55.jar`) remains under the jcraft BSD-style license. GPL-3.0 can combine with that JAR; do not replace it with a GPL-incompatible SSH library.
