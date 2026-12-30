"""The files of Ubuntu, Windows and Mac over WebDAV, asked for as the Files app does it."""
import base64
import http.client
import json
import os
import subprocess
import sys
import urllib.parse
from pathlib import Path
from xml.etree import ElementTree

import pytest

TOOL = Path(__file__).parents[1] / 'apps/BarqApps/assets/barq-files.py'


@pytest.fixture
def ask(tmp_path):
    c = tmp_path / 'prefix/drive_c'
    (c / 'users/me').mkdir(parents=True)
    (c / 'users/me/ملف #1 100%.txt').write_text('hello world')
    (c / 'users/me/gone').symlink_to('/nowhere')
    (tmp_path / 'documents').mkdir()
    (tmp_path / 'documents/keep.txt').write_text('mine')
    (c / 'users/me/Documents').symlink_to(tmp_path / 'documents')
    values = os.environ | {'WINEPREFIX': str(tmp_path / 'prefix'), 'XDG_CACHE_HOME': str(tmp_path / 'cache')}
    said = subprocess.run([sys.executable, TOOL, 'start'], env=values, capture_output=True, text=True, check=True).stdout.split()
    assert said[0] == '@files'

    def request(method, path, body=None, password=said[2], **headers):
        link = http.client.HTTPConnection('127.0.0.1', int(said[1]), timeout=10)
        key = base64.b64encode(f'barq:{password}'.encode()).decode()
        link.request(method, urllib.parse.quote(path), body, {'Authorization': f'Basic {key}', 'Connection': 'close'} | headers)
        answer = link.getresponse()
        return answer.status, answer.read()
    request.c, request.values, request.said, request.documents = c, values, said, tmp_path / 'documents'
    yield request
    os.kill(json.loads((tmp_path / 'cache/barq-files').read_text())['process'], 15)


def names(answer):
    return [urllib.parse.unquote(each.text) for each in ElementTree.fromstring(answer).iter('{DAV:}href')]


def test_a_folder(ask):
    status, answer = ask('PROPFIND', '/windows/users/me', '<propfind/>', Depth='1')
    assert status == 207
    # Itself first, and no link to nowhere.
    assert names(answer)[0] == '/windows/users/me'
    assert set(names(answer)[1:]) == {'/windows/users/me/ملف #1 100%.txt', '/windows/users/me/Documents'}
    assert names(ask('PROPFIND', '/windows/users/me', Depth='0')[1]) == ['/windows/users/me']


def test_ubuntu_without_what_is_no_file(ask):
    found = names(ask('PROPFIND', '/ubuntu', Depth='1')[1])
    assert '/ubuntu/etc' in found and not {'/ubuntu/proc', '/ubuntu/dev', '/ubuntu/media'} & set(found)
    assert ask('GET', '/ubuntu/proc/self/environ')[0] == 404


def test_reading(ask):
    path = '/windows/users/me/ملف #1 100%.txt'
    assert ask('GET', path) == (200, b'hello world')
    assert ask('GET', path, Range='bytes=6-8') == (206, b'wor')
    assert ask('GET', path, Range='bytes=6-1000') == (206, b'world')
    assert ask('GET', path, Range='bytes=11-20')[0] == 416
    assert ask('GET', '/windows/users/me')[0] == 405


def test_changing(ask):
    me = ask.c / 'users/me'
    assert ask('PUT', '/windows/users/me/new.txt', b'one')[0] == 201
    assert ask('PUT', '/windows/users/me/new.txt', b'two')[0] == 204
    assert (me / 'new.txt').read_bytes() == b'two' and not list(me.glob('.barq-*'))
    assert ask('MKCOL', '/windows/users/me/a')[0] == 201 and ask('MKCOL', '/windows/users/me/a')[0] == 405
    to = 'http://127.0.0.1:1/' + urllib.parse.quote('windows/users/me/a/جديد.txt')
    assert ask('MOVE', '/windows/users/me/new.txt', Destination=to, Overwrite='T')[0] == 201
    assert (me / 'a/جديد.txt').read_bytes() == b'two'
    assert ask('DELETE', '/windows/users/me/a')[0] == 204 and not (me / 'a').exists()


def test_a_link_goes_and_not_what_is_behind_it(ask):
    assert ask('DELETE', '/windows/users/me/Documents')[0] == 204
    assert (ask.documents / 'keep.txt').read_text() == 'mine'


def test_only_with_the_password_and_only_what_is_shown(ask):
    assert ask('GET', '/windows/users', password='x')[0] == 401
    for path in ('/', '/other', '/windows/../../etc/passwd', '/windows/%2e%2e/x'):
        assert ask('PROPFIND', path)[0] == 404
    assert ask('DELETE', '/windows')[0] == 403


def test_it_is_started_once(ask):
    again = subprocess.run([sys.executable, TOOL, 'start'], env=ask.values, capture_output=True, text=True, check=True).stdout.split()
    assert again == ask.said
