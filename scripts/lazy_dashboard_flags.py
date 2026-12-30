#!/usr/bin/env python3
"""Make the dashboard load flag SVGs lazily, on demand.

The dashboard HTML used to embed all 250 flag SVGs inline as data
URIs (window.__AETHER_FLAGS, ~4.4 MB of the ~5 MB page): every open
paid to read, transfer and JS-parse every flag before first paint,
although a visit only ever shows a handful. Now the initial HTML
carries only the list of valid country codes (~0.8 KB, so unknown
codes still render the approved placeholder instead of a broken
image) and the flag component points at flags/<cc>.svg. In the app
that resolves to the token-guarded localhost DashboardServer, which
serves each flag from the same assets/flags files the native UI
uses, only when a card/dropdown row actually renders it, gzipped
and HTTP-cached. Standalone, the file expects a flags/ folder next
to it (the single-file all-flags-inline build is gone on purpose).

The approved look is untouched: 40x28 flags on cards, 34x24 in
dropdown options, eager loading for rendered rows (lazy imgs in the
WebView dropdown/cards can stay blank), system font stack (no
Google Fonts leak), and fail-closed fetching on localhost (only the
token-guarded /api proxy; never a direct CDN/raw request that would
leak the real IP/DNS around the tunnel). Standalone keeps the direct
public sources.

Re-runnable: the injected codes block is replaced in place, and the
old inline-flags block / data-URI component shape is converted.
Source flags live in app/src/main/assets/flags and MUST stay there:
the native UI (ui/components/Flag.kt via Coil) loads
file:///android_asset/flags/<cc>.svg.
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HTML = os.path.join(ROOT, "app/src/main/assets/dashboard/index.html")
FLAGS_DIR = os.path.join(ROOT, "app/src/main/assets/flags")

BEGIN = "<!-- aether-flag-codes:begin -->"
END = "<!-- aether-flag-codes:end -->"
OLD_BEGIN = "<!-- aether-flags-inline:begin -->"
OLD_END = "<!-- aether-flags-inline:end -->"


def codes_block() -> str:
    codes = sorted(
        name[:-4].lower()
        for name in os.listdir(FLAGS_DIR)
        if name.endswith(".svg")
    )
    if len(codes) < 200:
        sys.exit(f"only {len(codes)} flags found in {FLAGS_DIR}; refusing")
    return (
        BEGIN
        + '\n<script>window.__AETHER_FLAG_CODES=new Set("'
        + " ".join(codes)
        + '".split(" "));</script>\n'
        + END
    )


def main() -> None:
    with open(HTML, encoding="utf-8") as f:
        html = f.read()

    # Drop the old all-flags-inline block (or refresh the codes block).
    block = codes_block()
    if OLD_BEGIN in html:
        html = re.sub(
            re.escape(OLD_BEGIN) + r".*?" + re.escape(OLD_END),
            block,
            html,
            flags=re.S,
        )
    elif BEGIN in html:
        html = re.sub(
            re.escape(BEGIN) + r".*?" + re.escape(END), block, html, flags=re.S
        )
    else:
        html = html.replace("</head>", block + "\n</head>", 1)

    # Flag component: lazy per-flag URL, normal 40x28 size. Unknown
    # codes keep the existing placeholder span (codes list check).
    html = html.replace(
        'src:(window.__AETHER_FLAGS||{})[r.toLowerCase()]||""',
        "src:`flags/${r.toLowerCase()}.svg`",
    )
    html = html.replace(
        'src:`/flags/${r.toLowerCase()}.svg`',
        "src:`flags/${r.toLowerCase()}.svg`",
    )
    html = html.replace(
        "function ng(r){if(!r||r.length!==2||"
        "!(window.__AETHER_FLAGS||{})[r.toLowerCase()])",
        "function ng(r){if(!r||r.length!==2||"
        "!(window.__AETHER_FLAG_CODES&&"
        "window.__AETHER_FLAG_CODES.has(r.toLowerCase())))",
    )
    if "function ng(r){if(!r||r.length!==2)" in html:
        html = html.replace(
            "function ng(r){if(!r||r.length!==2)",
            "function ng(r){if(!r||r.length!==2||"
            "!(window.__AETHER_FLAG_CODES&&"
            "window.__AETHER_FLAG_CODES.has(r.toLowerCase())))",
        )
    html = html.replace("h-[18px] w-[27px]", "h-[28px] w-[40px]")

    # Rendered flags load eagerly: only rows actually on screen (or in
    # the open dropdown) request a flag at all now, and loading="lazy"
    # inside the WebView's scrollable dropdown / animated cards can
    # leave flags blank indefinitely on device. Decoding stays async
    # so a detailed coat of arms never blocks the main thread.
    html = html.replace(
        'loading:"lazy",className:"inline-block h-[28px] w-[40px]',
        'loading:"eager",decoding:"async",'
        'className:"inline-block h-[28px] w-[40px]',
    )
    html = html.replace(
        'loading:"eager",className:"inline-block h-[28px] w-[40px]',
        'loading:"eager",decoding:"async",'
        'className:"inline-block h-[28px] w-[40px]',
    )
    if 'loading:"eager",decoding:"async",className:"inline-block h-[28px] w-[40px]' not in html:
        sys.exit("flag img eager-loading patch not found; bundle changed shape")

    # CSS: card size by default; dropdown options and the select button
    # get a proportional smaller flag so rows stay compact. Same sizes
    # as the approved inline build, only the src selector changed.
    css_new = (
        'img[src^="flags/"]{width:40px!important;height:28px!important;'
        "max-width:40px;object-fit:cover;border-radius:5px;display:inline-block;"
        "vertical-align:-8px;flex:none;box-shadow:0 1px 4px rgba(0,0,0,.25)}"
        '[role="option"] img[src^="flags/"]{width:34px!important;'
        "height:24px!important;max-width:34px;vertical-align:-6px}"
    )
    for css_old in (
        'img[src^="data:image/svg+xml"]{width:40px!important;height:28px!important;'
        "max-width:40px;object-fit:cover;border-radius:5px;display:inline-block;"
        "vertical-align:-8px;flex:none;box-shadow:0 1px 4px rgba(0,0,0,.25)}"
        '[role="option"] img[src^="data:image/svg+xml"]{width:34px!important;'
        "height:24px!important;max-width:34px;vertical-align:-6px}",
        'img[src^="/flags/"]{width:27px!important;height:18px!important;'
        "max-width:27px;object-fit:cover;border-radius:4px;display:inline-block;"
        "vertical-align:-3px;flex:none;box-shadow:0 1px 4px rgba(0,0,0,.25)}",
    ):
        if css_old in html:
            html = html.replace(css_old, css_new)
            break
    if css_new not in html:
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
    # public sources remain for the standalone file.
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

    # Country-code extraction from config remarks: the bundle only
    # matched a leading uppercase "NL " - remarks starting with a
    # flag emoji, brackets, or lowercase lost their country (and
    # flag) entirely, and "UK" had no flag file. Patch K0 to decode
    # regional-indicator emoji, accept [NL]/(NL)/nl, and map UK->GB.
    k0_old = 'function K0(r){return r.trim().match(/^([A-Z]{2})\\b/)?.[1]??""}'
    k0_new = (
        'function K0(r){let t=r.trim();'
        'let e=[...t].slice(0,2);'
        'if(e.length===2&&e.every(c=>c.codePointAt(0)>=0x1F1E6&&c.codePointAt(0)<=0x1F1FF))'
        'return e.map(c=>String.fromCharCode(c.codePointAt(0)-0x1F1E6+65)).join("");'
        'let m=t.match(/^[\\[(]?([A-Za-z]{2})\\b/);'
        'if(!m)return"";let c=m[1].toUpperCase();return c==="UK"?"GB":c}'
    )
    if k0_old in html:
        html = html.replace(k0_old, k0_new)
    elif k0_new not in html:
        sys.exit("K0 country extractor not found; bundle changed shape")

    if "__AETHER_FLAGS" in html or "data:image/svg+xml" in html:
        sys.exit("inline flags still present after conversion; refusing")

    with open(HTML, "w", encoding="utf-8") as f:
        f.write(html)
    print(
        f"dashboard html: {len(html.encode())} bytes, flags lazy "
        "(flags/<cc>.svg on demand), no inline flag data, no Google Fonts"
    )


if __name__ == "__main__":
    main()
