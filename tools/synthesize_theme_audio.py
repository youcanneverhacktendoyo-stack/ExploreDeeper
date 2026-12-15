#!/usr/bin/env python3
"""Synthesize theme-specific ambient loop WAVs for ExploreDeeper.

Stdlib-only, 16-bit / 44.1 kHz / mono, matching the other audio assets.
Outputs:
  app/src/main/assets/audio/frost_wind.wav   (FROZEN_PERMAFROST 80-160 m)
  app/src/main/assets/audio/lava_bubble.wav  (LAVA_RIFT 250-360 m)
  app/src/main/assets/audio/rune_hum.wav     (ANCIENT_RUINS 460-560 m)
"""
import math
import os
import random
import struct
import wave

SR = 44100
DURATION = 8.0
N = int(SR * DURATION)
FADE = int(SR * 0.04)  # 40 ms edge fade avoids clicks at the loop seam

OUT_DIR = os.path.normpath(os.path.join(
    os.path.dirname(__file__), "..", "app", "src", "main", "assets", "audio"))


def write_wav(name, samples):
    for i in range(FADE):
        gate = i / FADE
        samples[i] *= gate
        samples[-1 - i] *= gate
    peak = max(1e-9, max(abs(s) for s in samples))
    scale = 0.82 / peak
    path = os.path.join(OUT_DIR, name)
    with wave.open(path, "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(SR)
        frames = bytearray()
        for sample in samples:
            clamped = max(-1.0, min(1.0, sample * scale))
            frames += struct.pack("<h", int(clamped * 32767))
        wav.writeframes(bytes(frames))
    print("wrote", path)


def frost_wind():
    """Cold gusting wind: low-passed noise with slow gust LFO + faint whistle."""
    rng = random.Random(20261118)
    out = [0.0] * N
    low = 0.0
    for n in range(N):
        t = n / SR
        white = rng.uniform(-1.0, 1.0)
        cutoff = 0.05 + 0.035 * (0.5 + 0.5 * math.sin(2 * math.pi * 0.09 * t + 1.3))
        low += cutoff * (white - low)
        gust = 0.55 + 0.45 * math.sin(2 * math.pi * 0.07 * t) ** 2
        vibrato = 620.0 + 18.0 * math.sin(2 * math.pi * 0.11 * t)
        whistle = 0.05 * math.sin(2 * math.pi * vibrato * t)
        out[n] = low * gust * 0.9 + whistle * gust
    return out


def lava_bubble():
    """Subterranean rumble bed plus random downward-gliding bubble pops."""
    rng = random.Random(20261119)
    out = [0.0] * N
    low = 0.0
    for n in range(N):
        white = rng.uniform(-1.0, 1.0)
        low += 0.02 * (white - low)
        out[n] = low * 0.5
    cursor = 0.4
    while cursor < DURATION - 0.3:
        start = int(cursor * SR)
        dur = rng.uniform(0.07, 0.16)
        f0 = rng.uniform(240.0, 420.0)
        f1 = rng.uniform(60.0, 110.0)
        amp = rng.uniform(0.5, 0.9)
        steps = int(dur * SR)
        phase = 0.0
        for k in range(steps):
            p = k / steps
            freq = f0 * (f1 / f0) ** p
            phase += 2 * math.pi * freq / SR
            env = math.sin(math.pi * p) ** 2 * amp
            idx = start + k
            if idx < N:
                out[idx] += math.sin(phase) * env
        cursor += rng.uniform(0.25, 0.85)
    return out


def rune_hum():
    """Mystical drone: detuned root + fifth, slow tremolo, soft high shimmer."""
    out = [0.0] * N
    for n in range(N):
        t = n / SR
        tremolo = 0.75 + 0.25 * math.sin(2 * math.pi * 0.13 * t)
        root = math.sin(2 * math.pi * 110.0 * t) + 0.6 * math.sin(2 * math.pi * 110.4 * t)
        fifth = 0.55 * (math.sin(2 * math.pi * 164.8 * t) + 0.5 * math.sin(2 * math.pi * 165.3 * t))
        shimmer_env = 0.5 + 0.5 * math.sin(2 * math.pi * 0.07 * t + 2.0)
        shimmer = 0.12 * math.sin(2 * math.pi * 329.6 * t) * shimmer_env
        out[n] = (root * 0.5 + fifth * 0.35 + shimmer) * tremolo * 0.7
    return out


if __name__ == "__main__":
    write_wav("frost_wind.wav", frost_wind())
    write_wav("lava_bubble.wav", lava_bubble())
    write_wav("rune_hum.wav", rune_hum())
