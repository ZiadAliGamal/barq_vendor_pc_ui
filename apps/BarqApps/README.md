# Barq Apps: the App center

Adds what a system of its own cannot carry, one press each:

- **Google Play**: Google's services and the Play Store, laid over the system as an add-on that stays through updates.
- **ARM translator**: runs more of the apps and games that are made only for ARM processors, those for 32 bits too. It takes the place of the
  open one that the system has from the start, as an add-on like Google Play. Most large games, PUBG Mobile among them, need it.
- **Ubuntu programs**: Ubuntu 26.04 LTS in a container of the system. Twelve popular programs with a button each, a search in the
  other packages, and a double click on a `.deb` or an AppImage in Files. An AppImage becomes a package, so it is removed like one.
- **Windows programs**: a double click on an `.exe` or `.msi` in Files opens it; what an installer puts into the start menu of Windows
  appears in the start menu of Barq OS. They have the shapes and colors of Barq OS, light and dark with the system, also while they are open. Everything one can
  set for them is a page of Settings, *Windows programs*.

- **Mac programs**, an experiment: `.dmg`, `.pkg` and `.zip` files. Many run, but not all.
- **Startup apps**, a page of Settings: what opens when the person signs in, in a window or in the background, and which apps may start by
  themselves. Those of Windows are the ones in its registry (`Run`) and in its folder Startup; nothing else starts them here.
- **Speed of the systems**, a page of Settings under System: `speed/` is one test program, made for Android (x86_64 and ARM), Ubuntu, Windows and
  Mac. It does the same work in each and says what a program can do there. 100 % is Android; the result of all together is the geometric
  mean of calculating, memory, video and 3D. Small files and starting programs are shown, but do not count for it.
- **Fonts**: one folder for the programs of all three systems (`/usr/local/share/fonts/barq` in the container), with Microsoft's fonts for the
  web, those of a Windows on this computer's disks, and the person's own. They come before the free ones that stand in for them.

- **Number style**, a page of Settings under System, beside the languages, for languages with numerals of their own, and a question after such a language was
  chosen. The choice is a part of the system's language (`ar-EG-u-nu-latn`); `../../digits` gives it to every text.

Nothing of this is on the ISO. The computer downloads it when somebody turns it on, from its makers. One bar says how much of all that is
done, in percent, counted from what has really come and what is really installed (`core/Shares.kt`).

| | Download | On the disk | From |
|---|---|---|---|
| Google Play | about 200 MB | 0.2 GB | Google's own servers (`dl.google.com`): its system image of Android 17 for PCs, of which only the needed pieces are fetched |
| ARM translator | about 55 MB | 0.2 GB | Google's own servers, as above, and [github.com](https://github.com/SGNight/Arm-NativeBridge) for Intel's part |
| Ubuntu programs | about 300 MB | 1.2 GB | images.linuxcontainers.org and Ubuntu's own archive |
| Windows programs | about 750 MB more | 2.7 GB more | dl.winehq.org, Microsoft, github.com, nuget.org, pypi.org and Ubuntu's archive |
| Mac programs | about 330 MB more | 2 GB more | the builds of its makers, and Ubuntu's archive |

Every file from elsewhere than Ubuntu's archive has its SHA-256 in the source, Google's files and those of the ARM translator one by one. The makers of what runs Mac
programs keep a build for some days only; when the one that this was tried with is gone, the newest comes, checked with their own sums.

## What does not work

- **Google Play**: Google has not certified this system. A person can register the device's number on Google's page for that (the App
  center opens it), and then sign in. Some banking apps and protected videos may still refuse.
- **Windows programs**: drivers, most programs that look for cheating in games, and some large ones such as current versions of Microsoft
  Office and Adobe's.
- **Mac programs**: about half of those that were tried. One that closes at once says so in a notification.
- **Ubuntu programs**: snap packages. Ubuntu's Firefox and Chromium are such, so this app keeps their stubs out.

## How it works

The app runs with the system's user ID because two services of the base system answer nobody else: `pc-containerd` for containers (a
part of the Terminal) and `pc-installd`, which lays add-ons over the system (a part of the installer). It only ever touches the
containers of the user who is signed in.

| File | What |
|---|---|
| `src/…/Setup.kt`, `SetupService.kt` | Downloads, checks and unpacks Ubuntu, runs the scripts below, goes on while the window is closed |
| `src/…/core/Shares.kt`, `assets/watch.sh` | The percentage: every script has a table of what it does and how large each thing is |
| `src/…/Google.kt`, `core/Piece.kt`, `core/Erofs.kt` | Fetches the pieces of Google's image, takes the files out of them and makes the add-on, on the computer itself |
| `src/…/Arm.kt`, `core/Untar.kt`, `assets/arm.json`, `arm.prop`, `pc-arm-cpuinfo.*` | The same for the ARM translator: where each file is, its checksum, the bytes in it that are mended, and its settings |
| `src/…/AddOn.kt` | What both add-ons share |
| `src/…/Installer.kt` | Hands the add-on to the installer's service, which lays it over the system |
| `src/…/GoogleActivity.kt` | The same for the first setup's page about Google Play |
| `src/…/Containers.kt` | The protocol of the service for containers |
| `src/…/Windows.kt`, `WindowsActivity.kt`, `ui/WindowsPage.kt` | The page in Settings |
| `src/…/Digits.kt`, `DigitsActivity.kt`, `ui/DigitsPage.kt` | The shape of numbers |
| `SystemLook` in `src/…/Windows.kt` | What programs in the container get to know about the system: dark or light, its color, scale and numerals. The start menu hands them the same in `$BARQ_LOOK` |
| `src/…/Startup.kt`, `StartupActivity.kt`, `ui/StartupPage.kt` | Startup apps |
| `assets/mac.sh`, `assets/barq-mac` | Sets up what runs Mac programs, installs them, and keeps the start menu |
| `src/…/OpenActivity.kt`, `Files.kt` | A file from Files or Downloads, opened or installed |
| `assets/common.sh` | In front of every script: how they tell the app how far they are |
| `assets/ubuntu.sh`, `windows.sh`, `deb.sh`, `appimage.sh`, `packages.sh`, `fonts.sh` | What runs as root in the container |
| `src/…/Speed.kt`, `core/Speeds.kt`, `ui/SpeedPage.kt`, `speed/` | Speed of the systems |
| `src/…/Fonts.kt`, `ui/FontsPage.kt` | Fonts |
| `assets/barq-windows` | In the container: every setting, opens programs, brings their start menu entries over, starts their uninstallers |
| `assets/barq-look.py` | The look of Barq OS as a visual style, made on the computer |
| `assets/barq-fonts.py` | Free fonts under the names of Windows' own, with Arabic letters that join as they should |
| `assets/barq-names.py` | Our name and icon in the system's own small windows; notices about copyright and license stay as they are |
| `mended/` | Changes in what runs Windows programs ([README](mended/README.md)) and Mac programs ([README](mended/mac/README.md)) |

What runs Windows programs, and everything else that is downloaded, is named with its source in
[licenses and sources](https://github.com/ZiadAliGamal/barq-os/blob/main/docs/licenses.md). Microsoft's own libraries for programs made
with Visual C++ and for DirectX 9 to 11 come from Microsoft, under its license.

## Build and test

The system's build takes it along (`Android.bp`), and so does `scripts/image/build.sh` of the main repository, with Gradle. By hand, from
that repository, with an `ANDROID_HOME` as `build.sh` makes it:

```sh
barq_connect_android/gradlew -p scripts/image/apps -Psrc="$PWD/barq_vendor_pc_ui/apps/BarqApps" testDebugUnitTest assembleRelease
```
