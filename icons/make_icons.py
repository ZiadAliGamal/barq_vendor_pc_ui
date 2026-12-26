#!/usr/bin/env python3
"""Draw Barq OS' app icons: one family of white glyphs on soft gradients, as adaptive icons inside the overlays.

  make_icons.py GLYPHS FONT [--sheet sheet.svg]

GLYPHS is the "rounded" folder of the npm package @material-symbols/svg-400 (Google's Material Symbols, Apache-2.0) and
FONT is Google Sans (OFL) for the numbers on the calendar. The icons are plain XML and are kept in Git, so this only runs
again when an icon changes. Chromium, F-Droid and microG keep their own marks.
"""
import argparse
import re
from pathlib import Path

OVERLAYS = Path(__file__).resolve().parents[1] / 'overlay'
LICENSE = '<!-- Made by icons/make_icons.py. The glyph is a Material Symbol by Google (Apache-2.0). -->'

# app -> resource: glyph, light and dark end of the gradient[, glyph color]
ICONS = {
    'BarqApertureOverlay': {'mipmap/ic_launcher': ('photo_camera', '#64748B', '#1E293B')},
    'BarqAudioFXOverlay': {'mipmap/ic_launcher': ('graphic_eq', '#5EEAD4', '#0E7490')},
    'BarqCamelotOverlay': {'mipmap/ic_launcher': ('picture_as_pdf', '#FF8A65', '#E11D48')},
    'BarqCanvasOverlay': {'mipmap/ic_launcher': ('draw', '#FCD34D', '#EA8A0C'), 'mipmap/ic_launcher_round': ('draw', '#FCD34D', '#EA8A0C')},
    'BarqConnectOverlay': {'mipmap/ic_launcher': ('devices', '#22D3EE', '#2563EB')},
    'BarqDocumentsUIOverlay': {'mipmap/ic_launcher': ('folder_open', '#6FB4FF', '#1D6FE0')},
    'BarqExactCalculatorOverlay': {'mipmap/ic_launcher': ('calculate', '#4ADE80', '#15803D')},
    # Everything that has no icon of its own.
    'BarqFrameworkOverlay': {f'{kind}/sym_def_app_icon': ('widgets', '#7C8CA5', '#334155') for kind in ('drawable', 'mipmap')},
    'BarqGlimpseOverlay': {'mipmap/ic_launcher': ('image', '#FFC46B', '#F0662D')},
    'BarqLatinIMEOverlay': {'mipmap/ic_launcher': ('keyboard_alt', '#94A3B8', '#475569')},
    'BarqPcClipboardOverlay': {'mipmap/ic_launcher': ('content_paste', '#5EEAD4', '#0D9488')},
    'BarqPcDiagnosticsOverlay': {'mipmap/ic_launcher': ('vital_signs', '#2DD4BF', '#0F766E')},
    'BarqPcDisksOverlay': {'mipmap/ic_launcher': ('hard_drive', '#A3B3C9', '#475569')},
    'BarqPcEspeakOverlay': {'mipmap/icon': ('record_voice_over', '#FCD34D', '#D97706')},
    'BarqPcFilesOverlay': {'mipmap/ic_launcher': ('folder', '#4FA3FF', '#1558D6'), 'mipmap/ic_trash': ('delete', '#A3B3C9', '#475569')},
    'BarqPcGamesOverlay': {'mipmap/ic_launcher': ('sports_esports', '#FF8A65', '#D93A2B')},
    'BarqPcInstallerOverlay': {'mipmap/ic_launcher': ('browser_updated', '#38BDF8', '#2563EB')},
    'BarqPcKeyMapperOverlay': {'mipmap/ic_launcher': ('keyboard', '#8DB8E8', '#2A5F9E')},
    'BarqPcNetworkOverlay': {'mipmap/ic_launcher': ('lan', '#22D3EE', '#0E7490')},
    'BarqPcPrintOverlay': {'mipmap/ic_launcher': ('print', '#A3B3C9', '#3F5B7D')},
    'BarqPcRemoteOverlay': {'mipmap/ic_launcher': ('cast_connected', '#38BDF8', '#1D4ED8')},
    'BarqPcRootOverlay': {'mipmap/ic_launcher': ('shield_person', '#F87171', '#B91C1C')},
    'BarqPcTaskManagerOverlay': {'mipmap/ic_launcher': ('monitoring', '#34D399', '#047857')},
    'BarqPcTerminalOverlay': {'mipmap/ic_launcher': ('terminal', '#33425C', '#0B1220', '#67E8F9')},
    'BarqPcTextEditorOverlay': {'mipmap/ic_launcher': ('edit_note', '#FCD34D', '#F08C00')},
    'BarqPcViewerOverlay': {'mipmap/ic_launcher': ('perm_media', '#7DD3FC', '#0369A1')},
    'BarqPcWaylandOverlay': {'mipmap/ic_launcher': ('deployed_code', '#A3D977', '#3F7D20')},
    'BarqRecorderOverlay': {'mipmap/ic_launcher': ('mic', '#F87171', '#B91C1C')},
    'BarqSeedvaultOverlay': {'mipmap/ic_launcher': ('settings_backup_restore', '#5EEAD4', '#0F766E')},
    'BarqSettingsIntelligenceOverlay': {'mipmap/ic_launcher': ('manage_search', '#94A3B8', '#3F4E66')},
    'BarqSettingsOverlay': {'drawable/ic_launcher_settings': ('settings', '#94A3B8', '#3F4E66')},
    'BarqSettingsProviderOverlay': {'mipmap/ic_launcher_settings': ('settings', '#94A3B8', '#3F4E66')},
    'BarqTwelveOverlay': {'mipmap/ic_launcher': ('music_note', '#FF8FA3', '#E11D48')},
}
# Apps of our own (apps/), whose icons are in themselves, with a small one for notifications.
APPS = {'BarqApps': ('select_window_2', '#38BDF8', '#1E3A8A')}
GLYPH = 48          # the side of the glyph's box, on the 108 of an adaptive icon (72 can be seen)
WHITE = '#FFFFFF'


