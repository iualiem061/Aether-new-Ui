# Aether protocol × location + IP-leak audit — 2026-12-29

Work repo `Aether-new-ui-work2`, branch `ui/map-aurora`. Original repo
untouched. Embedded Aether core untouched and re-verified:
`sha256sum -c CORE-HASHES.txt` → all three ABIs OK (byte-identical to
upstream CluvexStudio/Aether v2.5.0 per `core-verify.md`).
Committed/pushed to branch ui/map-aurora only for CI compile + screenshots; no official release published.

## How the evidence was gathered (and its hard limits)

- **No emulator/CI run was possible from here.** This sandbox has no
  Android emulator, no system images, no `/dev/kvm`; CI would need a
  push, which this task forbids. The app itself was therefore NOT run.
  `EmulatorSmokeTest.kt` exists for CI managed devices but was not
  executed in this audit.
- **Sandbox network is not Iran and not a phone.** Direct UDP is
  `Operation not permitted`; all direct TCP is intercepted to an egress
  proxy (peer `198.19.0.1:3128` whatever the destination); DNS answers
  are fake-IP (`198.18.0.0/15`). Baseline egress: US (colo DFW),
  IPv6 `2606:54c1:1:cd8::22f:86`, `warp=off`.
- **What ran:** the upstream **Linux x86_64 build of the same core
  version v2.5.0** (`aether-linux-x86_64.tar.gz`, sha256
  `9568f2a6…74ca3`), downloaded to `/tmp`, never added to the repo.
  It is the same upstream release, NOT the byte-identical Android
  binary, and results say nothing about Android/TUN behaviour or about
  Iranian filtering. TCP-carried modes dialled through the sandbox
  HTTP egress proxy via the core's own `--upstream` flag (the app
  exposes the same flag as "upstream proxy"). UDP-carried modes
  (MASQUE H3, WireGuard, WiW) cannot work in this sandbox at all —
  their failures below are sandbox facts, not app verdicts.
- **Success criterion:** a real HTTPS request to
  `https://www.cloudflare.com/cdn-cgi/trace` through the core's SOCKS5
  port (`curl --socks5-hostname`, remote DNS), exit IP/country/warp
  parsed from the payload, then 3 follow-up traces (median = steady).
  `connect_ms` = process spawn → first successful trace, including
  identity registration and gateway scan (`--scan turbo`; the app
  default/advisor use `balanced`, which is slower). Registration
  through the sandbox proxy was flaky (repeated 20 s API timeouts);
  later probes reused an already-registered identity, noted per row.

## Evidence matrix (sandbox, upstream Linux core v2.5.0)

