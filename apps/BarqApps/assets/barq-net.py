#!/usr/bin/env python3
"""barq-net.py FOLDER: mends the .NET Framework (Mono) of Windows programs, in the folder where its version lies.

Its part for drawing asks Windows for the colors of the system and then does not use them: every program made with Windows Forms had the
beige of Windows XP, and stayed bright in the dark. The method that fills the table with those fixed colors copies the ones from Windows
now. The new code is shorter than the old one and lies in its place. A version that looks different stays as it is.
"""
import re
import sys
from pathlib import Path

# KnownColorTable.UpdateSystemColors: a header (no variables), then "colors[1] = 0xffd4d0c8" and so on, 284 bytes.
OLD = re.compile(rb'\x13\x30\x03\x00\x1c\x01\x00\x00\x00\x00\x00\x00(?=\x02\x17\x20\xc8\xd0\xd4\xff\x9e.{275}\x2a)', re.S)
# KnownColors.RetrieveWindowsSystemColors: "ArgbValues[1] = GetSysColor(10)" gives the name of that field.
FIELD = re.compile(rb'\x7e(...\x04)\x17\x1f\x0a\x28', re.S)
COLORS = 174


def mended(data):
    old, field = OLD.findall(data), {m[1] for m in FIELD.finditer(data)}
    if len(old) != 1 or len(field) != 1:
        return None
    at = OLD.search(data).start()
    # do { colors[0]++; colors[colors[0]] = ArgbValues[colors[0]]; } while (colors[0] < COLORS); colors[0] = 0;
    code = (bytes.fromhex('021602169417589e') + bytes.fromhex('020216947e') + field.pop() + bytes.fromhex('021694959e') +
            bytes.fromhex('02169420') + COLORS.to_bytes(4, 'little'))
    code += b'\x32' + (-(len(code) + 2) & 0xff).to_bytes(1, 'little') + bytes.fromhex('0216169e2a')
    header = bytes.fromhex('13300500') + len(code).to_bytes(4, 'little') + bytes(4)
    return data[:at] + header + code + bytes(284 - len(code)) + data[at + 12 + 284:]


for file in sorted(Path(sys.argv[1]).glob('lib/mono/gac/System.Drawing/*/System.Drawing.dll')):
    new = mended(file.read_bytes())
    if new:
        # A new file: programs that are open go on with the old one.
        beside = file.with_name('new')
        beside.write_bytes(new)
        beside.chmod(0o644)
        beside.replace(file)
    print(file, 'mended' if new else 'as it was')
