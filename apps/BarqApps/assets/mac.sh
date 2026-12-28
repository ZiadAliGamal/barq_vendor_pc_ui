# Programs for Mac in the Ubuntu container: the layer that runs them (Darling), and the libraries that it draws with. The files beside
# this one come first, into /usr/local/lib/barq (Setup.kt).
shares '
    lists          1   4
    libraries     56  35
    host.tar.xz    7   0
    macho.tar.xz 295   0
    host           0   2
    macho          0  90
    folder         0  15
'
TOOLS=/usr/local/lib/barq PLACE=/var/lib/barq/mac
STORE=https://objectstorage.eu-frankfurt-1.oraclecloud.com/n/frkl6trjljgg/b/darlinghq/o
# The build that this version was tried with.
TRIED=nightly/20261227/darling-20261227-adb2b703fd
BUILD=$TRIED
HOSTSUM=4037b74e93b3d9375d122aba8a498055e508bb8e9a54bff78fb8806e2db89746
MACHOSUM=42d3a2602d315a938bdb62632bbd89b22d53de7bc46f04cb115eef7e5b69989d

step packages
awake && install -m 755 "$TOOLS/barq-mac" /usr/local/bin/barq-mac && install -d -o 1000 -g 1000 /var/lib/barq "$PLACE" || fail mac
share lists
packages update || fail offline
share libraries
# libllvm21: without it no program for Mac draws with the graphics chip, and browsers draw all of a page and its films with the processor.
packages install --no-install-recommends python3 python3-gi libllvm21 7zip xz-utils libnotify-bin libgl1 libegl1 libegl-mesa0 libgl1-mesa-dri libx11-6 libxext6 libxrandr2 \
    libxcursor1 libxkbfile1 libxi6 libxfixes3 libwayland-client0 libwayland-egl1 libwayland-cursor0 libxkbcommon0 libvulkan1 mesa-vulkan-drivers \
    libfontconfig1 libfreetype6 libcairo2 libasound2t64 libpulse0 libdbus-1-3 libjpeg-turbo8 libpng16-16t64 libtiff6 libgif7 libudev1 libavcodec62 \
    libavformat62 libswresample6 libgtk-3-0t64 fonts-liberation fonts-noto-core || fail packages
packages clean

step mac_layer
address() { echo "$STORE/$(echo "$1" | sed 's|/|%2F|g')"; }
small() { BEGAN=$(stat -c %s "$LOG"); /usr/lib/apt/apt-helper download-file "$1" "$2"; }
# Or one that did not start on this computer: then the one from before stays, until a version of Barq OS brings another.
is_there() { [ "$(cat /opt/darling/.barq)" = "$BUILD" ] || [ "$(cat /opt/darling/.refused)" = "$BUILD" ]; }
# A new one is unpacked and mended beside the one that is here, and takes its place when all of it is ready. The old one goes when the
# new one has started. When the computer went off in the middle, it goes on from where it was.
NEW=/opt/.barq-new OLD=/opt/.barq-old
if [ -e "$OLD" ] && [ ! -e /opt/darling ]; then mv -T "$OLD" /opt/darling || fail mac; fi
if ! is_there; then
    mkdir -p "$FETCHED"
    # Its makers keep a build for some days only. When this one is gone the newest takes its place, with the sums that they give; one that
    # is here already and no older stays. A network that fails is not that: then it waits for the next time.
    if ! small "$(address "$BUILD-SHA256SUMS")" "$FETCHED/mac.sums"; then
        recent | grep -qE ' (403|404|410) ' || fail offline
        day() { echo "$1" | sed -n 's|^nightly/\([0-9]*\)/.*|\1|p'; }
        HERE=$(cat /opt/darling/.barq)
        if [ "$(day "${HERE:-nightly/0/}")" -ge "$(day "$TRIED")" ]; then
            BUILD=$HERE
        else
            small "$STORE?prefix=nightly/&fields=name&limit=1000" "$FETCHED/mac.list" || fail offline
            BUILD=$(grep -o 'nightly/[0-9]*/darling-[0-9]*-[0-9a-f]*-SHA256SUMS' "$FETCHED/mac.list" | sort | tail -1 | sed 's/-SHA256SUMS$//')
            [ -n "$BUILD" ] && small "$(address "$BUILD-SHA256SUMS")" "$FETCHED/mac.sums" || fail offline
            HOSTSUM=$(awk '/host-x86_64/ {print $1}' "$FETCHED/mac.sums") MACHOSUM=$(awk '/macho/ {print $1}' "$FETCHED/mac.sums")
        fi
    fi
