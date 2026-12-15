import argparse
import atexit
import json
import math
import subprocess
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from runtime_preflight import inspect_runtime


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--device', default='emulator-5554')
    parser.add_argument('--steps', type=int, default=700)
    parser.add_argument('--window-id', type=int)
    parser.add_argument('--device-capture', action='store_true')
    parser.add_argument('--freeze-skill-capture', action='store_true')
    parser.add_argument('--camera', default='THIRD_PERSON', choices=['FIRST_PERSON', 'THIRD_PERSON'])
    parser.add_argument('--skill', choices=['ROCKET_DIVE', 'LAYER_SKIP', 'GUARDIAN_SHIELD'])
    parser.add_argument('--stop-after-skill', action='store_true')
    parser.add_argument('--verify-death-pose', action='store_true')
    parser.add_argument('--comfort', choices=['standard', 'reduced'])
    parser.add_argument('--continuous', action='store_true')
    parser.add_argument('--max-landings', type=int)
    parser.add_argument('--stall-timeout', type=float, default=30)
    parser.add_argument('--out', default='.scratch/runtime-playtest.jsonl')
    arguments = parser.parse_args()
    if arguments.stall_timeout <= 0 or arguments.steps <= 0:
        parser.error('--stall-timeout and --steps must be positive')
    adb = str(Path.home() / 'Library/PICO/sdk/6.1/emulator/system-images/platform-tools/adb')
    output = Path(arguments.out)
    output.parent.mkdir(parents=True, exist_ok=True)
    preflight = inspect_runtime(arguments.device, adb)
    output.with_suffix('.preflight.json').write_text(json.dumps(preflight, indent=2))
    if not preflight['ready']:
        raise RuntimeError(f'Runtime preflight failed; inspect {output.with_suffix(".preflight.json")}')
    capture_directory = output.parent / output.stem
    if arguments.window_id or arguments.device_capture:
        capture_directory.mkdir(parents=True, exist_ok=True)
    capture_worker = ThreadPoolExecutor(max_workers=1)
    captures = []

    def command(parts):
        return subprocess.run([adb, '-s', arguments.device, *parts], check=True, capture_output=True, text=True, timeout=20).stdout

    def broadcast(extras=None, timeout=8):
        request_id = uuid.uuid4().hex
        parts = ['shell', 'am', 'broadcast', '-a', 'com.picoxr.exploredeeper.DEBUG_INPUT', '-p', 'com.picoxr.exploredeeper']
        for name, value in {**(extras or {}), 'requestId': request_id}.items():
            flag = '--ez' if isinstance(value, bool) else '--ef' if isinstance(value, float) else '--ei' if isinstance(value, int) else '--es'
            parts += [flag, name, str(value).lower() if isinstance(value, bool) else str(value)]
        command(parts)
        deadline = time.monotonic() + timeout
        next_delivery = time.monotonic() + 2
        while time.monotonic() < deadline:
            messages = command(['logcat', '-d', '-t', '100', '-v', 'raw', '-s', 'ExplorePlaytest:I', '*:S'])
            for line in reversed(messages.splitlines()):
                if line.startswith('{'):
                    response = json.loads(line)
                    if response.get('requestId') == request_id:
                        return response
            if time.monotonic() >= next_delivery:
                command(parts)
                next_delivery = time.monotonic() + 2
            time.sleep(.1)
        raise RuntimeError('No fresh in-app telemetry received for this request; ensure the current debug APK is running')

    def cleanup():
        try:
            broadcast({'moveX': 0.0, 'moveY': 0.0, 'holdMillis': 0, 'freezeRun': False,
                       'sceneDepth': -1.0, 'sceneYaw': -1.0, 'sceneCountdown': 0})
        except (RuntimeError, subprocess.SubprocessError) as error:
            print(f'Runtime cleanup could not be confirmed: {error}', flush=True)
        capture_worker.shutdown(wait=True)

    atexit.register(cleanup)

    def take_picture(name):
        requested = time.time()
        if arguments.device_capture:
            subprocess.run(['pico-cli', 'capture', 'screenshot', '--device', arguments.device,
                            '--out', str(capture_directory / f'{name}.png')], check=True,
                           stdout=subprocess.DEVNULL, timeout=20)
        elif arguments.window_id:
            destination = capture_directory / f'{name}.png'
            subprocess.Popen(['caffeinate', '-u', '-t', '2'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            subprocess.run(['screencapture', '-x', '-o', '-l', str(arguments.window_id), str(destination)], check=True, timeout=10)
        return {'name': name, 'requestedWallTime': requested, 'completedWallTime': time.time()}

    def capture(name):
        if arguments.window_id or arguments.device_capture:
            if sum(not future.done() for future in captures) < 2:
                captures.append(capture_worker.submit(take_picture, name))

    state = broadcast({'camera': arguments.camera, 'sceneDepth': -1.0, 'sceneCountdown': 0, 'freezeRun': False,
                       **({'reducedFallSpeed': arguments.comfort == 'reduced'} if arguments.comfort else {}),
                       **({'skill': arguments.skill} if arguments.skill else {})}, timeout=120)
    capture('skinned-ready')
    broadcast({'jump': True, 'holdMillis': 1000})
    time.sleep(0.35)
    for attempt in range(40):
        state = broadcast()
        if state['phase'] != 'READY':
            break
        broadcast({'jump': True, 'holdMillis': 1000})
        time.sleep(.2)
    else:
        raise RuntimeError('Start input was not consumed by ECS within the bounded retry window')
    previous_landings = -1
    previous_damage = -1
    previous_phase = None
    missed_once = False
    missed_until_damage = None
    switched_camera = False
    forced_failure = False
    retry_observed = False
    previous_countdown = None
    previous_pickups = 0
    skill_sent = False
    progress_signature = None
    last_progress = time.monotonic()
    acceptance_reached = False
    with output.open('w') as stream:
        for step in range(arguments.steps):
            state = broadcast()
            stream.write(json.dumps({'step': step, 'wallTime': time.time(), **state}) + '\n')
            stream.flush()
            current_progress = (state['phase'], state['elapsed'], state.get('phaseSeconds'),
                                state['landings'], state['damage'])
            if current_progress != progress_signature:
                progress_signature = current_progress
                last_progress = time.monotonic()
            elif time.monotonic() - last_progress > arguments.stall_timeout:
                raise RuntimeError('Fresh broadcasts are arriving but the game is not advancing; runtime acceptance failed')
            if state['pickups'] > previous_pickups:
                capture(f'pickup-{state["pickups"]:02d}')
            previous_pickups = state['pickups']
            if arguments.max_landings and state['landings'] >= arguments.max_landings:
                capture('target-landings-reached')
                acceptance_reached = True
                break
            if state['phase'] == 'COUNTDOWN':
                digit = max(1, math.ceil(3 - state.get('phaseSeconds', 0) - .0001))
                if digit != previous_countdown:
                    capture(f'countdown-{digit}')
                    previous_countdown = digit
                broadcast({'moveX': 0.0, 'moveY': 0.0, 'holdMillis': 0})
                time.sleep(.05)
                continue
            if state['phase'] == 'ENTERING':
                broadcast({'moveX': 0.0, 'moveY': 0.0, 'holdMillis': 0})
                time.sleep(.05)
                continue
            skill_ready = state.get('goldCoins', 0) >= 6 if arguments.skill == 'GUARDIAN_SHIELD' else state.get('diveEnergy', 0) >= 3
            if arguments.skill and skill_ready and not skill_sent:
                for attempt in range(40):
                    result = broadcast({'ability': True, 'holdMillis': 1000})
                    if result.get('skillsUsed', 0) > state.get('skillsUsed', 0):
                        skill_sent = True
                        break
                    time.sleep(.15)
                if not skill_sent:
                    raise RuntimeError('Skill input was not consumed within the bounded retry window')
                if arguments.freeze_skill_capture and (arguments.device_capture or arguments.window_id):
                    broadcast({'freezeRun': True})
                    try:
                        time.sleep(4)
                        frozen = broadcast()
                        time.sleep(.3)
                        confirmed = broadcast()
                        if not confirmed.get('frozenForReview') or confirmed['elapsed'] != frozen['elapsed']:
                            raise RuntimeError('Skill capture freeze was not applied by the game')
                        if arguments.skill == 'ROCKET_DIVE':
                            for attempt in range(30):
                                if confirmed.get('avatarPlayback', '').startswith('ROCKET_DIVE '):
                                    break
                                time.sleep(.3)
                                confirmed = broadcast()
                            else:
                                raise RuntimeError('Rocket animation was not applied before the visual capture')
                        captures.append(capture_worker.submit(take_picture, 'skill-started-paused'))
                        captures[-1].result()
                        after_capture = broadcast()
                        if after_capture['elapsed'] != confirmed['elapsed']:
                            raise RuntimeError('Game advanced during the paused skill capture')
                        output.with_suffix('.skill-preview.json').write_text(json.dumps(
                            {'beforeCapture': confirmed, 'afterCapture': after_capture}, indent=2))
                    finally:
                        broadcast({'freezeRun': False})
                else:
                    capture('skill-started')
                last_progress = time.monotonic()
                continue
            skill_finished = state.get('guardianSeconds', 0) <= 0 if arguments.skill == 'GUARDIAN_SHIELD' else state.get('diveTarget') is None
            if arguments.stop_after_skill and state.get('skillsUsed', 0) > 0 and skill_finished and state['phase'] in ('LANDING_BUFFER', 'FAILED'):
                capture('skill-landed')
                acceptance_reached = state['phase'] == 'LANDING_BUFFER' and skill_sent
                break
            if state['landings'] != previous_landings or state['damage'] != previous_damage or state['phase'] != previous_phase:
                print(json.dumps(state), flush=True)
                previous_landings, previous_damage, previous_phase = state['landings'], state['damage'], state['phase']
                if state['phase'] == 'LANDING_BUFFER' or state['damage'] > 0:
                    capture(f'run-step-{step:03d}')
            if step in (8, 24, 40, 60):
                capture(f'fall-step-{step:03d}')
            if state['phase'] == 'FAILED':
                if arguments.verify_death_pose:
                    broadcast({'camera': 'THIRD_PERSON', 'moveX': 0.0, 'moveY': 0.0, 'holdMillis': 0})
                    for attempt in range(60):
                        time.sleep(.5)
                        state = broadcast()
                        if state.get('deathPoseHeld'):
                            break
                    else:
                        raise RuntimeError(f'Death animation did not reach its held final pose: {state.get("avatarPlayback")}')
                    captures.append(capture_worker.submit(take_picture, 'death-held-first'))
                    captures[-1].result()
                    time.sleep(3)
                    state = broadcast()
                    if not state.get('deathPoseHeld') or state['phase'] != 'FAILED':
                        raise RuntimeError('The settled death pose did not remain stable')
                    captures.append(capture_worker.submit(take_picture, 'death-held-later'))
                    captures[-1].result()
                    acceptance_reached = True
                    break
                capture('run-failed')
                if state.get('canRetry', False):
                    broadcast({'jump': True, 'holdMillis': 1000})
                    retry_observed = True
                time.sleep(0.1)
                continue
            if retry_observed and state['landings'] >= 2 and not arguments.continuous:
                capture('retry-landed')
                acceptance_reached = True
                break
            if state['landings'] >= 8 and not missed_once and not arguments.skill and not arguments.continuous:
                missed_once = True
                missed_until_damage = state['damage'] + 1
            if missed_until_damage is not None and state['damage'] >= missed_until_damage:
                missed_until_damage = None
            if state['landings'] >= 12 and not switched_camera and not arguments.continuous and not arguments.verify_death_pose:
                broadcast({'camera': 'FIRST_PERSON'})
                switched_camera = True
            if state['landings'] >= 16 and not arguments.continuous:
                forced_failure = True
            if retry_observed:
                forced_failure = False
                missed_until_damage = None
            if missed_until_damage is not None or forced_failure:
                move_x, move_y = 1.0, 1.0
            else:
                gap = max(0, state['y'] - state.get('targetY', state['y']))
                velocity = abs(min(0, state['velocity']))
                gravity = state.get('gravity', 7.5)
                arrival = (math.sqrt(velocity * velocity + 2 * gravity * gap) - velocity) / gravity
                target_x = state.get('targetX', state['x']) + state.get('targetSpeed', 0.0) * min(arrival, 0.5)
                target_z = state.get('targetZ', state['z'])
                world_x, world_z = target_x - state['x'], target_z - state['z']
                forward_x, forward_z = state.get('forwardX', 0.0), state.get('forwardZ', -1.0)
                move_x = max(-1.0, min(1.0, (-forward_z * world_x + forward_x * world_z) * 3.0))
                move_y = max(-1.0, min(1.0, (forward_x * world_x + forward_z * world_z) * 3.0))
                if abs(move_x) < 0.18 and abs(move_y) < 0.18 and not state.get('committed', False):
                    move_x = 0.2
            broadcast({'moveX': move_x, 'moveY': move_y, 'holdMillis': 1000})
            time.sleep(0.04)
    broadcast({'moveX': 0.0, 'moveY': 0.0, 'holdMillis': 0})
    capture_worker.shutdown(wait=True)
    atexit.unregister(cleanup)
    capture_results = [future.result() for future in captures]
    output.with_suffix('.captures.json').write_text(json.dumps(capture_results, indent=2))
    result = {'final': state, 'retryObserved': retry_observed, 'cameraSwitched': switched_camera,
              'acceptanceReached': acceptance_reached, 'skillActivated': skill_sent,
              'scope': 'in-app input-frame gameplay, not physical-controller or hardware visual acceptance'}
    output.with_suffix('.result.json').write_text(json.dumps(result, indent=2))
    print(json.dumps(result), flush=True)
    if not acceptance_reached and not arguments.continuous:
        raise RuntimeError('Requested gameplay acceptance was not reached; exhausting steps or failing a dive is not a pass')


if __name__ == '__main__':
    main()
