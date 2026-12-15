import argparse
import json
import subprocess
import time
import uuid
from pathlib import Path
from runtime_preflight import inspect_runtime


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--device', default='emulator-5554')
    parser.add_argument('--depths', type=float, nargs='+', default=[30, 79, 86, 120, 164, 200, 300, 400, 500, 600, 690])
    parser.add_argument('--angles', type=float, nargs='+', default=[0, 90, 180, 270])
    parser.add_argument('--out', default='.scratch/runtime/continuous-wall-review')
    arguments = parser.parse_args()
    output = Path(arguments.out)
    output.mkdir(parents=True, exist_ok=True)
    adb = str(Path.home() / 'Library/PICO/sdk/6.1/emulator/system-images/platform-tools/adb')
    preflight = inspect_runtime(arguments.device, adb)
    (output / 'preflight.json').write_text(json.dumps(preflight, indent=2))
    if not preflight['ready']:
        raise RuntimeError(f'Runtime preflight failed; inspect {output / "preflight.json"}')

    def command(parts):
        return subprocess.run([adb, '-s', arguments.device, *parts], check=True, capture_output=True, text=True, timeout=25).stdout

    def broadcast(extras):
        identifier = uuid.uuid4().hex
        parts = ['shell', 'am', 'broadcast', '-a', 'com.picoxr.exploredeeper.DEBUG_INPUT', '-p', 'com.picoxr.exploredeeper']
        for name, value in {**extras, 'requestId': identifier}.items():
            flag = '--ez' if isinstance(value, bool) else '--ef' if isinstance(value, float) else '--ei' if isinstance(value, int) else '--es'
            parts.extend([flag, name, str(value).lower() if isinstance(value, bool) else str(value)])
        command(parts)
        for attempt in range(25):
            logs = command(['logcat', '-d', '-t', '100', '-v', 'raw', '-s', 'ExplorePlaytest:I', '*:S'])
            for line in reversed(logs.splitlines()):
                if line.startswith('{'):
                    state = json.loads(line)
                    if state.get('requestId') == identifier:
                        return state
            time.sleep(.2)
        raise RuntimeError('No fresh telemetry; the scene is not ready for visual acceptance')

    records = []
    baseline = broadcast({'camera': 'THIRD_PERSON', 'freezeRun': True, 'sceneCountdown': 0})
    try:
        for depth in arguments.depths:
            for angle in arguments.angles:
                requested = broadcast({'sceneDepth': float(depth), 'sceneYaw': float(angle)})
                starting_frame = requested.get('completedVisualFrame', 0)
                for attempt in range(25):
                    time.sleep(.3)
                    state = broadcast({})
                    if (abs(state.get('completedVisualDepth', -1000) - depth) < .01
                            and abs(state.get('completedVisualYaw', -1000) - angle) < .01
                            and state.get('completedVisualFrame', 0) > starting_frame
                            and 0 <= state.get('visualFrameAgeMillis', -1) < 2000):
                        break
                else:
                    raise RuntimeError(f'Scene depth {depth} was not consumed by ECS')
                time.sleep(3)
                destination = output / f'depth-{depth:g}-yaw-{angle:g}.png'
                subprocess.run(['pico-cli', 'capture', 'screenshot', '--device', arguments.device,
                                '--out', str(destination)], check=True, capture_output=True, text=True, timeout=25)
                after_capture = broadcast({})
                assert after_capture['depth'] == baseline['depth'] and after_capture['score'] == baseline['score']
                assert after_capture.get('completedVisualFrame', 0) > state['completedVisualFrame']
                assert abs(after_capture.get('completedVisualDepth', -1000) - depth) < .01
                assert abs(after_capture.get('completedVisualYaw', -1000) - angle) < .01
                records.append({'image': str(destination), 'stagedVisualPreview': True, 'depth': depth,
                                'yaw': angle, 'telemetry': state, 'afterCapture': after_capture})
                (output / 'evidence.json').write_text(json.dumps(records, indent=2))
                print(f'Captured staged depth={depth:g} yaw={angle:g}; score unchanged', flush=True)
    finally:
        broadcast({'sceneDepth': -1.0, 'sceneYaw': -1.0, 'sceneCountdown': 0, 'freezeRun': False,
                   'moveX': 0.0, 'moveY': 0.0, 'holdMillis': 0})


if __name__ == '__main__':
    main()