def vector(*paths, indent='        '):
    """A 108 vector. A path is (data, color, group attributes, alpha)."""
    out = ['<vector android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">']
    for data, color, group, alpha in paths:
        fade = f' android:fillAlpha="{alpha}"' if alpha != 1 else ''
        path = f'<path android:fillColor="{color}"{fade} android:pathData="{data}" />'
        out += [f'    <group {group}>', f'        {path}', '    </group>'] if group else [f'    {path}']
    out.append('</vector>')
    return '\n'.join(indent + line for line in out)


def background(light, dark):
    """The gradient, and a soft light from the top left. Written inline, so the overlay needs no other resources."""
    return f'''    <background>
        <layer-list>
            <item>
                <shape><gradient android:angle="315" android:startColor="{light}" android:endColor="{dark}" /></shape>
            </item>
            <item>
                <shape><gradient android:type="radial" android:centerX="0.28" android:centerY="0.22" android:gradientRadius="54%"
                    android:startColor="#2EFFFFFF" android:endColor="#00FFFFFF" /></shape>
            </item>
        </layer-list>
    </background>'''


def adaptive(back, front, mono):
    return f'''<?xml version="1.0" encoding="utf-8"?>
{LICENSE}
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
{back}
    <foreground>
{front}
    </foreground>
    <monochrome>
{mono}
    </monochrome>
</adaptive-icon>
'''


def place(dy=0.0, size=GLYPH):
    scale = size / 960
    side = (108 - size) / 2
    return f'android:scaleX="{scale:.4f}" android:scaleY="{scale:.4f}" android:translateX="{side:g}" android:translateY="{side + size + dy:g}"'


def glyph(folder, name):
    return re.search(r' d="([^"]+)"', (folder / f'{name}-fill.svg').read_text())[1]


def icon(folder, name, light, dark, color=WHITE):
    data = glyph(folder, name)
    return adaptive(background(light, dark), vector((data, '#000000', place(1.4), 0.16), (data, color, place(), 1)),
                    vector((data, WHITE, place(), 1)))


def number(font, text, size, x, y):
    """The outline of a number, centered on x with its baseline on y."""
    from fontTools.pens.svgPathPen import SVGPathPen
    from fontTools.pens.transformPen import TransformPen
    glyphs, cmap = font.getGlyphSet(location={'wght': 650, 'opsz': 40, 'GRAD': 0}), font.getBestCmap()
    scale = size / font['head'].unitsPerEm
    widths = [glyphs[cmap[ord(c)]].width * scale for c in text]
    pen, at = SVGPathPen(glyphs, ntos=lambda v: f'{v:.2f}'.rstrip('0').rstrip('.')), x - sum(widths) / 2
    for c, width in zip(text, widths):
        glyphs[cmap[ord(c)]].draw(TransformPen(pen, (scale, 0, 0, -scale, at, y)))
        at += width
    return pen.getCommands()


def calendar(font, day):
    page = 'M0,0h108v108h-108z'
    band = 'M0,0h108v41h-108z'
    rings = 'M41,31.5a3,3 0,1 0,6 0a3,3 0,1 0,-6 0zM61,31.5a3,3 0,1 0,6 0a3,3 0,1 0,-6 0z'
    digits = number(font, str(day), 36, 54, 76.5)
    back = '    <background>\n' + vector((page, WHITE, '', 1), (band, '#2563EB', '', 1)) + '\n    </background>'
    return adaptive(back, vector((rings, WHITE, '', 1), (digits, '#1E293B', '', 1)), vector((digits, WHITE, '', 1)))


