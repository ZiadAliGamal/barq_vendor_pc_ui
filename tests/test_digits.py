#!/usr/bin/env python3
"""The languages with numerals of their own are in three places: the question in the App center, what draws them, and what tells
Windows programs."""
import re
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent.parent
APP = HERE / 'apps/BarqApps'


class Digits(unittest.TestCase):
    def test_same_everywhere(self):
        drawn = {m[1]: int(m[2], 16) for m in re.finditer(r'\{"(\w+)", (0x\w+), (?:true|false)\}', (HERE / 'digits/digits.cpp').read_text())}
        asked = {language: name for name, languages in re.findall(r'"(\w+)" to "([a-z ]+)"', (APP / 'src/org/barqos/apps/core/OwnDigits.kt').read_text())
                 for language in languages.split()}
        table = re.search(r'local -A zero=\((.*?)\)', (APP / 'assets/barq-windows').read_text(), re.S)[1]
        zero = {name: int(first, 16) for name, first in re.findall(r'\[(\w+)\]=(\w+)', table)}
        self.assertEqual(drawn, {language: zero[name] for language, name in asked.items()})
        self.assertGreater(len(drawn), 25)

    def test_words(self):
        """The question is asked in every one of these languages that the app has."""
        asked = set(re.findall(r'"(\w+)", 0x', (HERE / 'digits/digits.cpp').read_text()))
        for folder in (APP / 'res').glob('values-*'):
            language = folder.name.removeprefix('values-').removeprefix('b+').split('-')[0].split('+')[0]
            if language in asked:
                self.assertEqual((folder / 'strings.xml').read_text().count('name="digits_'), 4, folder.name)


if __name__ == '__main__':
    unittest.main()
