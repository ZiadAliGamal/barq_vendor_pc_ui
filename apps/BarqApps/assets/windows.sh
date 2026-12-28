# Windows programs in the Ubuntu container: what runs them, the folder that they see as their computer, the libraries that they
# expect, and the look of Barq OS. The files beside this one come first, into /usr/local/lib/barq (Setup.kt). Every step can be
# repeated: a setup that was interrupted goes on, and after an update of Barq OS it only does what is new.
LAYER=11.0.0.0 MONO=10.4.1 GECKO=2.47.4 FONTTOOLS=4.69.1
TOOLS=/usr/local/lib/barq WINDOWS=/var/lib/barq/windows SHARED=/opt/wine-stable/share/wine LOADED=/var/cache/barq/windows
FONTS=/usr/share/fonts/truetype/barq
FETCHED=$LOADED

shares '
    lists                   3   5
    layer                 386 100
    selawik.zip             1   0
    symbols.zip             1   0
    fonttools.whl           1   1
    mono.tar.xz            40  12
    gecko64.tar.xz         42  10
    gecko32.tar.xz         43  10
    folder                  0  50
    look                    0  15
    letters                 0  75
    vc2022x86.exe          14  35
    vc2022x64.exe          26  35
    vc2013x86.exe           7  35
    vc2013x64.exe           7  35
    vc2012x86.exe           7  35
    vc2012x64.exe           7  35
    vc2010x86.exe           9  45
    vc2010x64.exe          10  45
    vc2008x86.exe           4  40
    vc2008x64.exe           5  40
    vc2005x86.exe           3  50
    vc2005x64.exe           3  50
    net10x86.exe           56  35
    net10x64.exe           60  35
    d3dcompiler_47.dll      4   0
    d3dcompiler_47_32.dll   4   0
    directx.exe           100   0
    directx                 0  20
    dxvk.tar.gz            19   0
    vkd3d.tar.zst           6   0
    graphics                0   5
'

# A file that its maker took away or changed is no reason to stop when things go without it: get NAME URL SHA256
get() {
    fetch "$2" "$3" "$1" && return
    recent | grep -qE ' (403|404|410) |Hash Sum mismatch' || fail offline
    return 1
}

# The setup may run without a screen, and libraries want one that nobody sees.
windows() { as_person env DISPLAY=:97 WAYLAND_DISPLAY= SAYS=1 barq-windows "$@"; }

step packages
install -m 755 "$TOOLS/barq-windows" /usr/local/bin/barq-windows && install -m 644 "$TOOLS/barq-windows.asc" /etc/apt/keyrings/barq-windows.asc &&
    install -d -o 1000 -g 1000 /var/lib/barq "$WINDOWS" /var/cache/barq "$LOADED" || fail windows_folder
cat >/etc/apt/sources.list.d/barq-windows.sources <<'SOURCE'
Types: deb
URIs: https://dl.winehq.org/wine-builds/ubuntu
Suites: resolute
Components: main
Architectures: amd64
Signed-By: /etc/apt/keyrings/barq-windows.asc
SOURCE
awake || fail windows_folder
# The version that the other parts fit; an update of Barq OS brings the next one.
cat >/etc/apt/preferences.d/barq-windows <<PIN
Package: winehq-stable wine-stable*
Pin: version $LAYER*
Pin-Priority: 1001
PIN
# Libraries of it that this project mended (mended/README.md); `slim` puts them in their place.
if [ -e "$TOOLS/mended.tar.xz" ]; then
    command -v xz || { packages update && packages install xz-utils; } || fail offline
    rm -rf "$TOOLS/mended" && mkdir -p "$TOOLS/mended" && tar -C "$TOOLS/mended" -xJf "$TOOLS/mended.tar.xz" && touch "$TOOLS/mended/version" ||
        fail windows_folder
    # What is new of them helps at once, also when the rest has to wait for the network.
    [ -e /opt/wine-stable/bin/wine ] && barq-windows slim
