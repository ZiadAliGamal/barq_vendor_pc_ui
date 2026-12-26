#!/usr/bin/env python3
"""Windows' own windows under the system's name: barq-names.py FOLDER_OF_THE_LIBRARIES

A window without an icon, the one window for all programs, its file manager and its prompt carry the name and the picture of the
software that runs them. Here they get those of Barq OS. That software's notices of its authors, copyright and license stay as
they are. Every change keeps the length of what it replaces.
"""
import re
import struct
import sys
from pathlib import Path

# 'واين' and 'برق' with a character without width behind it.
WORDS = (('Wine', 'Barq'), ('واين', 'برق\u200c'))

# The phrases to change; None for all but the notices.
PHRASES = {
    'explorer.exe': None,
    'cmd.exe': ('Wine Command Prompt', 'سطر أوامر واين'),
    'user32.dll': ('&About Wine', '&معلومات حول واين'),
    'cryptui.dll': ('يمكن لواين اختيار',),
    'shell32.dll': ('resource, and Wine will open it for you', 'و سيحاول واين فتحه', 'Wine Control Panel', 'لوحة تحكم واين',
                    'Do you want to exit Wine?', 'هل ترغب بإنهاء جلسة واين'),
}
PLAIN_ICON, GLASS_ICON, GROUP_ICON = 32512, 32517, 14


def renamed(phrase):
    for word, name in WORDS:
        phrase = phrase.replace(word, name)
    return phrase


def rename(data, phrases):
    if phrases is None:
        for word, name in WORDS:
            # Not where it goes on with "project", and not in names that programs use.
            pattern = re.compile(b'(?<![\\x21-\\x7e]\0)' + re.escape(word.encode('utf-16le')) + b'(?=(?:\\s\0|\0\0)(?!p\0r\0o\0j\0))')
            data = pattern.sub(name.encode('utf-16le').replace(b'\\', b'\\\\'), data)
        return data
    for phrase in phrases:
        data = data.replace(phrase.encode('utf-16le'), renamed(phrase).encode('utf-16le'))
    return data


def resources(data):
    """{(kind, number): (offset, size)} of a PE file's resources, the first language of each."""
    pe = struct.unpack_from('<I', data, 60)[0]
    sections, optional = struct.unpack_from('<H', data, pe + 6)[0], struct.unpack_from('<H', data, pe + 20)[0]
    directories = pe + 24 + (112 if struct.unpack_from('<H', data, pe + 24)[0] == 0x20B else 96)
    address = struct.unpack_from('<I', data, directories + 16)[0]
    table = [struct.unpack_from('<IIII', data, pe + 24 + optional + 40 * i + 8) for i in range(sections)]

    def place(virtual):
        return next(raw + virtual - start for size, start, raw_size, raw in table if start <= virtual < start + max(size, raw_size))

    root, found = place(address), {}

    def walk(offset, names):
        named, numbered = struct.unpack_from('<HH', data, offset + 12)
        for i in range(named + numbered):
            name, child = struct.unpack_from('<II', data, offset + 16 + 8 * i)
            if child & 0x80000000:
                walk(root + (child & 0x7FFFFFFF), names + (name,))
            else:
                virtual, size = struct.unpack_from('<II', data, root + child)
                found.setdefault((names + (name,))[:2], (place(virtual), size))

    walk(root, ())
    return found


def without_glass(data):
    """The picture of a window without one: the plain one. Both are lists of the same length that name the pictures."""
    found = resources(data)
    (plain, size), (glass, other) = found[GROUP_ICON, PLAIN_ICON], found[GROUP_ICON, GLASS_ICON]
    return data[:glass] + data[plain:plain + size] + data[glass + size:] if size == other else data


def main():
    for folder in ('i386-windows', 'x86_64-windows'):
        for name, phrases in PHRASES.items():
            file = Path(sys.argv[1]) / folder / name
            if not file.exists():
                continue
            old = file.read_bytes()
            new = rename(old, phrases)
            if name == 'user32.dll':
                new = without_glass(new)
            if new != old and len(new) == len(old):
                file.write_bytes(new)


if __name__ == '__main__':
    main()
