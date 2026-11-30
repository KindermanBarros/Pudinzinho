#!/usr/bin/env python3
"""Upload verified Kokoro & Orpheus GGUF packages to Cloudflare R2 via `cf r2`."""
import argparse
import subprocess
from pathlib import Path

def run(cmd: list[str]) -> None:
    print("+", " ".join(cmd))
    subprocess.run(cmd, check=True)

def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--bucket", default="pudinzinho-tts-models")
    ap.add_argument("--dir", required=True, type=Path, help="Local directory with <pkgId>/<file>")
    args = ap.parse_args()

    run(["cf", "r2", "buckets", "create", args.bucket])
    for file in sorted(args.dir.rglob("*.gguf")):
        key = file.relative_to(args.dir).as_posix()
        run(["cf", "r2", "objects", "put", f"{args.bucket}/{key}", "--file", str(file)])
    print("Done publishing GGUF packages to Cloudflare R2.")

if __name__ == "__main__":
    main()
