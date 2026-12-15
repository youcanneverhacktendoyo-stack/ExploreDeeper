import struct
import subprocess
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def main():
    temporary = ROOT / '.scratch/countdown-voice'
    temporary.mkdir(parents=True, exist_ok=True)
    for digit, word in [(3, '三'), (2, '二'), (1, '一')]:
        source, converted = temporary / f'{digit}.aiff', temporary / f'{digit}.wav'
        subprocess.run(['say', '-v', 'Tingting', '-r', '210', '-o', str(source), word], check=True)
        subprocess.run(['afconvert', '-f', 'WAVE', '-d', 'LEI16@48000', '-c', '1', str(source), str(converted)], check=True)
        with wave.open(str(converted)) as audio:
            count = audio.getnframes()
            samples = list(struct.unpack(f'<{count}h', audio.readframes(count)))
        active = [index for index, sample in enumerate(samples) if abs(sample) > 90]
        samples = samples[max(0, active[0] - 960):min(len(samples), active[-1] + 1920)]
        peak = max(abs(sample) for sample in samples)
        samples = [int(sample / peak * 14000) for sample in samples]
        samples = [0] * 960 + samples + [0] * 1440
        assert len(samples) < 48000, 'Each countdown voice must finish before the next digit'
        output = ROOT / f'app/src/main/assets/audio/countdown_{digit}.wav'
        with wave.open(str(output), 'wb') as audio:
            audio.setnchannels(1)
            audio.setsampwidth(2)
            audio.setframerate(48000)
            audio.writeframes(struct.pack(f'<{len(samples)}h', *samples))
        print(f'{digit}: {len(samples) / 48000:.3f}s -> {output}')


if __name__ == '__main__':
    main()
