"""Render the original ExploreDeeper score to a 48 kHz mono PCM loop."""

import math
import sys
import wave
from array import array
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "app/src/main/assets/audio/expedition_below.wav"
RATE = 48000
BAR = 3.6
BARS = ((45, 52, 59), (43, 50, 57), (41, 48, 55), (40, 47, 57),
        (45, 52, 60), (48, 55, 62), (41, 48, 57), (40, 47, 55))
DURATION = BAR * len(BARS)


def hz(midi):
    return 440 * 2 ** ((midi - 69) / 12)


def render():
    samples = array("f", [0.0]) * round(RATE * DURATION)

    def voice(start, length, pitch, gain, bell=False):
        offset = round(start * RATE)
        angular = math.tau * hz(pitch)
        attack, release = (.04, length * .5) if bell else (.78, 1.19)
        for index in range(round(length * RATE)):
            t = index / RATE
            env = min(1.0, t / attack, (length - t) / release)
            env = env * env * (3 - 2 * env)
            phase = angular * t
            if bell:
                tone = (math.sin(phase) + .19 * math.sin(2.005 * phase)
                        + .08 * math.sin(3.01 * phase)) * math.exp(-2.65 * t)
            else:
                tone = math.sin(phase + .07 * math.sin(2.1 * t))
                tone += .12 * math.sin(2.002 * phase)
            samples[(offset + index) % len(samples)] += gain * tone * env

    for i, (root, fifth, top) in enumerate(BARS):
        start = i * BAR
        voice(start - .48, BAR + 1.16, root - 12, .072)
        voice(start - .25, BAR + .72, fifth - 12, .035)
        voice(start + .34, BAR - .15, top - 12, .020)
    for offset, pitch, gain in ((.42, 69, .19), (1.28, 72, .11), (2.16, 76, .14),
                                (4.76, 74, .10), (6.24, 69, .12), (8.07, 67, .14),
                                (10.64, 64, .10), (13.1, 71, .11), (15.16, 72, .18),
                                (15.94, 76, .14), (17.23, 79, .10), (19.34, 74, .14),
                                (22.11, 69, .13), (23.82, 67, .11), (26.08, 64, .11)):
        voice(offset, 2.2, pitch, gain, bell=True)
        voice(offset + .33, 2.2, pitch, gain * .21, bell=True)
        voice(offset + .71, 1.8, pitch, gain * .10, bell=True)

    # Keep the PCM file inaudible at the splice for media players with a loop gap.
    for index in range(round(.075 * RATE)):
        fade = .5 - .5 * math.cos(math.pi * index / (.075 * RATE))
        samples[index] *= fade
        samples[-index - 1] *= fade
    peak = max(map(abs, samples))
    pcm = array("h", (round(sample * (.63 * 32767 / peak)) for sample in samples))
    if sys.byteorder != "little":
        pcm.byteswap()
    with wave.open(str(OUTPUT), "wb") as audio:
        audio.setparams((1, 2, RATE, 0, "NONE", "not compressed"))
        audio.writeframes(pcm.tobytes())
    print(f"{OUTPUT.name}: {DURATION:.1f}s, {RATE} Hz, {OUTPUT.stat().st_size} bytes")


if __name__ == "__main__":
    render()
