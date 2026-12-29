#!/bin/bash
# Builds the mended libraries out of the source of what runs Windows programs, with windows.patch:
#   build.sh OUT.tar.xz [FOLDER TO WORK IN]
# Runs as root in Ubuntu 26.04, the system that the libraries are for; scripts/image/build.sh of the main repository starts it in
# a container. Takes some minutes. The version has to be the one that assets/windows.sh installs (LAYER there).
set -euo pipefail
VERSION=11.0.0.0
SOURCE=https://dl.winehq.org/wine/source/11.0/wine-11.0.tar.xz
SUM=c07a6857933c1fc60dff5448d79f39c92481c1e9db5aa628db9d0358446e0701
HERE=$(cd "$(dirname "$0")" && pwd) OUT=$(realpath -m "$1") WORK=${2:-$(mktemp -d)}
LIBRARIES=(ntdll gdi32 comctl32 comctl32_v6 uxtheme mscms advapi32 combase rpcrt4 shcore winhttp
    user32 kernel32 kernelbase setupapi wintypes windows.storage bcp47langs propsys userenv powrprof uiautomationcore wshom.ocx gdiplus)
PROGRAMS=(notepad explorer)

export DEBIAN_FRONTEND=noninteractive
apt-get update -q
apt-get install -y -q --no-install-recommends ca-certificates curl xz-utils patch gcc make flex bison gettext pkgconf binutils \
    libfreetype-dev libfontconfig-dev libvulkan-dev libegl-dev libgl-dev libx11-dev libxext-dev libxcomposite-dev libxrandr-dev \
    libxrender-dev libxi-dev libxinerama-dev libxcursor-dev libxfixes-dev libxxf86vm-dev gcc-mingw-w64-x86-64 gcc-mingw-w64-i686

cd "$WORK"
PATCH=$(sha256sum <"$HERE/windows.patch")
if [[ ! -e source.patched || $(<source.patched) != "$PATCH" ]]; then
    rm -rf source objects made source.patched
    curl -fsSL -o source.tar.xz "$SOURCE"
    echo "$SUM  source.tar.xz" | sha256sum -c
    mkdir source
    tar -C source --strip-components=1 -xJf source.tar.xz
    patch -d source -p1 <"$HERE/windows.patch"
    echo "$PATCH" >source.patched
fi
perl "$HERE/missing.pl" source
mkdir -p objects made/{x86_64-unix,x86_64-windows,i386-windows}
cd objects
# Only these are built; what they do not use stays out of the configuration.
WITHOUT=(gstreamer cups sane usb pcap gphoto opencl capi oss alsa pulse wayland krb5 gnutls netapi udev sdl dbus v4l2 unwind)
[[ -e Makefile ]] || ../source/configure --enable-archs=x86_64,i386 --disable-tests "${WITHOUT[@]/#/--without-}"
UNIX=(dlls/ntdll/ntdll.so dlls/win32u/win32u.so dlls/winex11.drv/winex11.so)
targets=("${UNIX[@]}")
for arch in x86_64 i386; do
    for library in "${LIBRARIES[@]}"; do
        file=$library
        [[ $file == *.ocx ]] || file+=.dll
        targets+=("dlls/$library/$arch-windows/$file")
    done
    for program in "${PROGRAMS[@]}"; do targets+=("programs/$program/$arch-windows/$program.exe"); done
done
make -j"$(nproc)" "${targets[@]}"

cp "${UNIX[@]}" ../made/x86_64-unix/
for target in "${targets[@]:${#UNIX[@]}}"; do cp "$target" "../made/$(basename "$(dirname "$target")")/"; done
cd ../made
strip --strip-unneeded x86_64-unix/*.so
strip --strip-debug ./*-windows/*
printf '%s\n' "$VERSION" >version
tar --sort=name --mtime=@0 --owner=0 --group=0 --numeric-owner -cf - version x86_64-unix x86_64-windows i386-windows | xz -9e >"$OUT.part"
mv "$OUT.part" "$OUT"
ls -la "$OUT"
