#!/usr/bin/env python3
"""Make Barq OS' boot animation from the two logos.

  bootanimation/generate_bootanim.py                         -> bootanimation/out/bootanimation.zip (1080p, 60 fps)
  bootanimation/generate_bootanim.py --preview sheet.png     a few frames on one sheet, no zip
  bootanimation/generate_bootanim.py --from-zip IN.zip       keep a finished animation's frames, fix how they are packed

What it draws: the B monogram rises out of the dark with its glow, slides into its place in the wordmark while the
letters appear, and then a slow glow and a passing light loop until Android is up. When it is, the loop fades out.

How it packs, after Android's BootAnimation.cpp and FORMAT.md:
  - Every entry is stored, not compressed; Android refuses the file otherwise. Frames are JPEG (Android decodes any
    image it knows).
  - Frames are cropped to what moves (trim.txt). Android keeps every texture of a looping part in memory: the 96
    frames of our loop would take 796 MB at 1920x1080, and take about a quarter of that cropped.
  - The background color is in desc.txt, so screens that are not 16:9 get slate borders instead of black ones.

Needs Pillow and numpy.
"""
import argparse
import io
import math
import re
import sys
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parent
BRANDING = HERE.parent / 'branding'
OUT = HERE / 'out/bootanimation.zip'

NIGHT, ROYAL, SKY = (15, 23, 42), (37, 99, 235), (56, 189, 248)
FPS = 60
INTRO, LOOP, FADE = 112, 96, 24
WORD_WIDTH = 0.40       # of the screen's width
HERO_HEIGHT = 0.30      # the B on its own, of the screen's height
GLOW_REACH = (0.50, 0.28)   # half width and half height of the glow, of the screen's height
# The wordmark's own B ends here, as a share of its width; the letter "a" starts after it.
MARK_SHARE = 0.183
STAGES = {'rise': (0, 36), 'slide': (42, 78), 'letters': (66, 106), 'merge': (76, 86)}


def progress(frame, stage):
    """0 to 1 over a stage, slow at both ends."""
    start, end = STAGES[stage]
    t = min(max((frame - start) / (end - start), 0.0), 1.0)
    return t * t * (3 - 2 * t)


def mix(a, b, t):
    return a + (b - a) * t


def faded(img, alpha):
    """img with its opacity multiplied by alpha: a number, or an L picture of the same size."""
    out = img.copy()
    if isinstance(alpha, Image.Image):
        channel = np.asarray(img.getchannel('A'), np.uint16) * np.asarray(alpha, np.uint16) // 255
        out.putalpha(Image.fromarray(channel.astype(np.uint8), 'L'))
    else:
        out.putalpha(img.getchannel('A').point(lambda a: round(a * alpha)))
    return out