| Probe | Result | Main exit | Connect ms | Steady ms | Side-proxy exit |
|---|---|---|---:|---:|---|
| MASQUE H3 direct (UDP) | FAIL — sandbox UDP not permitted | - | - | - | - |
| WireGuard direct (UDP) | FAIL — sandbox UDP | - | - | - | - |
| WiW/gool-classic direct (UDP) | FAIL — sandbox UDP | - | - | - | - |
| MASQUE H2 via upstream | **OK** | US 104.28.192.244 warp=on | 50489 (incl. registration) | 411 | - |
| MASQUE H2 balanced scan (smoke) | **OK** | US 104.28.240.214 colo IAD warp=on | ~288000 (registration + 2 scans) | 424 (single trace) | - |
| MiM H2 via upstream | **OK** | US 104.28.236.176 | 164343 (incl. registration) | 414 | - |
| gool H2 auto | FAIL — registration API timeouts via sandbox proxy | - | - | - | - |
| gool H2 NAT64 NL/GB/FI/US, off | FAIL — inner WireGuard validation timeout inside MASQUE H2 in sandbox (repeated) | - | - | - | - |
| MASQUE H2 `--exit-loc DE` | FAIL **correctly** — core rejected US exit: "exit location US rejected (exit must be in DE)", reconnect loop, never served wrong exit | US (rejected) | - | - | - |
| Tor in MASQUE H2 | main **OK**; Tor side exit **unproven** (bootstrap/state error in sandbox, probe stopped) | US 104.28.224.244 | 2823 (seeded identity) | 417 | unproven |
| Psiphon-only NL/DE/GB/US/TR | FAIL — meek via sandbox proxy 403/EOF | - | - | - | - |
| Psiphon-only FR | **OK** | FR 172.233.243.100 | 93818 | 1062 | - |
| Psiphon-in-MASQUE-H2 DE | **OK** | US (WARP) 104.28.192.249 | 3071 (seeded) | 512 | **DE 57.129.25.88** |
| Psiphon-in GB | **OK** | US (WARP) | 2770 | 441 | **GB 172.236.31.176** |
| Psiphon-in FR | **OK** | US (WARP) | 3225 | 461 | **FR 172.234.163.65** |
| Psiphon-in SE | **OK** | US (WARP) | 3093 | 447 | **SE 172.232.134.34** |
| Psiphon-in SG | **OK** | US (WARP) | 3214 | 457 | **SG 178.128.81.138** |
| Psiphon-in US | **OK** | US (WARP) | 15925 | 440 | **US 66.175.234.58** |
| Psiphon-in NL | **OK** | US (WARP) | 27673 | 350 | **NL 172.235.181.231** |
| Psiphon-in TR | main OK; side exit FAIL/unproven in window | US (WARP) | 3004 | 395 | - |
| Psiphon-in CH | main OK; side exit FAIL/unproven in window | US (WARP) | 15536 | 364 | - |

### Proven by this audit (sandbox only, not Iran/Android)

- MASQUE over HTTP/2 and MiM over HTTP/2 carry real traffic, exit US
  (sandbox egress country), warp=on.
- `--exit-loc` enforcement refuses a wrong-country exit instead of
  serving it.
- Psiphon carried inside MASQUE H2 lands its side-proxy exit in the
  requested region for DE, GB, FR, SE, SG, US, NL (single trace each).
- Psiphon-only FR landed in FR once (93.8 s connect).
- Tor method's main port is the WARP exit (US), confirming the code
  reading; Tor exit itself unproven here.

### Explicitly untested / unproven

- MASQUE H3, WireGuard, WiW, gool NAT64 exits, handshake-via DE:
  UDP-dependent, impossible in this sandbox.
- Psiphon-only regions other than FR success / NL,DE,GB,US,TR
  failure; Psiphon-in TR/CH side exits; all other 22-region picks.
- Tor exit, Xray family exits (no server configs tested), IPv6
  forwarding, Private DNS, WebRTC, lockdown/reboot, anything on
  Android or an Iranian line.
- Network testing was stopped early at the user's request
  (approval-card fatigue); no further probes were run after that.


## What the app can steer, per method (code inventory)

| Method | Exit steering in app | Advisor measures it? |
|---|---|---|
| MASQUE | `--handshake-via DE` helper and/or `--exit-loc` (DE / `!IR` only, `Countries.exitChoices`) | combos H3/H2; ladder MASQUE+DE |
| WireGuard | none (own exit) | combo |
| gool | `--nat64 NL/GB/FI/US` (+ auto/off), `--exit-loc` | combo; ladder 4 NAT64 |
| WiW (gool-classic) | none | **was missing — added to sweep** |
| MiM | handshake helper DE, `--exit-loc` DE/`!IR` | ladder MiM+DE; **added to sweep** |
| Tor (`--masque --tor`) | none; **main SOCKS = WARP exit**, Tor exit only on side proxy 1820, which the TUN does not route | no (a trace on the main port would prove WARP, not Tor) |
| Psiphon in tunnel | `--psiphon-region` (22 regions); **main SOCKS = WARP exit**, Psiphon exit only on side proxy 1821 | no (same reason) |
| Psiphon only | `--psiphon-region` (22 regions); main SOCKS = Psiphon exit | ladder 6 regions |
| VLESS/Trojan/VMess/SS/Hysteria2 | server's own exit; no steering | TCP reachability only (`Availability.probeTcp`), plus traffic-verified CONNECTED gate |

