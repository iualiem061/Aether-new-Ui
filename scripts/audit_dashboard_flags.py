#!/usr/bin/env python3
"""Audit the lazy dashboard flags.

Checks, for the dashboard HTML + flag assets:
  - the initial HTML embeds NO flag SVGs (no __AETHER_FLAGS map, no
    data:image/svg+xml) and stays small - flags load on demand from
    flags/<cc>.svg via the token-guarded localhost server;
  - the embedded valid-codes list exactly matches the asset flags
    (unknown codes keep the placeholder, known codes never 404);
  - every asset flag parses as SVG, has drawable shapes, and either
    has a valid viewBox or width/height the server can synthesize
    one from (124 source flags carry only width/height; serving
    them un-normalized rendered them clipped/tiny - the old bug);
  - duplicate content only for legitimately shared flags
    (bv/no/sj = Norway, fr/mf = France, um/us = USA);
  - the country extractor handles flag-emoji / [NL] / lowercase
    remarks and maps UK -> GB;
  - no Google Fonts, flag <img> eager (rendered rows only; lazy
    imgs in the WebView dropdown/cards can stay blank), approved
    sizes 40x28 cards / 34x24 dropdown;
  - the native flag assets still ship in app/src/main/assets/flags
    (Flag.kt loads them via Coil; moving them to scripts/flags in
    24a2d75 blanked every in-app flag).

Exit 1 on any failure. Prints counts as evidence.
"""
import hashlib
import os
import re
import sys
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HTML = os.path.join(ROOT, "app/src/main/assets/dashboard/index.html")
FLAGS_DIR = os.path.join(ROOT, "app/src/main/assets/flags")
LEGIT_DUPES = {frozenset(("bv", "no", "sj")), frozenset(("fr", "mf")),
               frozenset(("um", "us"))}


def main() -> int:
    html = open(HTML, encoding="utf-8").read()
    m = re.search(r'__AETHER_FLAG_CODES=new Set\("([^"]+)"\.split', html)
    html_codes = set(m.group(1).split()) if m else set()

    asset_codes = (
        {n[:-4] for n in os.listdir(FLAGS_DIR) if n.endswith(".svg")}
        if os.path.isdir(FLAGS_DIR)
        else set()
    )
    bad = []
    hashes = {}
    for code in sorted(asset_codes):
        svg = open(os.path.join(FLAGS_DIR, code + ".svg"), encoding="utf-8").read()
        try:
            root = ET.fromstring(svg)
        except Exception as e:  # noqa: BLE001
            bad.append((code, f"parse: {e}"))
            continue
        vb = root.get("viewBox")
        if vb:
            parts = [float(v) for v in vb.replace(",", " ").split()]
            if len(parts) != 4 or parts[2] <= 0 or parts[3] <= 0:
                bad.append((code, f"bad viewBox {vb}"))
        elif not (root.get("width") and root.get("height")):
            bad.append((code, "no viewBox and no width/height to synthesize from"))
        shapes = len([
            e for e in root.iter()
            if e.tag.split("}")[-1]
            in ("path", "rect", "circle", "polygon", "ellipse", "use")
        ])
        if shapes == 0:
            bad.append((code, "no shapes"))
        hashes.setdefault(hashlib.sha256(svg.encode()).hexdigest(), []).append(code)

    dupes = [sorted(v) for v in hashes.values() if len(v) > 1]
    unexpected = [d for d in dupes if frozenset(d) not in LEGIT_DUPES]
    checks = {
        "html bytes": len(html.encode()),
        "html embeds no flag map": "__AETHER_FLAGS" not in html,
        "html embeds no flag data URIs": "data:image/svg+xml" not in html,
        "lazy flag src": "src:`flags/${r.toLowerCase()}.svg`" in html,
        "html codes": len(html_codes),
        "asset flags": len(asset_codes),
        "html codes == asset flags": html_codes == asset_codes,
        "bad flags": len(bad),
        "duplicate groups": dupes,
        "unexpected duplicates": unexpected,
        "eu flag present": "eu" in asset_codes,
        "emoji country extractor": "0x1F1E6" in html,
        "UK->GB mapping": 'c==="UK"?"GB"' in html,
        "no Google Fonts": "fonts.googleapis" not in html,
        "flag img eager": 'loading:"eager",decoding:"async",className:"inline-block h-[28px] w-[40px]' in html,
        "card flag 40x28": "width:40px!important;height:28px!important" in html,
        "dropdown flag 34x24": "width:34px!important" in html,
    }
    for k, v in checks.items():
        print(f"{k}: {v}")
    if bad:
        print("BAD:", bad[:20])
    ok = (
        len(asset_codes) >= 250 and not bad and not unexpected
        and checks["html embeds no flag map"]
        and checks["html embeds no flag data URIs"]
        and checks["lazy flag src"]
        and checks["html codes == asset flags"]
        and checks["html bytes"] < 1_000_000
        and checks["flag img eager"]
        and checks["eu flag present"] and checks["emoji country extractor"]
        and checks["UK->GB mapping"]
        and checks["no Google Fonts"] and checks["card flag 40x28"]
        and checks["dropdown flag 34x24"]
    )
    print("AUDIT", "PASS" if ok else "FAIL")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
