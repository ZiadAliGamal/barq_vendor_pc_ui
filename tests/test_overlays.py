#!/usr/bin/env python3
"""Host checks of the overlays, against the sources they change. Run in a synced tree:

  cd vendor/barq/ui && python3 -m unittest discover tests

A resource that its target no longer has is dropped at boot without an error, so a rename upstream would quietly
undo a piece of Barq OS' look. These tests turn that into a failure. ANDROID_BUILD_TOP points at the tree (default:
three folders up); a target that is not synced is skipped. scripts/image/overlays.py checks every overlay against the
apps of a finished image, Arabic texts included.
"""
import colorsys
import os
import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

HERE = Path(__file__).resolve().parent
OVERLAYS = HERE.parent / 'overlay'
TOP = Path(os.environ.get('ANDROID_BUILD_TOP') or HERE.parents[3])
ANDROID = '{http://schemas.android.com/apk/res/android}'
TARGET_RES = {
    'android': ['frameworks/base/core/res/res'],
    'com.android.systemui': ['frameworks/base/packages/SystemUI/res', 'frameworks/base/libs/WindowManager/Shell/res'],
    'com.android.launcher3': ['packages/apps/Launcher3/res', 'packages/apps/Launcher3/quickstep/res'],
    'com.android.settings': ['packages/apps/Settings/res'],
}
UPSTREAM = 'vendor/pc/ui/overlay'


def overlays():
    return sorted(p for p in OVERLAYS.iterdir() if (p / 'AndroidManifest.xml').exists())


def overlay_tag(folder):
    return ET.parse(folder / 'AndroidManifest.xml').getroot().find('overlay')


def value_names(res, folders='values'):
    """{(type, name)} declared in res/<folders>*/*.xml."""
    found = set()
    for file in res.glob(f'{folders}/*.xml'):
        for node in ET.parse(file).getroot():
            if 'name' in node.attrib:
                kind = node.get('type') if node.tag == 'item' else node.tag.replace('string-array', 'array')
                found.add((kind.replace('integer-array', 'array'), node.get('name')))
    return found


def file_names(res):
    """{(type, name)} of drawables, colors and other resources that are a file each."""
    return {(folder.name.split('-')[0], file.name.split('.')[0]) for folder in res.iterdir()
            if folder.is_dir() and not folder.name.startswith('values') for file in folder.iterdir()}


