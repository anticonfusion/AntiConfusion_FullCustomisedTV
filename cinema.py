#!/usr/bin/env python3
"""Local Cinema Home installer. Never disables another package or grants permissions."""
import argparse
import hashlib
from pathlib import Path
import re
import subprocess
import sys

PACKAGE = 'com.anticonfusion.cinemahome'
APK = 'Cinema-Home.apk'
COMPONENT = re.compile(r'[a-zA-Z][a-zA-Z0-9_.]+/[a-zA-Z0-9_.$]+')
HOME = ('-a', 'android.intent.action.MAIN', '-c', 'android.intent.category.HOME')


def run(*args):
    result = subprocess.run(['adb', *args], text=True, capture_output=True, timeout=120)
    if result.returncode:
        raise RuntimeError((result.stderr or result.stdout).strip() or 'ADB command failed.')
    return result.stdout.strip()


def select(serial):
    connected = [cols[0] for cols in (line.split() for line in run('devices').splitlines())
                 if len(cols) >= 2 and cols[1] == 'device']
    if serial and serial in connected:
        return serial
    if not serial and len(connected) == 1:
        return connected[0]
    raise RuntimeError('Connect one authorized TV, or pass --serial with its exact adb devices entry.')


def checked_apk(folder):
    apk = folder / APK
    record = (folder / (APK + '.sha256')).read_text(encoding='ascii').strip().split()
    if (len(record) != 2 or record[1] != APK
            or hashlib.sha256(apk.read_bytes()).hexdigest() != record[0]):
        raise RuntimeError('The APK and its release checksum do not match. Stopping.')
    return apk


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['check', 'install', 'choose-home', 'restore'])
    parser.add_argument('--serial', help='exact adb devices identifier')
    args = parser.parse_args()
    serial = select(args.serial)

    def adb(*words):
        return run('-s', serial, *words)

    def shell(*words):
        return adb('shell', *words)

    sdk = shell('getprop', 'ro.build.version.sdk')
    if not sdk.isdecimal() or int(sdk) < 26:
        raise RuntimeError('This build requires Android 8 or later.')
    features = set(shell('pm', 'list', 'features').splitlines())
    if not features.intersection({'feature:android.software.leanback', 'feature:android.hardware.type.television'}):
        raise RuntimeError('This device does not advertise Android TV features.')
    user = shell('am', 'get-current-user')
    if not user.isdecimal():
        raise RuntimeError('Could not determine the active TV profile.')
    identity = shell('getprop', 'ro.serialno')
    if not identity or identity.lower() == 'unknown':
        identity = serial
    fingerprint = hashlib.sha256((identity+'|'+user).encode()).hexdigest()
    state = Path.home() / '.cinema-home' / (fingerprint+'.home')

    def resolve():
        result = shell('cmd', 'package', 'resolve-activity', '--brief', '--user', user, *HOME)
        current = result.splitlines()[-1] if result else ''
        if not COMPONENT.fullmatch(current) or current.startswith('android/'):
            return ''
        return current

    def picker():
        print('Select your preferred launcher in the system Home chooser.')
        report = shell('am', 'start', '--user', user, '-a', 'android.settings.HOME_SETTINGS')
        if 'Error' in report or 'unable to resolve' in report:
            raise RuntimeError('Home selection is unavailable. Use TV settings. Keep the stock launcher enabled.')

    current = resolve()
    print('Android API', sdk, '·', shell('getprop', 'ro.product.model'),
          '· current Home', current or 'no default')
    ours = current.startswith(PACKAGE+'/')
    if args.action == 'check':
        return
    if args.action == 'restore':
        if current and not ours:
            print('Another launcher is already Home. No changes made.')
            return
        saved = state.read_text(encoding='utf-8').strip() if state.is_file() else ''
        if (not COMPONENT.fullmatch(saved) or saved.startswith((PACKAGE+'/', 'android/'))
                or '$' in saved or not ours):
            picker()
            return
        candidates = shell('cmd', 'package', 'query-activities', '--brief', '--components',
                           '--user', user, *HOME).splitlines()
        if saved not in candidates:
            picker()
            return
        shell('cmd', 'package', 'set-home-activity', '--user', user, saved)
        if resolve() != saved:
            picker()
            return
        shell('am', 'start', '--user', user, *HOME)
        print('Previous Home restored. Cinema Home and its data are still installed.')
        return
    if args.action == 'install':
        path = checked_apk(Path(__file__).resolve().parent)
        if current and not ours:
            state.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
            state.write_text(current, encoding='utf-8')
        report = adb('install', '--user', user, '-r', str(path))
        if 'Success' not in report:
            raise RuntimeError(report or 'Installation failed.')
        launched = shell('am', 'start', '--user', user, '-W', '-n', PACKAGE+'/.MainActivity')
        if 'Status: ok' not in launched:
            raise RuntimeError('Installed, but the TV did not confirm launch. Open Cinema Home from Apps.')
        print('Cinema Home opened. Test the remote and media before changing the default Home.')
        return
    if not shell('pm', 'path', '--user', user, PACKAGE).startswith('package:'):
        raise RuntimeError('Install and test Cinema Home first.')
    if current and not ours:
        state.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
        state.write_text(current, encoding='utf-8')
    picker()


if __name__ == '__main__':
    try:
        main()
    except (RuntimeError, OSError, subprocess.TimeoutExpired) as error:
        sys.exit(str(error))
