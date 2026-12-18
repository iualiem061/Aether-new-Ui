#!/usr/bin/env python3
"""The Instagram release gate (v1.1.1).

The creator's hard rule: the app NEVER builds unless the Instagram id
aliem061 sits in its place. This gate runs as the FIRST build step in
GitHub Actions - if any check below fails, the build refuses to start.

Checks:
  1. Settings About section carries the Instagram row (handle + URL).
  2. The support reminder notification carries the same URL.
  3. No typos: no other instagram id anywhere in the repo source.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
HANDLE = "aliem061"
URL = "https://instagram.com/aliem061"

CHECKS = [
    (
        ROOT / "app/src/main/java/com/aethergui/app/ui/screens/SettingsScreen.kt",
        [f'handle = "{HANDLE}"', f'url = "{URL}"'],
        "About section Instagram row",
    ),
    (
        ROOT / "app/src/main/java/com/aethergui/app/service/SupportNotifier.kt",
        [f'SUPPORT_INSTAGRAM_URL = "{URL}"'],
        "support reminder Instagram URL",
    ),
    (
        ROOT / "app/src/main/java/com/aethergui/app/ui/components/BrandIcons.kt",
        ["InstagramIcon"],
        "Instagram icon (About row renders)",
    ),
]

# The whole repo must never point at a DIFFERENT instagram id.
WRONG_ID = re.compile(r"instagram\.com/(?!aliem061\b)[A-Za-z0-9._]+")


def main() -> int:
    failures = []
    for path, needles, what in CHECKS:
        try:
            text = path.read_text(encoding="utf-8")
        except OSError as e:
            failures.append(f"MISSING FILE: {path.relative_to(ROOT)} ({e})")
            continue
        for needle in needles:
            if needle not in text:
                failures.append(
                    f"NOT IN PLACE: {what} - '{needle}' not found in {path.relative_to(ROOT)}"
                )
    # Any other instagram id anywhere in the repo source is a typo.
    for path in ROOT.rglob("*"):
        if path.suffix.lower() not in {".kt", ".xml", ".md"}:
            continue
        if any(part.startswith(".") for part in path.parts):
            continue
        try:
            text = path.read_text(encoding="utf-8")
        except (OSError, UnicodeDecodeError):
            # A non-UTF-8 or unreadable file cannot carry an instagram URL
            # we control - skip it instead of failing the gate itself.
            continue
        for hit in WRONG_ID.findall(text):
            failures.append(f"WRONG ID: instagram.com/{hit} in {path.relative_to(ROOT)}")
    if failures:
        print("INSTAGRAM GATE FAILED - the build is REFUSED (aliem061 must sit in its place):")
        for f in failures:
            print("  -", f)
        return 1
    print(f"Instagram gate OK: {HANDLE} is in place ({URL}).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
