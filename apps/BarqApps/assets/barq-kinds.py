#!/usr/bin/env python3
"""The files that Windows and Mac programs open, for "Open with" of Barq OS.

barq-kinds.py windows PREFIX             reads programs, a line each: PROGRAM.exe<TAB>anything, and writes what stands behind MimeType= for each
barq-kinds.py windows PREFIX PROGRAM.exe FILE
                                         how that program opens FILE: the name that Windows has for it (start /ProgIDOpen), or nothing
barq-kinds.py mac PROGRAM.app            the same types out of its Info.plist

Windows programs say it in the registry, in several places: when they are installed, or when the person chooses it in their settings.
Some small ones never do; of those that many people have, KNOWN knows it.
"""
import plistlib
import re
import sys
from pathlib import Path

MIME = Path('/usr/share/mime')
# What fits into an entry of the start menu for this (the system's service reads 8 KB).
MOST = 7900
# Android's names for types that have another one on Linux.
ANDROID = {
    'avi': 'video/avi', 'm4v': 'video/mp4 video/m4v', 'ts': 'video/mp2t video/mp2ts', 'mts': 'video/mp2t', 'm2ts': 'video/mp2t', 'flv': 'video/x-flv',
    'wmv': 'video/x-ms-wmv', 'asf': 'video/x-ms-asf', 'vob': 'video/mpeg', 'rm': 'application/vnd.rn-realmedia', 'rmvb': 'application/vnd.rn-realmedia',
    '3gp': 'video/3gpp', '3g2': 'video/3gpp2', 'wma': 'audio/x-ms-wma', 'wav': 'audio/x-wav', 'aac': 'audio/aac', 'opus': 'audio/opus',
    'm4a': 'audio/mp4', 'ape': 'audio/x-ape', 'aif': 'audio/x-aiff', 'aiff': 'audio/x-aiff', 'm3u': 'audio/x-mpegurl', 'm3u8': 'audio/x-mpegurl',
    'rar': 'application/x-rar-compressed application/rar', '7z': 'application/x-7z-compressed', 'gz': 'application/gzip', 'xz': 'application/x-xz',
    'bz2': 'application/x-bzip2', 'psd': 'image/vnd.adobe.photoshop image/x-photoshop', 'ico': 'image/x-icon', 'heic': 'image/heic', 'csv': 'text/csv',
    'srt': 'application/x-subrip', 'js': 'application/javascript', 'xml': 'text/xml', 'ini': 'text/plain', 'log': 'text/plain', 'dwg': 'image/vnd.dwg',
    'rtf': 'application/rtf', 'chm': 'application/vnd.ms-htmlhelp', 'iso': 'application/x-iso9660-image',
}
VIDEO = 'mp4 m4v mkv webm avi mov wmv flv mpg mpeg ts m2ts vob 3gp ogv asf rmvb'
MUSIC = 'mp3 wav flac ogg opus m4a aac wma aiff ape'
IMAGES = 'jpg png gif bmp webp tif ico psd'
WORDS = 'doc docx rtf odt'
TABLES = 'xls xlsx csv ods'
SLIDES = 'ppt pptx odp'
ARCHIVES = 'zip rar 7z tar gz xz bz2 iso'
KNOWN = {name: kinds.split() for names, kinds in (
    ('mpc-hc mpc-hc64 mpc-be mpc-be64 potplayer potplayermini potplayermini64 kmplayer kmplayer64 gom smplayer mpv mpvnet mplayer vlc splayer '
     '5kplayer', f'{VIDEO} {MUSIC}'),
    ('foobar2000 aimp winamp musicbee mediamonkey audacity', MUSIC),
    ('i_view32 i_view64 xnview xnviewmp fsviewer photofiltre7 paintdotnet jpegview photoshop', IMAGES),
    ('sumatrapdf foxitpdfreader foxitreader foxitpdfeditor acrord32 acrobat pdfxcview pdfxedit', 'pdf'),
    ('winword wps', WORDS), ('excel et', TABLES), ('powerpnt wpp', SLIDES),
    ('winrar 7zfm peazip bandizip', ARCHIVES),
    ('notepad++ sublime_text code', 'txt log csv json xml ini html css js'),
) for name in names.split()}

# What every Windows here has from the beginning, which are no programs of their own.
OURS = {'winebrowser.exe', 'notepad.exe', 'wordpad.exe', 'rundll32.exe', 'msiexec.exe', 'regedit.exe', 'explorer.exe', 'cmd.exe', 'start.exe'}


