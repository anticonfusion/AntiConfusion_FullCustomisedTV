import contextlib
import hashlib
import io
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import cinema


class InstallerTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.directory = Path(folder.name)
        self.stock = 'org.example.launcher/.Main'
        self.active = self.stock
        self.history = []

    def mock_adb(self, *args):
        self.history.append(args)
        if args[0] == 'devices':
            return 'List of devices attached\nfixture\tdevice'
        self.assertEqual(args[:2], ('-s','fixture'))
        if args[2] == 'install':
            return 'Success'
        words = args[3:]
        if words[0] == 'getprop':
            return '31' if words[1].endswith('sdk') else 'fixture'
        if words[:2] == ('pm','list'):
            return 'feature:android.software.leanback'
        if words[:2] == ('am','get-current-user'):
            return '0'
        if words[:3] == ('cmd','package','resolve-activity'):
            return self.active
        if words[:3] == ('cmd','package','query-activities'):
            return self.stock
        if words[:3] == ('cmd','package','set-home-activity'):
            self.active = words[-1]
            return 'Success'
        if words[:2] == ('am','start'):
            return 'Status: ok'
        self.fail(words)

    def execute(self, action):
        with patch.object(cinema,'run',self.mock_adb), patch('sys.argv',['cinema.py',action]), \
             patch.object(Path,'home',return_value=self.directory), \
             patch.object(cinema,'checked_apk',return_value=Path('Cinema-Home.apk')), \
             contextlib.redirect_stdout(io.StringIO()):
            cinema.main()

    def test_install_is_an_in_place_trial(self):
        self.execute('install')
        self.assertEqual(self.active,self.stock)
        self.assertTrue(any('install' in a and '-r' in a for a in self.history))
        self.assertFalse(any({'uninstall','disable-user','grant','set-home-activity'} & set(a) for a in self.history))

    def test_restore_validates_saved_launcher(self):
        self.execute('install')
        self.active=cinema.PACKAGE+'/.MainActivity'
        self.execute('restore')
        self.assertEqual(self.active,self.stock)

    def test_restore_cannot_switch_between_two_other_launchers(self):
        self.execute('install')
        self.active='other.home/.Main'
        self.execute('restore')
        self.assertEqual(self.active,'other.home/.Main')

    def test_unavailable_previous_launcher_opens_system_picker(self):
        self.execute('install')
        self.stock='org.replacement/.Main'
        self.active=cinema.PACKAGE+'/.MainActivity'
        self.execute('restore')
        self.assertTrue(any('android.settings.HOME_SETTINGS' in a for a in self.history))
        self.assertFalse(any('set-home-activity' in a for a in self.history))

    def test_target_selection(self):
        with patch.object(cinema,'run',return_value='abc device\nxyz device\na unauthorized'):
            self.assertRaises(RuntimeError,cinema.select,None)
            self.assertRaises(RuntimeError,cinema.select,'a')
            self.assertEqual(cinema.select('xyz'),'xyz')

    def test_apk_checksum(self):
        apk=self.directory/cinema.APK
        apk.write_bytes(b'sample')
        (self.directory/(cinema.APK+'.sha256')).write_text(
            hashlib.sha256(b'sample').hexdigest()+'  '+cinema.APK)
        self.assertEqual(apk,cinema.checked_apk(self.directory))
        apk.write_bytes(b'changed')
        self.assertRaises(RuntimeError,cinema.checked_apk,self.directory)
