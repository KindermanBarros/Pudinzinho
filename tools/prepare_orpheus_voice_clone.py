#!/usr/bin/env python3
"""Encode a clean 10-25s WAV recording into baked-in Orpheus SNAC zero-shot prompt JSON."""
import argparse
import json
from pathlib import Path
import numpy as np
import torch
from snac import SNAC
import wave

def load_wav_24k_mono(path: Path) -> torch.Tensor:
    with wave.open(str(path), "rb") as wf:
        sr = wf.getframerate()
        ch = wf.getnchannels()
        frames = wf.readframes(wf.getnframes())
    pcm = np.frombuffer(frames, dtype=np.int16).astype(np.float32) / 32768.0
    if ch > 1:
        pcm = pcm.reshape(-1, ch).mean(axis=1)
    if sr != 24000:
        raise SystemExit(f"Expected 24000 Hz WAV, got {sr} Hz")
    return torch.from_numpy(pcm).unsqueeze(0).unsqueeze(0)

def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--wav", required=True, type=Path)
    ap.add_argument("--transcript", required=True)
    ap.add_argument("--lang", choices=["pt-br", "en-us"], required=True)
    ap.add_argument("--out", required=True, type=Path)
    args = ap.parse_args()

    model = SNAC.from_pretrained("hubertsiuzdak/snac_24khz").eval()
    audio = load_wav_24k_mono(args.wav)
    with torch.inference_mode():
        codes = model.encode(audio)
    c0, c1, c2 = [c.squeeze(0).tolist() for c in codes]
    tags = []
    for f in range(len(c0)):
        frame = [c0[f], c1[2*f], c2[4*f], c2[4*f+1], c1[2*f+1], c2[4*f+2], c2[4*f+3]]
        for slot, code in enumerate(frame):
            tags.append(f"<custom_token_{10 + slot * 4096 + int(code)}>")
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps({
        "language": args.lang,
        "speaker": "kinderman",
        "transcript": args.transcript.strip(),
        "audioTokens": "".join(tags),
    }, indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"Wrote {len(c0)} SNAC super-frames to {args.out}")

if __name__ == "__main__":
    main()
