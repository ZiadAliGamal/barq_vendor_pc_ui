"""The parts of the App center's scripts that work without the layers they start: python3 -m pytest tests/test_programs.py"""
import importlib.machinery
import importlib.util
import plistlib
import struct
from pathlib import Path

import pytest

ASSETS = Path(__file__).resolve().parents[1] / 'apps/BarqApps/assets'


def load(name):
    loader = importlib.machinery.SourceFileLoader(name.replace('-', '_').removesuffix('.py'), str(ASSETS / name))
    module = importlib.util.module_from_spec(importlib.util.spec_from_loader(loader.name, loader))
    loader.exec_module(module)
    return module


mac, mend = load('barq-mac'), load('barq-mend.py')
INTEL, ARM = 0x1000007, 0x100000C


def thin(processor):
    return struct.pack('<4I', 0xFEEDFACF, processor, 3, 2) + bytes(64)


def fat(*processors):
    return struct.pack('>2I', 0xCAFEBABE, len(processors)) + b''.join(struct.pack('>5I', p, 3, 4096, 100, 12) for p in processors)


@pytest.mark.parametrize('head, runs', [
    (thin(INTEL), True), (thin(ARM), False), (fat(INTEL, ARM), True), (fat(ARM), False), (fat(7, 18), False),
    (struct.pack('<4I', 0xFEEDFACE, 7, 3, 2), False), (b'#!/bin/sh\n', True), (b'', True),
])
def test_a_program_says_which_processor_it_is_for(head, runs):
    assert mac.runs_here(head) is runs


def an_app(folder, name, head, plist=None):
    (folder / name / 'Contents/MacOS').mkdir(parents=True)
    (folder / name / 'Contents/MacOS/its').write_bytes(head)
    (folder / name / 'Contents/Info.plist').write_bytes(plist or plistlib.dumps({'CFBundleExecutable': 'its'}))
    return folder / name


def test_what_is_in_a_disk_image(tmp_path):
    one = an_app(tmp_path / 'a/b/c/d', 'DEMO.APP', thin(INTEL))
    an_app(one / 'Contents/Helpers', 'Inside.app', thin(INTEL))
    (tmp_path / 'More').mkdir()
    (tmp_path / 'More/Setup.PKG').touch()
    apps, packages = mac.look_through(tmp_path)
    assert apps == [one] and packages == [tmp_path / 'More/Setup.PKG']
    assert mac.is_for_here(one) is True
    assert mac.is_for_here(an_app(tmp_path, 'Arm.app', thin(ARM))) is False
    assert mac.is_for_here(an_app(tmp_path, 'Broken.app', thin(INTEL), b'<plist')) is None
    assert mac.is_for_here(tmp_path) is None


def test_the_one_that_opens_after_several_were_installed():
    assert mac.main_of(['Uninstall Two.app', 'Two.app'], 'Two-1.0') == 'Two.app'
    assert mac.main_of(['A.app', 'My Player.app'], 'my_player_3.dmg') == 'My Player.app'
    assert mac.main_of(['Only Helper.app'], 'x') == 'Only Helper.app'


def test_a_loader_of_another_kind_stays_as_it_is():
    for data in (thin(INTEL), fat(ARM), fat(INTEL) + bytes(9000)):
        assert mend.look_everywhere(data) == data
