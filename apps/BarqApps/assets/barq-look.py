#!/usr/bin/env python3
"""The look of Barq OS for Windows programs: barq-look.py LIGHT.msstyles FOLDER [ACCENT]

Buttons, fields, lists, menus, tabs and scroll bars of Windows programs are drawn from a "visual style": a file with a
description and pictures. This makes two of them, barq.msstyles and barq-dark.msstyles, from the one that comes with what runs
the programs: its description with the measures of every part, and new shapes and colors, those of Barq OS. Beside each goes a
list of the colors that programs ask Windows for (barq.colors, barq-dark.colors). ACCENT is another color than the blue of
Barq OS, as 2563eb.
"""
import re
import struct
import sys
from pathlib import Path

LIGHT = {
    'text': (15, 23, 42), 'faint': (148, 160, 178), 'line': (199, 208, 221), 'strong': (138, 152, 172), 'face': (243, 246, 251), 'field': (255, 255, 255),
    'control': (255, 255, 255), 'off': (236, 240, 246), 'accent': (37, 99, 235), 'hover': (59, 118, 243), 'pressed': (29, 78, 200), 'soft': (228, 237, 254),
    'softer': (205, 221, 253), 'track': (236, 240, 247), 'thumb': (190, 201, 217), 'thumb-hover': (150, 164, 184), 'on-accent': (255, 255, 255),
    'tab': (243, 246, 251), 'tab-hover': (228, 237, 254),
}
DARK = {
    'text': (232, 237, 246), 'faint': (122, 134, 154), 'line': (62, 74, 97), 'strong': (112, 126, 150), 'face': (27, 35, 52), 'field': (18, 25, 40),
    'control': (43, 54, 77), 'off': (34, 43, 62), 'accent': (59, 130, 246), 'hover': (96, 155, 250), 'pressed': (37, 99, 235), 'soft': (38, 56, 94),
    'softer': (48, 74, 128), 'track': (23, 31, 47), 'thumb': (75, 89, 115), 'thumb-hover': (108, 124, 152), 'on-accent': (255, 255, 255),
    'tab': (124, 146, 184), 'tab-hover': (150, 172, 212),
}


# ---- pictures ----