def types_of():
    """Extension -> the names of its type, those of Linux with all their other names, and Android's."""
    found, others = {}, {}
    try:
        for line in (MIME / 'aliases').read_text('utf-8', 'replace').splitlines():
            other, _, name = line.partition(' ')
            others.setdefault(name, []).append(other)
        best = {}
        for line in (MIME / 'globs2').read_text('utf-8', 'replace').splitlines():
            part = line.split(':')
            if len(part) >= 3 and re.fullmatch(r'\*\.[^*?\[\]]+', part[2]):
                extension = part[2][2:].lower()
                if int(part[0]) >= best.get(extension, 0):
                    if int(part[0]) > best.get(extension, 0):
                        found[extension] = []
                    best[extension] = int(part[0])
                    found[extension].append(part[1])
    except OSError:
        pass
    for extension, names in found.items():
        found[extension] = [name for one in names for name in [one, *others.get(one, ())]]
    for extension, names in ANDROID.items():
        found[extension] = [*found.get(extension, []), *names.split()]
    # Files that are programs or settings themselves, types for everything, and the translations of programs that end in .ts like a film.
    return {extension: [name for name in dict.fromkeys(names) if name != 'application/octet-stream' and 'linguist' not in name]
            for extension, names in found.items() if extension not in ('exe', 'dll', 'lnk', 'url', 'reg', 'msi', 'bat', 'cmd', 'com', 'scr')}


def line_of(extensions):
    known, names, length = types_of(), {}, 0
    for extension in extensions:
        for name in known.get(extension.lower().lstrip('.'), ()):
            if name not in names and length + len(name) < MOST:
                names[name] = True
                length += len(name) + 1
    return ''.join(f'{name};' for name in names)


def plain(text):
    return re.sub(r'\\(x[0-9a-f]{1,4}|.)', lambda m: chr(int(m[1][1:], 16)) if len(m[1]) > 1 else m[1], text)


class Registry:
    """The parts of the registry's files that are about kinds of files; read from the files, which needs nobody to run for it."""
    WANTED = re.compile(r'\[software\\\\(wow6432node\\\\)?(classes\\\\(?!clsid|interface|typelib|installer)|registeredapplications\]|clients\\\\'
                        r'|.*capabilities|microsoft\\\\windows\\\\currentversion\\\\explorer\\\\fileexts\\\\)', re.I)
    VALUE = re.compile(r'(?:@|"((?:[^"\\]|\\.)*)")=(?:str\(\d\):)?"?((?:[^"\\]|\\.)*)"?')

    def __init__(self, prefix):
        self.keys, self.shown = {}, {}
        # What the person's part says comes first.
        for file in ('system.reg', 'user.reg'):
            path = Path(prefix) / file
            here = None
            for text in path.open(encoding='utf-8', errors='replace') if path.exists() else ():
                if text[0] == '[':
                    here = None
                    if self.WANTED.match(text):
                        name = plain(text[1:text.rindex(']')])
                        short = re.sub(r'^software\\(wow6432node\\)?(classes\\)?(wow6432node\\)?', '', name.lower())
                        here = self.keys.setdefault(short, {})
                        self.shown.setdefault(short, re.sub(r'(?i)^software\\(wow6432node\\)?(classes\\)?(wow6432node\\)?', '', name))
                elif here is not None and (match := self.VALUE.match(text)):
                    here[plain(match[1] or '').lower()] = plain(match[2])

    def values(self, key):
        return self.keys.get(key.lower(), {})

    def below(self, key):
        start = key.lower() + '\\'
        return [name for name in self.keys if name.startswith(start) and '\\' not in name[len(start):]]

    def program_of(self, name):
        """The program, vlc.exe, that opens the files of a kind that Windows calls [name]; None when nothing does."""
        shell = f'{name}\\shell'
        verb = self.values(shell).get('', '').split(',')[0].strip() or 'open'
        command = self.values(f'{shell}\\{verb}\\command').get('')
        if command is None and verb.lower() != 'open':
            command = self.values(f'{shell}\\open\\command').get('')
        for key in self.below(shell) if command is None else ():
            command = command or self.values(f'{key}\\command').get('')
        match = re.match(r'\s*(?:"([^"]+)"|(.+?\.exe)(?=\s|$))', command or '', re.I)
        program = re.split(r'[\\/]', (match[1] or match[2]))[-1].lower() if match else None
        return program if program and program not in OURS else None

    def kinds(self):
        """Every (extension, name of its kind) that a program has entered itself for."""
        for name, values in self.keys.items():
            part = name.split('\\')
            if re.fullmatch(r'\.[^\\]+', name):
                yield name, values.get('', '')
            elif len(part) == 2 and part[0].startswith('.') and part[1] == 'openwithprogids':
                yield from ((part[0], kind) for kind in values if kind)
            elif len(part) == 3 and part[0].startswith('.') and part[1] == 'openwithlist':
                yield part[0], f'Applications\\{part[2]}'
            elif len(part) == 3 and part[0] == 'applications' and part[2] == 'supportedtypes':
                yield from ((extension, f'Applications\\{part[1]}') for extension in values if extension.startswith('.'))
            elif name.endswith('capabilities\\fileassociations'):
                yield from ((extension, kind) for extension, kind in values.items() if extension.startswith('.'))
            elif 'fileexts\\.' in name and part[-1] == 'openwithprogids':
                yield from ((part[-2], kind) for kind in values if kind)

    def programs(self):
        """vlc.exe -> extension without dot -> the name of its kind"""
        found, known = {}, {}
        for extension, kind in self.kinds():
            if not kind:
                continue
            if kind.lower() not in known:
                known[kind.lower()] = self.program_of(kind)
            if program := known[kind.lower()]:
                found.setdefault(program, {}).setdefault(extension[1:].lower(), self.shown.get(kind.lower(), kind))
        return found


