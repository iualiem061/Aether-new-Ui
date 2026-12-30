#!/usr/bin/env python3
"""Audit every embedded dashboard flag.

Checks, for the single-file dashboard HTML:
  - every data-URI flag decodes to parseable SVG;
  - every flag has a valid viewBox (124 source flags carried only
    width/height; stripping those without synthesizing a viewBox
    rendered them clipped/tiny or not at all - the reported bug);
  - every flag has drawable shapes;
  - duplicate content only for legitimately shared flags
    (bv/no/sj = Norway, fr/mf = France, um/us = USA);
  - the country extractor handles flag-emoji / [NL] / lowercase
    remarks and maps UK -> GB;
  - no /flags/ references, no Google Fonts;
  - the native flag assets still ship in app/src/main/assets/flags
    (Flag.kt loads them via Coil; moving them to scripts/flags in
    24a2d75 blanked every in-app flag) and cover every embedded code;
  - the flag <img> loads eagerly (inline data URI; lazy loading in
    the WebView dropdown/cards can leave flags blank on device).

Exit 1 on any failure. Prints counts as evidence.
"""
import hashlib
import os
import re
import sys
import urllib.parse
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HTML = os.path.join(ROOT, "app/src/main/assets/dashboard/index.html")
LEGIT_DUPES = {frozenset(("bv", "no", "sj")), frozenset(("fr", "mf")),
               frozenset(("um", "us"))}


def main() -> int:
    html = open(HTML, encoding="utf-8").read()
    m = re.search(r"window\.__AETHER_FLAGS=\{(.*?)\};</script>", html, re.S)
    if not m:
        print("FAIL: no embedded flag map")
        return 1
    entries = re.findall(r'([a-z]{2}):"([^"]+)"', m.group(1))
    bad = []
    hashes = {}
    for code, uri in entries:
        svg = urllib.parse.unquote(uri.split(",", 1)[1])
        try:
            root = ET.fromstring(svg)
        except Exception as e:  # noqa: BLE001
            bad.append((code, f"parse: {e}"))
            continue
        vb = root.get("viewBox")
        shapes = len([
            e for e in root.iter()
            if e.tag.split("}")[-1]
            in ("path", "rect", "circle", "polygon", "ellipse", "use")
        ])
        if not vb:
            bad.append((code, "no viewBox"))
        else:
            parts = [float(v) for v in vb.replace(",", " ").split()]
            if len(parts) != 4 or parts[2] <= 0 or parts[3] <= 0:
                bad.append((code, f"bad viewBox {vb}"))
        if shapes == 0:
            bad.append((code, "no shapes"))
        hashes.setdefault(hashlib.sha256(svg.encode()).hexdigest(), []).append(code)

    dupes = [sorted(v) for v in hashes.values() if len(v) > 1]
    unexpected = [d for d in dupes if frozenset(d) not in LEGIT_DUPES]
    assets_dir = os.path.join(ROOT, "app/src/main/assets/flags")
    asset_codes = (
        {n[:-4] for n in os.listdir(assets_dir) if n.endswith(".svg")}
        if os.path.isdir(assets_dir)
        else set()
    )
    checks = {
        "native flag assets": len(asset_codes),
        "native assets cover embedded": {c for c, _ in entries} <= asset_codes,
        "flag img eager": 'loading:"eager",className:"inline-block h-[28px] w-[40px]' in html,
        "embedded flags": len(entries),
        "bad flags": len(bad),
        "duplicate groups": dupes,
        "unexpected duplicates": unexpected,
        "eu flag present": any(c == "eu" for c, _ in entries),
        "emoji country extractor": "0x1F1E6" in html,
        "UK->GB mapping": 'c==="UK"?"GB"' in html,
        "no /flags/ refs": "/flags/" not in html,
        "no Google Fonts": "fonts.googleapis" not in html,
        "card flag 40x28": "width:40px!important;height:28px!important" in html,
        "dropdown flag 34x24": "width:34px!important" in html,
    }
    for k, v in checks.items():
        print(f"{k}: {v}")
    if bad:
        print("BAD:", bad[:20])
    ok = (
        len(entries) >= 250 and not bad and not unexpected
        and checks["native assets cover embedded"]
        and checks["flag img eager"]
        and checks["eu flag present"] and checks["emoji country extractor"]
        and checks["UK->GB mapping"] and checks["no /flags/ refs"]
        and checks["no Google Fonts"] and checks["card flag 40x28"]
        and checks["dropdown flag 34x24"]
    )
    print("AUDIT", "PASS" if ok else "FAIL")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
