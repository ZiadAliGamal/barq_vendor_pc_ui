#!/usr/bin/python3
"""barq-files: the files of Ubuntu, Windows and Mac for the Files app of Barq OS, over WebDAV.

Android cannot look into the container, and the Files app opens network folders for all apps, so this is one, on this computer only.
  barq-files start    starts it, when it does not run, and prints PORT PASSWORD: only who has the password gets anything
  barq-files serve    is that server
It runs as the person's user, so what they may not change in Ubuntu stays as it is.
"""
import base64
import contextlib
import hmac
import http.server
import json
import os
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import urllib.parse
from email.utils import formatdate
from pathlib import Path
from xml.sax.saxutils import escape

FOLDERS = {
    'windows': os.environ.get('WINEPREFIX', '/var/lib/barq/windows') + '/drive_c',
    'mac': '/var/lib/barq/mac/.darling',
    'ubuntu': '/',
}
# Android's own files, which the app shows already, and what is no file. On a Mac, what the Finder does not show either.
HIDDEN = {
    'ubuntu': {'proc', 'sys', 'dev', 'run', 'media', 'mnt', 'lost+found'},
    'mac': set('proc dev run Volumes bin sbin lib usr var private etc tmp opt cores Network System Developer .nofollow .start.lock .darling-prefix '
               '.darling-image-mirror .darlinginit .init.pid'.split()),
    'windows': set(),
}
KEPT = Path(os.environ.get('XDG_CACHE_HOME') or Path.home() / '.cache') / 'barq-files'
USER = 'barq'
PART = 1 << 20


class Refused(Exception):
    pass