def clock():
    """The clock tells the time: Launcher3 turns layers 0, 1 and 2 (hour, minute, second), so their angles must stay."""
    def hand(start, end, *paths):
        body = vector(*paths, indent=' ' * 20)
        return f'''            <item>
                <rotate android:fromDegrees="{start}" android:toDegrees="{end}" android:pivotX="50%" android:pivotY="50%">
{body}
                </rotate>
            </item>'''

    def bar(width, top, bottom):
        half = width / 2
        return f'M{54 - half:g},{top + half:g}a{half:g},{half:g} 0,0 1,{width:g} 0v{bottom - top - width:g}a{half:g},{half:g} 0,0 1,-{width:g} 0z'

    dot = 'M50.8,54a3.2,3.2 0,1 0,6.4 0a3.2,3.2 0,1 0,-6.4 0z'
    marks = ''.join(f'M{x - 1.6:g},{y:g}a1.6,1.6 0,1 0,3.2 0a1.6,1.6 0,1 0,-3.2 0z' for x, y in ((54, 25), (83, 54), (54, 83), (25, 54)))
    hour, minute, second = bar(4.6, 37, 56.3), bar(3.6, 29, 55.8), bar(1.6, 27.5, 60)

    def hands(main, accent):
        return '\n'.join((hand(300, 5300, (hour, main, '', 1)), hand(60, 60060, (minute, main, '', 1)),
                          hand(180, 6180, (second, accent, '', 1), (dot, accent, '', 1))))

    face = '            <item>\n' + vector((marks, '#64748B', '', 1), indent=' ' * 16) + '\n            </item>'
    front = f'        <layer-list>\n{hands(WHITE, "#22D3EE")}\n{face}\n        </layer-list>'
    mono = f'        <layer-list>\n{hands(WHITE, WHITE)}\n        </layer-list>'
    return adaptive(background('#3A4A66', '#0F172A'), front, mono)


def front(folder, name):
    """The glyph alone, for apps that show their icon's foreground inside."""
    return f'<?xml version="1.0" encoding="utf-8"?>\n{LICENSE}\n' + vector((glyph(folder, name), WHITE, place(), 1), indent='').replace(
        '<vector ', '<vector xmlns:android="http://schemas.android.com/apk/res/android" ', 1) + '\n'


def save(overlay, resource, text, quality='-anydpi-v26'):
    kind, name = resource.split('/')
    folder = OVERLAYS / overlay / 'res' / f'{kind}{quality}'
    folder.mkdir(parents=True, exist_ok=True)
    (folder / f'{name}.xml').write_text(text, encoding='utf-8')


def small(folder, name):
    """The glyph alone, 24 wide, for a notification."""
    return (f'<?xml version="1.0" encoding="utf-8"?>\n{LICENSE}\n<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp"\n'
            f'    android:viewportWidth="960" android:viewportHeight="960">\n    <group android:translateY="960">\n'
            f'        <path android:fillColor="#FFFFFF" android:pathData="{glyph(folder, name)}" />\n    </group>\n</vector>\n')


def main():
    from fontTools.ttLib import TTFont
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('glyphs', type=Path)
    ap.add_argument('font', type=Path)
    a = ap.parse_args()
    font, count = TTFont(a.font), 0
    for overlay, icons in ICONS.items():
        for resource, spec in icons.items():
            save(overlay, resource, icon(a.glyphs, *spec))
            count += 1
    # Upstream's mascot, which these two show inside too.
    for overlay, resource in (('BarqConnectOverlay', 'drawable/ic_launcher_foreground'),
                              ('BarqPcInstallerOverlay', 'drawable/ic_launcher_foreground'),
                              ('BarqPcInstallerOverlay', 'mipmap/ic_launcher_foreground')):
        save(overlay, resource, front(a.glyphs, ICONS[overlay]['mipmap/ic_launcher'][0]), '' if resource.startswith('drawable') else '-anydpi-v26')
    for app, spec in APPS.items():
        save(f'../apps/{app}', 'mipmap/ic_launcher', icon(a.glyphs, *spec))
        save(f'../apps/{app}', 'drawable/ic_apps', small(a.glyphs, spec[0]), '')
    save('BarqDeskClockOverlay', 'mipmap/ic_launcher', clock())
    save('BarqDeskClockOverlay', 'mipmap/launcher_clock', clock())
    save('BarqEtarOverlay', 'mipmap/ic_launcher', calendar(font, 31))
    save('BarqEtarOverlay', 'mipmap/ic_launcher_round', calendar(font, 31))
    for day in range(1, 32):
        save('BarqEtarOverlay', f'drawable/logo_calendar_{day:02}_adaptive', calendar(font, day))
    print(f'{count + 38} icons')


if __name__ == '__main__':
    main()
