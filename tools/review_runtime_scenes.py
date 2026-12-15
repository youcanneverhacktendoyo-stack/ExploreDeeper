import argparse
import json
import subprocess
import time
from pathlib import Path


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--device', default='emulator-5554')
    parser.add_argument('--out', default='.scratch/runtime/final-scene-review')
    arguments = parser.parse_args()
    output = Path(arguments.out)
    output.mkdir(parents=True, exist_ok=True)
    adb = str(Path.home() / 'Library/PICO/sdk/6.1/emulator/system-images/platform-tools/adb')

    def broadcast(extras):
        parts = [adb, '-s', arguments.device, 'shell', 'am', 'broadcast', '-a',
                 'com.picoxr.exploredeeper.DEBUG_INPUT', '-p', 'com.picoxr.exploredeeper']
        for name, value in extras.items():
            parts += ['--ef' if isinstance(value, float) else '--ei' if isinstance(value, int) else '--es', name, str(value)]
        subprocess.run(parts, check=True, capture_output=True, timeout=20)
        result = subprocess.run([adb, '-s', arguments.device, 'logcat', '-d', '-v', 'raw',
                                 '-s', 'ExplorePlaytest:I', '*:S'], check=True, capture_output=True, text=True, timeout=20)
        return json.loads([line for line in result.stdout.splitlines() if line.startswith('{')][-1])

    report = {'mode': 'debug-only staged visual inspection, not gameplay completion', 'views': []}
    before = broadcast({'sceneDepth': -1.0, 'sceneCountdown': 0, 'camera': 'FIRST_PERSON'})
    try:
        for depth in (30, 120, 200, 300, 400, 500, 600, 690):
            broadcast({'sceneDepth': float(depth), 'sceneCountdown': 0})
            for attempt in range(25):
                time.sleep(.7)
                state = broadcast({})
                if abs(state.get('renderedDepth', -1000) - depth) < .01:
                    break
            else:
                raise RuntimeError(f'ECS did not apply the staged depth {depth}')
            time.sleep(3)
            destination = output / f'depth-{depth:03d}.png'
            subprocess.run(['pico-cli', 'capture', 'screenshot', '--device', arguments.device,
                            '--out', str(destination)], check=True, stdout=subprocess.DEVNULL, timeout=20)
            report['views'].append({'depth': depth, 'capture': str(destination), 'controllerState': state})
            print(f'staged depth {depth}: {destination}', flush=True)
        for digit in (3, 2, 1):
            state = broadcast({'sceneDepth': -1.0, 'sceneCountdown': digit, 'camera': 'THIRD_PERSON'})
            time.sleep(7)
            destination = output / f'countdown-pose-{digit}.png'
            subprocess.run(['pico-cli', 'capture', 'screenshot', '--device', arguments.device,
                            '--out', str(destination)], check=True, stdout=subprocess.DEVNULL, timeout=20)
            report['views'].append({'countdownPose': digit, 'capture': str(destination), 'controllerState': state})
            print(f'staged countdown pose {digit}: {destination}', flush=True)
    finally:
        after = broadcast({'sceneDepth': -1.0, 'sceneCountdown': 0})
        assert before['score'] == after['score'] and before['landings'] == after['landings'], 'Preview must never bank score'
        report['before'], report['after'] = before, after
        (output / 'review-evidence.json').write_text(json.dumps(report, indent=2))


if __name__ == '__main__':
    main()