class Files(http.server.BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    server_version = 'BarqFiles'
    sys_version = ''
    timeout = 60

    def log_message(self, *_):
        pass

    # ---- what is asked for ----

    def file(self, address):
        """The file behind an address, of those that are shown."""
        words = [os.fsdecode(urllib.parse.unquote_to_bytes(word)) for word in urllib.parse.urlsplit(address).path.split('/') if word]
        if not words or words[0] not in FOLDERS or any(word in ('.', '..') or '/' in word or '\0' in word for word in words):
            raise Refused(404)
        if len(words) > 1 and words[1] in HIDDEN[words[0]]:
            raise Refused(404)
        return os.path.join(FOLDERS[words[0]], *words[1:]), len(words) == 1

    def body(self):
        """The bytes that came along, in parts. Fewer than it said are an error, for a half file must not replace a whole one."""
        left = int(self.headers.get('Content-Length') or 0)
        while left:
            part = self.rfile.read(min(left, PART))
            if not part:
                raise Refused(400)
            left -= len(part)
            yield part

    def answer(self, status, content=b'', kind='text/plain', **more):
        self.send_response(status)
        self.send_header('Content-Length', str(len(content)))
        self.send_header('Content-Type', kind)
        self.send_header('Connection', 'close')
        for name, value in more.items():
            self.send_header(name.replace('_', '-'), value)
        self.end_headers()
        if self.command != 'HEAD':
            self.wfile.write(content)
        self.close_connection = True

    def handle_one(self, do):
        given = self.headers.get('Authorization') or ''
        if not hmac.compare_digest(given.encode(), self.server.wanted):
            return self.answer(401, WWW_Authenticate='Basic realm="Barq OS"')
        try:
            return do(*self.file(self.path))
        except Refused as e:
            return self.answer(e.args[0])
        except (FileNotFoundError, NotADirectoryError):
            return self.answer(404)
        except PermissionError:
            return self.answer(403)
        except FileExistsError:
            return self.answer(405)
        except (BrokenPipeError, ConnectionResetError, TimeoutError):
            self.close_connection = True
        except OSError as e:
            # The disk is full, or cannot be written on.
            return self.answer(507 if e.errno in (28, 122) else 403 if e.errno == 30 else 500)

    # ---- the answers ----

    def entry(self, address, info):
        is_folder = os.path.stat.S_ISDIR(info.st_mode)
        kind = '<D:resourcetype><D:collection/></D:resourcetype>' if is_folder else f'<D:resourcetype/><D:getcontentlength>{info.st_size}</D:getcontentlength>'
        return (f'<D:response><D:href>{escape(address)}</D:href><D:propstat><D:prop>{kind}<D:getlastmodified>{formatdate(info.st_mtime, usegmt=True)}'
                '</D:getlastmodified></D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>')

    def look(self, path, is_top):
        for _ in self.body():
            pass
        info = os.stat(path)
        address = '/' + '/'.join(word for word in urllib.parse.urlsplit(self.path).path.split('/') if word)
        entries = [self.entry(address, info)]
        if os.path.stat.S_ISDIR(info.st_mode) and self.headers.get('Depth', '1') != '0':
            hidden = HIDDEN[address[1:]] if is_top else ()
            with os.scandir(path) as found:
                for one in found:
                    # Links to nowhere, sockets and devices are nothing to open.
                    with contextlib.suppress(OSError):
                        its = one.stat()
                        if one.name not in hidden and (os.path.stat.S_ISDIR(its.st_mode) or os.path.stat.S_ISREG(its.st_mode)):
                            entries.append(self.entry(f'{address}/{urllib.parse.quote(os.fsencode(one.name))}', its))
        self.answer(207, ('<?xml version="1.0" encoding="utf-8"?><D:multistatus xmlns:D="DAV:">' + ''.join(entries) + '</D:multistatus>').encode(),
                    'application/xml; charset=utf-8')

    def send(self, path, _):
        # A pipe would wait for good.
        if not os.path.isfile(path):
            raise Refused(405 if os.path.exists(path) else 404)
        with open(path, 'rb') as file:
            size = os.fstat(file.fileno()).st_size
            begin, end, asked = 0, size, self.headers.get('Range', '')
            if asked.startswith('bytes=') and ',' not in asked:
                first, _, last = asked[6:].partition('-')
                if first.isdigit() and (last.isdigit() or not last):
                    begin, end = int(first), min(size, int(last) + 1) if last else size
                    if begin >= size:
                        return self.answer(416, Content_Range=f'bytes */{size}')
                else:
                    asked = ''
            else:
                asked = ''
            self.send_response(206 if asked else 200)
            self.send_header('Content-Length', str(max(0, end - begin)))
            self.send_header('Content-Type', 'application/octet-stream')
            self.send_header('Accept-Ranges', 'bytes')
            if asked:
                self.send_header('Content-Range', f'bytes {begin}-{end - 1}/{size}')
            self.send_header('Connection', 'close')
            self.end_headers()
            self.close_connection = True
            if self.command == 'HEAD':
                return None
            file.seek(begin)
            left = end - begin
            while left > 0 and (part := file.read(min(left, PART))):
                self.wfile.write(part)
                left -= len(part)
        return None

    def take(self, path, is_top):
        if is_top or os.path.isdir(path):
            raise Refused(405)
        # What the name leads to is changed, as an editor there would do it, and only when all of it has come.
        path = os.path.realpath(path)
        is_new = not os.path.exists(path)
        if not is_new and not os.access(path, os.W_OK):
            raise Refused(403)
        # Of a disk, or of the person's share of it. What does not fit is not begun.
        free = os.statvfs(os.path.dirname(path))
        if int(self.headers.get('Content-Length') or 0) > free.f_bavail * free.f_frsize:
            raise Refused(507)
        with tempfile.NamedTemporaryFile(dir=os.path.dirname(path), prefix='.barq-', delete=False) as file:
            try:
                for part in self.body():
                    file.write(part)
                file.flush()
                os.fchmod(file.fileno(), 0o666 & ~self.server.mask if is_new else os.stat(path).st_mode & 0o777)
                os.replace(file.name, path)
            except BaseException:
                with contextlib.suppress(OSError):
                    os.unlink(file.name)
                raise
        self.answer(201 if is_new else 204)

    def make(self, path, _):
        os.mkdir(path)
        self.answer(201)

    def erase(self, path, is_top):
        if is_top:
            raise Refused(403)
        # Of a link only the link: what is behind it may be the person's documents.
        if os.path.isdir(path) and not os.path.islink(path):
            shutil.rmtree(path)
        else:
            os.unlink(path)
        self.answer(204)

    def move(self, path, is_top):
        to, is_to_top = self.file(self.headers.get('Destination') or '')
        if is_top or is_to_top:
            raise Refused(403)
        is_new = not os.path.lexists(to)
        if not is_new and self.headers.get('Overwrite', 'T').upper() == 'F':
            raise Refused(412)
        if os.path.isdir(to) and not os.path.islink(to) and not os.path.samefile(path, to):
            os.rmdir(to)
        try:
            os.rename(path, to)
        except OSError as e:
            if e.errno != 18:
                raise
            shutil.move(path, to)
        self.answer(201 if is_new else 204)

    def do_OPTIONS(self):
        self.answer(200, DAV='1', Allow='OPTIONS, PROPFIND, GET, HEAD, PUT, MKCOL, DELETE, MOVE')

    def do_PROPFIND(self):
        self.handle_one(self.look)

    def do_GET(self):
        self.handle_one(self.send)

    def do_HEAD(self):
        self.handle_one(self.send)

    def do_PUT(self):
        self.handle_one(self.take)

    def do_MKCOL(self):
        self.handle_one(self.make)

    def do_DELETE(self):
        self.handle_one(self.erase)

    def do_MOVE(self):
        self.handle_one(self.move)


def kept():
    try:
        last = json.loads(KEPT.read_text())
        return int(last['port']), str(last['password'])
    except (OSError, ValueError, KeyError, TypeError):
        return 0, secrets.token_urlsafe(24)


def serve():
    port, password = kept()
    http.server.ThreadingHTTPServer.daemon_threads = True
    # The same place as before, so that a folder that is still open in the Files app goes on.
    try:
        server = http.server.ThreadingHTTPServer(('127.0.0.1', port), Files)
    except OSError:
        server = http.server.ThreadingHTTPServer(('127.0.0.1', 0), Files)
        # Whoever has the old place now may have been given the old password.
        password = secrets.token_urlsafe(24)
    server.wanted = b'Basic ' + base64.b64encode(f'{USER}:{password}'.encode())
    server.mask = os.umask(0)
    os.umask(server.mask)
    KEPT.parent.mkdir(parents=True, exist_ok=True)
    new = KEPT.with_suffix('.new')
    with contextlib.suppress(FileNotFoundError):
        new.unlink()
    with open(os.open(new, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), 'w') as file:
        json.dump({'port': server.server_address[1], 'password': password, 'process': os.getpid()}, file)
    new.replace(KEPT)
    server.serve_forever()


def answers():
    """PORT PASSWORD of the one that runs, None when there is none."""
    try:
        last = json.loads(KEPT.read_text())
        # A number that was given to another program since then is not it.
        if b'files.py\0serve' not in Path(f'/proc/{int(last["process"])}/cmdline').read_bytes():
            return None
        with socket.create_connection(('127.0.0.1', int(last['port'])), 1):
            return last['port'], last['password']
    except (OSError, ValueError, KeyError, TypeError):
        return None


def start():
    found = answers()
    if not found:
        subprocess.Popen([sys.executable, os.path.abspath(__file__), 'serve'], start_new_session=True, cwd='/',
                         stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        end = time.time() + 15
        while not (found := answers()) and time.time() < end:
            time.sleep(0.1)
    if not found:
        sys.exit('it does not start')
    print('@files', *found, flush=True)


if __name__ == '__main__':
    {'start': start, 'serve': serve}[sys.argv[1]]()
