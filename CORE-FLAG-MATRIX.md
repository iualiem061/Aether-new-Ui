# Core v2.5.0 flag matrix (123 flags)

| Flag | App status |
|---|---|
| --access-email | env (secret-safe) |
| --access-id | env (secret-safe) |
| --access-secret | env (secret-safe) |
| --access-token | env (secret-safe) |
| --api-address | wired UI/args |
| --api-host | wired UI/args |
| --api-sni | wired UI/args |
| --balanced | alias of wired option |
| --bind | wired UI/args |
| --config | wired UI/args |
| --disable-extension-permutation | advanced TLS field |
| --disable-grease | advanced TLS field |
| --disable-ocsp-stapling | advanced TLS field |
| --disable-sct | advanced TLS field |
| --disable-session-ticket | advanced TLS field |
| --dns | wired UI/args |
| --dual | alias of wired option |
| --ech | wired UI/args |
| --ech-dns | wired UI/args |
| --ech-domain | wired UI/args |
| --enable-ech-grease | advanced TLS field |
| --enable-grease-sigalgs | advanced TLS field |
| --exit-loc | wired UI/args |
| --exit-loc-secs | wired UI/args |
| --fragment | wired UI/args |
| --fragment-delay | wired UI/args |
| --fragment-size | wired UI/args |
| --gateway | wired UI/args |
| --gool | wired UI/args |
| --gool-classic | wired UI/args |
| --gool-peer | wired UI/args |
| --h2 | wired UI/args |
| --h2-peer | wired UI/args |
| --h3 | alias of wired option |
| --handshake-via | wired UI/args |
| --http-proxy | wired UI/args |
| --insecure | wired UI/args |
| --ip | wired UI/args |
| --ironclad | alias of wired option |
| --keepalive | wired UI/args |
| --log-level | wired UI/args |
| --mark | internal/app-managed |
| --masque | wired UI/args |
| --masque-config | internal/app-managed |
| --masque-sni | wired UI/args |
| --mim | wired UI/args |
| --mim-inner | wired UI/args |
| --mim-outer | wired UI/args |
| --mim-peers | alias of wired option |
| --mim-scan | alias of wired option |
| --nat64 | wired UI/args |
| --native-lib-dir | internal/app-managed |
| --no-data-check | wired UI/args |
| --no-profile-retry | wired UI/args |
| --no-quic-v2 | wired UI/args |
| --no-quick-reconnect | wired UI/args |
| --no-tor-bridges | wired UI/args |
| --noize | wired UI/args |
| --opener | wired UI/args |
| --peer | wired UI/args |
| --perf | wired UI/args |
| --protocol | alias of wired option |
| --psiphon | wired UI/args |
| --psiphon-bin | internal/app-managed |
| --psiphon-bind | wired UI/args |
| --psiphon-cdn-ips | wired UI/args |
| --psiphon-cdn-sets | wired UI/args |
| --psiphon-cdn-sni | wired UI/args |
| --psiphon-config | wired UI/args |
| --psiphon-dir | internal/app-managed |
| --psiphon-http | wired UI/args |
| --psiphon-mode | wired UI/args |
| --psiphon-only | wired UI/args |
| --psiphon-region | wired UI/args |
| --psiphon-reverse | wired UI/args |
| --psiphon-server-entries | wired UI/args |
| --quick-reconnect | wired UI/args |
| --reconnect-secs | wired UI/args |
| --register | internal/app-managed |
| --route-block | wired UI/args |
| --route-direct | wired UI/args |
| --routes | alias of wired option |
| --scan | wired UI/args |
| --startup-secs | wired UI/args |
| --stats | wired UI/args |
| --stats-secs | wired UI/args |
| --team | env (secret-safe) |
| --thorough | alias of wired option |
| --tls-alps | advanced TLS field |
| --tls-cert-compression | advanced TLS field |
| --tls-ciphers | advanced TLS field |
| --tls-groups | wired UI/args |
| --tls-key-shares | advanced TLS field |
| --tls-server-padding | advanced TLS field |
| --tls-sigalgs | advanced TLS field |
| --tls-trust-anchors | advanced TLS field |
| --tls-verify | wired UI/args |
| --tls13-ciphers | advanced TLS field |
| --tor | wired UI/args |
| --tor-bind | wired UI/args |
| --tor-bridge | wired UI/args |
| --tor-bridge-file | alias of wired option |
| --tor-bridges | wired UI/args |
| --tor-dir | internal/app-managed |
| --tor-http | wired UI/args |
| --tor-only | wired UI/args |
| --tor-pt | internal/app-managed |
| --tor-pt-dir | internal/app-managed |
| --tor-relay-ports | wired UI/args |
| --tor-relays | wired UI/args |
| --tor-reverse | wired UI/args |
| --turbo | alias of wired option |
| --upstream | wired UI/args |
| --validate-secs | wired UI/args |
| --verbose | alias of wired option |
| --verified | alias of wired option |
| --wg | wired UI/args |
| --wg-config | internal/app-managed |
| --wg-peer | wired UI/args |
| --wiw-inner | wired UI/args |
| --wiw-outer | wired UI/args |
| --wiw-peers | alias of wired option |
| --wiw-scan | alias of wired option |

## Env-only core knobs (no flag; from the v2.5.0 embedded help)

| Env var | App status |
|---|---|
| AETHER_NETSTACK_TCP_RX / _TX | wired: Settings → Connection & stability, download-buffer pick (Auto/Eco/Large, bytes) |
| AETHER_TCP_CONNECT_SECS / AETHER_TCP_KEEPALIVE_SECS | wired UI/env |
| AETHER_WG_ENDPOINT_COOLDOWN_SECS | wired UI/env |
| AETHER_MASQUE_MTU | not exposed (inner MTU; wrong values can break mim/gool hops) |
| AETHER_MAX_CLIENTS | not exposed (default 512–8192 by tier; already ample) |
| AETHER_ROUTE_SNIFF / _MS | not exposed (on by default; routing behind TUN needs it) |
| AETHER_WG_STALE_SECS | not exposed (default 10 s) |
| AETHER_MASQUE_H2_KEEPALIVE_SECS / _TIMEOUT_SECS | not exposed (defaults 15/20 s) |
| AETHER_HALF_CLOSE_SECS | not exposed (default 30 s) |
| AETHER_IRONCLAD_PORT | not exposed (default 80) |
| AETHER_REPROVISION | not exposed (identity replacement stays on) |
| AETHER_PSIPHON_READY_SECS | not exposed (default 180 s) |
| AETHER_TOR_DIRECT_SECS / _STALL_SECS / _BRIDGE_SECS / _COUNTRY / _CHECK / _LOG | not exposed (core defaults) |
| AETHER_TEAM_ENDPOINT, AETHER_PSIPHON_SPONSOR_ID / _PROPAGATION_CHANNEL_ID / _SERVER_LIST / _INTERFACE | not exposed (internal/credential-shaped) |

Routing: `--route-block` / `--route-direct` are already wired per profile
(domain/full:/keyword:/regexp:/CIDR/port:/private), so ad-blocking is
possible via the block list but no ready-made adblock list ships.
Iran bypass already exists twice: the direct list (e.g. `bank.ir`) and
Smart Iranian bypass (split-tunnel suggestions for Iranian apps).
