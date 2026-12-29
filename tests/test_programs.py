"""The parts of the App center's scripts that work without the layers they start: python3 -m pytest tests/test_programs.py"""
import importlib.machinery
import importlib.util
import plistlib
import struct
import subprocess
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
    (struct.pack('<4I', 0xFEEDFACE, 7, 3, 2), False), (b'#!/bin/sh\n', True), (b'', None),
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


def a_program(length=200):
    """The smallest one that has a part: what is in the file from 0 on, LENGTH bytes."""
    part = struct.pack('<2I16s4Q4I', 0x19, 72, b'__TEXT', 0, 4096, 0, length, 7, 5, 0, 0)
    return (struct.pack('<8I', 0xFEEDFACF, INTEL, 3, 2, 1, len(part), 0, 0) + part).ljust(length, b'\0')


def test_a_program_that_is_cut_off_is_not_installed(tmp_path):
    whole = a_program()
    both = struct.pack('>2I', 0xCAFEBABE, 2) + struct.pack('>5I', INTEL, 3, 4096, 200, 12) + struct.pack('>5I', ARM, 0, 8192, 200, 12)
    both = both.ljust(4096, b'\0') + whole.ljust(4096, b'\0') + a_program()
    for number, (data, answer) in enumerate([(whole, True), (whole[:-1], None), (whole[:8], None), (b'', None), (b'#!/bin/sh\n', True),
                                             (both, True), (both[:-1], None), (both[:5000], None), (b'x', None),
                                             (b'Just a text\n', None), (b'#! /usr/bin/env perl\n', True), (b'#!\n', None), (b'\xfe\xed\xfa\xce' + bytes(60), False)]):
        assert mac.is_for_here(an_app(tmp_path, f'{number}.app', data)) is answer, number


def test_whether_a_program_that_was_opened_is_there(monkeypatch):
    class Started:
        def __init__(self, *states): self.states = list(states)
        def poll(self): return self.states.pop(0) if len(self.states) > 1 else self.states[0]
    monkeypatch.setattr(mac.time, 'sleep', lambda _: None)
    is_open = []
    monkeypatch.setattr(mac, 'open_ones_of', lambda app: is_open.pop(0) if len(is_open) > 1 else is_open[0])
    for ones, started, answer in (([[7]], Started(None), True), ([[]], Started(None), None), ([[]], Started(1), False),
                                  ([[], [], [7], []], Started(None, None, 0), False), ([[], [7], [], [], [8]], Started(None, 0), True)):
        is_open[:] = ones
        assert mac.stays_open('A.app', started) is answer


def test_a_package_beside_a_program_for_another_processor(tmp_path, monkeypatch):
    """Setup.pkg goes in whatever helps it is made for; a program that is not for this one says so."""
    said, packages = [], []
    monkeypatch.setattr(mac, 'PLACE', tmp_path)
    monkeypatch.setattr(mac, 'installed', lambda: {})
    monkeypatch.setattr(mac, 'menu', lambda: None)
    monkeypatch.setattr(mac, 'tell', lambda title, text: said.append(text))
    monkeypatch.setattr(mac, 'install_package', lambda file: packages.append(file.name) or True)
    monkeypatch.setattr(mac.subprocess, 'run', lambda *a, **k: subprocess.CompletedProcess(a, 0, '', ''))
    arm = struct.pack('<8I', 0xFEEDFACF, ARM, 0, 2, 0, 0, 0, 0)
    for helper, answer in (('Uninstall It.app', 0), ('It.app', 1)):
        said.clear(), packages.clear()
        inside = tmp_path / helper
        inside.mkdir()
        (inside / 'Setup.pkg').touch()
        monkeypatch.setattr(mac, 'look_through', lambda work, inside=inside, helper=helper: ([an_app(inside, helper, arm)], [inside / 'Setup.pkg']))
        assert mac.open_file(tmp_path / 'It.dmg') == answer
        assert packages == ['Setup.pkg'] and (said[-1] == mac.NOT_FOR_HERE) == bool(answer)