class OverlayTest(unittest.TestCase):
    def each_target(self):
        for folder in overlays():
            target = overlay_tag(folder).get(ANDROID + 'targetPackage')
            sources = TARGET_RES.get(target, [])
            dirs = [TOP / d for d in sources if (TOP / d).is_dir()]
            if sources and len(dirs) == len(sources):
                yield folder, target, dirs

    def test_every_resource_exists_in_its_target(self):
        checked = 0
        for folder, target, dirs in self.each_target():
            there = set()
            for res in dirs:
                there |= value_names(res, 'values*') | file_names(res)
            ours = value_names(folder / 'res', 'values*') | file_names(folder / 'res')
            checked += len(ours)
            with self.subTest(overlay=folder.name):
                self.assertEqual(ours - there, set(), f'not in {target}')
        if not checked:
            self.skipTest(f'no target sources under {TOP}')

    def test_night_and_other_variants_are_covered(self):
        """A target's values-night entry can win over our values one, so ours needs the same variant."""
        for folder, target, dirs in self.each_target():
            ours = {q.name: value_names(folder / 'res', q.name) for q in (folder / 'res').glob('values*')}
            for res in dirs:
                for night in res.glob('values-night*'):
                    hidden = (ours.get('values', set()) & value_names(res, night.name)) - ours.get(night.name, set())
                    with self.subTest(overlay=folder.name, variant=night.name):
                        self.assertEqual(hidden, set(), f'{target} has them in {night.name} too')

    def test_ours_win_over_upstreams_overlays(self):
        if not (TOP / UPSTREAM).is_dir():
            self.skipTest('vendor/pc/ui is not synced')
        highest = {}
        for manifest in (TOP / UPSTREAM).glob('*/AndroidManifest.xml'):
            tag = ET.parse(manifest).getroot().find('overlay')
            target, priority = tag.get(ANDROID + 'targetPackage'), int(tag.get(ANDROID + 'priority'))
            highest[target] = max(priority, highest.get(target, 0))
        for folder in overlays():
            tag = overlay_tag(folder)
            with self.subTest(overlay=folder.name):
                self.assertGreater(int(tag.get(ANDROID + 'priority')), highest[tag.get(ANDROID + 'targetPackage')])

    def test_every_overlay_is_installed(self):
        self.assertIn('$(wildcard $(BARQ_UI_DIR)/overlay/*/AndroidManifest.xml)', (HERE.parent / 'barq_ui.mk').read_text())
        for folder in OVERLAYS.iterdir():
            with self.subTest(overlay=folder.name):
                self.assertIn(f'name: "{folder.name}"', (folder / 'Android.bp').read_text())
                manifest = ET.parse(folder / 'AndroidManifest.xml').getroot()
                # Without it PackageManager leaves the overlay out, and says nothing.
                self.assertEqual(manifest.find('application').get(ANDROID + 'hasCode'), 'false')
                self.assertEqual(manifest.find('overlay').get(ANDROID + 'isStatic'), 'true')

    def test_every_text_has_every_plural_form(self):
        """Arabic has six plural forms; Android falls back to "other", which reads wrong for 2 and for 3 to 10."""
        for file in OVERLAYS.glob('*/res/values-ar/*.xml'):
            for node in ET.parse(file).getroot().iter('plurals'):
                with self.subTest(file=str(file.relative_to(OVERLAYS)), name=node.get('name')):
                    self.assertEqual({i.get('quantity') for i in node}, {'zero', 'one', 'two', 'few', 'many', 'other'})

    def test_every_name_is_ours(self):
        """No text of ours may call the system or an app by the base's names, in any language."""
        for file in OVERLAYS.glob('*/res/values*/*.xml'):
            for node in ET.parse(file).getroot().iter():
                with self.subTest(file=str(file.relative_to(OVERLAYS)), name=node.get('name')):
                    self.assertNotRegex(node.text or '', r'LineageOS|Capiva|\bLineage\b')

    def test_the_system_color_is_a_blue_of_the_brand(self):
        config = (OVERLAYS / 'BarqFrameworkOverlay/res/values/config.xml').read_text()
        style, color = re.search(r'<item>\*\|(\w+)\|(#\w{6})</item>', config).groups()
        # Between the logo's royal blue and sky, and clear of violet: a hue of 200 to 215 degrees.
        r, g, b = (int(color[i:i + 2], 16) / 255 for i in (1, 3, 5))
        self.assertTrue(200 <= colorsys.rgb_to_hsv(r, g, b)[0] * 360 <= 215, color)
        self.assertIn(style, {'SPRITZ', 'TONAL_SPOT', 'VIBRANT', 'EXPRESSIVE', 'RAINBOW', 'FRUIT_SALAD', 'CONTENT'})


class ColorTest(unittest.TestCase):
    def test_nothing_is_purple(self):
        """Upstream's own color. Nothing of ours has it: a hue of 240 to 325 degrees, unless it is nearly gray."""
        for file in [*HERE.parent.glob('overlay/*/res/**/*.xml'), HERE.parent / 'wallpapers/wall.c', HERE.parent / 'icons/make_icons.py']:
            for color in re.findall(r'(?:#|0x)(?:[0-9A-Fa-f]{2})?([0-9A-Fa-f]{6})\b', file.read_text(encoding='utf-8')):
                r, g, b = (int(color[i:i + 2], 16) / 255 for i in (0, 2, 4))
                hue, strong, bright = colorsys.rgb_to_hsv(r, g, b)
                with self.subTest(file=file.name, color=color):
                    self.assertFalse(240 < hue * 360 < 325 and strong > 0.08 and bright > 0.15)


if __name__ == '__main__':
    unittest.main()