class Picture:
    """Red, green, blue and opacity from 0 to 255 for every point, straight (not multiplied)."""

    def __init__(self, width, height, color=None):
        self.width, self.height = width, height
        self.points = [(*color, 255.0) if color else (0.0, 0.0, 0.0, 0.0)] * (width * height)

    def put(self, x, y, color, cover):
        at = y * self.width + x
        red, green, blue, alpha = self.points[at]
        new = cover + alpha / 255 * (1 - cover)
        if new <= 0:
            return
        old = alpha / 255 * (1 - cover)
        self.points[at] = ((color[0] * cover + red * old) / new, (color[1] * cover + green * old) / new, (color[2] * cover + blue * old) / new, new * 255)

    def shape(self, box, distance, color):
        left, top, right, bottom = box
        for y in range(max(0, int(top) - 1), min(self.height, int(bottom) + 2)):
            for x in range(max(0, int(left) - 1), min(self.width, int(right) + 2)):
                cover = 0.5 - distance(x + 0.5, y + 0.5)
                if cover > 0:
                    self.put(x, y, color, min(1.0, cover))

    def box(self, left, top, right, bottom, radius, fill, border=None, width=1.0):
        """A rectangle with round corners, and a line around it."""
        if border:
            self.box(left, top, right, bottom, radius, border)
            left, top, right, bottom, radius = left + width, top + width, right - width, bottom - width, max(0.0, radius - width)
        middle_x, middle_y = (left + right) / 2, (top + bottom) / 2
        half_x, half_y = (right - left) / 2 - radius, (bottom - top) / 2 - radius

        def distance(x, y):
            far_x, far_y = abs(x - middle_x) - half_x, abs(y - middle_y) - half_y
            return (max(far_x, 0) ** 2 + max(far_y, 0) ** 2) ** 0.5 + min(max(far_x, far_y), 0) - radius

        self.shape((left, top, right, bottom), distance, fill)

    def frame(self, left, top, right, bottom, radius, border, width=1.0):
        """Only the line."""
        middle_x, middle_y = (left + right) / 2, (top + bottom) / 2
        half_x, half_y, inner = (right - left) / 2 - radius, (bottom - top) / 2 - radius, width / 2

        def distance(x, y):
            far_x, far_y = abs(x - middle_x) - half_x, abs(y - middle_y) - half_y
            edge = (max(far_x, 0) ** 2 + max(far_y, 0) ** 2) ** 0.5 + min(max(far_x, far_y), 0) - radius
            return abs(edge + inner) - inner

        self.shape((left, top, right, bottom), distance, border)

    def stroke(self, points, width, color):
        """A line with round ends through the points."""
        for (ax, ay), (bx, by) in zip(points, points[1:]):
            length = (bx - ax) ** 2 + (by - ay) ** 2 or 1

            def distance(x, y, ax=ax, ay=ay, bx=bx, by=by, length=length):
                along = max(0.0, min(1.0, ((x - ax) * (bx - ax) + (y - ay) * (by - ay)) / length))
                return ((x - ax - along * (bx - ax)) ** 2 + (y - ay - along * (by - ay)) ** 2) ** 0.5 - width / 2

            half = width / 2
            self.shape((min(ax, bx) - half, min(ay, by) - half, max(ax, bx) + half, max(ay, by) + half), distance, color)

    def bitmap(self):
        rows = []
        for y in range(self.height - 1, -1, -1):
            for red, green, blue, alpha in self.points[y * self.width:(y + 1) * self.width]:
                rows.append(bytes((int(blue + 0.5), int(green + 0.5), int(red + 0.5), int(alpha + 0.5))))
        return struct.pack('<IiiHHIIiiII', 40, self.width, self.height, 1, 32, 0, 0, 0, 0, 0, 0) + b''.join(rows)


def read(data):
    """(width, height, points from the top, whether they have an opacity) of a picture with 24 or 32 bits."""
    size, width, height, _, bits, packing = struct.unpack_from('<IiiHHI', data)
    start, step = size + (12 if packing == 3 and size == 40 else 0), bits // 8
    line, up = (width * step + 3) & ~3, height > 0
    points = []
    for y in range(abs(height)):
        at = start + (abs(height) - 1 - y if up else y) * line
        row = data[at:at + width * step]
        points += [(row[i + 2], row[i + 1], row[i], row[i + 3] if step == 4 else 255) for i in range(0, width * step, step)]
    return width, abs(height), points


def mix(one, other, part):
    return tuple(a + (b - a) * part for a, b in zip(one, other))


class Colors:
    """The colors of the style it comes from, by those of Barq OS."""

    def __init__(self, palette):
        self.palette, self.known = palette, {}

    def __call__(self, color):
        if color not in self.known:
            self.known[color] = self.find(*color)
        return self.known[color]

    def find(self, red, green, blue):
        palette, low, high = self.palette, min(red, green, blue), max(red, green, blue)
        if high - low < 14:
            steps = ((0, 'text'), (106, 'faint'), (174, 'line'), (227, 'off'), (245, 'face'), (255, 'control'))
            for (dark, name), (bright, other) in zip(steps, steps[1:]):
                if low <= bright:
                    return mix(palette[name], palette[other], (low - dark) / (bright - dark))
        if red > blue:  # what warns: red and yellow stay as they are
            return red, green, blue
        accent = palette['pressed'] if green < 130 else palette['accent']
        return mix(palette['control'], accent, min(1.0, (255 - low) / 207))

    def picture(self, data):
        width, height, points = read(data)
        picture = Picture(width, height)
        picture.points = [(*self((red, green, blue)), alpha) if alpha else (0.0, 0.0, 0.0, 0.0) for red, green, blue, alpha in points]
        return picture


# ---- the parts with a shape of their own ----

