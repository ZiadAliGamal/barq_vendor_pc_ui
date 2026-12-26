# vendor/barq/ui

The look of [Barq OS](https://github.com/ZiadAliGamal/barq-os), and its languages: colors, icons, wallpapers, names, fonts and start
screen.

| Path | What |
|---|---|
| `barq_ui.mk` | Product makefile, inherited by `device/barq/barq_x86_64/barq_x86_64.mk` |
| `overlay/` | One overlay for each app of the system: icon, name, colors, and in `values-ar` and `values-<language>` the texts that the app does not have in that language. The main repository's `scripts/names.py` writes the `names.xml` files |
| `icons/make_icons.py` | Makes the app icons: a white glyph (Material Symbols) on a two-color ground, one shape for all |
| `wallpapers/` | `wall.c` draws 22 scenes, `make_wallpapers.py` makes the default wallpaper and the 24 of Wallpaper & style |
| `bootanimation/` | `generate_bootanim.py` draws the animation from the logos, or repacks a finished one |
| `fonts/` | Google Sans for Arabic (SIL Open Font License) |
| `digits/` | The shape of numbers, 123 or those of the language, in every text on the screen. The main repository's `scripts/image/digits.py` puts it in front of Android's text library |
| `defaults/` | Settings that no overlay reaches, written once on the first start |
| `branding/` | Logos made by the workspace's `scripts/sync_branding.py`. Do not edit them here |
| `tests/` | Host tests: `ANDROID_BUILD_TOP=<tree> python3 -m unittest discover tests` |

## Translations

Arabic is written by hand. The other languages have what people had translated for Android and ChromeOS already, and the rest from
translation models that were taught with it. When something is wrong in your language, change it in `values-<language>/strings.xml` of the
app's overlay and send it: signs such as `%1$s` have to stay, and `%%` is a percent sign in texts that have them.

## Colors

The logo's royal blue `#2563EB` and sky `#38BDF8`, on slate from `#0F172A` to `#F8FAFC`. Android makes the palette of buttons,
switches and panels from one seed color: `#2E90F1`, the middle of the logo's gradient. From the royal blue itself it would make
light tints that are lavender, and its usual styles add purple beside any blue, so a patch in `frameworks/libs/systemui` keeps the
palette in one family. A test keeps purple out of every file here.

## Wallpapers

`wallpapers/make_wallpapers.py` needs a C compiler and Pillow and takes under a minute. The pictures of the app are made, not
kept in Git; the default one is. `--sheet FILE.png` shows all of them on one page.
