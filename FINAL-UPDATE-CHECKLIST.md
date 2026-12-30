# Final update checklist — prepared, NOT published

Version prepared: 1.2.16 (versionCode 53), branch `ui/map-aurora`.
Publish only on the user's explicit order tomorrow.

## Collected unpublished work since v1.2.15
- [x] 7 clean options: subscription auto-update, fast/stable/low-power modes,
      auto-disconnect timer, encrypted full backup, stats from Home usage card,
      Wi-Fi/mobile network rule, personal accent colour
- [x] Manual + automatic verified config builder (only proven configs saved)
- [x] Screenshot fixes: Logs scroll to bottom, double-layer boxes, plain-language
      icon in dark/Noir, creative active-profile ring, create-config button states
- [x] Complete core surface: Tor only/reverse, Psiphon reverse, Zero Trust,
      explicit HTTP/3 default + HTTP/2, advanced core options (123-flag matrix)
- [x] 7 performance ideas: parallel connection race, ready backup route,
      per-network ranking, auto MTU/buffer, cached in-tunnel DNS, adaptive
      health probes, lighter dashboard/startup
- [x] Real config delay + real speed display + terminology (this round)

## Terminology (distinct everywhere, FA/EN/AR)
- Config delay = TCP endpoint delay, labelled direct / via current tunnel
- Tunnel latency = live TLS-hello RTT inside the active tunnel
- Speed-test response time = HTTPS setup + first byte (not "ping")
- No ICMP ping exists in the app; "ping" wording retired from these surfaces
- FA unified: تونل (not تانل), تأخیر (not تاخیر)

## Before publishing tomorrow
- [ ] CI green on final commit (unit + emulator + screenshots)
- [ ] Fresh screenshots dark/light/Noir + 120 fps video (sample data labelled)
- [ ] Core hashes verified (CORE-HASHES.txt), original repo untouched
- [ ] User verdict on POCO C75 / Iranian network: builder, Zero Trust, Tor only,
      network rule, timer, real speed/delay, dashboard load, Telegram
- [ ] Publish only on explicit user order; signed release, all architectures,
      direct arm64 link first
