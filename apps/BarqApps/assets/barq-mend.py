#!/usr/bin/env python3
"""Hooks our libraries, the small parts of macOS that the layer lacks, into its own where programs for Mac look for them, and mends
two faults of the layer itself: mend.py ROOT_OF_THE_LAYER. A second time changes nothing."""
import struct
import sys
from pathlib import Path

HOOKS = {
    'libbarq': ('Metal.framework/Versions/A/Metal', 'Carbon.framework/Versions/A/Carbon', 'CoreGraphics.framework/Versions/A/CoreGraphics',
                'AVFoundation.framework/Versions/A/AVFoundation',
                'Security.framework/Versions/A/Security', 'AudioToolbox.framework/Versions/A/AudioToolbox'),
    'libbarqcore': ('CoreFoundation.framework/Versions/A/CoreFoundation',),
    'libbarqkit': ('AppKit.framework/Versions/C/AppKit',),
}
# A message between the layer's own windows and what draws them. Programs made with Qt have one of the same name for something else.
OLD, NEW = b'\0platformWindow\0', b'\0barqformWindow\0'
RENAMED = ('AppKit.framework/Versions/C/AppKit', 'AppKit.framework/Versions/C/Resources/Backends/X11.backend/Contents/MacOS/X11',
           'AppKit.framework/Versions/C/Resources/Backends/Wayland.backend/Contents/MacOS/Wayland', 'WebKit.framework/Versions/A/WebKit',
           'CoreVideo.framework/Versions/A/CoreVideo', 'CoreGraphics.framework/Versions/A/CoreGraphics')
# The loader joins names that several libraries define, and passes over those that only one has: older linkers had already written
# the address there. Those of today write a zero and leave it to the loader. So it has to look at every name: at the end of its step
# to the next one (ImageLoaderMachOCompressed::incrementCoalIterator) it now says "shared" instead of "not shared".
LOADER, PASSES_OVER = 'usr/lib/dyld', bytes.fromhex('f6c1080f944314c6431500')
X86_64, SEGMENT, REEXPORT, NO_REEXPORTS = 0x1000007, 0x19, 0x8000001F, 0x100000


def mend(data, start, ours):
    """One processor's part of a library, with one more entry in its list of libraries whose names it hands on."""
    count, size, flags = struct.unpack_from('<3I', data, start + 16)
    at, first = start + 32, len(data)
    for _ in range(count):
        kind, length = struct.unpack_from('<2I', data, at)
        if kind == REEXPORT and data[at + 24:at + length].rstrip(b'\0') == ours:
            return False
        if kind == SEGMENT:
            sections, = struct.unpack_from('<I', data, at + 64)
            first = min([first] + [o for i in range(sections) if (o := struct.unpack_from('<I', data, at + 120 + 80 * i)[0])])
        at += length
    name = ours + b'\0'
    name += b'\0' * (-len(name) % 8)
    if 32 + size + 24 + len(name) > first:
        raise SystemExit('no room for one more library')
    data[at:at + 24 + len(name)] = struct.pack('<6I', REEXPORT, 24 + len(name), 24, 2, 0x10000, 0x10000) + name
    struct.pack_into('<3I', data, start + 16, count + 1, size + 24 + len(name), flags & ~NO_REEXPORTS)
    return True


def put(path, data):
    new = path.with_name(path.name + '.new')
    new.write_bytes(data)
    new.chmod(path.stat().st_mode)
    new.replace(path)


def main():
    for ours, places in HOOKS.items():
        for place in places:
            path = Path(sys.argv[1], 'System/Library/Frameworks', place)
            data = bytearray(path.read_bytes())
            parts = [(0, *struct.unpack_from('<I', data, 4))]
            if data[:4] == b'\xca\xfe\xba\xbe':
                parts = [(offset, processor) for i in range(struct.unpack_from('>I', data, 4)[0])
                         for processor, _, offset in [struct.unpack_from('>3I', data, 8 + 20 * i)]]
            if any([mend(data, start, f'/usr/lib/barq/{ours}.dylib'.encode()) for start, processor in parts if processor == X86_64]):
                put(path, data)
    for place in RENAMED:
        path = Path(sys.argv[1], 'System/Library/Frameworks', place)
        if path.is_file() and OLD in (data := path.read_bytes()):
            put(path, data.replace(OLD, NEW))
    loader = Path(sys.argv[1], LOADER)
    if (data := loader.read_bytes()).count(PASSES_OVER) == 1:
        put(loader, data.replace(PASSES_OVER, PASSES_OVER[:-1] + b'\1'))


if __name__ == '__main__':
    main()