fi
LAYER=/opt/darling
if ! is_there; then
    LAYER=$NEW/opt/darling
    if [ "$(cat "$LAYER/.barq")" != "$BUILD" ]; then
        rm -rf "$NEW"
        # Both together need three gigabytes. Without them the one that works is worth more than a new one.
        if [ -e /opt/darling ] && [ "$(df --output=avail -k /opt | tail -1)" -lt 3300000 ]; then echo "@fail space" >&3; exit 1; fi
        fetch "$(address "$BUILD-host-x86_64.tar.xz")" "$HOSTSUM" host.tar.xz && fetch "$(address "$BUILD-macho.tar.xz")" "$MACHOSUM" macho.tar.xz || fail offline
        share host
        mkdir -p "$NEW" && unpack "$FETCHED/host.tar.xz" "$NEW" || fail mac
        share macho
        unpack "$FETCHED/macho.tar.xz" "$NEW" && [ -e "$LAYER/bin/darling" ] || fail mac
    fi
fi
rm -f "$FETCHED"/host.tar.xz "$FETCHED"/macho.tar.xz "$FETCHED"/mac.*
[ "$LAYER" != /opt/darling ] || BUILD=$(cat /opt/darling/.barq)

# Parts of macOS that the layer lacks, and that browsers and programs made with Qt need among others (mended/mac/README.md).
step mac_parts
if [ -e "$TOOLS/mac-parts.tar.xz" ]; then
    # As new files (-m), or the folder that programs see as their Mac would keep the old ones.
    install -d "$LAYER/libexec/darling/usr/lib/barq" && tar -C "$LAYER/libexec/darling/usr/lib/barq" -xmJf "$TOOLS/mac-parts.tar.xz" &&
        python3 "$TOOLS/mend.py" "$LAYER/libexec/darling" || [ "$BUILD" != "$TRIED" ] || fail mac
fi
if [ "$LAYER" != /opt/darling ]; then
    echo "$BUILD" >"$LAYER/.barq"
    as_person barq-mac rest
    # The person has a program for Mac open: it cannot go on with another layer, and would lose what is not saved. The new one waits.
    for _ in 1 2 3 4 5; do pgrep -r R,S,D -x darlingserver || break; sleep 1; done
    if [ -e /opt/darling ] && pgrep -r R,S,D -x darlingserver; then echo "@fail later" >&3; exit 1; fi
    if [ -e /opt/darling ]; then rm -rf "$OLD"; mv -T /opt/darling "$OLD" || fail mac; fi
    # Its archives have nothing outside of this folder.
    mv -T "$LAYER" /opt/darling || { mv -T "$OLD" /opt/darling; fail mac; }
    rm -rf "$NEW"
fi

step mac_folder
share folder
if ! as_person barq-mac prepare; then
    [ -e "$OLD" ] || fail mac
    echo "$BUILD does not start here: the one from before comes back"
    as_person barq-mac stop
    rm -rf /opt/darling
    mv -T "$OLD" /opt/darling && as_person barq-mac prepare || fail mac
    echo "$BUILD" >/opt/darling/.refused
fi
rm -rf "$OLD"
as_person barq-mac menu || fail mac
# The next program finds what is new. One that the person opened meanwhile stays.
as_person barq-mac rest
finish
