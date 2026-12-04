#!/usr/bin/env python3
"""Checks that the Compose app and the native macOS app offer the same actions (ADR-0033).

Each public event function `on...` of a ViewModel in feature/*-presentation must be called
from Compose code and from the macOS app (Swift, or TohoopKit in shared-apple). An event that
one platform cannot offer goes into ALLOWED with the reason.

Run it from the repository root: `python3 scripts/check-ui-parity.py`. It exits with 1 when a
feature is missing on one side.
"""

import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent

# Event -> why only one platform calls it.
ALLOWED = {
    "onStartScan": "QR code scan with the camera; Android only (ADR-0015)",
    "onScanned": "QR code scan with the camera; Android only (ADR-0015)",
    "onCancelScan": "QR code scan with the camera; Android only (ADR-0015)",
    "onLocalNetworkDenied": "the local network permission of Android",
    "onSpoken": "voice input through the Android speech recognizer",
    "onRedo": "macOS redoes through TohoopKit's undo watcher in the Edit menu (ADR-0036)",
}

EVENT = re.compile(r"public fun (on[A-Z]\w*)\(")


def text(patterns, skip=()):
    parts = []
    for pattern in patterns:
        for path in ROOT.glob(pattern):
            if "/build/" in str(path) or any(s in str(path) for s in skip):
                continue
            parts.append(path.read_text(encoding="utf-8"))
    return "\n".join(parts)


def main():
    events = {}
    for path in ROOT.glob("feature/*-presentation/src/commonMain/**/*.kt"):
        for name in EVENT.findall(path.read_text(encoding="utf-8")):
            events.setdefault(name, set()).add(path.name)
    compose = text(
        [
            "feature/*/src/*Main/**/*.kt",
            "composeApp/src/*Main/**/*.kt",
            "androidApp/src/**/*.kt",
            "desktopApp/src/**/*.kt",
        ],
        skip=("-presentation/",),
    )
    mac = text(["macosApp/Sources/**/*.swift", "shared-apple/src/**/*.kt"])
    missing = []
    for name in sorted(events):
        word = re.compile(r"\b" + name + r"\b")
        sides = [side for side, code in (("Compose", compose), ("macOS", mac)) if not word.search(code)]
        if sides and name not in ALLOWED:
            missing.append(f"{name} ({', '.join(sorted(events[name]))}): not called in {' or '.join(sides)}")
        if not sides and name in ALLOWED:
            missing.append(f"{name}: both platforms call it now; remove it from ALLOWED")
    if missing:
        print("UI parity check failed. Build the feature on both platforms, or add the event to ALLOWED with the reason:")
        print("\n".join("  " + line for line in missing))
        return 1
    print(f"UI parity check passed: {len(events)} events.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