class Scene:
    """Draws any frame of the animation for one screen size."""

    def __init__(self, width, height):
        self.width, self.height = width, height
        word = Image.open(BRANDING / 'barq_logo_horizontal_dark.png').convert('RGBA')
        self.icon = Image.open(BRANDING / 'barq_icon_b.png').convert('RGBA')
        w = round(width * WORD_WIDTH)
        self.word = word.resize((w, round(word.height * w / word.width)), Image.LANCZOS)
        self.word_at = ((width - w) // 2, (height - self.word.height) // 2)
        split = round(w * MARK_SHARE)
        self.mark = self.word.crop((0, 0, split, self.word.height))
        self.letters = self.word.crop((split, 0, w, self.word.height))
        left, top, right, bottom = self.mark.getchannel('A').getbbox()
        self.mark_center = (self.word_at[0] + (left + right) / 2, self.word_at[1] + (top + bottom) / 2)
        self.mark_height = bottom - top
        self.glow = self.make_glow()
        self.sheen = self.make_sheen()

    def make_glow(self):
        """(strength 0..1 map, its corner): an ellipse of light that reaches exactly zero inside its box."""
        rx, ry = round(self.height * GLOW_REACH[0]), round(self.height * GLOW_REACH[1])
        y, x = np.mgrid[-ry:ry, -rx:rx].astype(np.float32)
        far = np.hypot(x / rx, y / ry)
        strength = np.clip(1 - far, 0, 1) ** 2.2
        # A fixed grain of half a color step hides the bands of so dark a gradient, and stays put between frames.
        grain = np.random.default_rng(1).random(strength.shape, np.float32) * (strength > 0.004)
        return strength[..., None], grain[..., None], (self.width // 2 - rx, self.height // 2 - ry)

    def make_sheen(self):
        """A slanted band of light, wider than the wordmark is tall, that sweeps over the letters."""
        band = max(8, round(self.word.height * 0.9))
        width = band + self.word.height
        y, x = np.mgrid[0:self.word.height, 0:width].astype(np.float32)
        across = (x + y * 0.5 - self.word.height * 0.5) / band
        light = np.sin(np.clip(across, 0, 1) * math.pi) ** 2 * 120
        return Image.fromarray(light.astype(np.uint8), 'L')

    def background(self, power, tint=0.0):
        """The slate screen with the glow at power (0..1), from royal to sky blue with tint."""
        strength, grain, corner = self.glow
        screen = Image.new('RGB', (self.width, self.height), NIGHT)
        if power <= 0:
            return screen
        color = np.array([mix(a, b, tint) for a, b in zip(ROYAL, SKY)], np.float32)
        night = np.array(NIGHT, np.float32)
        lit = night + (color - night) * strength * (power * 0.42) + grain * min(1.0, power * 2)
        screen.paste(Image.fromarray(lit.clip(0, 255).astype(np.uint8), 'RGB'), corner)
        return screen

    def paste_centered(self, screen, img, center):
        screen.paste(img, (round(center[0] - img.width / 2), round(center[1] - img.height / 2)), img)

    def intro(self, frame):
        rise, slide = progress(frame, 'rise'), progress(frame, 'slide')
        screen = self.background(rise * mix(1.0, 0.72, slide), tint=0.35 * rise * (1 - slide))
        letters = progress(frame, 'letters')
        if letters > 0:
            # A soft edge moves left to right over the letters, which drift the last few pixels into place.
            edge = max(1, round(self.letters.width * 0.35))
            ramp = np.arange(self.letters.width, dtype=np.float32)
            head = letters * (self.letters.width + edge)
            mask = np.tile((np.clip((head - ramp) / edge, 0, 1) * 255).astype(np.uint8), (self.letters.height, 1))
            drift = round((1 - letters) * self.height * 0.012)
            at = (self.word_at[0] + self.mark.width + drift, self.word_at[1])
            shown = faded(self.letters, Image.fromarray(mask, 'L'))
            screen.paste(shown, at, shown)
        merge = progress(frame, 'merge')
        if merge < 1:
            height = mix(self.height * HERO_HEIGHT * mix(0.86, 1.0, rise), self.mark_height, slide)
            hero = self.icon.resize((max(1, round(self.icon.width * height / self.icon.height)), max(1, round(height))),
                                    Image.LANCZOS)
            center = tuple(mix(a, b, slide) for a, b in zip((self.width / 2, self.height / 2), self.mark_center))
            self.paste_centered(screen, faded(hero, rise), center)
        if merge > 0:
            mark = faded(self.mark, merge)
            screen.paste(mark, self.word_at, mark)
        return screen

    def loop(self, frame):
        turn = frame / LOOP
        screen = self.background(0.72 + 0.28 * math.sin(turn * 2 * math.pi), tint=0.0)
        screen.paste(self.word, self.word_at, self.word)
        sweep = (turn - 0.12) / 0.5
        if 0 < sweep < 1:
            x = round(mix(-self.sheen.width, self.word.width, sweep * sweep * (3 - 2 * sweep)))
            light = Image.new('L', self.word.size, 0)
            light.paste(self.sheen, (x, 0))
            shine = Image.new('RGBA', self.word.size, (255, 255, 255, 255))
            shine.putalpha(self.word.getchannel('A'))
            shine = faded(shine, light)
            screen.paste(shine, self.word_at, shine)
        return screen


def moving_box(frames, color):
    """The smallest box, on even pixels, that holds everything in frames that is not the background."""
    boxes = []
    for frame in frames:
        differs = (np.asarray(frame) != np.array(color, np.uint8)).any(axis=2)
        rows, cols = np.flatnonzero(differs.any(axis=1)), np.flatnonzero(differs.any(axis=0))
        if rows.size:
            boxes.append((cols[0], rows[0], cols[-1] + 1, rows[-1] + 1))
    if not boxes:
        return 0, 0, 2, 2
    width, height = frames[0].size
    left, top = (int(min(b[i] for b in boxes)) & ~1 for i in (0, 1))
    right, bottom = (int(max(b[i] for b in boxes) + 1) & ~1 for i in (2, 3))
    return left, top, min(right, width), min(bottom, height)


def jpeg(img):
    """A frame. The glow's grain makes a PNG seven times larger and slower to read, for no difference one can see."""
    data = io.BytesIO()
    img.save(data, 'JPEG', quality=93, subsampling=0, optimize=True)
    return data.getvalue()


def pack(out, size, fps, parts, color):
    """Write the zip. parts: (desc line without folder and color, frames). Returns the loop's texture memory."""
    lines, memory = [f'{size[0]} {size[1]} {fps}'], 0
    out.parent.mkdir(parents=True, exist_ok=True)
    partial = out.with_suffix('.partial')
    with zipfile.ZipFile(partial, 'w', zipfile.ZIP_STORED) as archive:
        def add(name, data):
            archive.writestr(zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)), data)

        hexed = '#%02X%02X%02X' % color
        for i, (head, fade, _) in enumerate(parts):
            lines.append(f'{head} part{i}{f" {fade}" if fade else ""} {hexed}')
        add('desc.txt', '\n'.join(lines) + '\n')
        for i, (head, _, frames) in enumerate(parts):
            left, top, right, bottom = box = moving_box(frames, color)
            add(f'part{i}/trim.txt', f'{right - left}x{bottom - top}+{left}+{top}\n' * len(frames))
            for n, frame in enumerate(frames):
                add(f'part{i}/{n:04d}.jpg', jpeg(frame.crop(box)))
            if head.split()[1] != '1':
                memory += (right - left) * (bottom - top) * 4 * len(frames)
    partial.replace(out)
    return memory


