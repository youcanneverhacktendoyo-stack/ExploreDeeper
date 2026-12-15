import argparse
import json
import shutil
import subprocess
import time
from datetime import datetime
from pathlib import Path
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[1]
DEFAULT_ADB = str(Path.home() / 'Library/PICO/sdk/6.1/emulator/system-images/platform-tools/adb')


def inspect_runtime(device, adb=DEFAULT_ADB):
    report = {'timestamp': time.time(), 'device': device, 'checks': [], 'ready': True}

    def record(name, passed, detail):
        report['checks'].append({'name': name, 'passed': passed, 'detail': detail})
        report['ready'] = report['ready'] and passed

    free_bytes = shutil.disk_usage(ROOT).free
    record('host_storage', free_bytes >= 2 * 1024 ** 3,
           {'freeBytes': free_bytes, 'minimumBytes': 2 * 1024 ** 3,
            'recommendedFreeBytes': 10 * 1024 ** 3})

    def command(parts, check=True):
        return subprocess.run([adb, '-s', device, *parts], check=check,
                              capture_output=True, text=True, timeout=15).stdout.strip()

    try:
        boot = command(['shell', 'getprop', 'sys.boot_completed'])
        record('boot_completed', boot == '1', boot)
        windows = command(['shell', 'dumpsys', 'window', 'windows'])
        blocked_windows = sorted(set(line.strip() for line in windows.splitlines()
                                     if 'Application Not Responding:' in line))
        record('no_system_anr', not blocked_windows, blocked_windows)
        command(['shell', 'uiautomator', 'dump', '/data/local/tmp/exploredeeper-preflight.xml'])
        hierarchy = ET.fromstring(command(['exec-out', 'cat', '/data/local/tmp/exploredeeper-preflight.xml']))
        notices = [{'text': node.get('text'), 'layerId': node.get('layer-id'), 'bounds': node.get('bounds')}
                   for node in hierarchy.iter('node')
                   if any(label in node.get('text', '').lower() for label in ('没有响应', '无响应', 'not responding'))]
        record('no_spatial_anr_panel', not notices, notices)
        process = command(['shell', 'pidof', 'com.picoxr.exploredeeper'], check=False)
        record('app_process', bool(process), process)
    except (OSError, subprocess.SubprocessError, ET.ParseError) as error:
        record('device_connection', False, str(error))

    diagnostics = Path.home() / 'Library/Logs/DiagnosticReports'
    try:
        recent = []
        for path in diagnostics.glob('MTLCompilerService-*.ips'):
            if time.time() - path.stat().st_mtime >= 600:
                continue
            try:
                with path.open() as stream:
                    header = json.loads(stream.readline())
                timestamp = datetime.fromisoformat(header['timestamp'].replace(' ', 'T', 1).replace(' ', '')).timestamp()
                if 0 <= time.time() - timestamp < 120:
                    recent.append({'path': str(path), 'timestamp': timestamp})
            except (ValueError, KeyError):
                continue
        recent.sort(key=lambda entry: entry['timestamp'], reverse=True)
        record('no_recent_metal_compiler_crash', not recent, recent[:5])
    except OSError as error:
        report['checks'].append({'name': 'metal_diagnostics', 'passed': None, 'detail': str(error)})
    return report


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--device', default='emulator-5554')
    parser.add_argument('--adb', default=DEFAULT_ADB)
    parser.add_argument('--out', default='.scratch/runtime-preflight.json')
    arguments = parser.parse_args()
    report = inspect_runtime(arguments.device, arguments.adb)
    destination = Path(arguments.out)
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(json.dumps(report, indent=2))
    print(json.dumps(report, indent=2))
    raise SystemExit(0 if report['ready'] else 1)


if __name__ == '__main__':
    main()
