#!/usr/bin/env python3
"""The boot animation as Android's BootAnimation.cpp reads it. A small screen keeps this to a few seconds."""
import io
import re
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'bootanimation'))
import generate_bootanim as gen  # noqa: E402

SIZE = (480, 270)


class BootAnimationTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.scene = gen.Scene(*SIZE)
        cls.intro = [cls.scene.intro(f) for f in range(0, gen.INTRO, 8)] + [cls.scene.intro(gen.INTRO - 1)]
        cls.loop = [cls.scene.loop(f) for f in range(0, gen.LOOP, 6)]
        cls.tmp = tempfile.TemporaryDirectory()
        cls.zip = Path(cls.tmp.name) / 'bootanimation.zip'
        cls.memory = gen.pack(cls.zip, SIZE, 60, [('c 1 0', 0, cls.intro), ('f 0 0', gen.FADE, cls.loop)], gen.NIGHT)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def test_android_reads_every_line_of_desc_txt(self):
        with zipfile.ZipFile(self.zip) as archive:
            lines = archive.read('desc.txt').decode().splitlines()
        self.assertEqual(lines[0], '480 270 60')
        self.assertRegex(lines[1], r'^c 1 0 part0 #0F172A$')
        # Only an f part takes a fade before the color; on p and c lines the number makes Android miss the color.
        self.assertRegex(lines[2], r'^f 0 0 part1 \d+ #0F172A$')

    def test_entries_are_stored_and_in_order(self):
        with zipfile.ZipFile(self.zip) as archive:
            self.assertEqual({i.compress_type for i in archive.infolist()}, {zipfile.ZIP_STORED})
            names = archive.namelist()
        self.assertEqual(names[0], 'desc.txt')
        for part in ('part0/', 'part1/'):
            frames = [n for n in names if n.startswith(part) and n.endswith('.jpg')]
            self.assertEqual(frames, sorted(frames))

    def test_trimmed_frames_give_back_the_whole_picture(self):
        size, fps, parts = gen.read_zip(self.zip)
        self.assertEqual((size, fps), (SIZE, 60))
        for drawn, (_, _, read) in zip((self.intro, self.loop), parts):
            self.assertEqual(len(drawn), len(read))
            for a, b in zip(drawn, read):
                # JPEG: the same picture, not the same bits
                self.assertLess(np.abs(np.asarray(a, np.int16) - np.asarray(b, np.int16)).mean(), 1)

    def test_trim_txt_has_the_size_of_each_frame(self):
        with zipfile.ZipFile(self.zip) as archive:
            for part in ('part0', 'part1'):
                lines = archive.read(f'{part}/trim.txt').decode().splitlines()
                names = [n for n in archive.namelist() if re.fullmatch(part + r'/\d+\.jpg', n)]
                self.assertEqual(len(lines), len(names))
                for line, name in zip(lines, names):
                    self.assertTrue(line.startswith('%dx%d+' % Image.open(io.BytesIO(archive.read(name))).size))

    def test_the_loop_is_much_smaller_than_the_screen(self):
        self.assertLess(self.memory, SIZE[0] * SIZE[1] * 4 * len(self.loop) * 0.5)

    def test_the_animation_does_not_jump(self):
        def step(a, b):
            return np.abs(np.asarray(a, np.int16) - np.asarray(b, np.int16)).mean()
        self.assertLess(step(self.scene.intro(gen.INTRO - 1), self.scene.loop(0)), 0.5)
        self.assertLess(step(self.scene.loop(gen.LOOP - 1), self.scene.loop(0)), 0.5)


if __name__ == '__main__':
    unittest.main()