def read_zip(path):
    """(size, fps, [(head, fade, frames)]) of a finished bootanimation.zip, trimmed or not."""
    with zipfile.ZipFile(path) as archive:
        lines = [line for line in archive.read('desc.txt').decode().splitlines() if line.strip()]
        width, height, fps = (int(n) for n in lines[0].split()[:3])
        parts = []
        for line in lines[1:]:
            kind, count, pause, folder = line.split()[:4]
            if kind not in 'pcf' or not re.fullmatch(r'[\w.-]+', folder):
                raise SystemExit(f'{path}: cannot read the line "{line}"')
            names = sorted(n for n in archive.namelist() if n.startswith(folder + '/') and n.endswith(('.png', '.jpg', '.webp')))
            trim = folder + '/trim.txt'
            places = archive.read(trim).decode().split() if trim in archive.namelist() else []
            frames = []
            for n, name in enumerate(names):
                img = Image.open(io.BytesIO(archive.read(name))).convert('RGB')
                if places:
                    x, y = (int(v) for v in places[n].split('+')[1:])
                    whole = Image.new('RGB', (width, height), NIGHT)
                    whole.paste(img, (x, y))
                    img = whole
                frames.append(img)
            # A loop fades out when Android is up; what plays once plays to its end.
            parts.append((f'f 0 {pause}', FADE, frames) if count == '0' else (f'c {count} {pause}', 0, frames))
    return (width, height), fps, parts


def sheet(scene, path, columns=4):
    """Twelve moments of the animation on one picture."""
    shots = [scene.intro(f) for f in (6, 18, 36, 52, 62, 70, 78, 88, 111)] + [scene.loop(f) for f in (24, 40, 72)]
    w, h = 640, round(640 * scene.height / scene.width)
    out = Image.new('RGB', (columns * w + (columns + 1) * 8, -(-len(shots) // columns) * (h + 8) + 8), (71, 85, 105))
    for i, shot in enumerate(shots):
        out.paste(shot.resize((w, h), Image.LANCZOS), (8 + i % columns * (w + 8), 8 + i // columns * (h + 8)))
    out.save(path)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--out', type=Path, default=OUT, help=f'the zip to write (default {OUT.relative_to(HERE.parent)})')
    ap.add_argument('--size', default='1920x1080', help='WxH (default 1920x1080)')
    ap.add_argument('--preview', type=Path, metavar='PNG', help='write a sheet of frames and no zip')
    ap.add_argument('--from-zip', type=Path, metavar='ZIP', help='repack this finished animation')
    a = ap.parse_args()
    size = tuple(int(n) for n in a.size.split('x'))
    if a.preview:
        sheet(Scene(*size), a.preview)
        print(f'{a.preview}: preview')
        return
    fps = FPS
    if a.from_zip:
        size, fps, parts = read_zip(a.from_zip)
    else:
        scene = Scene(*size)
        parts = [('c 1 0', 0, [scene.intro(f) for f in range(INTRO)]),
                 ('f 0 0', FADE, [scene.loop(f) for f in range(LOOP)])]
    memory = pack(a.out, size, fps, parts, NIGHT)
    print(f'{a.out}: {size[0]}x{size[1]}, {fps} fps, {sum(len(p[2]) for p in parts)} frames, '
          f'{a.out.stat().st_size / 1e6:.1f} MB, loop uses {memory / 1e6:.0f} MB of textures')


if __name__ == '__main__':
    sys.exit(main())
