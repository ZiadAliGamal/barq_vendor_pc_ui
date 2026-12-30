#!/usr/bin/python3
"""barq-films: says so when a browser for Windows or Mac is asked for a protected film, and opens the page in Google Chrome for Linux instead.

Browsers made like Chrome start a process of their own for the part that opens protected films (Widevine). Nobody has that part for the
Windows and the Mac that we have, so the process can only end without the film; that of a Mac browser would even keep a processor busy for
good, with the page waiting. This looks for such a process, ends that one, and asks the person.

barq-windows and barq-mac start it with every program. One is enough, and it goes when no browser of theirs is left.
"""
import contextlib
import fcntl
import os
import re
import shutil
import signal
import sqlite3
import subprocess
import sys
import tempfile
import time
from pathlib import Path

ASKS = b'media.mojom.CdmServiceBroker'
EVERY = 0.4             # seconds; the process lives for one or more
REST = 120              # without a browser
QUIET = 300             # nothing more about the same page
WRITTEN = 12            # so long after a visit a browser has it in its history on the disk
IS_ARABIC = os.environ.get('LANG', '').startswith('ar')
TITLE = 'فيلم محمي' if IS_ARABIC else 'Protected film'
TEXT = ('الأفلام المحمية لا تعمل في هذا المتصفح. هل تفتح الصفحة في Google Chrome الخاص بنظام Ubuntu؟' if IS_ARABIC else
        'Protected films do not play in this browser. Open the page in Google Chrome for Ubuntu?')
OPEN = 'فتح' if IS_ARABIC else 'Open'
CHROME = 'google-chrome-stable'
WINDOWS = Path(os.environ.get('WINEPREFIX', '/var/lib/barq/windows')) / 'drive_c/users'
MAC = Path('/var/lib/barq/mac/.darling/Users')
# History of the browser's own years, in millionths of a second since 1601.
BEFORE_1970 = 11644473600


def browser_of(line):
    """'windows' or 'mac' for the command line of a part of a browser, None for all others, those for Linux first of all."""
    program = line.split(b'\0')[0]
    if b'--type=' not in line:
        return None
    if re.search(rb'\.exe"?( |$)', program, re.I):
        return 'windows'
    return 'mac' if b'.app/Contents/' in program else None


def histories(kind):
    """The files of all browsers of that system, the one that was written last first."""
    folder, places = (WINDOWS, ('*/AppData/Local', '*/AppData/Roaming')) if kind == 'windows' else (MAC, ('*/Library/Application Support',))
    found = []
    for place in places:
        for depth in ('*/*', '*/*/*', '*/*/*/*'):
            for file in folder.glob(f'{place}/{depth}/History'):
                if not (file.is_file() and (file.parent / 'Preferences').exists()):
                    continue
                with contextlib.suppress(OSError):
                    found.append((max(part.stat().st_mtime for part in (file, *file.parent.glob('History-*'))), file))
    return [file for _, file in sorted(found, reverse=True)]


def page_of(file, until):
    """The page that was opened last before UNTIL, and when: from a copy, the browser has the file for itself."""
    with tempfile.TemporaryDirectory(prefix='barq-films-') as folder:
        for part in (file, *file.parent.glob('History-*')):
            with contextlib.suppress(OSError):
                shutil.copy(part, folder)
        base = sqlite3.connect(Path(folder) / 'History')
        with contextlib.closing(base):
            # Not the frames inside a page, which are kinds 3 and 4.
            row = base.execute("select urls.url, visits.visit_time from visits join urls on urls.id = visits.url where visits.visit_time <= ? and "
                               "(visits.transition & 255) not in (3, 4) and urls.url like 'http%' order by visits.visit_time desc limit 1",
                               (int((until + BEFORE_1970) * 1000000),)).fetchone()
    return (row[0], row[1] / 1000000 - BEFORE_1970) if row else (None, 0)


