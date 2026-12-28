#!/usr/bin/python3
"""barq-awake: the screen stays on while a program in the container plays a film. The desktop hears of it as from any Linux program.

  barq-awake           for Windows programs: what runs them (mended/README.md) starts it and keeps the pipe to it open; 'k' is until the
                       pipe closes, 't' for a little while, for players that say it again and again
  barq-awake service   for Mac programs, and those for Linux that ask the desktop's screen saver (VLC): it answers in the place of one,
                       org.freedesktop.ScreenSaver. The bus starts it for the first who asks (/usr/share/dbus-1/services)
"""
import os
import select
import sys

from gi.repository import Gio, GLib

LITTLE_WHILE = 90       # seconds; players that ask this way do it at least once a minute
NAME = 'org.freedesktop.ScreenSaver'
PLACES = '/org/freedesktop/ScreenSaver', '/ScreenSaver'
METHODS = Gio.DBusNodeInfo.new_for_xml(f'''<node><interface name="{NAME}">
    <method name="Inhibit"><arg type="s" direction="in"/><arg type="s" direction="in"/><arg type="u" direction="out"/></method>
    <method name="UnInhibit"><arg type="u" direction="in"/></method>
    <method name="GetActive"><arg type="b" direction="out"/></method>
    <method name="GetActiveTime"><arg type="u" direction="out"/></method>
    <method name="GetSessionIdleTime"><arg type="u" direction="out"/></method>
    <method name="SetActive"><arg type="b" direction="in"/><arg type="b" direction="out"/></method>
    <method name="Lock"/>
    <method name="SimulateUserActivity"/>
</interface></node>''')


def keep_on():
    """The screen stays on for as long as the connection that this gives back is open."""
    address = Gio.dbus_address_get_for_bus_sync(Gio.BusType.SESSION)
    kinds = Gio.DBusConnectionFlags
    bus = Gio.DBusConnection.new_for_address_sync(address, kinds.AUTHENTICATION_CLIENT | kinds.MESSAGE_BUS_CONNECTION)
    idle = 8
    bus.call_sync('org.freedesktop.portal.Desktop', '/org/freedesktop/portal/desktop', 'org.freedesktop.portal.Inhibit', 'Inhibit',
                  GLib.Variant('(sua{sv})', ('', idle, {'reason': GLib.Variant('s', 'Video')})), None, Gio.DBusCallFlags.NONE, 10000)
    return bus


def for_one():
    what = os.read(0, 1)
    if not what:
        return
    keeping = keep_on()
    while what:
        ready, _, _ = select.select([0], [], [], LITTLE_WHILE if what == b't' else None)
        if not ready:
            break
        what = os.read(0, 1)
    keeping.close_sync()


class Service:
    def __init__(self):
        self.loop, self.asked, self.last = GLib.MainLoop(), {}, 0
        self.bus = Gio.bus_get_sync(Gio.BusType.SESSION)
        for place in PLACES:
            self.bus.register_object(place, METHODS.interfaces[0], self.answer, None, None)
        Gio.bus_own_name_on_connection(self.bus, NAME, Gio.BusNameOwnerFlags.NONE, None, lambda *_: self.loop.quit())
        GLib.timeout_add_seconds(LITTLE_WHILE, self.rest)

    def rest(self):
        """Nobody plays anything: the next one starts it again."""
        if not self.asked:
            self.loop.quit()
        return True

    def let_go(self, number):
        keeping, watch = self.asked.pop(number, (None, 0))
        if keeping:
            Gio.bus_unwatch_name(watch)
            keeping.close_sync()

    def answer(self, bus, asker, place, interface, method, values, call):
        given = None
        try:
            if method == 'Inhibit':
                self.last += 1
                number = self.last
                # A program that ends without a word plays nothing any more.
                watch = Gio.bus_watch_name_on_connection(self.bus, asker, Gio.BusNameWatcherFlags.NONE, None, lambda *_: self.let_go(number))
                self.asked[number] = keep_on(), watch
                given = GLib.Variant('(u)', (number,))
            elif method == 'UnInhibit':
                self.let_go(values.unpack()[0])
            elif method in ('GetActive', 'SetActive'):
                given = GLib.Variant('(b)', (False,))
            elif method.startswith('Get'):
                given = GLib.Variant('(u)', (0,))
        except GLib.Error as error:
            return call.return_dbus_error(f'{NAME}.Error', error.message)
        call.return_value(given)


if __name__ == '__main__':
    Service().loop.run() if sys.argv[1:] == ['service'] else for_one()
