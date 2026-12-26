#!/bin/bash
# Fetches the compiler for programs of other systems, Zig's: zig.sh FOLDER. It can make files for Windows and macOS without
# anything of Microsoft's or Apple's. The program is FOLDER/ziglang/zig; nothing of it gets into the image.
set -euo pipefail
WHEEL=https://files.pythonhosted.org/packages/59/e3/2a34676370a11c36b7cd04ffb2439c1089c0530cf4b01408c77cf7f8d9c3/ziglang-0.17.1-py3-none-manylinux_2_12_x86_64.manylinux2010_x86_64.musllinux_1_1_x86_64.whl
SUM=ea6cc5d87b033cf0aedfbc8f9549a908cae6c50ac31f1698188fa48a74524b54
[[ -x $1/ziglang/zig ]] && exit
mkdir -p "$1"
curl -fsSL --retry 5 -o "$1/zig.whl" "$WHEEL"
echo "$SUM  $1/zig.whl" | sha256sum -c --quiet
python3 -m zipfile -e "$1/zig.whl" "$1"
rm "$1/zig.whl"
chmod +x "$1/ziglang/zig"
