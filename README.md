<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" width="128" alt="Aether logo" />

# Aether

**The sky above the firewall.**

A native Android client for the open-source **[aether](https://github.com/CluvexStudio/Aether)** core — one app, two engines, every protocol worth speaking,
with standard protocol chaining on top and a Persian-first, fully-RTL interface.

[![Release](https://img.shields.io/github/v/release/iualiem061/Aether-new-ui?style=flat-square&label=release&color=2A6CEF)](https://github.com/iualiem061/Aether-new-ui/releases)
[![License](https://img.shields.io/github/license/iualiem061/Aether?style=flat-square&color=4E9F3D&label=AGPL-3.0)](LICENSE)
[![Android](https://img.shields.io/badge/Android-6.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#download)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#build-from-source)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203%20Expressive-4285F4?style=flat-square)](#the-look)
[![Cores](https://img.shields.io/badge/engines-aether%20v2.5.0%20%C2%B7%20Xray-DEA584?style=flat-square&logo=rust&logoColor=white)](#two-engines-every-protocol)

**فارسی** · [English](README.md) · العربية — with full right-to-left layout in every screen

[Download the latest release](#download) · [What's inside](#whats-inside) · [Build from source](#build-from-source)

</div>

---

> In Greek myth, **Aether** is the upper sky — the bright, clear air the gods breathe, high above the fog of the low world.
> That is the point of this app: to lift your traffic above the fog until the internet feels like open air again.

## Download

| | |
| --- | --- |
| Latest release | **v1.2.0** — pick the build that fits the phone: |
| Modern phones (2019+) | [`Aether-v1.2.0-arm64-v8a.apk`](https://github.com/iualiem061/Aether-new-ui/releases/download/v1.2.0/Aether-v1.2.0-arm64-v8a.apk) — the slim one |
| Older 32-bit phones | [`Aether-v1.2.0-armeabi-v7a.apk`](https://github.com/iualiem061/Aether-new-ui/releases/download/v1.2.0/Aether-v1.2.0-armeabi-v7a.apk) |
| Emulators / Intel phones | [`Aether-v1.2.0-x86_64.apk`](https://github.com/iualiem061/Aether-new-ui/releases/download/v1.2.0/Aether-v1.2.0-x86_64.apk) |
| Not sure? | [`Aether-v1.2.0-universal.apk`](https://github.com/iualiem061/Aether-new-ui/releases/download/v1.2.0/Aether-v1.2.0-universal.apk) — all ABIs, like the old single APK |
| All releases | [github.com/iualiem061/Aether-new-ui/releases](https://github.com/iualiem061/Aether-new-ui/releases) |
| Minimum Android | 6.0 (API 24) |
| Architectures | arm64-v8a · armeabi-v7a · x86_64 (one APK per ABI since v1.1.1, plus the universal one) |
| Languages | فارسی · العربية · English (system-follow included) |
| Size | ~118 MB universal — the aether core, the Xray core and the Psiphon tunnel-core all ride inside; the per-ABI builds carry only their own core copies |

The brand name **Aether** stays untranslated in every locale. v1.0.23 is signed with a **new release key** — uninstall any older build once before installing it (the in-app backup keeps your configs); from v1.0.23 on, updates upgrade in place. Every v1.1.x build carries the same versionCode, so an install can move between the per-ABI and universal builds freely.

**v1.1.9, the aurora restored:** the aurora animation is back in the background — the painted sky with its three glows and drifting borealis curtains, now shining through the translucent glass cards; and the Aurora intensity dial (60–140%) really drives the sky again, after three releases of painting nothing (the v1.1.5 "NEO is the look" hard-switch had silently retired the sky — an unwanted deletion, reported and fixed). The متحرک / ثابت / خاموش mode dial is honored again too, and still nothing is ever painted behind the navigation island.

**v1.1.8, the Aether Island:** the default navigation is renamed and rebuilt — a rounded Liquid-Glass island with irregular dashed stitch-seams between the tabs, a sliding selection pill that parts the stitches as it moves, breathing micro-animations and a live dot while the tunnel is up — still with NOTHING painted behind the bar. New through-tunnel patience dials for a steadier connection (connect patience + keep-alive beat, straight from the core's own env table), and the protocol × country verification round completed: the gool NAT64 map corrected with all four exits verified (GB's London NAT64 found — the missing piece), Psiphon's embedded server entries probed live (13/18 answer), 22 published regions confirmed, all 46 SNI names re-verified on the edge, 249/249 flags.

**v1.1.1, the "Aether keeps stopping" fix:** every background thread now carries its own exception guard — a widget-render, service or watchdog failure is recorded in the Logs tab and the app keeps running instead of hard-exiting (the old force-close dialog on the launcher, app closed). The services' `startForeground` contract is honored even when the full notification build fails (the five-second `RemoteServiceException`), the Glance widget composition is guarded end-to-end, the QR camera path is fault-tolerant, and EVERY build now passes the Instagram gate first (`aliem061` must sit in its place or the build refuses to start).

## Two engines, every protocol

| Engine | Speaks | Rides as |
| --- | --- | --- |
| **aether core v2.5.0** (Rust) | MASQUE · WireGuard · gool · gool-classic (WiW) · MiM · Tor · Psiphon-in-tunnel · Psiphon-only | `libaether.so`, all three ABIs |
| **Xray core** (since v1.0.20) | VLESS incl. REALITY · Trojan · VMess · Shadowsocks (SIP002 + legacy) · Hysteria2 | `libxray.so`, arm64-v8a + x86_64 |
| **Chaining** (v1.0.22) | any VLESS / Trojan / VMess / Shadowsocks config dialing through another saved config | standard Xray `proxySettings` |

Both engines speak the same SOCKS5 inbound, so the device tunnel, the stats, the health checks and the notification keep
working whichever one you use — and switching configs mid-session relaunches the right engine for the new protocol.
32-bit devices fall back to the aether family with an honest message instead of a mystery.

## What's inside

**The connection**
- A rolling sine-wave connect slider with a glowing power knob — drag it, let go, breathe
- The quick switcher (v1.0.22): one sliding dropdown on Home names the active config and unfolds the full list, each row with its latest verdict
- The honest ping: a real TCP round trip through the tunnel (no DNS, no TLS, no page load) — and two misses restart the core instead of sitting "Connected" on a dead tunnel
- Watchdog auto-reconnect with backoff, connect on boot, Quick Settings tile, Tasker broadcasts

**Profiles & configs**
- QR codes (generate + camera scan), clipboard and file import/export, full backup/restore
- Share-link import (v1.0.22): paste any `vless://` `trojan://` `vmess://` `ss://` `hysteria2://` `hy2://` link and it becomes a config; share links are written back out losslessly
- v2ray subscriptions (base64 or raw multi-line), a refresh that adds, updates and removes cleanly while favourites stay pinned — and when the provider's domain is blocked, the fetch automatically retries through Aether's own live tunnel
- Protocol combination (v1.0.22): dial any VLESS/Trojan/VMess/Shadowsocks config through another saved config — the documented Xray `proxySettings` chaining; the picker only lists configs the chain can carry, Hysteria2 stays final-hop only, and the profile card shows `VLESS → Trojan`
- The editor shows exactly the options the chosen method can carry, folding stale values away when you switch methods

**Measurement, honestly**
- Batch TCP test (v1.0.21/v1.0.22): one tap tests every config with a real TCP handshake — live progress, persistent green/amber/red/unknown badges, latency sort, a run that lives on its own scope so leaving the tab can never wedge it, and auto-test for fresh imports
- Endpoint scanner in five modes (turbo/balanced/thorough/stealth/ironclad), an in-profile IP/CIDR latency scanner with 256 parallel probes, and 46 live-verified SNI names in seven themed groups
- The network advisor: fingerprints the carrier, DPI, IPv6/UDP support, probes real protocol/IP/SNI/MTU/DNS combinations and recommends the best working profile in one tap
- The exit ladder actually starts each foreign-exit route, pushes a real request through it and names the fastest that truly exits abroad
- Exit picker (v1.0.22): countries the chosen protocol can really reach sit on top under a drawn "connects fine" divider, every row badged with its protocols — with real SVG flags, no emoji
- Connection details sheet: the engine chain, a latency sparkline with current and minimum, endpoint/SNI/fingerprint rows with copy buttons, and the routing summary

**Privacy & control**
- Full-device VPN (VpnService + tun2socks via hev-socks5-tunnel) or a local SOCKS5 proxy on `127.0.0.1:1819`
- Split tunneling (blacklist/whitelist over installed apps) and per-app traffic breakdown
- Phone-to-phone hotspot sharing: serve SOCKS5 on the local network with address display, QR and setup guides for Android/iOS/desktop
- Live speed chart, session volume, daily history; core logs with filtering, auto-follow, copy and share

**The look**
- Aurora design v2 (v1.0.22, restored v1.1.9): the painted-sky backdrop — three glows and drifting curtains, visible on the light theme too — now behind the glass cards and shining through them, with a device-tier frame cap and a live intensity dial (60–140%) so it stays smooth on 2-core phones
- The navigation rebuilt on the ZedSecure v3.3.0 reference (v1.0.25): six bar styles — the Expressive expanding pill (default), the Floating dock, the Compact dock, the Full Material bar, Underline and Minimal — each tappable-live in the Appearance picker, animating in place with built-in RTL mirroring so nothing can ever land on the wrong side, and the selected tab's name always shows in full
- Material 3 Expressive, light/dark/AMOLED themes, Material You dynamic color, curated palettes that ride in settings, full RTL with the Vazirmatn font
- A notification redesigned to say only what matters: live down/up speed cells, the session clock and the proxy-vs-direct verdict — no repeated app name, no redundant "connected" chip

## v1.0.25 highlights

The navigation, rebuilt on the ZedSecure v3.3.0 reference at the user's direction · six bar styles ported
whole — the Expressive expanding pill (the new default, the selected tab carries its full label and the
rest yield the room), the Floating dock, the Compact dock, the Full Material bar, Underline and Minimal
— with a live tappable preview over the picker in Appearance · every style animates its items in place
so RTL and LTR render from the same code — the sliding-indicator bug class is gone · the routing
summary in Connection details now speaks the truth in every state: real counts in both split modes, a
Blacklist/Whitelist chip, and a plain sentence when no rules exist · the built-in trio is one clean
dropdown exactly like the connection-method field — Psiphon / Tor / WARP quick picks plus a manual
combination entry where a first and second method apply only the combinations the core genuinely
supports, live · the dark/light theme switch now visibly arrives (a soft layer swap that also catches
system theme flips) · the connect card's busy "dancing light" sweep removed on request — the
negotiating phase lives in the header dots alone · new motion everywhere: cascading detail rows, a
popping log counter, breathing corners and a sweeping scan line on the QR camera · fixes: a duplicate
drawable that broke resource merging, and a strictly-increasing versionCode (26) so the APK installs
cleanly over v1.0.24 with the same release key

## v1.0.22 highlights

Protocol combination via standard Xray `proxySettings` chaining · share-link import for all five link schemes ·
subscriptions that retry through the live tunnel · the honest TCP ping on Home with dead-tunnel auto-restart ·
protocol-aware exit picker with reachability divider and badges · the quick switcher dropdown · Aurora design v2 ·
batch test on its own scope · a quieter, crash-free notification (the RemoteViews `Space` inflate bug is fixed for good) ·
hysteria2 `host:port` path-strip health fix · Psiphon TR egress badge.

## Build from source

| Tool | Version |
| --- | --- |
| Android Studio | Latest stable (AGP 9.5 support, 2026.x) |
| JDK | 21+ (bundled with Android Studio) |
| Android SDK | Platform 37 |
| Disk | ~6 GB for SDK and Gradle |

1. **Install Android Studio** from [developer.android.com/studio](https://developer.android.com/studio) — accept the SDK and command-line tools during setup.
2. **Open the project** — `File > Open`, pick the `AetherGUI` folder, confirm the Trust Project dialog.
3. **Wait for Gradle sync** — the first sync downloads all dependencies; make sure "Use Gradle from: wrapper" is selected under `Settings > Build Tools > Gradle`.
4. **Build:** `Build > Build App Bundle(s) / APK(s) > Build APK(s)`, or `./gradlew assembleDebug` in a terminal.
5. **The APK lands in** `app/build/outputs/apk/debug/app-debug.apk` — copy it over, or press Run with USB debugging on.
6. **For publishing:** `Build > Generate Signed App Bundle / APK` with your own keystore, or use the CI below.

## Automated build & release (GitHub Actions)

The repo ships a ready workflow (`.github/workflows/android.yml`) that builds on GitHub's servers — no Android Studio needed:

- **Manual build:** Actions tab → "Android build" → Run workflow → choose release or debug; the APK is uploaded as an artifact.
- **Cut a release:** push a tag (`git tag v1.0.23 && git push origin v1.0.23`) — the signed release APK plus a `SHA256SUMS.txt` file is published to the Releases page.

Release signing uses these four repository secrets (Settings → Secrets and variables → Actions):

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | base64 of the keystore file, one line |
| `KEYSTORE_PASSWORD` | keystore password |
| `KEY_ALIAS` | `aethergui` |
| `KEY_PASSWORD` | key password (same as the keystore password for PKCS12) |

Without these secrets a manual release build stays unsigned and tag pushes fail fast.
**Back up the keystore and its passwords somewhere safe — future updates install only if signed with the same key.**

## Usage

1. First launch: pick language and theme in settings, then create a profile in the Profiles tab (or import via QR from another phone).
2. Connect: drag the home slider — Android asks for the VPN permission once.
3. VPN mode covers all device traffic; SOCKS mode serves `127.0.0.1:1819`.
4. Share with another phone: Settings → "Hotspot sharing", turn network serving on, then set a SOCKS5 proxy on the second device to the shown address (or scan the QR).
5. Core updates: the core is bundled; with a new aether release, replace the binaries in `app/src/main/jniLibs/*/libaether.so`, bump `AETHER_CORE_VERSION` in `app/build.gradle.kts`, rebuild.

## Project structure

```
AetherGUI/
├── app/src/main/
│   ├── AndroidManifest.xml
│   ├── jniLibs/                  ← aether core as libaether.so for 3 ABIs
│   │   ├── arm64-v8a/  armeabi-v7a/  x86_64/
│   ├── res/                      ← strings (fa/ar/en), themes, icons, Vazirmatn font
│   └── java/com/aethergui/app/
│       ├── core/                 ← models, args builder, core process, watchdog, stats
│       ├── service/              ← VpnService + tun2socks, SOCKS service, tile, bubble
│       ├── ui/                   ← Expressive theme, motion, components, five screens
│       └── util/                 ← number formatting and QR building
├── .github/workflows/android.yml ← CI: signed APK builds + releases
├── gradle/                       ← wrapper (Gradle 9.9.4)
└── app/build.gradle.kts          ← pinned dependency versions
```

## Technical notes

- **WARP identity files:** `aether.toml` / `aether-masque.toml` are written next to `--config`, i.e. inside the app's private storage; uninstalling removes them. "Reset registration" deletes them and re-registers the device (Cloudflare rate-limits repeat registrations).
- **Traffic-loop prevention:** in VPN mode the app's own package is excluded via `addDisallowedApplication` so the core's sockets reach the internet directly.
- **tun2socks:** uses `com.zaneschepke:hevtunnel` (a hev-socks5-tunnel wrapper) — no NDK compilation. TUN config is written in `AetherVpnService.writeTunnelConfig`.
- **Tor PT:** only `psiphon-tunnel-core` is bundled (as `libpsiphon-tunnel-core.so`); lyrebird (obfs4 bridges) is not. `--tor` works in-tunnel without bridges; Tor bridges are not available in this GUI.
- **SOCKS security:** the aether proxy has no authentication; keep network serving on only while sharing.

## Troubleshooting

| Problem | Fix |
| --- | --- |
| `Unsupported class file major version` | Set JDK 17+ (Gradle JDK in Studio settings) |
| `Failed to find platform tools` | Install Platform 37 via SDK Manager |
| Long paths on Windows | Keep the project in a short path like `C:\src\AetherGUI` |
| Connects but no internet | Check the Logs tab — the scan may still be running or the endpoint filtered; try the thorough mode or manual SNI/peer |
| APK won't install | Check the architecture; this APK covers arm64-v8a, armeabi-v7a and x86_64 |

## Licenses & acknowledgements

- aether core: AGPL-3.0 (v2.5.0 binary bundled; license text in `app/src/main/assets/notices/`)
- This GUI: AGPL-3.0 — see [LICENSE](LICENSE)
- Vazirmatn: SIL OFL 1.1 · hev-socks5-tunnel / hevtunnel: MIT / Apache-2.0 · zxing: Apache-2.0
- Design language from [material-3-expressive-skill](https://github.com/dinoy-raj/material-3-expressive-skill) (MIT)
- With respect to the upstream projects that make this possible: **aether**, **Xray-core**, **Psiphon Labs**, **hev-socks5-tunnel** and the Cloudflare edge

---

<div align="center">

**If Aether helps you breathe easier, leave a star — it helps others find the open sky.**

Made for a free internet for everyone.

</div>