fi
# What changes the look of open programs is packed with the test program.
if [ -e "$TOOLS/speed.tar.xz" ]; then tar -C "$TOOLS" -xJf "$TOOLS/speed.tar.xz" --no-same-owner ./look.exe || fail windows_folder; fi
# Takes out what only its developers need, after every change of it.
echo 'DPkg::Post-Invoke { "/usr/local/bin/barq-windows slim >/dev/null 2>&1 || true"; };' >/etc/apt/apt.conf.d/90barq-windows
share lists
packages update || fail offline
share layer
packages install --no-install-recommends winehq-stable binutils python3 python3-gi xz-utils zstd unzip cabextract xvfb vulkan-tools mesa-vulkan-drivers libgl1 libegl1 \
    libvulkan1 libdbus-1-3 libfontconfig1 libfreetype6 libglu1-mesa libgnutls30t64 libgssapi-krb5-2 libkrb5-3 libodbc2 libsdl2-2.0-0 libcups2t64 libv4l-0t64 \
    libxcomposite1 libxcursor1 libxfixes3 libxi6 libxinerama1 libxrandr2 libxrender1 libxxf86vm1 gstreamer1.0-plugins-base gstreamer1.0-plugins-good \
    gstreamer1.0-plugins-bad gstreamer1.0-plugins-ugly gstreamer1.0-libav ca-certificates locales \
    fonts-noto-core fonts-noto-ui-core fonts-noto-color-emoji fonts-liberation fonts-dejavu-core fonts-dejavu-extra fonts-crosextra-carlito \
    fonts-crosextra-caladea fonts-droid-fallback || fail packages
packages clean
barq-windows slim || fail packages

