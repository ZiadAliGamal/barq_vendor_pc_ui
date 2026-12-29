"""What Windows programs ask to be started with the computer, as barq-windows reads it: python3 -m pytest tests/test_starters.py"""
import re
import subprocess
import sys
from pathlib import Path

SCRIPT = (Path(__file__).resolve().parents[1] / 'apps/BarqApps/assets/barq-windows').read_text()
READER = re.search(r"python3 - \"\$WINEPREFIX\" \"\$AT_START\" \"\$@\" <<'PYTHON'\n(.*?)\nPYTHON\n", SCRIPT, re.S)[1]
RUN = r'Software\\{}Microsoft\\Windows\\CurrentVersion\\Run'


def asked(prefix, *change):
    """{name: (what, whether it may start)}"""
    done = subprocess.run([sys.executable, '-', str(prefix), str(prefix / 'said'), *change], input=READER, capture_output=True, text=True, check=True)
    return {name: (what, state) for name, what, state in (line.split('\t') for line in done.stdout.splitlines())}


def write(prefix, **programs):
    """A registry with these programs: NAME=(line, ...); several of one name are in several keys."""
    keys = ['user.reg', ''], ['system.reg', ''], ['system.reg', 'Wow6432Node' + chr(92) * 2]
    texts = {'user.reg': '', 'system.reg': ''}
    for number, (file, node) in enumerate(keys):
        texts[file] += f'[{RUN.format(node)}] 1700000000\n'
        texts[file] += ''.join(f'"{name}"="{lines[number]}"\n' for name, lines in programs.items() if number < len(lines) and lines[number]) + '\n'
    for file, text in texts.items():
        (prefix / file).write_text(text)


def states(prefix, *change):
    return {what: state for what, state in asked(prefix, *change).values()}


def test_a_switch_stays_with_its_program(tmp_path):
    write(tmp_path, Updater=('a.exe', 'b.exe'))
    assert asked(tmp_path) == {'Updater': ('a.exe', 'yes'), 'Updater (2)': ('b.exe', 'yes')}
    assert states(tmp_path, 'Updater (2)', 'no') == {'a.exe': 'yes', 'b.exe': 'no'}
    # The first one goes: the second one gets its name, and stays off.
    write(tmp_path, Updater=('', 'b.exe'))
    assert asked(tmp_path) == {'Updater': ('b.exe', 'no')}
    # It comes back as it was, and an update gives the one that is off another line.
    write(tmp_path, Updater=('a.exe', 'b.exe'))
    assert states(tmp_path) == {'a.exe': 'yes', 'b.exe': 'no'}
    write(tmp_path, Updater=('a.exe', 'c.exe'))
    assert states(tmp_path) == {'a.exe': 'yes', 'c.exe': 'no'}
    # The one that is off goes for good, and the other one is updated.
    write(tmp_path, Updater=('a.exe',))
    assert states(tmp_path) == {'a.exe': 'yes'}
    write(tmp_path, Updater=('d.exe',))
    assert states(tmp_path) == {'d.exe': 'yes'}
    assert states(tmp_path, 'Updater', 'no') == {'d.exe': 'no'}
    assert states(tmp_path, 'Updater', 'yes') == {'d.exe': 'yes'}


def test_what_an_older_version_kept(tmp_path):
    write(tmp_path, Updater=('a.exe', 'b.exe'), Other=('o.exe',))
    (tmp_path / 'said').write_text('Updater (2)\nOther\n')
    assert states(tmp_path) == {'a.exe': 'yes', 'b.exe': 'no', 'o.exe': 'no'}
    write(tmp_path, Updater=('', 'b.exe'), Other=('o.exe',), New=('n.exe',))
    assert states(tmp_path) == {'b.exe': 'no', 'o.exe': 'no', 'n.exe': 'yes'}


def test_a_folder_that_is_not_there_forgets_nothing(tmp_path):
    write(tmp_path, One=('a.exe',))
    assert states(tmp_path, 'One', 'no') == {'a.exe': 'no'}
    (tmp_path / 'user.reg').rename(tmp_path / 'away')
    assert asked(tmp_path) == {}
    (tmp_path / 'away').rename(tmp_path / 'user.reg')
    assert states(tmp_path) == {'a.exe': 'no'}


def test_every_program_has_its_own_switch(tmp_path):
    (tmp_path / 'user.reg').write_text(f'''WINE REGISTRY Version 2

[{RUN.format('')}] 1700000000
"Updater"="C:\\\\\\\\Program Files\\\\\\\\One\\\\\\\\update.exe /quiet"
"Two"="C:\\\\\\\\Tools\\\\\\\\run.exe C:\\\\\\\\My App\\\\\\\\b.exe"
"Quoted"="\\\\"C:\\\\\\\\Some thing\\\\\\\\a.exe\\\\" -s"

[Software\\\\Other] 1700000000
"No"="C:\\\\\\\\no.exe"
'''.replace('\\\\\\\\', '\\\\').replace('\\\\"', '\\"'))
    (tmp_path / 'system.reg').write_text(f'''[{RUN.format('Wow6432Node' + chr(92) * 2)}] 1700000000
"Updater"="C:\\\\Other\\\\update.exe"
"Same"="C:\\\\Other\\\\update.exe"
''')
    folder = tmp_path / 'drive_c/ProgramData/Microsoft/Windows/Start Menu/Programs/Startup'
    folder.mkdir(parents=True)
    (folder / 'Updater.lnk').touch()
    (folder / 'LOUD.LNK').touch()
    (folder / 'desktop.ini').touch()
    assert {name: what for name, (what, _) in asked(tmp_path).items()} == {
        'LOUD': '"Z:' + str(folder / 'LOUD.LNK').replace('/', '\\') + '"',
        'Updater': r'"C:\Program Files\One\update.exe" /quiet',
        'Two': r'C:\Tools\run.exe C:\My App\b.exe',
        'Quoted': r'"C:\Some thing\a.exe" -s',
        'Updater (2)': r'C:\Other\update.exe',
        'Updater (3)': '"Z:' + str(folder / 'Updater.lnk').replace('/', '\\') + '"',
    }
