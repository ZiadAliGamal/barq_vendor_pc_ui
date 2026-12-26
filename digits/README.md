# The shape of numbers

An app that asks Android to format a number gets the numerals of the language: ٢٦ in Arabic. Many apps do not ask, and write 26. So half of the
numbers on an Arabic screen were of one kind and half of the other.

`digits.cpp` stands where Android's text library (minikin) gives the letters of a word their glyphs, and shows every digit in the shape that the
person chose. That is in *Settings > System > Number style*, a page of [the App center](../apps/BarqApps/README.md), and in the system's language
itself, as Unicode writes it: `ar-EG-u-nu-latn` for 123, `ar-EG-u-nu-arab` for ١٢٣.

- Both ways: with ١٢٣ the 26 of an app is ٢٦, and with 123 a ٢٦ in a text is 26.
- Only what is drawn changes. The text in the app, and what one copies out of it, stay as they are.
- `mp4`, `1080p` and `v1.2` stay as they are: numbers inside of Latin words are names.
- An app that speaks another language than the system has the numerals of its own language.
- The Terminal and the text editor show what a file has.

It reaches all texts that go through Android's own text library. Games, web pages and programs for Windows, Ubuntu and Mac draw their texts
themselves. Windows programs find the choice where Windows keeps it.

The main repository's `scripts/image/programs.sh` compiles it for 64 and 32 bits, and `scripts/image/digits.py` puts it in place.
