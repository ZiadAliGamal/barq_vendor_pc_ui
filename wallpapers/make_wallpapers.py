#!/usr/bin/env python3
"""Draw Barq OS' wallpapers: the default one, and the 24 of Wallpaper & style (the BarqWallpapers app).

  wallpapers/make_wallpapers.py                    everything: app/res and the default one in BarqFrameworkOverlay
  wallpapers/make_wallpapers.py --sheet OUT.png    a small sheet of all of them, and nothing else

The pictures come out of wall.c and the logo. Those of the app are not kept in Git: scripts/build_barq_iso_vm.sh and
scripts/image/build.sh make them. Needs a C compiler and Pillow.
"""
import argparse
import subprocess
import tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from xml.sax.saxutils import escape

from PIL import Image, ImageFilter

HERE = Path(__file__).resolve().parent
UI = HERE.parent
APP = HERE / 'app'
DEFAULT = UI / 'overlay/BarqFrameworkOverlay/res'
LINK = 'https://github.com/ZiadAliGamal/barq-os'

# (category, its Arabic name): [(file, name, Arabic name, scene of wall.c or the logo on one)]
SETS = {
    ('Barq OS', 'برق'): [
        ('folds_night', 'Night', 'ليل', 0), ('folds_day', 'Day', 'نهار', 1), ('folds_sea', 'Sea', 'بحر', 2),
        ('folds_sunrise', 'Sunrise', 'شروق', 3), ('logo_night', 'Logo, night', 'الشعار ليلًا', ('logo', 22)),
        ('logo_day', 'Logo, day', 'الشعار نهارًا', ('logo', 20))],
    ('Lightning', 'البرق'): [
        ('bolt_night', 'Lightning, night', 'برق ليلي', 4), ('bolt_day', 'Lightning, day', 'برق نهاري', 5),
        ('bolt_sky', 'Lightning, sky', 'برق سماوي', 6)],
    ('Northern lights', 'الشفق'): [
        ('aurora_night', 'Northern lights, night', 'شفق ليلي', 7), ('aurora_ice', 'Northern lights, ice', 'شفق جليدي', 8),
        ('aurora_sea', 'Northern lights, sea', 'شفق بحري', 9)],
    ('Contours', 'خطوط'): [
        ('lines_night', 'Contours, night', 'خطوط ليلية', 10), ('lines_day', 'Contours, day', 'خطوط نهارية', 11),
        ('lines_sky', 'Contours, sky', 'خطوط سماوية', 12)],
    ('Glass', 'زجاج'): [
        ('glass_night', 'Glass, night', 'زجاج ليلي', 13), ('glass_day', 'Glass, day', 'زجاج نهاري', 14),
        ('glass_sky', 'Glass, sky', 'زجاج سماوي', 15)],
    ('Crystal', 'بلّور'): [
        ('stone_night', 'Crystal, night', 'بلّور ليلي', 16), ('stone_day', 'Crystal, day', 'بلّور نهاري', 17),
        ('stone_sky', 'Crystal, sky', 'بلّور سماوي', 18)],
    ('Calm', 'هدوء'): [
        ('calm_night', 'Calm, night', 'هدوء ليلي', 19), ('calm_day', 'Calm, day', 'هدوء نهاري', 20),
        ('calm_sky', 'Calm, sky', 'هدوء سماوي', 21)],
}


def compiler(folder):
    program = Path(folder) / 'wall'
    subprocess.run(['cc', '-O3', '-ffast-math', '-o', program, HERE / 'wall.c', '-lm'], check=True)
    return program


