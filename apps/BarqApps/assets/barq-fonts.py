#!/usr/bin/env python3
"""The fonts that Windows programs ask for by name, made here out of free ones: barq-fonts.py FONTS_FOLDER_OF_WINDOWS

Windows joins Arabic letters only with a font that has the letters and the rules for them, and its own Arial, Segoe UI, Tahoma
and the rest have both. The free fonts of the same widths have Latin letters only. So each gets the Arabic and Hebrew letters of
a Noto font that looks right beside it. Needs fontTools (its wheel on PYTHONPATH will do).
"""
import sys
from concurrent.futures import ProcessPoolExecutor
from io import BytesIO
from pathlib import Path

from fontTools import subset
from fontTools.merge import Merger
from fontTools.ttLib import TTFont
from fontTools.ttLib.scaleUpem import scale_upem

FREE = Path('/usr/share/fonts/truetype')
OWN = Path('/opt/wine-stable/share/wine/fonts')
# The kinds for user interfaces: lower and less deep than the ones for books.
SANS, NASKH = 'noto/NotoSansArabicUI-{}.ttf', 'noto/NotoNaskhArabicUI-{}.ttf'
# They still go deeper than the lines of these fonts, so they are made a little smaller.
ARABIC_SIZE = 0.9
STYLES = ('Regular', 'Bold', 'Italic', 'Bold Italic')

# File in Windows' folder: (name, style, the font with the Latin letters, the one with the Arabic ones)
FONTS = {
    'segoeui.ttf': ('Segoe UI', 0, 'barq/selawk.ttf', SANS),
    'segoeuib.ttf': ('Segoe UI', 1, 'barq/selawkb.ttf', SANS),
    'segoeuil.ttf': ('Segoe UI Light', 0, 'barq/selawkl.ttf', SANS),
    'segoeuisl.ttf': ('Segoe UI Semilight', 0, 'barq/selawksl.ttf', SANS),
    'seguisb.ttf': ('Segoe UI Semibold', 0, 'barq/selawksb.ttf', SANS),
    'tahoma.ttf': ('Tahoma', 0, OWN / 'tahoma.ttf', SANS),
    'tahomabd.ttf': ('Tahoma', 1, OWN / 'tahomabd.ttf', SANS),
    'micross.ttf': ('Microsoft Sans Serif', 0, 'liberation/LiberationSans-Regular.ttf', SANS),
}
for name, prefix, latin, arabic, files in (
    ('Arial', 'arial', 'liberation/LiberationSans-{}.ttf', SANS, ('', 'bd', 'i', 'bi')),
    ('Times New Roman', 'times', 'liberation/LiberationSerif-{}.ttf', NASKH, ('', 'bd', 'i', 'bi')),
    ('Courier New', 'cour', 'liberation/LiberationMono-{}.ttf', SANS, ('', 'bd', 'i', 'bi')),
    ('Calibri', 'calibri', 'crosextra/Carlito-{}.ttf', SANS, ('', 'b', 'i', 'z')),
    ('Cambria', 'cambria', 'crosextra/Caladea-{}.ttf', NASKH, ('', 'b', 'i', 'z')),
):
    for style, end in enumerate(files):
        FONTS[f'{prefix}{end}.ttf'] = (name, style, latin.format(STYLES[style].replace(' ', '')), arabic)

LETTERS = {
    'arabic': [*range(0x600, 0x700), *range(0x750, 0x780), *range(0x8A0, 0x900), 0x200C, 0x200D, 0x200E, 0x200F, 0x25CC,
               *range(0xFB50, 0xFE00), *range(0xFE70, 0xFF00)],
    'hebrew': [*range(0x590, 0x600), *range(0xFB1D, 0xFB50)],
}
LINES = (('hhea', 'ascent'), ('hhea', 'descent'), ('hhea', 'lineGap'), ('OS/2', 'sTypoAscender'), ('OS/2', 'sTypoDescender'),
         ('OS/2', 'sTypoLineGap'), ('OS/2', 'usWinAscent'), ('OS/2', 'usWinDescent'))
DROPPED = ('kern', 'hdmx', 'VDMX', 'LTSH', 'DSIG', 'meta', 'PCLT', 'EBDT', 'EBLC', 'EBSC', 'GDEF', 'BASE', 'JSTF', 'FFTM', 'TeX ', 'MATH')


def part(font, letters, size, smaller=1.0):
    """The letters of a font with the rules that belong to them, on a grid of the given size."""
    options = subset.Options(layout_features=['*'], glyph_names=False, notdef_outline=False, hinting=False, drop_tables=['DSIG', 'meta', 'STAT', 'BASE'])
    cutter = subset.Subsetter(options)
    cutter.populate(unicodes=letters)
    cutter.subset(font)
    if font['head'].unitsPerEm != round(size * smaller):
        scale_upem(font, round(size * smaller))
    font['head'].unitsPerEm = size
    return font


def make(file, folder):
    name, style, latin, arabic = FONTS[file]
    weight = 'Bold' if style % 2 or name.endswith('Semibold') else 'Regular'
    base = TTFont(FREE / latin)
    for table in DROPPED:
        if table in base and not (table == 'GDEF' and 'GPOS' in base):
            del base[table]
    size = base['head'].unitsPerEm
    parts = [base, part(TTFont(FREE / arabic.format(weight)), LETTERS['arabic'], size, ARABIC_SIZE),
             part(TTFont(FREE / f'noto/NotoSansHebrew-{weight}.ttf'), LETTERS['hebrew'], size)]
    # The Arabic font is taller; lines, buttons and rows are to keep the height they have on Windows.
    lines = [(table, value, getattr(base[table], value)) for table, value in LINES]
    streams = []
    for font in parts:
        streams.append(BytesIO())
        font.save(streams[-1])
        streams[-1].seek(0)
    font = Merger().merge(streams)
    for table, value, was in lines:
        setattr(font[table], value, was)
    full = name if style == 0 else f'{name} {STYLES[style]}'
    keep = [n for n in font['name'].names if n.nameID in (0, 13, 14)]
    font['name'].names = keep
    for number, text in ((1, name), (2, STYLES[style]), (3, f'Barq OS {full}'), (4, full), (5, 'Version 99.0'), (6, full.replace(' ', ''))):
        font['name'].setName(text, number, 3, 1, 0x409)
    font['head'].fontRevision = 99.0
    os2 = font['OS/2']
    os2.ulCodePageRange1 = getattr(os2, 'ulCodePageRange1', 1) | 1 << 5 | 1 << 6
    os2.ulUnicodeRange1 |= 1 << 11 | 1 << 13
    font.save(folder / file)
    return file


def main():
    folder = Path(sys.argv[1])
    folder.mkdir(parents=True, exist_ok=True)
    with ProcessPoolExecutor() as pool:
        for file in pool.map(make, FONTS, [folder] * len(FONTS)):
            print(file, flush=True)  # each is a step of the setup


if __name__ == '__main__':
    main()