Consequences worth stating plainly:

- In VPN mode, choosing **Tor** or **Psiphon-inside-tunnel** does not
  route device traffic out of Tor/Psiphon. Device traffic exits via
  WARP; only apps manually pointed at `127.0.0.1:1820/1821` get the
  Tor/Psiphon exit. The editor hints mention the side proxy, but
  nothing at connect time says "your traffic is not exiting via Tor".
- The location ladder probed Psiphon region **AE**, which is not a
  Psiphon egress region (`Countries.PSIPHON_REGIONS`); Psiphon silently
  substitutes another region, so that verdict described an unknown
  exit. Replaced with FR.
- Only 6 of 22 offered Psiphon regions are ladder-tested; the rest are
  offered unmeasured. That is now distinguishable in the picker (see
  proven badge), but the ladder could grow.
- `handshake-via` is HTTP/3-only and IPv4-only (core help: "from Iran,
  DE does"). It could not be exercised here (UDP blocked); DE is the
  only helper region the app offers, matching upstream's own claim —
  still unproven on an Iranian line by this audit.

## Highlighting: only proven combos (implemented)

Before: the country picker's top section said "Connects fine with X"
based solely on the static `Countries.exitChoices` list; the home
suggestion used any stored `ok` verdict forever, including one whose
exit landed in a different country than pinned, and applying a
MASQUE|DE suggestion silently dropped the DE handshake helper
(produced plain MASQUE, exit back home). Advisor combo verdicts for
one method overwrote each other (last combo won).

Now (`core/ProvenRoutes.kt`, pure logic, unit-tested):

- A route is **proven** only if it really carried a request, is fresh
  (≤48 h — a policy constant, `PROVEN_TTL_MS`), and, when an exit was
  pinned, the trace really landed in that country.
- Country picker: divider renamed to neutral "Exit routes for X"
  (en/fa/ar); proven exits sort first and carry a "Measured on this
  network" badge. Nothing else is highlighted as measured.
- Home suggestion: only `bestProven`; applying mirrors the exact
  probed route (MASQUE/MiM keep `handshakeVia`, gool keeps `nat64`,
  Psiphon keeps region, conflicting fields cleared).
- Advisor sweep: per-method verdicts merge (success beats failure,
  faster success wins); WiW and MiM added to the sweep; ladder AE→FR.

## IP-leak audit

### DNS
- VPN mode: TUN routes `0.0.0.0/0` + `::/0`; builder DNS from settings
  (default `1.1.1.1,8.8.8.8`) goes into the TUN → tun2socks UDP →
  core SOCKS. Aether core resolves inside the tunnel
  (`--dns` default `1.1.1.1,1.0.0.1`).
- **Gap fixed:** free-text DNS entries were added inside `runCatching`;
  hostnames/typos were silently dropped, and an all-invalid setting
  left the tunnel with **no DNS server at all**. Now
  `TunnelLeakGuard.sanitizeDnsServers` keeps IP literals only and
  guarantees a fallback; builder failure fails closed.
- Xray family: port-53 hijacked to `dns-out`; internal resolver is
  DoH-first (`https://1.1.1.1/dns-query`, IP literal, no bootstrap
  leak) dialled through the proxy outbound; `queryStrategy UseIPv4`.
  Freedom (direct) outbound exists but no routing rule reaches it
  except as Xray's last-resort default — default outbound is the
  proxy (first), so unmatched traffic goes through the tunnel.
- **Not proven / device-test needed:** Android Private DNS (DoT)
  interaction with this VPN; whether the aether core's SOCKS UDP
  associate carries DNS for every method (Tor/Psiphon side proxies are
  TCP-only by design — DNS for apps using them is the app's problem).
- App-uid direct traffic (own package is excluded from its own VPN so
  the core can dial out): exit-IP direct probe (by design, leak
  reference), subscription fetch direct fallback (logged, tunnel
  first), core-update GitHub check (user-triggered), advisor
  fingerprint/DNS benchmark, profile TCP tests. Other apps are not
  affected, but the app's own requests reveal the real IP to those
  endpoints while "connected".

### IPv6
- TUN carries `fc00::1/64` + `::/0`. **Gap fixed:** v6 setup sat in
  `runCatching`; a builder rejection would have produced a v4-only
  tunnel with all IPv6 flowing direct while the badge said
  "Protected". Now fail-closed: no v6 in TUN → no connect.
- Whether each core/method actually forwards IPv6 destinations (vs
  blackholing them safely) is **not proven** here. Xray DNS answers
  A-only (`UseIPv4`), so most v6 is never attempted; literal-v6
  destinations go to the outbound, not direct.
- Leak badge compares one trace IP (whichever family answered). A
  v4-clean/v6-leaking state would still read "Protected" if the TUN
  v6 route were missing — now prevented by fail-closed, but the badge
  itself remains a single-family, once-at-connect check.

### WebRTC (Android relevance)
- No WebRTC in this app. For other apps/browsers: in VPN mode WebRTC
  UDP enters the TUN like any traffic (carried or blackholed depending
  on method UDP support — unproven per method). In SOCKS mode, or for
  split-excluded apps, WebRTC can expose the real IP exactly as any
  direct traffic does; the app cannot prevent that. STUN through the
  tunnel reveals the exit IP, which is the intended identity.

### Kill switch / lockdown
- During connect, TUN is established **before** the core is ready, so
  traffic blackholes instead of leaking while connecting. On core
  death mid-session the TUN stays up and the watchdog restarts the
  core (auto-reconnect default on) — blackhole, not leak.
- On final error / user disconnect / `onRevoke`, the TUN is closed and
  traffic goes direct immediately. There is no app-level persistent
  kill switch; Android's "Always-on VPN + Block connections without
  VPN" is the real lockdown and only the user can enable it. The app
  already deep-links to system VPN settings from Privacy
  (`privacy_kill_switch` row) with honest wording. **Not proven:**
  behaviour across reboot/package update without lockdown (boot
  receiver exists; always-on is a system setting).

### Split tunnel
- Blacklist excludes chosen apps (+ own package); whitelist tunnels
  only chosen apps, everything else direct — including when the
  selection is empty (nothing tunneled, still shows VPN connected).
- **Gaps fixed:** split screen now warns in en/fa/ar that apps outside
  the tunnel see the real IP; the leak badge is withheld (PARTIAL)
  whenever split is active instead of claiming device-wide
  "Protected". Smart Iranian-app bypass adds to the blacklist
  automatically — those apps are direct by design.
- SOCKS mode protects nothing by itself (badge already withheld);
  hotspot SOCKS is unauthenticated `0.0.0.0` when enabled — warning
  string already exists (`hotspot_warning`, `socks_bind_all_hint`).
- `--route-direct` profile lists bypass the tunnel inside the core
  for named domains/IPs — user-configured, counted in Details sheet.

## Changes left in the worktree (uncommitted)

- New: `core/ProvenRoutes.kt`, `core/TunnelLeakGuard.kt`,
  `test/.../ProvenRoutesLeakGuardTest.kt` (13 tests).
- `Availability.kt`: combo merge, `bestWorking` = proven only.
- `NetworkAdvisor.kt`: WiW+MiM combos, ladder AE→FR.
- `AetherVpnService.kt`: fail-closed IPv6, validated DNS.
- `ConnectionManager.kt`: PARTIAL leak verdict wiring.
- `HomeScreen.kt`: proven-only suggestion + exact-route apply.
- `ProfileEditorSheet.kt`: proven badge + proven-first sort.
- `SettingsSubScreens.kt`: split-tunnel leak warning.
- Strings en/fa/ar: `exit_loc_proven`, `split_leak_warning`,
  `advisor_combo_wiw`, `advisor_combo_mim`; `exit_loc_supported`
  reworded neutral.
- This report.

Note: other overnight work is concurrently modifying UI files in the
same worktree (premium sheen etc.); those diffs are not part of this
audit and were not touched.

## Tests

- New unit tests: **13/13 pass**, compiled/run with a stub harness in
  `/tmp` (actual `ProvenRoutes.kt`/`TunnelLeakGuard.kt`/test file;
  stub `Availability.Entry`/`Profile`/enums/`kotlin.test`).
- Gradle could not run here: daemon TCP connect fails in this sandbox
  (`Could not connect to the Gradle daemon`, also with `--no-daemon`
  single-use daemon; wrapper distribution download fails PKIX through
  the proxy). So **full-app compile and the existing test suite are
  unproven** — first CI/local build must confirm, especially the
  Compose edits (`CountryPane` badge, split warning) and string IDs.
- Emulator/instrumented tests: not run (no emulator; CI needs push).

## Still unproven / recommended next evidence

1. On-device (POCO C75, Iranian line): advisor combo sweep + location
   ladder end-to-end; record which combos earn the proven badge.
2. Tor/Psiphon side-proxy exit proof in advisor (probe 1820/1821, not
   the main port) before ever labelling those methods measured.
3. IPv6 forwarding per method; Private DNS on/off; WebRTC in a
   browser in VPN vs SOCKS vs split-excluded.
4. Lockdown behaviour: enable Always-on + Block-without-VPN, kill the
   core, reboot — confirm blackhole, not direct.
5. `handshake-via DE` from Iran (the one foreign-exit claim the app
   leans on) with real exit trace.

## Probe results (raw)

Raw probe JSON was kept in `/tmp/aether-audit/*.jsonl` during the audit (ephemeral); the table above is the record.

## Round 2 (2026-12-29, user approved all healthy IPs; sandbox only)

Psiphon-in-MASQUE-H2 side exits now proven in requested country for
20/22 regions: previous DE/GB/FR/SE/SG/US/NL plus AT 5.254.51.67,
AU 194.195.251.202, BE 185.232.21.114, CA 154.21.146.114,
CH 37.46.119.200, DK 146.70.251.194, ES 212.227.226.241,
FI 83.143.242.210, IN 172.237.46.175, IT 172.232.204.151,
JP 172.104.101.188, NO 146.70.219.162, PL 57.128.202.122
(main WARP exit US each time, steady main trace ~300-720 ms).
TR and BR side exits remained unproven after repeated attempts
including 240 s polling (main US WARP OK); Tor side exit likewise
unproven after 240 s polling (main US WARP OK). Not proven != broken
on Android/Iran; sandbox meek path differs.

Psiphon-only: FR (round 1) and NO 146.70.219.186 (147.8 s connect,
steady median 4240 ms) proven; AT/AU/BE/BR/CA/CH/DK/ES/FI/IN/IT/JP/
PL/SE/SG failed in 180 s window via sandbox proxy, as NL/DE/GB/US/TR
did in round 1. gool H2 auto and NAT64 NL retry with seeded identity
still failed in sandbox (inner WireGuard validation timeout).
MASQUE H3 / WireGuard / WiW remain UDP-impossible in this sandbox.

Leak checks (MASQUE H2, sandbox): exit 104.28.241.114 US warp=on,
differs from baseline egress; DoH query through tunnel answered
(remote resolution OK). IPv6 trace through SOCKS returned nothing
under `--ip v4` — no IPv6 exit proven, and no IPv6 leak observed in
this setup; Android TUN IPv6 fail-closed fix is code-level, device
proof still needed. SOCKS UDP-associate DNS could not be tested:
sandbox forbids UDP socket creation (PermissionError) — untested,
not an app verdict. DNS/IPv6/WebRTC on Android/Iran remain unproven.
