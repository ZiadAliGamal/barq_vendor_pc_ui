"""What Windows programs ask to be started with the computer, as barq-windows reads it: python3 -m pytest tests/test_starters.py"""
import re
import subprocess
import sys
from pathlib import Path

SCRIPT = (Path(__file__).resolve().parents[1] / 'apps/BarqApps/assets/barq-windows').read_text()
READER = re.search(r"python3 - \"\$WINEPREFIX\" <<'PYTHON'\n(.*?)\nPYTHON\n", SCRIPT, re.S)[1]
RUN = r'Software\\{}Microsoft\\Windows\\CurrentVersion\\Run'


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
    done = subprocess.run([sys.executable, '-', str(tmp_path)], input=READER, capture_output=True, text=True, check=True)
    lines = dict(line.split('\t') for line in done.stdout.splitlines())
    assert lines == {
        'Updater': r'"C:\Program Files\One\update.exe" /quiet',
        'Two': r'C:\Tools\run.exe C:\My App\b.exe',
        'Quoted': r'"C:\Some thing\a.exe" -s',
        'Updater (2)': r'C:\Other\update.exe',
        'Updater (3)': '"Z:' + str(folder / 'Updater.lnk').replace('/', '\\') + '"',
    }