# Free fonts in the place of Windows' own, from their makers.
step fonts
if [ ! -s "$FONTS/symbols.ttf" ]; then
    fetch https://github.com/microsoft/Selawik/releases/download/1.01/Selawik_Release.zip 3f62c51e05e3b5a1e6241cf92a371f0be2ea1183aa87b30718bbd40832a8d423 selawik.zip &&
        fetch https://www.nuget.org/api/v2/package/Uno.Fonts.Fluent/2.8.1 6c2b45dee77f5407bce69d7340663489d8a012d3f4701c03e2146b182a3f84e8 symbols.zip || fail offline
    install -d "$FONTS" && unzip -q -o -j "$FETCHED/selawik.zip" '*.ttf' -d "$FONTS" &&
        unzip -q -p "$FETCHED/symbols.zip" '*/uno-fluentui-assets.ttf' >"$FONTS/symbols.ttf" && chmod 644 "$FONTS"/*.ttf || fail fonts
    fc-cache -s
fi
if [ ! -e "$TOOLS/fonttools.whl" ]; then
    fetch "https://files.pythonhosted.org/packages/43/ef/3575cacafe63d7d78b639e815bb3637cd0a66c6365efc5aed636a92cdb12/fonttools-$FONTTOOLS-py3-none-any.whl" \
        20e9dfac71694d9eeae48bb53c877bdf43b914794d69a769940728a1929cc835 fonttools.whl || fail offline
    install -m 644 "$FETCHED/fonttools.whl" "$TOOLS/fonttools.whl" || fail fonts
fi

# Programs made with .NET, a large part of all, and web pages inside of programs. Ready to use, for every Windows folder.
step dotnet
shared() { # FOLDER NAME FILE URL SHA256
    [ -e "$SHARED/$1/$2" ] && return
    fetch "$4" "$5" "$3" || fail offline
    # Under another name until all of it is there.
    rm -rf "${SHARED:?}/$1/new" && mkdir -p "$SHARED/$1/new" && unpack "$FETCHED/$3" "$SHARED/$1/new" && mv "$SHARED/$1/new/$2" "$SHARED/$1/" || fail dotnet
    rm -rf "${SHARED:?}/$1/new" "${FETCHED:?}/${3:?}"
}
shared mono "wine-mono-$MONO" mono.tar.xz "https://dl.winehq.org/wine/wine-mono/$MONO/wine-mono-$MONO-x86.tar.xz" \
    a16606ef0724202e6a6848ece6e0cbba64d11e2f11aefe744af1d93c6d9f99bb
python3 "$TOOLS/net.py" "$SHARED/mono/wine-mono-$MONO"
shared gecko "wine-gecko-$GECKO-x86_64" gecko64.tar.xz "https://dl.winehq.org/wine/wine-gecko/$GECKO/wine-gecko-$GECKO-x86_64.tar.xz" \
    fd88fc7e537d058d7a8abf0c1ebc90c574892a466de86706a26d254710a82814
shared gecko "wine-gecko-$GECKO-x86" gecko32.tar.xz "https://dl.winehq.org/wine/wine-gecko/$GECKO/wine-gecko-$GECKO-x86.tar.xz" \
    2cfc8d5c948602e21eff8a78613e1826f2d033df9672cace87fed56e8310afb6

step windows_folder
Xvfb :97 -screen 0 1024x768x24 -nolisten tcp &
SCREEN=$!
trap 'kill $SCREEN' EXIT
# Stopped by the person: the terminal that this runs in closes.
trap 'exit 1' HUP TERM
for _ in $(seq 100); do [ -e /tmp/.X11-unix/X97 ] && break; sleep 0.1; done
windows prepare || fail windows_folder
windows menu

# What programs bring along or miss, from Microsoft itself and under its license. A program that needs one of them can still
# bring its own, so one that does not install here is no reason to stop: the settings show it and install it again.
step libraries
MICROSOFT=https://download.microsoft.com/download STUDIO=https://download.visualstudio.microsoft.com/download/pr
missing() { ! windows parts | grep -q "^$1	yes"; }
library() { # PART FILE URL SHA256
    get "$2" "$3" "$4" && windows part "$1" "$2"
}
if missing vc2022; then
    library vc2022 vc2022x86.exe "$STUDIO/ced55bd0-7b56-4221-832d-ba87f2f40e8c/0C09F2611660441084CE0DF425C51C11E147E6447963C3690F97E0B25C55ED64/VC_redist.x86.exe" \
        0c09f2611660441084ce0df425c51c11e147e6447963c3690f97e0b25c55ed64
    library vc2022 vc2022x64.exe "$STUDIO/ced55bd0-7b56-4221-832d-ba87f2f40e8c/CC0FF0EB1DC3F5188AE6300FAEF32BF5BEEBA4BDD6E8E445A9184072096B713B/VC_redist.x64.exe" \
        cc0ff0eb1dc3f5188ae6300faef32bf5beeba4bdd6e8e445a9184072096b713b
fi
if missing vc2013; then
    library vc2013 vc2013x86.exe "$STUDIO/10912113/5da66ddebb0ad32ebd4b922fd82e8e25/vcredist_x86.exe" 53b605d1100ab0a88b867447bbf9274b5938125024ba01f5105a9e178a3dcdbd
    library vc2013 vc2013x64.exe "$STUDIO/10912041/cee5d6bca2ddbcd039da727bf4acb48a/vcredist_x64.exe" a4bba7701e355ae29c403431f871a537897c363e215cafe706615e270984f17c
fi
if missing vc2012; then
    library vc2012 vc2012x86.exe "$MICROSOFT/1/6/B/16B06F60-3B20-4FF2-B699-5E9B7962F9AE/VSU_4/vcredist_x86.exe" b924ad8062eaf4e70437c8be50fa612162795ff0839479546ce907ffa8d6e386
    library vc2012 vc2012x64.exe "$MICROSOFT/1/6/B/16B06F60-3B20-4FF2-B699-5E9B7962F9AE/VSU_4/vcredist_x64.exe" 681be3e5ba9fd3da02c09d7e565adfa078640ed66a0d58583efad2c1e3cc4064
fi
if missing vc2010; then
    library vc2010 vc2010x86.exe "$MICROSOFT/1/6/5/165255E7-1014-4D0A-B094-B6A430A6BFFC/vcredist_x86.exe" 99dce3c841cc6028560830f7866c9ce2928c98cf3256892ef8e6cf755147b0d8
    library vc2010 vc2010x64.exe "$MICROSOFT/1/6/5/165255E7-1014-4D0A-B094-B6A430A6BFFC/vcredist_x64.exe" f3b7a76d84d23f91957aa18456a14b4e90609e4ce8194c5653384ed38dada6f3
fi
if missing vc2008; then
    library vc2008 vc2008x86.exe "$MICROSOFT/5/D/8/5D8C65CB-C849-4025-8E95-C3966CAFD8AE/vcredist_x86.exe" 8742bcbf24ef328a72d2a27b693cc7071e38d3bb4b9b44dec42aa3d2c8d61d92
    library vc2008 vc2008x64.exe "$MICROSOFT/5/D/8/5D8C65CB-C849-4025-8E95-C3966CAFD8AE/vcredist_x64.exe" c5e273a4a16ab4d5471e91c7477719a2f45ddadb76c7f98a38fa5074a6838654
fi
if missing vc2005; then
    library vc2005 vc2005x86.exe "$MICROSOFT/8/B/4/8B42259F-5D70-43F4-AC2E-4B208FD8D66A/vcredist_x86.EXE" 8648c5fc29c44b9112fe52f9a33f80e7fc42d10f3b5b42b2121542a13e44adfd
    library vc2005 vc2005x64.exe "$MICROSOFT/8/B/4/8B42259F-5D70-43F4-AC2E-4B208FD8D66A/vcredist_x64.EXE" 4487570bd86e2e1aac29db2a1d0a91eb63361fcaac570808eb327cd4e0e2240d
fi
# .NET as it is made today, for programs of both kinds; the one for older programs (mono) is in the step above.
if missing net10; then
    NET=https://builds.dotnet.microsoft.com/dotnet/WindowsDesktop/10.0.16/windowsdesktop-runtime-10.0.16-win
    library net10 net10x86.exe "$NET-x86.exe" 4c2f5f103cabe571433fd5dea6e8bea2bb7a9128580d4f379cd1cbe5c4e7c1a6
    library net10 net10x64.exe "$NET-x64.exe" cb64d47d25e65b95d9a33acacabc8742bf432db2cc687e0642765566fc3a3fd3
fi
if missing directx; then
    COMPILER=https://raw.githubusercontent.com/mozilla/fxc2/master/dll
    get d3dcompiler_47.dll "$COMPILER/d3dcompiler_47.dll" 4432bbd1a390874f3f0a503d45cc48d346abc3a8c0213c289f4b615bf0ee84f3
    get d3dcompiler_47_32.dll "$COMPILER/d3dcompiler_47_32.dll" 2ad0d4987fc4624566b190e747c9d95038443956ed816abfd1e2d389b5ec0851
    if get directx.exe "$MICROSOFT/8/4/A/84A35BF1-DAFE-4AE8-82AF-AD2AE20B6B14/directx_Jun2010_redist.exe" 053f76dcbb28802e23341b6a787e3b0791c0fa5c8d4d011b1044172dbf89c73b; then
        chown 1000:1000 "$LOADED"/*
        share directx
        windows part directx
    fi
fi

# Direct3D 8 to 12 on Vulkan: games run far better with it. Which version depends on what the graphics chip can do; without a chip
# that has Vulkan it stays with OpenGL. Of two chips the better one counts, with its own driver. It is asked without a screen: when one
# is named that is not there yet, as after the start of the computer, vulkaninfo tells about no chip at all.
step graphics
CHIPS=$(env -u DISPLAY -u WAYLAND_DISPLAY vulkaninfo --summary)
CAN=$(printf '%s\n' "$CHIPS" | awk 'function take() {if (!cpu && radv && can == 103) can = 104; if (!cpu && can > best) best = can; can = cpu = radv = 0}
    /^GPU[0-9]+:/ {take()} /apiVersion/ {split($3, part, "."); can = part[1] * 100 + part[2]} /deviceType/ && /CPU/ {cpu = 1}
    /driverName/ && /radv/ {radv = 1} END {take(); print best + 0}')
if [ "$CAN" -ge 104 ]; then DXVK=3.2.1 DXVK_SUM=18798917339c189a6b310f7f72a52fb85bbffc3b2c947b7934b5d271e522405c
elif [ "$CAN" -ge 103 ]; then DXVK=2.7.1 DXVK_SUM=d85ce7c79f57ecd765aaa1b9e7007cb875e6fde9f6d331df799bce73d513ce87
elif [ "$CAN" -ge 101 ]; then DXVK=1.10.3 DXVK_SUM=8d1a3c912761b450c879f98478ae64f6f6639e40ce6848170a0f6b8596fd53c6
else DXVK=none; fi
VKD3D=3.1
[ "$CAN" -ge 103 ] || VKD3D=none
# "graphics" names what is there; what could not be downloaded is not in it and comes the next time.
HERE=$(cat "$WINDOWS/graphics")
# The processor alone counts as one, so there always is one: without an answer it stays as it is.
if ! printf '%s\n' "$CHIPS" | grep -q '^GPU'; then echo "vulkaninfo said nothing"
elif [ "$DXVK" = none ]; then
    # The disk is in another computer now.
    [ -z "$HERE" ] || { windows part vulkan off && rm -f "$WINDOWS/graphics"; }
elif [ "$HERE" != "$DXVK $VKD3D" ] &&
    get dxvk.tar.gz "https://github.com/doitsujin/dxvk/releases/download/v$DXVK/dxvk-$DXVK.tar.gz" "$DXVK_SUM"; then
    rm -rf "$LOADED/vulkan" "$LOADED/vkd3d"
    mkdir -p "$LOADED/vulkan" && tar -C "$LOADED/vulkan" --strip-components=1 -xzf "$FETCHED/dxvk.tar.gz" || fail graphics
    if [ "$VKD3D" = none ]; then :
    elif get vkd3d.tar.zst "https://github.com/HansKristian-Work/vkd3d-proton/releases/download/v$VKD3D/vkd3d-proton-$VKD3D.tar.zst" \
        b85ea8219b71093a3924913dd7aae6172333dc0c069983ed510816d67f02120b; then
        mkdir -p "$LOADED/vkd3d" && tar -C "$LOADED/vkd3d" --strip-components=1 --zstd -xf "$FETCHED/vkd3d.tar.zst" &&
            cp "$LOADED"/vkd3d/x64/*.dll "$LOADED/vulkan/x64/" && cp "$LOADED"/vkd3d/x86/*.dll "$LOADED/vulkan/x32/" || fail graphics
    else VKD3D=missing; fi
    share graphics
    chown -R 1000:1000 "$LOADED/vulkan" && windows part vulkan && echo "$DXVK $VKD3D" | as_person tee "$WINDOWS/graphics" || fail graphics
fi
windows rest
rm -rf /var/cache/barq/windows
finish
