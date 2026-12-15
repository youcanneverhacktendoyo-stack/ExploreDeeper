"""Synthesize the looping Christmas grotto ambience.

A music-box arrangement of the public-domain traditional tune "Jingle Bells"
with soft sleigh bells and a warm pad.  Deterministic, 48 kHz mono 16-bit,
with near-silent loop boundaries so the existing content validator accepts it.
"""

import math
import random
import struct
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / 'app/src/main/assets/audio/christmas_grotto.wav'
RATE = 48000
DURATION = 16.0

# Scale degrees for the chorus of Jingle Bells in C major, in hertz.
E5, D5, C5, G4, F4, E4, C4, A4 = 659.26, 587.33, 523.25, 392.00, 349.23, 329.63, 261.63, 440.0
MELODY = [
    (0.00, E5, .38), (0.42, E5, .22), (0.66, E5, .50),
    (1.22, E5, .22), (1.46, E5, .22), (1.70, E5, .48),
    (2.24, E5, .26), (2.52, G4, .26), (2.80, C5, .26), (3.08, D5, .26), (3.36, E5, .72),
    (4.20, F4, .26), (4.48, F4, .26), (4.76, F4, .26), (5.04, F4, .26),
    (5.32, F4, .26), (5.60, E5, .26), (5.88, E5, .26), (6.16, E5, .26),
    (6.44, E5, .22), (6.66, D5, .22), (6.88, D5, .22), (7.10, E5, .22), (7.32, D5, .44), (7.82, G4, .46),
    (8.40, E5, .38), (8.82, E5, .22), (9.06, E5, .50),
    (9.62, E5, .22), (9.86, E5, .22), (10.10, E5, .48),
    (10.64, E5, .26), (10.92, G4, .26), (11.20, C5, .26), (11.48, D5, .26), (11.76, E5, .72),
    (12.60, F4, .26), (12.88, F4, .26), (13.16, F4, .26), (13.44, F4, .26),
    (13.72, F4, .26), (14.00, E5, .26), (14.28, E5, .26), (14.56, E5, .26),
    (14.84, D5, .22), (15.06, D5, .22), (15.28, E5, .22), (15.50, D5, .22), (15.72, G4, .22),
]

PAD = [(0.0, C4, 3.8), (3.8, F4, 3.8), (7.6, G4, 3.8), (11.4, C4, 4.6)]


def envelope(t, start, duration, attack=0.012, release=0.65):
    local = t - start
    if local < 0 or local > duration:
        return 0.0
    if local < attack:
        value = local / attack
    else:
        value = 1.0
    return value * max(0.0, 1.0 - local / (duration * release))


def note(t, start, frequency, duration, gain=.10, harmonic=.28):
    local = t - start
    if local < 0 or local > duration:
        return 0.0
    shape = (1.0 - harmonic) * math.sin(math.tau * frequency * local)
    shape += harmonic * math.sin(math.tau * frequency * 2.01 * local) * 0.55
    shape += harmonic * 0.35 * math.sin(math.tau * frequency * 3.98 * local)
    return shape * envelope(t, start, duration) * gain


def main():
    rng = random.Random(20261225)
    samples = []
    for index in range(int(RATE * DURATION)):
        t = index / RATE
        value = 0.0
        for start, frequency, duration in MELODY:
            value += note(t, start, frequency, duration * 1.8, .115, .30)
        for start, frequency, duration in PAD:
            value += note(t, start, frequency, duration, .030, .05)
        # Sleigh bells: short, bright noise bursts on the eighth-note grid.
        beat = 0.42
        position = t % beat
        if position < 0.055:
            burst = position / 0.055
            value += (rng.random() * 2 - 1) * 0.055 * (1 - burst) ** 2
        # Soft room tone keeps the loop from feeling gated.
        value += math.sin(math.tau * 65.4 * t) * 0.006
        loop_fade = min(1.0, t / 0.08, (DURATION - t) / 0.15)
        samples.append(max(-0.98, min(0.98, value)) * max(0.0, loop_fade))

    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(OUTPUT), 'wb') as audio:
        audio.setnchannels(1)
        audio.setsampwidth(2)
        audio.setframerate(RATE)
        audio.writeframes(b''.join(struct.pack('<h', int(sample * 32767)) for sample in samples))
    print(f'PASS: {OUTPUT.name} {DURATION:.2f}s {OUTPUT.stat().st_size} bytes')


if __name__ == '__main__':
    main()