def strip(width, height, count, draw, back=None):
    """Pictures of a part's states under each other; draw(state) gives a list of (method, arguments) for one."""
    whole = Picture(width, height * count)
    for state in range(count):
        one = Picture(width, height, back)
        draw(one, state)
        whole.points[state * height * width:(state + 1) * height * width] = one.points
    return whole


def buttons(p):
    looks = [('control', 'line'), ('soft', 'accent'), ('pressed', 'pressed'), ('off', 'line'), ('accent', 'accent'), ('hover', 'hover')]
    return strip(24, 24, 6, lambda one, state: one.box(0, 0, 24, 24, 6, p[looks[state][0]], p[looks[state][1]]))


def check_boxes(p, size):
    unit, width = size / 13, max(1.0, size / 13)

    def draw(one, state):
        kind, mood = divmod(state, 4)
        if kind == 0:
            fill, border = [('field', 'strong'), ('soft', 'accent'), ('softer', 'pressed'), ('off', 'line')][mood]
            one.box(0, 0, size, size, 3 * unit, p[fill], p[border], width)
            return
        fill = [p['accent'], p['hover'], p['pressed'], p['line']][mood]
        one.box(0, 0, size, size, 3 * unit, fill)
        white = p['on-accent'] if mood != 3 else p['face']
        if kind in (1, 3):
            one.stroke([(3.1 * unit, 6.8 * unit), (5.5 * unit, 9.2 * unit), (9.9 * unit, 4.2 * unit)], 1.6 * unit, white)
        elif kind == 2:
            one.stroke([(3.6 * unit, 6.5 * unit), (9.4 * unit, 6.5 * unit)], 1.7 * unit, white)
        else:
            one.stroke([(4.2 * unit, 4.2 * unit), (8.8 * unit, 8.8 * unit)], 1.6 * unit, white)
            one.stroke([(8.8 * unit, 4.2 * unit), (4.2 * unit, 8.8 * unit)], 1.6 * unit, white)

    return strip(size, size, 20, draw)


def radio_buttons(p, size):
    unit, width, half = size / 13, max(1.0, size / 13), size / 2

    def draw(one, state):
        kind, mood = divmod(state, 4)
        if kind == 0:
            fill, border = [('field', 'strong'), ('soft', 'accent'), ('softer', 'pressed'), ('off', 'line')][mood]
            one.box(0, 0, size, size, half, p[fill], p[border], width)
            return
        dot = [2.4, 2.8, 2.1, 2.4][mood] * unit
        one.box(0, 0, size, size, half, [p['accent'], p['hover'], p['pressed'], p['line']][mood])
        one.box(half - dot, half - dot, half + dot, half + dot, dot, p['on-accent'] if mood != 3 else p['face'])

    return strip(size, size, 8, draw)


def fields(p):
    looks = [('field', 'line', 1), ('field', 'strong', 1), ('field', 'accent', 1), ('off', 'line', 1)]
    return strip(5, 5, 4, lambda one, state: one.box(0, 0, 5, 5, 2, p[looks[state][0]], p[looks[state][1]], looks[state][2]))


def drop_downs(p):
    looks = [('control', 'line'), ('soft', 'accent'), ('softer', 'accent'), ('off', 'line')]
    return strip(12, 21, 4, lambda one, state: one.box(0, 0, 12, 21, 5, p[looks[state][0]], p[looks[state][1]]))


def drop_down_ends(p):
    def draw(one, state):
        if state in (1, 2):
            one.box(1, 2, 11, 21, 4, p['soft' if state == 1 else 'softer'])
    return strip(12, 23, 4, draw)


def scroll_arrows(p):
    def draw(one, state):
        mood = state % 4 if state < 16 else 0
        if mood in (1, 2):
            one.box(1, 1, 16, 16, 5, p['softer' if mood == 1 else 'accent'])
    return strip(17, 17, 20, draw, p['track'])


