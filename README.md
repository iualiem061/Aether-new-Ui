# Aether

A native Android app (Kotlin + Compose, Material 3 Expressive) for the **[aether](https://github.com/CluvexStudio/Aether)** core — an open-source censorship-circumvention client. The project bundles the aether core binary inside the APK and exposes all of its features through a Persian/Arabic/English UI, with both a full-device VPN mode and a local SOCKS mode. The brand name "Aether" stays untranslated in every locale.

## Features

- **Two traffic modes:** full-device VPN (VpnService + tun2socks via hev-socks5-tunnel) and a local SOCKS5 proxy
- **All eight core transport methods:** MASQUE, WireGuard, gool, gool-classic (WiW), MiM, Tor, Psiphon-in-tunnel (aether -> warp -> psiphon, second proxy on 1821) and Psiphon-only (a real foreign exit by design, no WARP)
- **Psiphon companion bundled:** the release's `psiphon-tunnel-core` ships per-ABI as `libpsiphon-tunnel-core.so` in `nativeLibraryDir` — the only exec-allowed path on Android 10+ — and the core finds it through `AETHER_NATIVE_LIB_DIR`
- **Foreign exit made real:** on the MASQUE family, requesting an exit country (or `!IR`/Foreign) automatically routes the HTTP/3 handshake through the psiphon helper in DE (`--handshake-via`), so the exit actually lands abroad instead of looping on a policy WARP can never satisfy from Iran; the exit card also shows the Cloudflare PoP (colo) next to the exit country
- **Profile management:** multiple configs with favorites, QR codes (generate + camera scan), clipboard and file import/export
- **Endpoint scanner:** scan modes (turbo/balanced/thorough/stealth/ironclad) with live phase progress
- **Endpoint picker:** in-profile IP/CIDR latency scanner (256 parallel TCP probes, live progress) plus 47 live-verified SNI names in seven themed groups (AI, Cloudflare, popular, study, Iran, Discord, other)
- **Network advisor:** analyzes the current network (carrier, DPI, IPv6/UDP support), probes protocol/IP/SNI/MTU/DNS combinations against it and recommends the best working profile with one tap
- **Best exit location, measured:** the advisor's location ladder really starts each foreign-exit route (a handshake helper in DE, gool through the NL/GB/FI/US NAT64s), pushes a real request through it, and names the fastest route that actually exits abroad — applied to the config in one tap
- **Real connection detection:** while connected, a live request is pushed through the tunnel on a schedule (15/30/60 s); its round trip is shown as tunnel latency, and two misses restart the core instead of sitting "Connected" on a dead tunnel
- **Compatible configs only:** the profile editor shows exactly the options the chosen method can carry (per-method noise profiles, MASQUE-only validation windows, WG-only keepalive, route-family exit rules), and stale values are folded away when you switch methods
- **Advanced settings:** tunnel startup deadline, broken-endpoint cooldown, last-gateway reuse, TLS fingerprint presets (Chrome / post-quantum X25519MLKEM768), strict data-plane check and auto HTTP/2 fallback — every one maps onto a real core flag or env var
- **Exit location:** searchable country picker with real SVG flag artwork (no emoji flags) and a gool NAT64 country option
- **Statistics:** live speed chart, session volume, daily history and per-app traffic breakdown
- **Split tunneling:** blacklist / whitelist over installed apps
- **Phone-to-phone hotspot sharing:** serve SOCKS5 on the local network with address display, QR and connection guides for Android/iOS/desktop
- **Logs:** core log buffer with filtering, auto-follow, copy and share
- **Look & feel:** the Aurora design (v1.0.11): solid tonal cards over a slowly breathing accent-glow backdrop, a rolling sine-wave connect slider with a glowing power knob, spring-animated navigation — Liquid Glass is gone — on top of Material 3 Expressive, light/dark/AMOLED themes, Material You dynamic color, five accent colors, Vazirmatn font
- **Language:** Persian, Arabic, English and system-follow, with full RTL
- **Automation:** Quick Settings tile, connect on boot, watchdog auto-reconnect with backoff, Tasker broadcasts
- **More:** biometric app lock, floating speed bubble, full backup/restore, core update check, WARP registration reset

## Build requirements

| Tool | Version |
| --- | --- |
| Android Studio | Latest stable (AGP 9.5 support, 2026.x) |
| JDK | 21+ (bundled with Android Studio) |
| Android SDK | Platform 37 |
| Disk | ~6 GB for SDK and Gradle |

## Step-by-step build

1. **Install Android Studio** from [developer.android.com/studio](https://developer.android.com/studio) — accept the SDK and command-line tools during setup.
2. **Open the project** — `File > Open`, pick the `AetherGUI` folder, confirm the Trust Project dialog.
3. **Wait for Gradle sync** — the first sync downloads all dependencies; make sure "Use Gradle from: wrapper" is selected under `Settings > Build Tools > Gradle`.
4. **Build:**
   - Menu: `Build > Build App Bundle(s) / APK(s) > Build APK(s)`
   - Or terminal: `./gradlew assembleDebug`
5. **The APK lands in** `app/build/outputs/apk/debug/app-debug.apk` (the "locate" link in the bubble opens the folder).
6. **Install on a phone** — copy the APK over and install it, or press Run with USB debugging on.
7. **For publishing:** `Build > Generate Signed App Bundle / APK` with your own keystore, or use the CI below.

## Automated build & release (GitHub Actions)

The repo ships a ready workflow (`.github/workflows/android.yml`) that builds on GitHub's servers — no Android Studio needed:

- **Manual build:** Actions tab → "Android build" → Run workflow → choose release or debug; the APK is uploaded as an artifact.
- **Cut a release:** push a tag (`git tag v1.0.1 && git push origin v1.0.1`) — the signed release APK plus a `SHA256SUMS.txt` file is published to the Releases page.

Release signing uses these four repository secrets (Settings → Secrets and variables → Actions):

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | base64 of the keystore file, one line |
| `KEYSTORE_PASSWORD` | keystore password |
| `KEY_ALIAS` | `aethergui` |
| `KEY_PASSWORD` | key password (same as the keystore password for PKCS12) |

Without these secrets a manual release build stays unsigned and tag pushes fail fast. **Back up the keystore and its passwords somewhere safe — future updates install only if signed with the same key.**

## Usage

1. First launch: pick language and theme in settings, then create a profile in the Profiles tab (or import via QR from another phone).
2. Connect: the big home button — Android asks for the VPN permission once.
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
│   ├── res/                      ← strings (fa/en), themes, icons, Vazirmatn font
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

## Licenses

- aether core: AGPL-3.0 (v2.5.0 binary bundled; license text in `app/src/main/assets/notices/`)
- This GUI: AGPL-3.0 — see `LICENSE`
- Vazirmatn: SIL OFL 1.1 · hev-socks5-tunnel / hevtunnel: MIT / Apache-2.0 · zxing: Apache-2.0
- Design language from [material-3-expressive-skill](https://github.com/dinoy-raj/material-3-expressive-skill) (MIT)

Made for a free internet for everyone. :)
