#!/usr/bin/env python3
"""Embed every flag SVG inline into the single-file dashboard.

The dashboard used to load /flags/<cc>.svg from app assets, so the
single-file source broke outside the app and the in-app server had to
serve 249 extra files. This script bakes all flags into the HTML as
data URIs (window.__AETHER_FLAGS), points the flag component at that
map, sizes flags normally (40x28 on cards, proportional in dropdowns),
drops the external Google Fonts import (system font stack instead),
and makes config fetching fail closed on localhost: served from the
app, only the token-guarded /api proxy may fetch - never a direct
CDN/raw request that would leak the real IP/DNS around the tunnel.
Standalone (file:// or a web host) keeps the direct public sources.

Re-runnable: the injected block is replaced in place. Source flags
live in app/src/main/assets/flags until embedded; after embedding
that directory moves to scripts/flags (not shipped in the APK) so
regeneration stays possible; the data URIs in the HTML are what
actually ships.
"""
import os
import re
import sys
import urllib.parse

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HTML = os.path.join(ROOT, "app/src/main/assets/dashboard/index.html")
FLAGS_DIR = os.path.join(ROOT, "scripts/flags")
if not os.path.isdir(FLAGS_DIR):
    FLAGS_DIR = os.path.join(ROOT, "app/src/main/assets/flags")

BEGIN = "<!-- aether-flags-inline:begin -->"
END = "<!-- aether-flags-inline:end -->"


def minify_svg(text: str) -> str:
    s = re.sub(r"<!--.*?-->", "", text, flags=re.S)
    s = re.sub(r"<\?xml[^>]*\?>", "", s)
    s = re.sub(r"<metadata.*?</metadata>", "", s, flags=re.S)
    # Round path coordinates to 1 decimal only when the viewBox is big
    # enough that 0.1 units is invisible at 40px (detailed coats of
    # arms carry most of the bytes). Tiny viewBoxes keep precision.
    m = re.search(r'viewBox="([\d.\s-]+)"', s)
    width = 0.0
    if m:
        parts = m.group(1).split()
        if len(parts) == 4:
            width = float(parts[2])
    if width >= 100:
        def rnd(match: re.Match) -> str:
            v = round(float(match.group(0)), 1)
            return str(int(v)) if v == int(v) else ("%f" % v).rstrip("0").rstrip(".")

        s = re.sub(
            r'd="([^"]*)"',
            lambda mm: 'd="' + re.sub(r"-?\d+\.\d+", rnd, mm.group(1)) + '"',
            s,
        )
    # Root width/height fight the CSS box; viewBox alone scales.
    s = re.sub(r'(<svg[^>]*?)\s(?:width|height)="[^"]*"', r"\1", s)
    s = re.sub(r'(<svg[^>]*?)\s(?:width|height)="[^"]*"', r"\1", s)
    s = re.sub(r"\s+", " ", s)
    s = re.sub(r"> <", "><", s)
    return s.strip()


def flag_map_js() -> str:
    entries = []
    for name in sorted(os.listdir(FLAGS_DIR)):
        if not name.endswith(".svg"):
            continue
        code = name[:-4].lower()
        with open(os.path.join(FLAGS_DIR, name), encoding="utf-8") as f:
            svg = minify_svg(f.read())
        uri = "data:image/svg+xml," + urllib.parse.quote(svg, safe="")
        entries.append(f'{code}:"{uri}"')
    if len(entries) < 200:
        sys.exit(f"only {len(entries)} flags found in {FLAGS_DIR}; refusing")
    return (
        BEGIN
        + "\n<script>window.__AETHER_FLAGS={"
        + ",".join(entries)
        + "};</script>\n"
        + END
    )


def main() -> None:
    with open(HTML, encoding="utf-8") as f:
        html = f.read()

    block = flag_map_js()
    if BEGIN in html:
        html = re.sub(
            re.escape(BEGIN) + r".*?" + re.escape(END), block, html, flags=re.S
        )
    else:
        html = html.replace("</head>", block + "\n</head>", 1)

    # Flag component: inline data URI, normal 40x28 size. Unknown codes
    # keep the existing placeholder span.
    html = html.replace(
        'src:`/flags/${r.toLowerCase()}.svg`',
        'src:(window.__AETHER_FLAGS||{})[r.toLowerCase()]||""',
    )
    html = html.replace(
        "function ng(r){if(!r||r.length!==2)",
        "function ng(r){if(!r||r.length!==2||"
        "!(window.__AETHER_FLAGS||{})[r.toLowerCase()])",
    )
    html = html.replace("h-[18px] w-[27px]", "h-[28px] w-[40px]")

    # CSS: card size by default; dropdown options and the select button
    # get a proportional smaller flag so rows stay compact.
    css_old = (
        'img[src^="/flags/"]{width:27px!important;height:18px!important;'
        "max-width:27px;object-fit:cover;border-radius:4px;display:inline-block;"
        "vertical-align:-3px;flex:none;box-shadow:0 1px 4px rgba(0,0,0,.25)}"
    )
    css_new = (
        'img[src^="data:image/svg+xml"]{width:40px!important;height:28px!important;'
        "max-width:40px;object-fit:cover;border-radius:5px;display:inline-block;"
        "vertical-align:-8px;flex:none;box-shadow:0 1px 4px rgba(0,0,0,.25)}"
        '[role="option"] img[src^="data:image/svg+xml"]{width:34px!important;'
        "height:24px!important;max-width:34px;vertical-align:-6px}"
    )
    if css_old in html:
        html = html.replace(css_old, css_new)
    elif css_new not in html:
        sys.exit("flag CSS rule not found; dashboard bundle changed shape")

    # Dropdown option flag seat: was a 32px circle, now fits 34x24.
    html = html.replace(
        '"flex h-8 w-8 shrink-0 items-center justify-center rounded-full '
        'bg-[var(--surface-2)] text-base"',
        '"flex h-9 w-11 shrink-0 items-center justify-center rounded-[8px] '
        'bg-[var(--surface-2)] text-base"',
    )

    # No external fonts: drop the Google Fonts import; the stack below
    # already falls back to system-ui, which renders Persian with the
    # device font and leaks nothing to Google.
    html = re.sub(
        r"@import url\('https://fonts\.googleapis\.com[^']*'\);\n?", "", html
    )

    # Fail-closed fetching on localhost (in-app): only /api. Direct
    # public sources remain for the standalone single file.
    bases_old = (
        'var hw=["/api?path=",'
        '"https://cdn.jsdelivr.net/gh/0xRadikal/Free-v2ray-Configs@main",'
        '"https://raw.githubusercontent.com/0xRadikal/Free-v2ray-Configs/main"];'
    )
    bases_new = (
        'var hw=(location.hostname==="127.0.0.1"||location.hostname==="localhost")'
        '?["/api?path="]'
        ':["https://cdn.jsdelivr.net/gh/0xRadikal/Free-v2ray-Configs@main",'
        '"https://raw.githubusercontent.com/0xRadikal/Free-v2ray-Configs/main"];'
    )
    if bases_old in html:
        html = html.replace(bases_old, bases_new)
    elif bases_new not in html:
        sys.exit("fetch base list not found; dashboard bundle changed shape")

    with open(HTML, "w", encoding="utf-8") as f:
        f.write(html)
    print(f"dashboard html: {len(html)} bytes, flags inline, no /flags/, no Google Fonts")


if __name__ == "__main__":
    main()