def thumbs(p, is_upright):
    looks = ['thumb', 'thumb-hover', 'accent', 'track', 'thumb-hover']

    def draw(one, state):
        inset = 5 if state in (0, 3) else 4
        if is_upright:
            one.box(inset, 1, 17 - inset, 16, (17 - 2 * inset) / 2, p[looks[state]])
        else:
            one.box(1, inset, 16, 17 - inset, (17 - 2 * inset) / 2, p[looks[state]])

    return strip(17, 17, 5, draw, p['track'])


def tabs(p):
    def draw(one, state):
        if state == 1:
            one.box(1, 2, 15, 26, 5, p['tab-hover'])
        elif state in (2, 4):
            one.box(0, 0, 16, 28, 5, p['face'], p['line'])
            one.box(3, 0, 13, 2, 1, p['accent'])
        elif p['text'][0] > 128:  # in the dark
            # Their text is black, whatever the colors are.
            one.box(1, 2, 15, 26, 5, p['tab'])
    return strip(16, 21, 5, draw, p['face'])


def tab_pane(p):
    picture = Picture(48, 48, p['face'])
    picture.frame(0, 0, 48, 48, 0, p['line'])
    return picture


def bars(p, name):
    picture = Picture(12, 12)
    picture.box(0, 0, 12, 12, 5, p[name], p['line'] if name == 'off' else None)
    return picture


def menu_items(p):
    def draw(one, state):
        if state in (1, 3):
            one.box(1, 0, 13, 14, 4, p['softer' if state == 1 else 'off'])
    return strip(14, 14, 4, draw, p['control'])


def bar_items(p):
    def draw(one, state):
        if state in (1, 2, 4, 5):
            one.box(0, 0, 14, 14, 4, p['soft' if state in (1, 4) else 'softer'])
    return strip(14, 14, 6, draw)


def tool_buttons(p):
    fills = [None, 'soft', 'softer', None, 'softer', 'softer', 'soft', 'soft']

    def draw(one, state):
        if fills[state]:
            one.box(0, 0, 14, 20, 4, p[fills[state]])
    return strip(14, 20, 8, draw)


def list_item(p, name, border=None):
    picture = Picture(12, 12)
    picture.box(0, 0, 12, 12, 4, p[name], p[border] if border else None)
    return picture


def header_items(p):
    fills = ['field', 'soft', 'softer']

    def draw(one, state):
        one.box(0, 0, 6, 24, 0, p[fills[state % 3]])
        one.box(5, 5, 6, 19, 0, p['line'])
        one.box(0, 23, 6, 24, 0, p['line'])
    return strip(6, 24, 12, draw)


def group_box(p):
    picture = Picture(22, 20)
    picture.frame(0, 0, 22, 20, 6, p['line'])
    return picture


def knobs(p, width, height):
    fills = ['accent', 'hover', 'pressed', 'line', 'hover']
    round_ = min(width, height) / 2
    return strip(width, height, 5, lambda one, state: one.box(0, 0, width, height, round_, p[fills[state]]))


def track(p):
    picture = Picture(7, 10)
    picture.box(0, 3, 7, 7, 2, p['thumb'])
    return picture


def tip(p):
    picture = Picture(9, 22, p['control'])
    picture.frame(0, 0, 9, 22, 0, p['line'])
    return picture


def flat(p, name, width, height):
    return Picture(width, height, p[name])


def nothing(width, height):
    return Picture(width, height)


# ---- the description ----

class Description:
    """Sections of KEY = VALUE lines, in their order."""

    def __init__(self, text):
        self.sections, lines = [], None
        for line in text.splitlines():
            line = line.strip()
            if not line or line.startswith(';'):
                continue
            if line.startswith('['):
                lines = []
                self.sections.append((line[1:line.index(']')], lines))
            else:
                key, _, value = line.partition('=')
                lines.append([key.strip(), value.strip()])

    def set(self, section, **values):
        """Changes values of a section, or adds the section."""
        found = next((lines for name, lines in self.sections if name.lower() == section.lower()), None)
        if found is None:
            found = []
            self.sections.append((section, found))
        for key, value in values.items():
            for pair in found:
                if pair[0].lower() == key.lower():
                    pair[1] = value
                    break
            else:
                found.append([key, value])

    def pictures(self):
        for name, lines in self.sections:
            for key, value in lines:
                if key.lower().startswith('imagefile'):
                    yield value

    def text(self):
        return '\r\n'.join(f'[{name}]\r\n' + '\r\n'.join(f'{key} = {value}' for key, value in lines) + '\r\n' for name, lines in self.sections)


