# Mended libraries for Windows programs

Windows programs run with [Wine](https://www.winehq.org) 11.0, which `assets/windows.sh` installs on the person's computer from its
makers' own packages. Small changes to six of its libraries make programs in Arabic and other right-to-left languages show as they do
on Windows, keep two kinds of programs from ending at the start, and let open programs follow the system into the dark:

| File | What was wrong |
|---|---|
| `comctl32/listview.c`, `trackbar.c`, `uxtheme/buffer.c` | Lists, sliders and buffered painting drew mirrored in mirrored windows |
| `comctl32/tab.c` | The names of tabs stayed black in a dark theme |
| `comctl32_v6/static.c` | The picture of a program, such as the banner of WinRAR's installer, was mirrored |
| `gdi32/dc.c`, `gdi32.spec`, `objects.c` | A program's own drawing in memory was mirrored on the screen: toolbars, icons and text of Notepad++ and WinRAR, for example |
| `gdi32/text.c` | Mixed Arabic and English text in mirrored windows came in the wrong order |
| `gdi32/objects.c`, `gdi32.spec` | OBS Studio and others that ask the graphics card for priority ended because a function was missing |
| `mscms/profile.c`, `mscms.spec` | Programs made with newer Qt versions, such as Telegram, ended because a function was missing |
| `uxtheme/system.c`, `win32u/sysparams.c`, `message.c`, `comctl32/listview.c` | A program that was open kept its colors and shapes when another one changed them for all |
| `win32u/window.c` | Parts of a mirrored window kept their old picture when it changed its size |

`windows.patch` has the changes and `build.sh` makes `mended.tar.xz` out of the original source and them. `scripts/image/build.sh` of
the main repository calls it and puts the result into the app (`assets/`), from where `barq-windows slim` lays it over the installed
libraries, only when their version is the same.

These libraries and the patch are under the GNU Lesser General Public License 2.1 or later, as the original is; the copyright of the
original belongs to its authors.
