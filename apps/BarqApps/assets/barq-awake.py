#!/usr/bin/python3
"""barq-awake: the screen stays on while a Windows program plays a film. What runs those programs (mended/README.md) starts it and keeps
the pipe to it open: 'k' is until the pipe closes, 't' for a little while, for players that say it again and again. The desktop hears of
it as from any Linux program, and it is over with this one's connection."""
import os
import select

from gi.repository import Gio, GLib

LITTLE_WHILE = 90       # seconds; players that ask this way do it at least once a minute


def main():
    what = os.read(0, 1)
    if not what:
        return
    bus = Gio.bus_get_sync(Gio.BusType.SESSION)
    idle = 8
    bus.call_sync('org.freedesktop.portal.Desktop', '/org/freedesktop/portal/desktop', 'org.freedesktop.portal.Inhibit', 'Inhibit',
                  GLib.Variant('(sua{sv})', ('', idle, {'reason': GLib.Variant('s', 'Video')})), None, Gio.DBusCallFlags.NONE, 10000)
    while what:
        ready, _, _ = select.select([0], [], [], LITTLE_WHILE if what == b't' else None)
        if not ready:
            return
        what = os.read(0, 1)


if __name__ == '__main__':
    main()