def describe(text, palette, colors):
    style = Description(text)
    for _, lines in style.sections:
        for pair in lines:
            numbers = re.fullmatch(r'(\d+) (\d+) (\d+)', pair[1])
            if numbers and 'color' in pair[0].lower() or numbers and len(lines) > 30:
                pair[1] = ' '.join(str(round(c)) for c in colors(tuple(int(n) for n in numbers.groups())))
            elif 'font' in pair[0].lower() and pair[1].startswith('Tahoma'):
                pair[1] = 'Segoe UI, 9'
    say = {name: ' '.join(str(c) for c in color) for name, color in palette.items()}
    for part in ('Globals', 'Button', 'Button.Checkbox', 'Button.Radiobutton', 'Button.Commandlink', 'ComboBox', 'Edit', 'Header', 'ListBox', 'ListView',
                 'Explorer::ListView', 'Explorer::TreeView', 'Menu', 'Rebar', 'Spin', 'Status', 'Tab', 'TaskDialog', 'Toolbar', 'Tooltip', 'TreeView'):
        style.set(part, TextColor=say['text'])
    # Without a picture the pages of a tab have the color of windows, and their text the color that goes with it.
    style.set('Tab.Body', BgType='ImageFile', ImageFile='barq_none.bmp')
    style.set('Button.Pushbutton', SizingMargins='8, 8, 8, 8', TextColor=say['text'], Transparent='True')
    style.set('Button.Pushbutton(Hot)', TextColor=say['text'])
    for state in ('Pressed', 'Defaulted', 'DefaultedAnimating'):
        style.set(f'Button.Pushbutton({state})', TextColor=say['on-accent'])
    style.set('Button.Groupbox', SizingMargins='7, 7, 7, 7', TextColor=say['text'])
    style.set('ComboBox.ReadOnly', SizingMargins='5, 5, 5, 5')
    for part in ('Right', 'Left'):
        style.set(f'ComboBox.DropDownButton{part}', SizingMargins='5, 5, 6, 6', Transparent='True')
    style.set('ComboBox.DropDownButton', SizingMargins='5, 5, 5, 5', Transparent='True')
    style.set('ComboBox.DropDownItem(HighLighted)', FillColor=say['softer'], TextColor=say['text'])
    style.set('ScrollBar.ThumbBtnVert', SizingMargins='0, 0, 8, 8')
    style.set('ScrollBar.ThumbBtnHorz', SizingMargins='8, 8, 0, 0')
    for part in ('TabItem', 'TabItemLeftEdge', 'TabItemRightEdge', 'TabItemBothEdge'):
        for top in ('', 'Top'):
            style.set(f'Tab.{top}{part}', SizingMargins='6, 6, 7, 7')
    for part, fill in (('Bar', 'off'), ('BarVert', 'off'), ('TransparentBar', 'off'), ('TransparentBarVert', 'off'), ('Chunk', 'accent'), ('ChunkVert', 'accent'),
                       ('Fill', 'accent'), ('FillVert', 'accent')):
        style.set(f'Progress.{part}', BgType='ImageFile', SizingType='Stretch', SizingMargins='5, 5, 5, 5', ContentMargins='0, 0, 0, 0', Transparent='True',
                  ImageCount='1', ImageLayout='Vertical', ImageFile=f'barq_progress_{fill}.bmp')
    style.set('Menu.PopupItem', SizingMargins='5, 5, 5, 5')
    style.set('Menu.PopupItem(Hot)', TextColor=say['text'])
    style.set('Menu.BarItem', SizingMargins='5, 5, 5, 5')
    for part in ('Button', 'DropdownButton', 'SplitButton', 'SplitButtonDropdown'):
        style.set(f'Toolbar.{part}', SizingMargins='5, 5, 6, 6')
    for name, _ in style.sections:
        if re.match(r'Explorer::(List|Tree)View\.(List|Tree)Item\(|(Explorer::)?ListView\.GroupHeader\(', name):
            style.set(name, SizingMargins='5, 5, 5, 5')
    style.set('TrackBar.Track', SizingMargins='2, 2, 4, 4', Transparent='True')
    for part in ('Thumb', 'ThumbVert'):
        style.set(f'TrackBar.{part}', SizingMargins='5, 5, 5, 5', SizingType='Stretch', Transparent='True')
    return style