def draw(program, scene, width, height):
    with tempfile.NamedTemporaryFile(suffix='.ppm') as out:
        number = scene[1] if isinstance(scene, tuple) else scene
        subprocess.run([program, out.name, str(width), str(height), str(number)], check=True)
        picture = Image.open(out.name).convert('RGB')
    if not isinstance(scene, tuple):
        return picture
    # The monogram in the middle, with its light behind it on the dark one and a shadow on the light one.
    dark = number == 22
    icon = Image.open(UI / 'branding/barq_icon_b.png').convert('RGBA')
    icon = icon.crop(icon.getchannel('A').point(lambda v: 255 * (v > 128)).getbbox())
    tall = round(height * .30)
    icon = icon.resize((round(icon.width * tall / icon.height), tall), Image.LANCZOS)
    at = ((width - icon.width) // 2, (height - icon.height) // 2)
    small = Image.new('L', (width // 8, height // 8), 0)
    small.paste(icon.getchannel('A').resize((icon.width // 8, icon.height // 8)), (at[0] // 8, at[1] // 8 + (0 if dark else height // 400)))
    glow = small.filter(ImageFilter.GaussianBlur(height / 8 * (.10 if dark else .022))).resize((width, height), Image.BICUBIC)
    glow = glow.point(lambda v: min(255, round(v * (1.5 if dark else .42))))
    picture.paste(Image.new('RGB', picture.size, (0x2E, 0x9B, 0xF6) if dark else (0x1B, 0x4F, 0x9C)), (0, 0), glow)
    picture.paste(icon, at, icon)
    return picture


def save(picture, path, quality):
    path.parent.mkdir(parents=True, exist_ok=True)
    picture.save(path, 'JPEG', quality=quality, subsampling=0, optimize=True, progressive=True)


def names(arabic):
    pick = 1 if arabic else 0
    lines = [f'    <string name="app_name">{escape("خلفيات برق" if arabic else "Barq wallpapers")}</string>']
    for number, (category, pictures) in enumerate(SETS.items()):
        lines.append(f'    <string name="set_{number}">{escape(category[pick])}</string>')
        lines += [f'    <string name="{p[0]}">{escape(p[1 + pick])}</string>' for p in pictures]
    if not arabic:
        lines += ['    <string name="by" translatable="false">Barq OS</string>',
                  f'    <string name="link" translatable="false">{LINK}</string>']
    return '<?xml version="1.0" encoding="utf-8"?>\n<!-- Made by make_wallpapers.py. -->\n<resources>\n' + '\n'.join(lines) + '\n</resources>\n'


def catalog():
    out = ['<?xml version="1.0" encoding="utf-8"?>', '<!-- Made by make_wallpapers.py. What Wallpaper & style shows. -->', '<wallpapers>']
    for number, pictures in enumerate(SETS.values()):
        out.append(f'    <category id="barq_{number}" title="@string/set_{number}">')
        out += [f'        <static-wallpaper id="{p[0]}" src="@drawable/{p[0]}" thumbnail="@drawable/{p[0]}_thumb"\n'
                f'            title="@string/{p[0]}" subtitle1="@string/by" actionUrl="@string/link" />' for p in pictures]
        out.append('    </category>')
    return '\n'.join(out + ['</wallpapers>']) + '\n'


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--sheet', type=Path)
    a = ap.parse_args()
    pictures = [p for one in SETS.values() for p in one]
    with tempfile.TemporaryDirectory() as folder:
        program = compiler(folder)
        if a.sheet:
            out = Image.new('RGB', (6 * 324 + 4, 4 * 184 + 4), (70, 80, 95))
            for i, p in enumerate(pictures):
                out.paste(draw(program, p[3], 960, 540).resize((320, 180), Image.LANCZOS), (4 + i % 6 * 324, 4 + i // 6 * 184))
            out.save(a.sheet)
            return
        res = APP / 'res'
        for path, text in ((res / 'values/strings.xml', names(False)), (res / 'values-ar/strings.xml', names(True)),
                           (res / 'xml/wallpapers.xml', catalog())):
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding='utf-8')

        def one(p):
            picture = draw(program, p[3], 3840, 2160)
            save(picture, res / f'drawable-nodpi/{p[0]}.jpg', 93)
            save(picture.resize((1280, 720), Image.LANCZOS), res / f'drawable-nodpi/{p[0]}_thumb.jpg', 88)

        with ThreadPoolExecutor(2) as pool:
            list(pool.map(one, pictures))
        # The system has its default wallpaper once for each kind of screen and takes the closest match: ours has to be
        # there for each of them too, or upstream's shows on that kind of screen.
        picture = draw(program, 0, 2560, 1440)
        for size in ('nodpi', 'hdpi', 'xhdpi', 'xxhdpi', 'xxxhdpi', 'sw600dp-nodpi', 'sw720dp-nodpi'):
            save(picture, DEFAULT / f'drawable-{size}/default_wallpaper.jpg', 95)
    print(f'{len(pictures)} wallpapers')


if __name__ == '__main__':
    main()
