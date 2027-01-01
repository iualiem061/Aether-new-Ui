# Emergency connection research — national network / hardest filtering

Date: 2027-01-01. Scope: separate Emergency option only, Aether core
methods only (no public/V2Ray configs), core binary unchanged.

## Verdict

No software-only method creates foreign egress when every foreign
IP/protocol is unreachable. Every working method needs at least one
reachable external relay, CDN edge, resolver, volunteer peer or
satellite terminal. Emergency therefore races many independent
external paths and fails honestly when none answers. No success
percentage is claimed; none was measured on an Iranian network.

Iran evidence favours diversity over any single protocol: in June
2025 Psiphon's multi-protocol design kept roughly a third of its
normal Iranian base while single-protocol tools largely failed under
throttling/DPI (Miaan/ASL19, Filterwatch multi-stakeholder report).
June 2025 was mainly DNS poisoning + protocol whitelisting + DPI,
not BGP withdrawal, so Emergency measures DNS/TCP/TLS/UDP/HTTPS
separately instead of trusting one probe.

## Feasible in Aether core (implemented / already present)

- MASQUE/WARP H3 + H2/TCP fallback, gool/WiW, MiM, WireGuard:
  Cloudflare is the external relay. UDP/QUIC can be killed outright
  in Iran, so the TCP shape is mandatory, not optional.
- Psiphon only / in-tunnel / reverse, modes auto/cdn/direct, per-CDN
  edge sets, manual CDN IPs+SNI: fronted meek through CDNs is the
  documented whitelist survivor. Psiphon itself races transports
  ("horserace") and rotates server entries.
- Tor only / in-tunnel / reverse, bridges-first: Tor Project's Iran
  guidance is Connection Assist, then WebTunnel bridges, then
  private obfs4, then Snowflake. WebTunnel mimics HTTPS and suits
  protocol allowlists; obfs4 looks random and can be rejected by
  allowlist DPI; Snowflake needs broker + WebRTC/UDP.
- Signed manifest + mirrors + bundled copy + encrypted offline
  vault: bootstrap only, never connectivity by itself.
- DoH/DoT + direct-IP HTTPS with real SNI/Host/cert: defeats DNS
  poisoning for bootstrap when a resolver endpoint is reachable.
- ECH/fragment/noise/opener shapes: layers that hide SNI or shape
  traffic; never a relay on their own.
- NEW this round: the signed manifest can now also carry fresh Tor
  bridge lines (webtunnel/obfs4/snowflake/meek), rotated Psiphon
  server entries and Psiphon CDN fronts (edge IPs + served SNI).
  They become Emergency candidates and rotate by re-signing the
  manifest, no app update. Validation refuses private/loopback
  bridge addresses, option-like tokens and unbounded blobs.
- Populated 2027-01-01: the shipped signed manifest (90-day
  validity, bundled asset identical) carries 10 Tor bridges and 3
  Psiphon CDN fronts. Tor lines are only the official built-in set
  from bridges.torproject.org/moat/circumvention/builtin
  (2 snowflake, 1 meek_lite, 7 obfs4; no WebTunnel, because Tor
  has no public default WebTunnel bridges and harvested BridgeDB
  lines are distributed privately on purpose — republishing them
  would burn them). Psiphon server entries are deliberately NOT
  republished: Psiphon distributes them partitioned to prevent
  enumeration, its terms restrict network access to its own
  clients, and no legitimately redistributable fresh entry list
  exists; the core's embedded entries/CDN sets carry that route,
  and the manifest field stays available for a future
  sponsor-issued configuration. CDN fronts are public CDN
  hostnames (Fastly/Akamai/Cloudflare) with edge IPs resolved the
  same day. Rotate by re-running scripts/emergency_manifest.py
  with fresh inputs before expiry; the private signing key lives
  outside the repo.

## Requires external relay/server (not in core, not promised)

- Psiphon Conduit / in-proxy: volunteer residential stations relay
  to Psiphon servers. Needs Psiphon's broker/network and client
  support the Aether core flags do not expose. Same for Tor
  Snowflake volunteer proxies if the bundled PT lacks it, and
  Conjure (cooperating-ISP ephemeral addresses).
- DNS tunneling (iodine/dnstt): needs an authoritative DNS server
  outside, kbps-class, loud, dies if domestic resolvers do not
  recurse abroad. DoH/DoT alone is resolution, not egress.
- Own relay behind CDN (XHTTP/WebSocket/gRPC), REALITY server:
  real infrastructure to run and pay for; public V2Ray configs are
  excluded from Emergency by user order regardless.
- Classic domain fronting on Google/Amazon/Microsoft/Cloudflare:
  prohibited and blocked (SNI/Host mismatch rejected). Only CDN
  transit with a domain the edge actually serves works.

## Impossible

- Total international cutoff / domestic-only whitelist with no
  reachable foreign relay: no app, mirror or port scan creates
  egress. Open ports (e.g. Steam 27000-27200) help only if a relay
  listens there outside.
- Satellite from a phone app without terminal/operator service;
  mesh/P2P without one peer that has foreign egress.
- SNI spoofing alone against IP+protocol whitelists.

## Sources

- Psiphon: psiphon.ca/why-psiphon.html, conduit.psiphon.ca/en/faq,
  blog.psiphon.ca (2026 network/Conduit posts)
- Tor Project: forum.torproject.org/t/connecting-to-tor-from-iran/21688,
  support.torproject.org circumvention pages,
  blog.torproject.org WebTunnel introduction
- OONI Iran measurements (DNS bogons, TLS interference, DoH/DoT
  blocking); Miaan/ASL19 + Filterwatch June 2025 shutdown report
- Cloudflare MASQUE/WARP posts; RFC 9484 CONNECT-IP