def asked_page(kind, asked):
    for file in histories(kind)[:1]:
        with contextlib.suppress(sqlite3.Error, OSError):
            return page_of(file, asked + 3)
    return None, 0


def open_page(kind, asked, token=''):
    page, when = asked_page(kind, asked)
    # One that was opened a moment before is not on the disk yet.
    while when < asked - WRITTEN and time.time() < asked + WRITTEN:
        time.sleep(1)
        page, when = asked_page(kind, asked)
    here = shutil.which(CHROME)
    # Without it the system's own way for a page, which gets it first.
    words = [here, *([page] if page else [])] if here else ['xdg-open', page or 'https://www.google.com/']
    subprocess.Popen(words, env={**os.environ, **({'XDG_ACTIVATION_TOKEN': token} if token else {})}, start_new_session=True,
                     stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


class Notice:
    def __init__(self):
        from gi.repository import Gio, GLib
        self.Gio, self.GLib = Gio, GLib
        self.bus, self.number, self.token, self.now = Gio.bus_get_sync(Gio.BusType.SESSION), 0, '', None
        self.last = {}
        self.bus.signal_subscribe(None, 'org.freedesktop.Notifications', None, '/org/freedesktop/Notifications', None, Gio.DBusSignalFlags.NONE, self.heard)

    def show(self, kind, asked):
        page = asked_page(kind, asked)[0]
        if self.number or self.last.get(kind, (None, 0))[0] == page and asked - self.last[kind][1] < QUIET:
            return
        self.last[kind] = page, asked
        self.now = kind, asked
        Variant = self.GLib.Variant
        hints = {'urgency': Variant('y', 2), 'desktop-entry': Variant('s', 'google-chrome')}
        values = Variant('(susssasa{sv}i)', ('Google Chrome', 0, 'google-chrome', TITLE, TEXT, ['default', OPEN, 'open', OPEN], hints, 0))
        with contextlib.suppress(self.GLib.Error):
            self.number = self.bus.call_sync('org.freedesktop.Notifications', '/org/freedesktop/Notifications', 'org.freedesktop.Notifications', 'Notify',
                                             values, None, self.Gio.DBusCallFlags.NONE, 10000).unpack()[0]

    def heard(self, bus, sender, place, interface, name, values):
        number, *rest = values.unpack()
        if number != self.number or not self.number:
            return
        if name == 'ActivationToken':
            self.token = rest[0]
        elif name == 'ActionInvoked':
            kind, asked = self.now
            self.number, token, self.token = 0, self.token, ''
            open_page(kind, asked, token)
        elif name == 'NotificationClosed':
            self.number = 0


def look(known):
    """The processes that are new since the last time: (number, command line) of each."""
    there = {name for name in os.listdir('/proc') if name.isdigit()}
    for name in set(known) - there:
        del known[name]
    for name in there - set(known):
        with contextlib.suppress(OSError):
            line = Path('/proc', name, 'cmdline').read_bytes()
            # A program that begins has the words of the one that started it for a moment.
            if line and b'--type=' in line or time.time() - Path('/proc', name).stat().st_mtime > 5:
                known[name] = browser_of(line)
                yield int(name), line


def main():
    lock = open(Path(os.environ.get('XDG_RUNTIME_DIR') or tempfile.gettempdir()) / 'barq-films.lock', 'w')
    try:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except OSError:
        return
    known, notice, seen = {}, Notice(), time.time()
    context = notice.GLib.MainContext.default()
    while time.time() - seen < REST or notice.number:
        for number, line in list(look(known)):
            kind = browser_of(line)
            if not kind or ASKS not in line:
                continue
            if kind == 'mac':
                with contextlib.suppress(OSError):
                    os.kill(number, signal.SIGKILL)
            notice.show(kind, time.time())
        if any(known.values()):
            seen = time.time()
        while context.pending():
            context.iteration(False)
        time.sleep(EVERY)


if __name__ == '__main__':
    sys.exit(main())
