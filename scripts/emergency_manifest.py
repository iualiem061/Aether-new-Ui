#!/usr/bin/env python3
"""Build and sign emergency-manifest.json.

The private key never lives in this repository. Pass its path with
--key or AETHER_EMERGENCY_MANIFEST_KEY; it is the P-256 key whose
public half is pinned in EmergencyConnection.MANIFEST_PUBLIC_KEY_B64.

The manifest authenticates the bootstrap source list only. Public
configs fetched from those sources still have to prove real
foreign-exit traffic in the app before they can be used.
"""
import argparse
import base64
import json
import os
import subprocess
import sys
import tempfile
import time

MIRRORS = [
    "https://cdn.jsdelivr.net/gh/iualiem061/Aether-new-ui@ui%2Fmap-aurora/emergency-manifest.json",
    "https://cdn.statically.io/gh/iualiem061/Aether-new-ui/ui/map-aurora/emergency-manifest.json",
    "https://raw.githack.com/iualiem061/Aether-new-ui/ui/map-aurora/emergency-manifest.json",
    "https://raw.githubusercontent.com/iualiem061/Aether-new-ui/ui/map-aurora/emergency-manifest.json",
]


def github_source(name, repo, branch, path):
    """One public list through four independent CDN/raw hosts, so a
    single filtered hostname does not block bootstrap."""
    return {
        "name": name,
        "urls": [
            f"https://cdn.jsdelivr.net/gh/{repo}@{branch}/{path}",
            f"https://cdn.statically.io/gh/{repo}/{branch}/{path}",
            f"https://raw.githack.com/{repo}/{branch}/{path}",
            f"https://raw.githubusercontent.com/{repo}/{branch}/{path}",
        ],
    }


SOURCES = [
    github_source(
        "Free-v2ray-Configs iran",
        "0xRadikal/Free-v2ray-Configs", "main", "iran/configs.txt",
    ),
    github_source(
        "Free-v2ray-Configs fast",
        "0xRadikal/Free-v2ray-Configs", "main", "fast/configs.txt",
    ),
    github_source(
        "Free-v2ray-Configs secure",
        "0xRadikal/Free-v2ray-Configs", "main", "secure/configs.txt",
    ),
    github_source("barry-far Sub1", "barry-far/V2ray-config", "main", "Sub1.txt"),
    github_source("Pawdroid", "Pawdroid/Free-servers", "main", "sub"),
    github_source(
        "Surfboardv2ray VLESS",
        "Surfboardv2ray/TGParse", "main", "splitted/vless",
    ),
    github_source(
        "Surfboardv2ray SS",
        "Surfboardv2ray/TGParse", "main", "splitted/ss",
    ),
    github_source(
        "10ium Iran",
        "10ium/base64-encoder", "main", "encoded/10ium_mixed_iran.txt",
    ),
    github_source(
        "Argh94 Hysteria2",
        "Argh94/V2RayAutoConfig", "main", "configs/Hysteria2.txt",
    ),
    github_source(
        "Argh94 Germany",
        "Argh94/V2RayAutoConfig", "main", "configs/Germany.txt",
    ),
    github_source("kobabi", "liketolivefree/kobabi", "main", "sub.txt"),
    github_source(
        "roosterkid",
        "roosterkid/openproxylist", "main", "V2RAY_BASE64.txt",
    ),
    github_source(
        "MhdiTaheri",
        "MhdiTaheri/V2rayCollector_Py", "main", "sub/Mix/mix.txt",
    ),
]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--key", default=os.environ.get("AETHER_EMERGENCY_MANIFEST_KEY", ""))
    parser.add_argument("--out", default="emergency-manifest.json")
    parser.add_argument("--days", type=int, default=180)
    args = parser.parse_args()
    if not args.key or not os.path.isfile(args.key):
        print("private key path required (--key or AETHER_EMERGENCY_MANIFEST_KEY)", file=sys.stderr)
        return 2
    now_ms = int(time.time() * 1000)
    payload = {
        "version": 1,
        "issuedAt": now_ms,
        "expiresAt": now_ms + args.days * 24 * 60 * 60 * 1000,
        "manifestMirrors": MIRRORS,
        "sources": SOURCES,
        "snis": ["chatgpt.com", "www.cloudflare.com", "chess.com"],
    }
    payload_json = json.dumps(payload, ensure_ascii=False, separators=(",", ":"), sort_keys=True)
    with tempfile.NamedTemporaryFile("wb", delete=False) as tmp:
        tmp.write(payload_json.encode("utf-8"))
        tmp_path = tmp.name
    try:
        signature = subprocess.run(
            ["openssl", "dgst", "-sha256", "-sign", args.key, tmp_path],
            check=True,
            capture_output=True,
        ).stdout
    finally:
        os.unlink(tmp_path)
    envelope = {
        "payloadJson": payload_json,
        "signature": base64.b64encode(signature).decode("ascii"),
    }
    with open(args.out, "w", encoding="utf-8") as fh:
        json.dump(envelope, fh, ensure_ascii=False, indent=2)
        fh.write("\n")
    print(f"wrote {args.out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