def drawn(p, name, size):
    """The picture of a part, or None for one that only gets its colors changed. NAME as in the description, without color and end."""
    width, height = size
    sized = re.fullmatch(r'(.*)_(\d+)px', name)
    if sized and sized[1] == 'checkbox':
        return check_boxes(p, width)
    if sized and sized[1] == 'radiobutton':
        return radio_buttons(p, width)
    if name.startswith('scrollbar_gripper'):
        return nothing(width, height)
    if re.match(r'scrollbar_(lower|upper)_track', name):
        return flat(p, 'track', width, height)
    if re.match(r'trackbar_thumb_(down|up|left|right)', name):
        return knobs(p, width, height // 5)
    if re.match(r'explorer_(list|tree)view_item|listview_group_header_(open|close)', name):
        return list_item(p, 'off' if 'not_focus' in name else 'softer' if 'selected' in name else 'soft')
    if name.startswith('edit_border') or name == 'combobox_border':
        return fields(p)
    makers = {
        'button': buttons, 'groupbox': group_box, 'combobox_readonly': drop_downs, 'combobox_dropdownbutton': drop_downs,
        'combobox_dropdownbutton_right': drop_down_ends, 'combobox_dropdownbutton_left': drop_down_ends, 'scrollbar_arrows': scroll_arrows,
        'scrollbar_thumb_vertical': lambda q: thumbs(q, True), 'scrollbar_thumb_horizontal': lambda q: thumbs(q, False),
        'tab_item': tabs, 'tab_item_left': tabs, 'tab_item_right': tabs, 'tab_pane_edge': tab_pane,
        'menu_popup_item': menu_items, 'menu_bar_item': bar_items, 'menu_bar_background': lambda q: flat(q, 'face', width, height),
        'menu_popup_gutter': lambda q: flat(q, 'control', width, height), 'toolbar_buttons': tool_buttons, 'toolbar_buttons_split': tool_buttons,
        'toolbar_buttons_split_dropdown': tool_buttons, 'header_item': header_items, 'rebar_background': lambda q: flat(q, 'face', width, height),
        'status_background': lambda q: flat(q, 'face', width, height), 'tooltip_standard': tip, 'trackbar_slider_track': track,
        'trackbar_thumb_horizontal': lambda q: knobs(q, 11, 21), 'trackbar_thumb_vertical': lambda q: knobs(q, 21, 11),
    }
    return makers[name](p) if name in makers else None


# ---- the files ----

def resources(data):
    """{(kind, name, language): bytes} of a program file."""
    pe = struct.unpack_from('<I', data, 60)[0]
    sections, optional = struct.unpack_from('<H', data, pe + 6)[0], struct.unpack_from('<H', data, pe + 20)[0]
    directories = pe + 24 + (112 if struct.unpack_from('<H', data, pe + 24)[0] == 0x20B else 96)
    address = struct.unpack_from('<I', data, directories + 16)[0]
    table = [struct.unpack_from('<IIII', data, pe + 24 + optional + 40 * i + 8) for i in range(sections)]

    def place(virtual):
        return next(raw + virtual - start for size, start, raw_size, raw in table if start <= virtual < start + max(size, raw_size))

    root, found = place(address), {}

    def called(name):
        if not name & 0x80000000:
            return name
        at = root + (name & 0x7FFFFFFF)
        length = struct.unpack_from('<H', data, at)[0]
        return data[at + 2:at + 2 + 2 * length].decode('utf-16le')

    def walk(offset, names):
        named, numbered = struct.unpack_from('<HH', data, offset + 12)
        for i in range(named + numbered):
            name, child = struct.unpack_from('<II', data, offset + 16 + 8 * i)
            if child & 0x80000000:
                walk(root + (child & 0x7FFFFFFF), names + (called(name),))
            else:
                virtual, size = struct.unpack_from('<II', data, root + child)
                found[names + (called(name),)] = data[place(virtual):place(virtual) + size]

    walk(root, ())
    return found


def program_file(entries):
    """A program file without a program: only the resources."""
    base, tree = 0x1000, {}
    for (kind, name, language), data in entries.items():
        tree.setdefault(kind, {}).setdefault(name, {})[language] = data
    order = lambda names: sorted((n for n in names if isinstance(n, str)), key=str.upper) + sorted(n for n in names if not isinstance(n, str))
    folders, leaves, texts = [], [], []

    def visit(node, level):
        at = len(folders)
        folders.append([node, level, []])
        for key in order(node):
            if level < 2:
                folders[at][2].append((key, visit(node[key], level + 1)))
            else:
                leaves.append(node[key])
                folders[at][2].append((key, len(leaves) - 1))
            if isinstance(key, str) and key not in texts:
                texts.append(key)
        return at

    visit(tree, 0)
    places, at = [], 0
    for _, _, children in folders:
        places.append(at)
        at += 16 + 8 * len(children)
    leaf_start = at
    at += 16 * len(leaves)
    text_places = {}
    for text in texts:
        text_places[text] = at
        at += 2 + 2 * len(text)
    data_places = []
    for data in leaves:
        at = (at + 7) & ~7
        data_places.append(at)
        at += len(data)
    section = bytearray(at)
    for place, (_, level, children) in zip(places, folders):
        named = sum(isinstance(key, str) for key, _ in children)
        struct.pack_into('<IIHHHH', section, place, 0, 0, 0, 0, named, len(children) - named)
        for i, (key, child) in enumerate(children):
            name = 0x80000000 | text_places[key] if isinstance(key, str) else key
            target = 0x80000000 | places[child] if level < 2 else leaf_start + 16 * child
            struct.pack_into('<II', section, place + 16 + 8 * i, name, target)
    for i, (data, place) in enumerate(zip(leaves, data_places)):
        struct.pack_into('<IIII', section, leaf_start + 16 * i, base + place, len(data), 0, 0)
        section[place:place + len(data)] = data
    for text, place in text_places.items():
        struct.pack_into('<H', section, place, len(text))
        section[place + 2:place + 2 + 2 * len(text)] = text.encode('utf-16le')
    raw = (len(section) + 511) & ~511
    head = bytearray(512)
    head[0:2] = b'MZ'
    struct.pack_into('<I', head, 60, 64)
    head[64:68] = b'PE\0\0'
    struct.pack_into('<HHIIIHH', head, 68, 0x14C, 1, 0, 0, 0, 224, 0x2102)
    struct.pack_into('<HBBIIIIIIIIIHHHHHHIIIIHHIIIIII', head, 88, 0x10B, 1, 0, 0, raw, 0, 0, 0, base, 0x10000000, 4096, 512, 4, 0, 0, 0, 4, 0, 0,
                     (base + len(section) + 4095) & ~4095, 512, 0, 2, 0, 0x100000, 0x1000, 0x100000, 0x1000, 0, 16)
    struct.pack_into('<II', head, 88 + 96 + 16, base, len(section))
    struct.pack_into('<8sIIIIIIHHI', head, 88 + 224, b'.rsrc', len(section), base, raw, 512, 0, 0, 0, 0, 0x40000040)
    return bytes(head) + bytes(section) + bytes(raw - len(section))


def system_colors(p):
    """What programs get when they ask Windows for a color, by its names in the registry."""
    names = {
        'text': 'ButtonText InfoText MenuText TitleText WindowText', 'faint': 'GrayText InactiveTitleText', 'line': 'ActiveBorder ButtonShadow WindowFrame',
        'strong': 'ButtonDkShadow', 'face': 'ButtonFace InactiveBorder ActiveTitle InactiveTitle GradientActiveTitle GradientInactiveTitle MenuBar ButtonLight Scrollbar',
        'field': 'Window', 'control': 'Menu InfoWindow ButtonHilight', 'off': 'ButtonAlternateFace AppWorkSpace', 'accent': 'Hilight MenuHilight HotTrackingColor Background',
        'on-accent': 'HilightText',
    }
    return ''.join(f'{name}={" ".join(str(c) for c in p[color])}\n' for color, all_ in names.items() for name in all_.split())


def make(source, palette):
    colors = Colors(palette)
    pictures = {name: data for (kind, name, _), data in source.items() if kind == 2}
    text = next(data for (kind, name, _), data in source.items() if name == 'BLUE_INI').decode('utf-16le').rstrip('\0')
    style = describe(text, palette, colors)
    entries = {key: data for key, data in source.items() if key[0] in ('PACKTHEM_VERSION', 'COLORNAMES', 'SIZENAMES', 'FILERESNAMES')}
    entries['TEXTFILE', 'BLUE_INI', 0] = (style.text() + '\r\n').encode('utf-16le')
    entries['TEXTFILE', 'THEMES_INI', 0] = '[documentation]\r\nDisplayName = Barq OS\r\nToolTip = Barq OS\r\n\r\n'.encode('utf-16le')
    for file in dict.fromkeys(style.pictures()):
        name = file.upper().replace('.', '_').replace('\\', '_')
        plain = file.lower().removesuffix('.bmp').removeprefix('blue_')
        if plain.startswith('barq_progress_'):
            entries[2, name, 0] = bars(palette, plain.removeprefix('barq_progress_')).bitmap()
        elif name in pictures:
            size = struct.unpack_from('<ii', pictures[name], 4)
            entries[2, name, 0] = (drawn(palette, plain, (size[0], abs(size[1]))) or colors.picture(pictures[name])).bitmap()
    return program_file(entries)


def with_accent(palette, accent):
    """The same shades around another color. In the dark it is lighter, to be seen as well."""
    white, back = (255, 255, 255), palette['face'] if palette is DARK else (255, 255, 255)
    main = mix(accent, white, 0.25) if palette is DARK else accent
    # White letters need a color that is dark enough: 3:1 against it.
    light = sum(part * (c / 255) ** 2.2 for part, c in zip((0.2126, 0.7152, 0.0722), main))
    if light > 0.3:
        main = tuple(c * (0.3 / light) ** (1 / 2.2) for c in main)
    changed = {'accent': main, 'hover': mix(main, white, 0.16), 'pressed': mix(main, (0, 0, 0), 0.18), 'soft': mix(back, main, 0.12), 'softer': mix(back, main, 0.23)}
    if palette is DARK:
        changed |= {'soft': mix(back, main, 0.25), 'softer': mix(back, main, 0.42)}
    else:
        changed['tab-hover'] = changed['soft']
    return palette | {name: tuple(round(c) for c in color) for name, color in changed.items()}


def main():
    source, folder = resources(Path(sys.argv[1]).read_bytes()), Path(sys.argv[2])
    accent = tuple(bytes.fromhex(sys.argv[3])) if len(sys.argv) > 3 and sys.argv[3] != '2563eb' else None
    folder.mkdir(parents=True, exist_ok=True)
    for name, palette in (('barq', LIGHT), ('barq-dark', DARK)):
        if accent:
            palette = with_accent(palette, accent)
        # Programs that run may have the old ones open.
        for kind, data in ('msstyles', make(source, palette)), ('colors', system_colors(palette).encode()):
            (folder / f'{name}.{kind}.new').write_bytes(data)
            (folder / f'{name}.{kind}.new').replace(folder / f'{name}.{kind}')


if __name__ == '__main__':
    main()
