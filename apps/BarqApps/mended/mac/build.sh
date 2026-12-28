#!/bin/bash
# Builds five libraries, the parts of macOS that the layer for Mac programs lacks: build.sh OUT.tar.xz
# Any Linux on x86_64 with curl, python3 and xz will do. stubs/ only has the names of what they use from the layer's own libraries.
# ZIG is a folder for the compiler (../zig.sh), kept for the next time; without it, it goes away again.
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd) OUT=$(realpath -m "$1") WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
ZIG=${ZIG:-$WORK/zig}
"$HERE/../zig.sh" "$ZIG"
cd "$WORK"
export ZIG_GLOBAL_CACHE_DIR=$WORK/cache ZIG_LOCAL_CACHE_DIR=$WORK/cache
library() { # NAME SOURCE LIBRARIES...
    local name=$1 source=$2
    shift 2
    "$ZIG/ziglang/zig" cc -target x86_64-macos.11.0 -dynamiclib -O2 -fblocks -fno-objc-arc -fvisibility=hidden -L"$HERE/stubs" \
        -install_name "${PLACE:-/usr/lib/barq/$name.dylib}" -o "$name.dylib" "$HERE/$source" "$@"
}
library libbarqcore core.m -Wl,-undefined,dynamic_lookup
library libbarq parts.m -lobjc -lCoreFoundation -lImageIO -lCoreText
library libbarqkit windows.m -lobjc -lCoreFoundation -lOpenGL -Wl,-undefined,dynamic_lookup
FRAMEWORK=LocalAuthenticationEmbeddedUI
PLACE=/System/Library/Frameworks/$FRAMEWORK.framework/Versions/A/$FRAMEWORK library $FRAMEWORK embedded.m -lobjc
PLACE=/System/Library/PrivateFrameworks/PIP.framework/Versions/A/PIP library PIP pip.m -lobjc -Wl,-undefined,dynamic_lookup
tar --sort=name --mtime=@0 --owner=0 --group=0 --numeric-owner --mode=644 -cf - ./*.dylib | xz -9e >"$OUT.part"
mv "$OUT.part" "$OUT"
ls -la "$OUT"
