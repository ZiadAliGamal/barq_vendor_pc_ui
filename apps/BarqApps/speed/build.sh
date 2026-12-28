#!/bin/bash
# Builds the test program of "Speed of the systems" for every system: build.sh OUT_FOLDER
#   OUT/barq-speed, barq-speed-arm64   for Android; they become a part of the system (/system/system_ext/bin)
#   OUT/speed.tar.xz                   for Ubuntu, Windows and Mac: the App center carries it and puts it there; and look.exe,
#                                      which has nothing to do with speed: it changes the look of open Windows programs
# Any Linux on x86_64 with curl, python3, xz and Android's NDK (NDK_ROOT). ZIG is a folder for the other compiler, as in
# ../mended/mac/build.sh. minih264e.h is Lieff's video encoder (https://github.com/lieff/minih264), which is in the public domain.
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd) OUT=$(realpath -m "$1") WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
ZIG=${ZIG:-$WORK/zig} CLANG=${NDK_ROOT:?the folder of the NDK}/toolchains/llvm/prebuilt/linux-x86_64/bin
mkdir -p "$OUT" "$WORK/out"
"$HERE/../mended/zig.sh" "$ZIG"
export ZIG_GLOBAL_CACHE_DIR=$WORK/cache ZIG_LOCAL_CACHE_DIR=$WORK/cache
zig() { "$ZIG/ziglang/zig" cc -target "$@"; }
# The same for all, so that what differs is the system. x86-64-v2 is what Android's own programs are made for.
SAME=(-O2 -s -w -DNDEBUG -std=gnu11 -fno-sanitize=all -isystem "$HERE" "$HERE/speed.c")
cd "$WORK/out"
"$CLANG/x86_64-linux-android35-clang" -march=x86-64-v2 "${SAME[@]}" -o "$OUT/barq-speed" -ldl -lm
"$CLANG/aarch64-linux-android35-clang" "${SAME[@]}" -o "$OUT/barq-speed-arm64" -ldl -lm
zig x86_64-linux-gnu.2.35 -march=x86_64_v2 "${SAME[@]}" -o ubuntu -lm -ldl -lpthread
zig x86_64-windows-gnu -march=x86_64_v2 "${SAME[@]}" -o windows.exe -lwinmm -lgdi32 -luser32 -ldxguid
zig x86_64-macos.11.0 -march=x86_64_v2 "${SAME[@]}" -o mac
zig x86-linux-musl -static -O2 -s -o ubuntu32 "$HERE/bits.c"
zig x86-windows-gnu -O2 -s -o windows32.exe "$HERE/bits.c"
zig x86_64-windows-gnu -O2 -s -o look.exe "$HERE/look.c" -luser32
rm -f ./*.pdb
tar --sort=name --mtime=@0 --owner=0 --group=0 --numeric-owner --mode=755 -cf - ./* | xz -9e >"$OUT/speed.tar.xz.part"
mv "$OUT/speed.tar.xz.part" "$OUT/speed.tar.xz"
ls -la "$OUT"
