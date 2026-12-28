#!/usr/bin/env python3
"""Hooks our libraries, the small parts of macOS that the layer lacks, into its own where programs for Mac look for them, and mends
three faults of the layer itself: mend.py ROOT_OF_THE_LAYER. A second time changes nothing."""
import shutil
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
# Programs say in which library each name is that they use. macOS has moved some since, and has names that only our libraries have here.
# The loader ended a program for every name that was not where the program said. Now it looks through all libraries before that: where
# ImageLoaderMachOCompressed::resolveTwolevel has not found a name it goes on to resolveFlat. And when no library has it the program
# starts all the same, as most of these names are for something that it does seldom or never: a function answers with nothing, the text
# of a constant is not there, and neither is a class.
NOT_THERE = bytes.fromhex('807d10007429')  # cmpb $0, 0x10(%rbp); je: is it one that the program can do without?
GIVES_UP = bytes.fromhex('c685d0feffff00488bbdc8feffff488b07')  # what follows only makes the message
ROOM = 130  # bytes of it
BEFORE, LOOKED_ON = NOT_THERE[:4] + b'\xeb' + NOT_THERE[5:], bytes.fromhex('488bbdc8feffff4c89e64889da')
# What the names of constants begin with that are texts, as NSAppearanceNameDarkAqua. All others are functions.
CONSTANTS = b'NSAVUTCIUNASWKCNGCMPPHMTCB'
# Frameworks of macOS that the layer does not have at all.
NEW_ONES = {'LocalAuthenticationEmbeddedUI': 'Frameworks', 'PIP': 'PrivateFrameworks'}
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


def places_of(data, start, *names):
    """Where the functions of the loader are in its file."""
    count, = struct.unpack_from('<I', data, start + 16)
    at, texts, found = start + 32, None, {}
    for _ in range(count):
        kind, length = struct.unpack_from('<2I', data, at)
        if kind == 2:  # the table of names
            table, entries, letters, _ = struct.unpack_from('<4I', data, at + 8)
            for i in range(entries):
                name, _, _, _, value = struct.unpack_from('<IBBHQ', data, start + table + 16 * i)
                begin = start + letters + name
                for wanted in names:
                    if data[begin:begin + len(wanted)] == wanted:
                        found[wanted] = start + value
        at += length
    return [found.get(name) for name in names]


def look_everywhere(data):
    """The loader with a longer search for names. It stays as it is when it is not the one that this was made for."""
    if data[:4] != b'\xca\xfe\xba\xbe':
        return data
    parts = [offset for i in range(struct.unpack_from('>I', data, 4)[0]) for kind, _, offset in [struct.unpack_from('>3I', data, 8 + 20 * i)] if kind == X86_64]
    if not parts:
        return data
    of = b'__ZN26ImageLoaderMachOCompressed'
    one, all_ = places_of(data, parts[0], of + b'15resolveTwolevel', of + b'11resolveFlat')
    if not one or not all_:
        return data
    # As it comes, or as an earlier version of this left it.
    asks = max(data.find(NOT_THERE, one, one + 0x400), data.find(BEFORE, one, one + 0x400))
    ends = asks + len(NOT_THERE) + NOT_THERE[-1]
    back = data.find(bytes.fromhex('31c0'), asks, asks + 16) + 2
    if asks < 0 or back < 2 or not data.startswith((GIVES_UP, LOOKED_ON), ends):
        return data
    # Zeros between the loader's own list of parts and its code: what a constant is that nobody has.
    zeros = parts[0] + 32 + struct.unpack_from('<I', data, parts[0] + 20)[0]
    zeros += -zeros % 16
    if any(data[zeros:zeros + 64]):
        return data

    code = bytearray()

    def far(first, to):  # an instruction that ends with the way to a place
        code.extend(bytes.fromhex(first) + struct.pack('<i', to - (ends + len(code) + len(first) // 2 + 4)))

    def leave(first):  # a short jump to the end of the function
        code.extend(bytes.fromhex(first) + struct.pack('<b', back - (ends + len(code) + 2)))

    code += bytes.fromhex('488bbdc8feffff'  # mov -0x138(%rbp), %rdi: the program or library that asks
                          '4c89e6'  # mov %r12, %rsi
                          '4889da'  # mov %rbx, %rdx: the name
                          '6a0159'  # push $1; pop %rcx: it is no error when it is not there
                          '440fb64518'  # movzbl 0x18(%rbp), %r8d
                          '4c8b4d20')  # mov 0x20(%rbp), %r9
    far('e8', all_)
    code += bytes.fromhex('4885c0')  # test %rax, %rax
    leave('75')
    code += bytes.fromhex('807d1000')  # cmpb $0, 0x10(%rbp): the program knows that it may be missing
    leave('75')
    code += b'\x81\x3b_OBJ'  # cmpl $'_OBJ', (%rbx): a class
    leave('74')
    far('488d05', zeros)  # lea zeros(%rip), %rax
    code += b'\x80\x7b\x01k'  # cmpb $'k', 1(%rbx): kCGWindowName
    leave('74')
    code += bytes.fromhex('0fb75301')  # movzwl 1(%rbx), %edx
    table = ends + len(code) + 7 + 3 + 5 + 2 + 2 + 7 + 5 + 3
    far('488d35', table)  # lea table(%rip), %rsi
    code += b'\x6a' + bytes([len(CONSTANTS) // 2]) + bytes.fromhex('59'  # push; pop %rcx
                                                                 '6639544efe'  # cmp %dx, -2(%rsi, %rcx, 2)
                                                                 'e0f9')  # loopne to the cmp
    leave('74')
    far('488d05', table - 3)  # lea (%rip), %rax: the function below
    far('e9', back)  # a longer jump there
    code += bytes.fromhex('31c0c3') + CONSTANTS  # xor %eax, %eax; ret
    if len(code) > ROOM:
        return data
    data = bytearray(data)
    data[asks + 4] = 0xEB  # jmp in the place of je
    data[ends:ends + len(code)] = code
    return bytes(data)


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
    for name, place in NEW_ONES.items():
        ours, folder = Path(sys.argv[1], f'usr/lib/barq/{name}.dylib'), Path(sys.argv[1], f'System/Library/{place}/{name}.framework')
        if ours.exists() and not folder.exists():
            (folder / 'Versions/A').mkdir(parents=True)
            (folder / 'Versions/A/barq').touch()
            (folder / 'Versions/Current').symlink_to('A')
            (folder / name).symlink_to(f'Versions/Current/{name}')
        # When the layer has got its own meanwhile, that is the better one.
        if ours.exists() and (folder / 'Versions/A/barq').exists():
            shutil.copy(ours, folder / 'Versions/A' / name)
    for place in RENAMED:
        path = Path(sys.argv[1], 'System/Library/Frameworks', place)
        if path.is_file() and OLD in (data := path.read_bytes()):
            put(path, data.replace(OLD, NEW))
    loader = Path(sys.argv[1], LOADER)
    data = loader.read_bytes()
    new = look_everywhere(data.replace(PASSES_OVER, PASSES_OVER[:-1] + b'\1') if data.count(PASSES_OVER) == 1 else data)
    if new != data:
        put(loader, new)
    print('loader:', 'mended' if new != data else 'as it was')


if __name__ == '__main__':
    main()
