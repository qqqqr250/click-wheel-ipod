#!/usr/bin/env python3
"""Generate small demo audio tracks for testing the player on an emulator/device.

Creates simple sine-wave WAV files with distinct tones so playback is audible.
Usage: python3 tools/make_demo_music.py <output-dir>
"""
import math
import struct
import sys
import wave
from pathlib import Path

TRACKS = [
    ("Click Wheel Dreams", "Demo Artist", "Demo Album", 440.0),
    ("Silicon Sunset", "Demo Artist", "Demo Album", 523.25),
    ("Scroll Ring Serenade", "Demo Artist", "Demo Album", 659.25),
]


def write_tone(path: Path, freq: float, seconds: float = 20.0, rate: int = 44100) -> None:
    frames = int(rate * seconds)
    amplitude = 12000
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(rate)
        buf = bytearray()
        for i in range(frames):
            # gentle fade in/out so tracks don't click
            t = i / rate
            env = min(1.0, t / 0.5, (seconds - t) / 0.5)
            sample = int(amplitude * env * math.sin(2 * math.pi * freq * t))
            buf += struct.pack("<h", sample)
        w.writeframes(bytes(buf))


def main() -> None:
    out = Path(sys.argv[1] if len(sys.argv) > 1 else "demo-music")
    out.mkdir(parents=True, exist_ok=True)
    for title, artist, album, freq in TRACKS:
        safe = title.replace(" ", "_")
        path = out / f"{safe}.wav"
        write_tone(path, freq)
        print(f"wrote {path}")


if __name__ == "__main__":
    main()
