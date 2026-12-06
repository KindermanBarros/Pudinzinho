#!/usr/bin/env python3
"""Require actual PNG captures, independently of the HTML test report artifact."""
from pathlib import Path

root = Path("app/build/outputs/connected_android_test_additional_output")
captures = list(root.rglob("*.png"))
required = {"welcome-light.png", "welcome-dark.png", "memories.png",
            "floating-default.png", "floating-expanded.png", "floating-bubble.png", "floating-light.png",
            "navigation-icons.png", "player-collapsed-controls.png", "floating-full-follow.png",
            "mini-player-glass.png", "player-album-warm.png", "player-album-cool.png"}
missing = required - {path.name for path in captures}
if missing:
    raise SystemExit("Missing screenshot exports: " + ", ".join(sorted(missing)))
for path in captures:
    if path.read_bytes()[:8] != b"\x89PNG\r\n\x1a\n":
        raise SystemExit(f"Invalid PNG capture: {path}")
print(f"Verified {len(captures)} PNG screenshots exported by AGP.")
