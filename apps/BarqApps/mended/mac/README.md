# Parts for Mac programs

Mac programs run with [Darling](https://github.com/darlinghq/darling), which `assets/mac.sh` installs from its makers' own builds. Five small
libraries of ours, 20 KB together, add what it lacks for browsers and for programs made with Qt 6 and SDL, such as video editors and
games, and mend some of what it does:

| File | What was missing or wrong |
|---|---|
| `parts.m` | Functions, names and one class that programs link to and that no library had, so they ended before their first window |
| `parts.m`, `embedded.m` | Names that Google Chrome, Firefox and other programs of today link to, and a framework that did not exist |
| `parts.m` | The list of kinds of pictures that can be written, and the fonts for letters that a font does not have, came empty and ended the program |
| `parts.m` | A program that started others stood still for good when one of them ended in the wrong moment |
| `parts.m`, `shaders.h` | Browsers, and the many programs made of one, drew everything with the processor: the compiler for programs of the graphics chip refused what they write, or ended them |
| `parts.m` | Every page with a font that has axes (weight, width) ended its tab, and the code editor its window |
| `pip.m` | Players that are linked to the framework for the small window over the others did not start |
| `core.m` | A name that programs link to was missing in the lowest library |
| `windows.m` | The colors of the system were thrown away while programs still used them |
| `windows.m` | Views that draw by themselves were never asked to, so windows stayed empty |
| `windows.m` | Drawing with OpenGL went into the wrong picture, was never shown, or stood a title bar too high |
| `windows.m` | Games made with SDL ended, because a window went on using a view that was gone |
| `windows.m` | A method that the layer does not have yet ended every program that called it. Now it answers with nothing, and the program goes on |
| `windows.m` | Two classes that browsers change, downloads that go on in the background, and the colors that a screen can show were missing |
| `windows.m` | Browsers ended when a film went to full screen, the window's three buttons stood in front of it, and films were empty places where the graphics chip draws |
| `windows.m` | Lists to choose from on the pages of a browser did not open |
| `windows.m` | A program that shows web pages ended while it made the view for them |
| `windows.m` | Clicks and keys got lost, because events could not be copied or asked for their keys |

`assets/barq-mend.py` hooks them into the libraries of the layer in which programs look for these things, and renames one of its own
messages that Qt has a different one for. It also changes one byte of the layer's loader: programs built with Apple's newer tools leave it to
the loader to write the addresses of shared C++ names, and it passed over those that only one library has. Large programs such as
Blender ended at the start because of that. And the loader looks for a name in all libraries when it is not in the one that the program
says: macOS has moved some of them since, and every program made with today's tools ended because of that. When no library has a name the program
starts all the same, as most of those are for something that it does seldom or never: the function answers with nothing. `build.sh` builds them; `stubs/` has the names of what they use, nothing of Apple's.

All of it is written for Barq OS and is under the Apache License 2.0.
