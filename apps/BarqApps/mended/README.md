# Mended libraries for Windows programs

Windows programs run with [Wine](https://www.winehq.org) 11.0, which `assets/windows.sh` installs on the person's computer from its
makers' own packages. Small changes to 27 of its libraries and to its Notepad make programs in Arabic and other right-to-left languages show as they do
on Windows, keep two kinds of programs from ending at the start, let open programs follow the system into the dark, let Google Chrome and
other browsers install, draw and play films, and keep them and other large programs from filling the memory:

| File | What was wrong |
|---|---|
| `comctl32/listview.c`, `trackbar.c`, `uxtheme/buffer.c` | Lists, sliders and buffered painting drew mirrored in mirrored windows |
| `comctl32/tab.c` | The names of tabs stayed black in a dark theme |
| `comctl32_v6/static.c` | The picture of a program, such as the banner of WinRAR's installer, was mirrored |
| `gdi32/dc.c`, `gdi32.spec`, `objects.c` | A program's own drawing in memory was mirrored on the screen: toolbars, icons and text of Notepad++ and WinRAR, for example |
| `gdi32/text.c` | Mixed Arabic and English text in mirrored windows came in the wrong order |
| `gdi32/objects.c`, `gdi32.spec` | OBS Studio and others that ask the graphics card for priority ended because a function was missing |
| `gdiplus/graphics.c` | Text that a program draws with GDI+, as those made with .NET do and all that write into a picture, a report or for the printer: Arabic came into pictures as single letters in the wrong order, the choice "from right to left" did nothing, so labels and buttons stood on the left with their full stop at the wrong end, and the line below a menu's letter was missing. The letters go through Uniscribe now, and what is measured is what is drawn |
| `mscms/profile.c`, `mscms.spec` | Programs made with newer Qt versions, such as Telegram, ended because a function was missing |
| `uxtheme/system.c`, `win32u/sysparams.c`, `message.c`, `comctl32/listview.c` | A program that was open kept its colors and shapes when another one changed them for all |
| `combase/rpc.c` | The name of a service had room for 38 characters: Chrome's installer ended with the error 0x124fb |
| `advapi32/security.c` | The permissions of a registry key could not be changed through a handle that was opened without that right; Windows opens it again |
| `rpcrt4/ndr_typelib.c` | Interfaces with texts among their arguments could not be called in another process |
| `winhttp/request.c`, `session.c` | A line of a server's answer was cut after 1,460 characters, so the signature of Chrome's updates was never right; the system's proxy was not used when a program left the choice to Windows |
| `shcore/main.c` | Every computer was said to belong to a company's domain: "Your browser is managed by your organization" |
| `ntdll/unix/virtual.c` | Every process had a copy of its own of a large program's file, 330 MB for each of the ten processes of Chrome: most programs are linked in a way that cannot be mapped. The parts are now written once into `images/` of the Windows folder, in a way that can, and all share them |
| `ntdll/unix/virtual.c` | The table of what may be done with each page was written also for addresses that a program only reserved: 250 to 600 MB for every tab of a browser. A new tab page of Chrome took 5.1 GB with these two, now it takes 0.75 GB |
| `winex11.drv/init.c`, `window.c` | What one process drew for the window of another, as in all browsers, was copied there before the picture was ready, so it came one picture late and not evenly, and a few pixels too far to the left. It is drawn into that window itself now |
| `winex11.drv/init.c`, `window.c` | What the graphics chip drew for a window of another process was not shown: white menus in browsers. Their menus have see-through corners and shadows |
| `winex11.drv/window.c` | A maximized window could not be pulled off its place by its title bar |
| `ntdll/unix/system.c`, `kernel32/powermgnt.c` | The computer did not know that a program plays a film, so the screen went off in the middle of it. `barq-awake` (`assets/barq-awake.py`) now tells the desktop, until the film stops or the program ends |
| `wshom.ocx/shell.c` | Scripts and installers could ask for three of the 17 folders that Windows names for them, so some made no shortcut in the start menu |
| `wintypes/storage.c`, `windows.storage/streams.c`, `bcp47langs/main.c`, `setupapi/stubs.c` | Functions that said "done" and gave nothing back; a program that believes that ends. They say now that they are not there |
| `ntdll/loader.c`, `exception.c`, `unix/loader.c`, and `missing.pl` | A program that called a function which is not there ended at once, also when it could do without: most of those are new functions of Windows that programs only try. Now the program goes on, and hears that there is no such function. For 32-bit programs that needs the number of its arguments: `missing.pl` makes a list of them out of the compiler's own files |
| `user32`, `kernelbase`, `kernel32`, `advapi32`, `combase`, `propsys`, `userenv`, `powrprof`, `uiautomationcore` | 40 functions that well-known programs link to were missing or only a name, and calling one ends the program. Those for touch and pens, for example, are called by all programs made with Qt when a finger touches the screen |
| `notepad/dialog.c`, `main.c` | Notepad read every file without a mark in front as if it came from the Windows of 1995: Arabic texts of all other programs were signs without a meaning, and those that it wrote were so for the others. It takes them for UTF-8 now, as the Notepad of Windows 10 does, and writes that |
| `win32u/window.c` | A program that draws its own title bar, as browsers do for their tabs, got a second one over it |
| `win32u/window.c` | Parts of a mirrored window kept their old picture when it changed its size |

The last ones were not found by trying programs but by comparing: all functions that 23 well-known programs with 1,300 files want from Windows,
with what is there, what is only a name, and what says in its own code that it does nothing. The media keys of Windows are left out altogether
(`windows.media.mediacontrol` in `assets/barq-windows`): only half of them is there, and every browser ended with the first film.

`windows.patch` has the changes and `build.sh` makes `mended.tar.xz` out of the original source and them. `scripts/image/build.sh` of
the main repository calls it and puts the result into the app (`assets/`), from where `barq-windows slim` lays it over the installed
libraries, only when their version is the same.

These libraries and the patch are under the GNU Lesser General Public License 2.1 or later, as the original is; the copyright of the
original belongs to its authors.