def windows(prefix, program=None, file=None):
    programs = Registry(prefix).programs()
    if program is not None:
        extension = file.rpartition('.')[2].lower()
        kinds = programs.get(program.lower(), {})
        # A file of another kind goes to the program as those do that it knows.
        return print(kinds.get(extension, ''))
    for line in sys.stdin:
        name = line.rstrip('\n').partition('\t')[0].lower()
        print(line_of(programs.get(name) or KNOWN.get(name.rpartition('.')[0], ())))


def mac(app):
    try:
        info = plistlib.loads((Path(app) / 'Contents/Info.plist').read_bytes())
    except (OSError, ValueError, plistlib.InvalidFileException):
        return print()
    found, names = [], {}
    declared = [one for key in ('UTExportedTypeDeclarations', 'UTImportedTypeDeclarations') for one in info.get(key) or () if isinstance(one, dict)]
    for one in declared:
        extensions = (one.get('UTTypeTagSpecification') or {}).get('public.filename-extension') or ()
        names[one.get('UTTypeIdentifier')] = [extensions] if isinstance(extensions, str) else list(extensions)
    for one in info.get('CFBundleDocumentTypes') or ():
        if not isinstance(one, dict) or one.get('CFBundleTypeRole') == 'None':
            continue
        for extension in one.get('CFBundleTypeExtensions') or ():
            found += UTI['public.data'] if extension == '*' else [extension]
        for name in one.get('LSItemContentTypes') or ():
            found += names.get(name) or UTI.get(name, ())
    print(line_of(dict.fromkeys(str(extension) for extension in found)))


# Kinds of files that macOS itself knows, as programs name them.
TEXT = 'txt log csv json xml ini md html css js'
UTI = {name: extensions.split() for name, extensions in {
    'public.movie': VIDEO, 'public.video': VIDEO, 'public.audiovisual-content': f'{VIDEO} {MUSIC}', 'public.avi': 'avi', 'public.mpeg': 'mpg mpeg',
    'public.mpeg-4': 'mp4 m4v', 'com.apple.quicktime-movie': 'mov', 'public.3gpp': '3gp', 'org.matroska.mkv': 'mkv', 'org.webmproject.webm': 'webm',
    'com.microsoft.windows-media-wmv': 'wmv', 'public.mpeg-2-transport-stream': 'ts', 'com.apple.m4v-video': 'm4v',
    'public.audio': MUSIC, 'public.mp3': 'mp3', 'public.mpeg-4-audio': 'm4a', 'com.apple.m4a-audio': 'm4a', 'com.microsoft.waveform-audio': 'wav',
    'public.aiff-audio': 'aiff', 'org.xiph.flac': 'flac', 'public.aac-audio': 'aac', 'org.xiph.ogg': 'ogg',
    'public.image': IMAGES, 'public.jpeg': 'jpg jpeg', 'public.png': 'png', 'com.compuserve.gif': 'gif', 'public.tiff': 'tif tiff', 'com.microsoft.bmp': 'bmp',
    'public.svg-image': 'svg', 'org.webmproject.webp': 'webp', 'public.heic': 'heic', 'com.adobe.photoshop-image': 'psd', 'com.adobe.pdf': 'pdf',
    'public.text': TEXT, 'public.plain-text': TEXT, 'public.utf8-plain-text': 'txt log md', 'public.source-code': 'c h cpp py sh js java',
    'public.html': 'html htm', 'public.xhtml': 'xhtml', 'public.xml': 'xml', 'public.json': 'json', 'public.rtf': 'rtf', 'net.daringfireball.markdown': 'md',
    'public.comma-separated-values-text': 'csv', 'com.microsoft.word.doc': 'doc', 'org.openxmlformats.wordprocessingml.document': 'docx',
    'com.microsoft.excel.xls': 'xls', 'org.openxmlformats.spreadsheetml.sheet': 'xlsx', 'com.microsoft.powerpoint.ppt': 'ppt',
    'org.openxmlformats.presentationml.presentation': 'pptx', 'org.idpf.epub-container': 'epub', 'public.zip-archive': 'zip', 'com.rarlab.rar-archive': 'rar',
    'org.7-zip.7-zip-archive': '7z', 'public.archive': ARCHIVES, 'public.tar-archive': 'tar', 'org.gnu.gnu-zip-archive': 'gz',
    'org.bittorrent.torrent': 'torrent', 'public.data': f'{VIDEO} {MUSIC} {IMAGES} {TEXT} pdf', 'public.content': f'{VIDEO} {MUSIC} {IMAGES} {TEXT} pdf',
    'public.item': f'{VIDEO} {MUSIC} {IMAGES} {TEXT} pdf',
}.items()}


if __name__ == '__main__':
    if len(sys.argv) in (3, 5) and sys.argv[1] == 'windows':
        windows(*sys.argv[2:])
    elif len(sys.argv) == 3 and sys.argv[1] == 'mac':
        mac(sys.argv[2])
    else:
        sys.exit(__doc__)
