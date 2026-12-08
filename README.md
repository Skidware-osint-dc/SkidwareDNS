# SkidwareDNS

**v6.6.0-skid** · `versionCode 660` · Android 7+ (API 24) · target SDK 34 · [GPL-3.0-or-later](./LICENSE)

[![Build APK](https://github.com/Skidware-osint-dc/SkidwareDNS/actions/workflows/build-apk.yml/badge.svg)](https://github.com/Skidware-osint-dc/SkidwareDNS/actions/workflows/build-apk.yml)

SkidwareDNS is an on-device Android VPN, encrypted DNS router, firewall, and tunnel control plane in a single APK. Traffic stays on the phone unless you enable a tunnel. Profiles are plain-text **`.skid`** files you can export, share, and re-import.

Package: `com.skidwaredns.app`

Official APKs are built and signed by [GitHub Actions](https://github.com/Skidware-osint-dc/SkidwareDNS/actions/workflows/build-apk.yml). Download from [Releases](https://github.com/Skidware-osint-dc/SkidwareDNS/releases) or the latest workflow run (artifact **SkidwareDNS-signed**).

---

## What it is

Tap **START**. Android shows the system VPN consent sheet. Depending on the mode, we create a local TUN. DNS queries — and, in full-tunnel modes, IP packets — hit the engine first. A `.skid` profile decides which names are allowed, which resolver speaks DoH / DoT / DNSCrypt, whether SOCKS / WireGuard / SSH / Tor / I2P / Xray / Hysteria is on the path, and how sockets are tuned.

Home is live **allowed vs blocked**. Stats is the same counters as tiles. Configure is every knob in one searchable hub. SKID is the raw profile.

It is **not**:

- a hosted VPN provider, a cloud account, or a “Skidware network”
- a wrapper around someone else’s APK
- a root / iptables firewall — we only see what the VPN framework gives us
- a guarantee of anonymity. DNS+Firewall does not hide your IP. A mis-set profile can leak. See [Security](#security-model--concerns) and [Q&A](#qa)

**Privacy cores shipped in the APK** (official Android artifacts, sha-pinned at build time):

| Core | Artifact | In-process daemon |
| --- | --- | --- |
| Tor | Guardian Project `tor-android` 0.4.9.18.1 (`libtor.so`, arm64 + armv7) | SOCKS `:9050`, control `:9051` |
| I2P | Purple I2P `i2pd-android` 3.0.0 (`libi2pd.so`, arm64 + armv7) | HTTP `:4444`, SOCKS `:4447`, SAM `:7656` |
| Xray | XTLS Xray-core **v26.11.9** (`libxray.so`, arm64-v8a) | SOCKS `:27808` |
| Hysteria | HyNetworks Hysteria **2.14.0** (`libhysteria.so`, arm64 + armv7) | SOCKS `:27809` |

Orbot and the standalone i2pd / I2P Android apps remain fallbacks if those ports are already bound. Xray and Hysteria need a `Tunnel-Host` (and credentials) from HTTP Injector / the `.skid` profile.

Nothing is uploaded by the app itself. Blocklists, logs, PCAP, and `.skid` profiles stay on the phone until you export them.

---

## Install

1. Download the signed APK from [Releases](https://github.com/Skidware-osint-dc/SkidwareDNS/releases) or [Actions](https://github.com/Skidware-osint-dc/SkidwareDNS/actions) (or build it — see [Building](#building)). **v6.0.1+ uses a new signing certificate** — uninstall any older SkidwareDNS first; Android will not update over the leaked v5 / v6.0.0 key.
2. Allow install from the source you used.
3. Open the app. The first-run intro (six screens) explains DNS, modes, tunnels, and cores. Skip anytime; replay it from **Configure → Settings → Replay first-run intro**.
4. Pick a mode on Home (chevron next to **START**), then tap **START**. Android will ask for VPN consent.

Min SDK 24 (Android 7). Target 34. The APK is large: it embeds Tor, i2pd, Xray, and Hysteria.

---

## Five tabs

| Tab | What you get |
| --- | --- |
| **Home** | Protection state, live allowed vs blocked spark chart, recent log, live ↑/↓ bytes, START / STOP / PAUSE, **14 operating modes** |
| **Stats** | Larger live chart, six tiles, mode + stack badges, flush DNS cache / reset counters |
| **SKID** | `.skid` Config Studio — 23 built-in presets, raw editor, import / export / share |
| **Configure** | Searchable hub: Mullvad, NymVPN, HTTP Injector, **privacy cores**, HTTPS/TLS, DNS (15 public resolvers), firewall, apps, network, settings |
| **Logs** | Packet / debug log and PCAP export |

Bottom nav: Home · Stats · SKID · Configure · Logs.

---

## Operating modes (14)

The Home chevron sets `Mode=` and a small set of flags so **START** does the obvious thing.

| Mode | VPN tun | Default route | Intent |
| --- | --- | --- | --- |
| DNS+Firewall | yes | no | Resolve + blocklists |
| DNS-Only | yes | no | DNS capture only |
| VPN | yes | yes | Full-tunnel |
| Tor | **no** | no | Embedded Tor daemon only |
| Tor+VPN | yes | yes | Device traffic through Tor |
| Tor+DNS | yes | no | DNS through Tor |
| I2P | **no** | no | Embedded i2pd only |
| I2P+VPN | yes | yes | Device traffic through i2pd |
| I2P+DNS | yes | no | DNS through I2P |
| Tor+I2P | yes | yes | Both daemons inside a tun |
| Xray | yes | yes | Embedded Xray (needs Tunnel-Host) |
| Hysteria | yes | yes | Embedded Hysteria 2 (needs Tunnel-Host) |
| WireGuard | yes | yes | WireGuard profile |
| Lockdown | yes | yes | Strict default route + proxy lockdown |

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
- **Mullvad** — 23 pinned relays, live API sync, true multihop, DAITA padding, SOCKS5 `:1080`
- **NymVPN** — Auto / Anonymous / Fastest / Random profiles, mixnet sliders, QUIC + AmneziaWG obfuscation
- **HTTP Injector / Tunnel Forge** — SSH + UDPGW, V2Ray/Xray (VMess / VLESS / Trojan / SS) with Reality, Hysteria 2, Shadowsocks 2022, custom HTTP payload, share URI import (`vless://`, `vmess://`, `trojan://`, `ss://`, `hy2://`)
- **Tor** — in-APK daemon: official Guardian Project `libtor.so` (0.4.9.18), SOCKS `:9050`, control `NEWNYM`. Orbot is used if that port is already up. `.onion` → Fake-IP → SOCKS ATYP domain.
- **I2P** — in-APK daemon: official Purple I2P `i2pd` 3.0.0. SAM v3 STREAM (kept SESSION), HTTP `:4444`, SOCKS `:4447`. `.i2p` Fake-IP + name lookup. Standalone i2pd Android is a fallback.
- **Xray** — in-APK daemon: official Xray-core v26.11.9 (arm64). Local SOCKS `:27808` from HTTP Injector settings.
- **Hysteria 2** — in-APK daemon: official `hysteria-android-arm64` / `armv7` v2.14.0. Local SOCKS `:27809`.
- Jump hosts, MASQUE, JA3 presets, Fake-IP `198.18.0.0/15`, DPI desync / TLS record split / mixed-case SNI

### Public DNS (v6.2)

Configure → **DNS** → Public DNS Servers. One tap sets `DNS-Proxy` to that IPv4 `:53`:

Cloudflare `1.1.1.1` · Google `8.8.8.8` · Quad9 `9.9.9.9` · OpenDNS `208.67.222.222` · AdGuard `94.140.14.14` · NextDNS `45.90.28.0` · Control D `76.76.2.0` · CleanBrowsing `185.228.168.9` · Comodo `8.26.56.26` · Verisign `64.6.64.6` · AliDNS `223.5.5.5` · Yandex `77.88.8.8` · DNS.SB `185.222.222.222` · Alternate DNS `76.76.19.19` · Gcore `95.85.95.85`

DoH / DoT / DNSCrypt catalogs remain available.

### UI

- Repeating light-gray → black sine-wave wallpaper (`WavyBackgroundDrawable`)
- Sky `#6AD2FF` on cards and nav
- Lucide-style vector icons (`SkidIcons`)
- Hub tiles stagger-fade; first-run overlay

Stack Lab, Open Port 1–64000, and the LAN Tools hub were **removed from the UI in v6.2** (code remains on disk, unwired).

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
- Parser normalizes keys (strips non-alphanumerics, lowercases)
- Unknown keys are ignored; empty values keep defaults
- Round-trip is lossless for known keys (`SkidConfigParser.serialize` ↔ `parse`)

Import from Files / Share (`.skid` intent filter) or the SKID tab. Active profile is stored in `SharedPreferences` as `active_skid_raw`.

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
  ui/          MainActivity, ConfigureScreens, PrivacyCoresScreens,
               Mullvad / Nym / Injector / InviZible screens, LiveChartView,
               OnboardingScreens, SkidIcons, UiFactory, WavyBackgroundDrawable
  vpn/         SkidVpnService, TunNatEngine, Quick Settings tile, receivers
  net/         TorDaemon, I2pDaemon, XrayDaemon, HysteriaDaemon,
               TorCore, I2pCore, Socks5Client
  dns/         packet codec, upstream resolver, DNSCrypt list manager
  firewall/    SkidFirewallEngine
  proxy/       SocketStack, local proxy
  tunnel/      WireGuard / Mullvad / Nym / Xray / Hysteria helpers
  config/      SkidConfig model, parser/serializer, store + presets
  model/       OperatingModes, DnsPresets
  util/        SkidEventBus, PCAP, TLS SNI inspector, diagnostics
```

- **Language:** Java 8 source, no Kotlin
- **VPN:** `android.net.VpnService` TUN; some modes skip the tun entirely
- **Cores:** `build_apk.sh` fetches sha-pinned official Android binaries and packs them as `lib/*.so`. Daemons exec them from `nativeLibraryDir` (same UID, excluded from the TUN).
- **SSH:** `app/libs/jsch-0.1.55.jar` (jcraft). Do **not** swap in JSch 0.2.x — d8 NPEs on `Channel$1`
- **Verify:** `tools/verify/VerifySkidV51.java` — host-JVM checks

---

## How the engine works

1. **Consent.** `VpnService.prepare()` — if the user has not granted VPN, we do not start.
2. **TUN (most modes).** Android gives us a file descriptor. We read IP packets, parse DNS on UDP 53/5353/853, run `SkidFirewallEngine`, and either drop, answer locally, or **NAT-forward** TCP/UDP through `TunNatEngine`. DNS-Only still black-holes non-DNS.
3. **No TUN (Proxy-Only, I2P-Only, SSH-Tunnel).** We do **not** capture device traffic. We only bind local SOCKS/HTTP. Apps must be pointed at `127.0.0.1:10808` themselves.
4. **Sockets.** Outbound TCP/UDP/TLS go through `SocketStack`. Listeners default to **loopback** (`Bind-Loopback-Only=true`).
5. **Cores.** START in Tor / I2P modes launches the matching in-APK daemon if the port is free. Xray / Hysteria start when `Tunnel=` is `V2Ray/Xray` or `Hysteria2` **and** `Tunnel-Host` is set. Configure → Privacy cores can start them by hand.
6. **Modes.** The Home chevron is a preset of flags (`OperatingModes.apply`). Lockdown turns on strict default route + proxy lockdown.

Always check Home / Stats after START.

---

## Security model & concerns

This is a **local lab / privacy tool**, not a hardened appliance. An honest pass over the tree found the following. We document them instead of pretending they are not there.

| Severity | Issue | Where | What it means |
| --- | --- | --- | --- |
| **Critical (historical)** | Release JKS + password `skidware1337` were in git | history of this repo | Anyone with a clone can still sign malware Android will treat as an **update** to v5.x / v6.0.0. **v6.0.1 rotated the cert.** Uninstall old builds. The old key is burned forever (history was not rewritten). |
| **High if enabled** | Exported `SHELL_SCRIPT_CONTROL` receiver, **no custom permission** | `SkidAutomationReceiver`, `AndroidManifest` | Any app on the phone can `am broadcast` start/stop VPN and flip DNSCrypt/Tor/I2P **if** you turned **Enable script control** on. Default is **off**. |
| **High** | `ACTION_VIEW` / `ACTION_SEND` **auto-applies** a `.skid` | `MainActivity.handleIncomingSkidIntent` | Another app (or a shared text) can replace your live profile. There is **no confirm dialog**. Do not open random `.skid` files. |
| **High** | `android:allowBackup="true"` | manifest | `adb backup` can dump SharedPreferences: WG private key, SSH/FTP/SOCKS passwords, `.skid` body. |
| **Medium** | Cleartext HTTP + **user CAs** trusted | `network_security_config.xml` | User-installed CAs can MITM HTTPS the app makes. Cleartext is allowed for LAN tools. |
| **Medium** | FTP default `skid` / `skid`, **no TLS** | `FtpsServerEngine` | Password is on the wire on your LAN. |
| **Medium** | SSH `StrictHostKeyChecking=no` | `SshSessionEngine` | Shellwave will talk to a MITM host. Fingerprint is only logged. |
| **Medium** | Open Port / FTP / scan bind the **LAN IP** | unwired Tools code | Those are servers/scanners on *this* network. Only against hosts you own. |
| **Low** | `.skid` import has **no size cap** | `importSkidUri` | A huge file can OOM the app. |
| **Low** | `QUERY_ALL_PACKAGES` | manifest | Needed to list apps for per-app firewall. |
| **Info** | Default proxy is loopback | `bindLoopbackOnly` | Good. Turning it off publishes SOCKS to the LAN. |
| **Info** | PCAP / on-device logs | Logs tab | They contain names you resolved. Do not share exports. |

**What we do reasonably well**

- No Skidware backend; no account; no analytics in this tree
- `VpnService` is exported only with `BIND_VPN_SERVICE` (system)
- Quick Settings tile requires `BIND_QUICK_SETTINGS_TILE`
- Script control is opt-in
- Local SOCKS/HTTP default to 127.0.0.1
- Official APKs from Actions use a key that is **not** in the tree
- Embedded cores are sha-pinned official Android builds (not wrapped foreign APKs)
- GPL-3.0 so you can audit this source

**What we are not**

We do not ship a kernel kill-switch. IPv6, captive-portal bypass, “Happy Eyeballs”, and DNS-only modes can all **leak** if you expected full-tunnel. Tor, i2pd, Xray, and Hysteria are embedded daemons; they still need a working network (and, for Xray/Hysteria, a server you configured).

---

## Q&A

### Is my traffic leaving this phone?

Only if **you** configured a tunnel, proxy, or upstream DNS. START in DNS+Firewall still talks to whatever resolvers are in the profile — that *is* network use, but it is not “Skidware collecting data.” Packet payloads of other apps are not uploaded.

### Does this hide my IP?

**Only** in modes that actually put a tunnel or Tor/I2P/Xray/Hysteria proxy on the path **and** those daemons are up. DNS+Firewall, DNS-Only, Firewall-Only, and Proxy-Only do **not** hide your IP.

### Why is there a VPN icon if I only wanted adblock?

Android’s only supported way for a normal app to intercept DNS is `VpnService`. We may not add a default route (see `OperatingModes.usesDefaultRoute`). The key icon still appears. That is a platform limitation, not a full-tunnel.

### Are Tor / I2P / Xray / Hysteria built in?

Yes, as of v6.4.0. Official Android binaries are fetched at build time and exec’d as local daemons. Xray is arm64-v8a only. Xray and Hysteria still need your own `Tunnel-Host`. `TunNatEngine` is the userspace VPN NAT.

### Can I trust a `.skid` I got from a friend / Telegram?

Treat it like a VPN config + password dump. It can contain WireGuard private keys, SSH passwords, SOCKS creds, and it can **disable** the firewall. The app currently **applies VIEW/SEND imports immediately**. Open only files you generated, or paste into SKID studio and read before save.

### Why did you rotate the signing key?

The old `skidwaredns-release.jks` was committed. Malware signed with it would look like an official update on phones that still have v5–v6.0.0. v6.0.1+ uses a new cert from GitHub Actions secrets. **Uninstall**, then install from Releases/Actions.

### Can other apps on my phone control SkidwareDNS?

- **VPN start via VpnService:** no (system permission).
- **Script broadcasts:** yes, if you enabled script control.
- **Share/.skid VIEW:** yes, they can push a profile if they can start our activity with a VIEW/SEND intent.
- **Backup:** yes, if they have `adb backup` or a backup agent on an unlocked device.

### Does SSH verify the server?

Not yet. JSch is `StrictHostKeyChecking=no`. The fingerprint is printed in the result for you to check by eye.

### Where are secrets stored?

Android `SharedPreferences` (`skidwaredns_prefs`) plus files under the app directory (`skid_profiles/`). That is app-private storage, but **backup is on**, and `.skid` **export is plaintext**.

### Why `QUERY_ALL_PACKAGES`?

Per-app allow/deny/torify needs the installed-app list. We do not send that list anywhere.

### Can I review the APK you published?

Yes. CI is public. Workflow [build-apk.yml](.github/workflows/build-apk.yml) builds from this tree. Compare `versionCode 640` / `6.4.0-skid`. Reproducible-build bit-identity is **not** claimed (SDK zip timestamps), but you can run `./build_apk.sh` and `apksigner verify --print-certs`.

### Is this legal? Can I scan the internet?

Use it only on networks and hosts you own or have permission to test. The license is GPL-3.0; the law in your country still applies.

### I found a vulnerability. What now?

Open a GitHub issue, or a PR that **fixes** a row in the table above (confirm dialog on `.skid` import, `allowBackup=false`, permission on the receiver, SSH host-key prompt). Do not file a “0-day” that is already listed here.

---

## Building

### GitHub Actions (official)

Every push to `main`, every pull request, and every `v*` tag runs [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml):

1. Temurin JDK 11 (javac `-source 8`) + JDK 21 (apksigner)
2. Android **build-tools 34.0.0** + **android-34**
3. `./build_apk.sh` (`versionCode 660` / `6.6.0-skid`) — fetches sha-pinned Tor AAR, i2pd zip, Xray zip, Hysteria ELFs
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

Needs Android SDK **build-tools 34.0.0**, **android-34**, JDK 11 to compile, and JDK 21 to sign.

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

`build_apk.sh` will **not** generate a keystore into the tree. Binaries are **not** committed; the script downloads and sha-checks them.

Pinned artifacts (override with `SKID_*` env vars if you must):

| Component | Pin |
| --- | --- |
| `info.guardianproject:tor-android:0.4.9.18.1` | sha1 `191b082ac388d8f17a844dcf8bc400273d9f331b` |
| `i2pd_3.0.0_android_binary.zip` | sha256 `38b7ab84347153bd048134d6d2a13a7582a70b0c90d2e63261608223e752b9d6` |
| `Xray-android-arm64-v8a.zip` (v26.11.9) | sha256 `edcefc25b9b3195b11e18624c8269a969d6aabc39c6298a9a5ab29de15d46f3b` |
| `hysteria-android-arm64` (app/v2.14.0) | sha256 `7d3c67ed4e2e537d72006b06d17019db5ee0edbda566141b14cf575eeeecd9eb` |
| `hysteria-android-armv7` (app/v2.14.0) | sha256 `610e9730285621837c3cbd3486f40cd51a3b53cd06c46ca948db8a5dfe4bdddf` |

### Signing key rotation (read this)

The old `skidwaredns-release.jks` and password `skidware1337` were committed to this repository. **That certificate is burned.** Anyone with a clone can still sign malware that Android will treat as an update to v5.x / v6.0.0 installs.

v6.0.1+ is signed with a **new** key that lives only in GitHub Actions secrets. Uninstall the old app, then install the Actions/Release APK. Do not reuse the leaked JKS.

---

## Permissions

| Permission | Why |
| --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | DNS, tunnels |
| `BIND_VPN_SERVICE` | Local TUN |
| `FOREGROUND_SERVICE` / `SPECIAL_USE`, `POST_NOTIFICATIONS` | Persistent VPN notification |
| `QUERY_ALL_PACKAGES` | Per-app firewall / split tunnel list |
| `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Optional autostart |
| `VIBRATE` | Connect haptic |

---

## Disclaimer

SkidwareDNS is a **local** privacy / lab tool. Use it only on networks and hosts you own or have permission to test. Tunnel settings (WireGuard keys, SSH passwords, `.skid` exports) are secrets — treat exported profiles like credentials.

This project is **not** affiliated with Mullvad, Nym, the Tor Project, Guardian Project, Purple I2P, XTLS, HyNetworks / apernet, RethinkDNS, InviZible, Evozi, or the GitHub apps the (now hidden) Tools hub was inspired by.

---

## Changelog

### v6.6.0 — Black UI, security, DNS sections (`660` / `6.6.0-skid`)

Solid black background. Settings: disable backup & redact secrets, confirm .skid imports, protect automation broadcasts, block IPv6 leaks, TunNat performance, true kill-switch, VPN chaining. DNS: More DNS / DoH / DoT / DNSCrypt / Fake-IP; section pick sets protocol; expanded DNS-for-bypass. Extra mixed/only modes. Rename .skid. WireGuard / LBox / injector option rows.

### v6.5.0 — Grey UI, cores, modes (`650` / `6.5.0-skid`)

Black / grey / white chrome. Home Start buttons for Tor, I2P, Xray, Hysteria. Operating modes: Tor, Tor+VPN, Tor+DNS, I2P, I2P+VPN, I2P+DNS, Xray, Hysteria. First-run landing tour. Stack Lab / Open Port / Tools stay unwired.

### v6.4.0 — Embedded i2pd, Xray, Hysteria (`640` / `6.4.0-skid`)

Build fetches official Android binaries (sha256 pinned) and packs them as `libi2pd.so`, `libxray.so`, `libhysteria.so`. `I2pDaemon` / `XrayDaemon` / `HysteriaDaemon` exec them the same way `TorDaemon` execs `libtor.so`. I2P no longer requires a separate router app. Xray is arm64-only. README rewritten.

### v6.3.0 — Embedded Tor daemon (`630` / `6.3.0-skid`)

Build fetches `info.guardianproject:tor-android:0.4.9.18.1` from Maven Central (sha1 pinned), packs `libtor.so` for arm64-v8a + armeabi-v7a. `TorDaemon` execs it as a local SOCKS/control process. Orbot remains a fallback.

### v6.2.0 — Privacy cores + public DNS (`620` / `6.2.0-skid`)

Configure → **Privacy cores**. 15 public DNS resolvers. Repeating gray-to-black wave wallpaper. **Removed from UI:** Stack Lab, Open Port 1–64000, LAN Tools hub.

### v6.1.0 — Cores + terminal (`610` / `6.1.0-skid`)

Userspace TUN NAT (`TunNatEngine`). Real Tor/I2P clients (`TorCore`, `I2pCore`, `Socks5Client`). DNS Fake-IP for `.onion`/`.i2p`.

### v6.0.1 — CI signing (`601` / `6.0.1-skid`)

Release keystore removed from git. GitHub Actions compiles and signs the APK. New certificate (leaked `skidware1337` JKS is retired).

### v6.0 — Stack Lab (`600` / `6.0.0-skid`)

Configure → **Stack Lab**. Stats tab. First-run intro.

### v5.9 — Live home (`590`)

Home allowed-vs-blocked chart, mini logs, live bytes, EventBus history ring.

### v5.8 — Icons & chrome (`580`)

Lucide-style icons, tinted wells, card wash, sky selected tab.

### v5.7 — Tools hub (`570`)

FTP, LAN scan, SSH, knock, port-check, folder mirror in one APK.

### v5.6 — Open Port 1–64000 (`560`)

Bind catalog 1–64000 on device LAN IP.

### v5.4 — Socket Stack (`540`)

Shared `SocketStack` handlers, HTTPS/TLS screen, Ports policy.

### v5.3 — Icon, switches, more Mullvad (`530`)

Hexagon-U launcher, vector icons, 14 extra Mullvad relays (23 total).

### v5.2 — UI cleanup (`520`)

Home ACTIVE ROUTE; Configure becomes searchable collapsible groups.

### v5.1 — Mullvad suite (`510`)

Pinned relay directory, 100G Tallinn DAITA, Zurich multihop.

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

- Guardian Project `tor-android` / Tor: BSD-3-style (fetched at build, not vendored as source)
- Purple I2P `i2pd`: BSD-3
- XTLS Xray-core: MPL-2.0
- HyNetworks Hysteria: MIT
- JSch 0.1.55 (`app/libs/jsch-0.1.55.jar`) remains under the jcraft BSD-style license. GPL-3.0 can combine with that JAR; do not replace it with a GPL-incompatible SSH library.
- Tools hub screens (FTP, LAN scan, SSH, knock, port-check, mirror) were reimplemented in Java. They are not copies of those projects.
