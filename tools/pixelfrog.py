"""Draws the pixel frog frames as VectorDrawables. Left half of each row is given; the right half mirrors it."""
import sys, pathlib
RES = pathlib.Path(sys.argv[1])

BODY = [            # rows 0..13, columns 0..7
    "........",
    ".####...",
    "#....#..",
    "#....###",
    "#....#..",
    "#####...",
    "#.......",
    "#.......",
    "#.......",
    "#.......",
    "#.......",
    "#.......",
    ".#......",
    "..######",
]
def with_rows(base, rows):
    out = list(base)
    for r, cells in rows.items():
        row = list(out[r])
        for c in cells: row[c] = '#'
        out[r] = ''.join(row)
    return out

FRAMES = {
    # row 3, columns 2-3: the pupils
    'closed': with_rows(BODY, {3: [2, 3], 9: [3], 10: [4, 5, 6, 7]}),
    'open':   with_rows(BODY, {3: [2, 3], 8: [4, 5, 6, 7], 9: [3], 10: [3], 11: [4, 5, 6, 7]}),
    'happy':  with_rows(BODY, {3: [2, 3], 8: [2], 9: [3], 10: [4, 5, 6, 7]}),
    'sad':    with_rows(BODY, {3: [1, 2, 3, 4], 9: [4, 5, 6, 7], 10: [3]}),
    'asleep': with_rows(BODY, {3: [1, 2, 3, 4], 4: [1, 2, 3, 4], 10: [6, 7]}),
}

def rects(frame, dy=1.0):
    parts = []
    for r, half in enumerate(frame):
        row = half + half[::-1]
        c = 0
        while c < 16:
            if row[c] == '#':
                start = c
                while c < 16 and row[c] == '#': c += 1
                parts.append(f"M{start},{r + dy}h{c - start}v1h-{c - start}z")
            else: c += 1
    return ''.join(parts)

HEAD = '<?xml version="1.0" encoding="utf-8"?>\n<!-- SPDX-License-Identifier: GPL-3.0-only -->\n<!-- generated: the pixel frog, 16x16 -->\n'
def vector(size, frame, dy=1.0, colour='@color/ai_frog'):
    return (HEAD + f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            f'    android:width="{size}dp" android:height="{size}dp"\n    android:viewportWidth="16" android:viewportHeight="16">\n'
            f'    <path android:pathData="{rects(frame, dy)}"\n        android:fillColor="{colour}"\n'
            f'        android:strokeColor="{colour}" android:strokeWidth="0.06" />\n</vector>\n')

for name, frame in FRAMES.items():
    # the open-mouth frame sits one pixel higher: the frog hops as it croaks
    (RES / f'frog_{name}.xml').write_text(vector(96, frame, 0.0 if name == 'open' else 1.0))
(RES / 'ic_frog.xml').write_text(vector(24, FRAMES['closed']))
(RES / 'ic_launcher_foreground.xml').write_text(
    HEAD + '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
    '    android:width="108dp" android:height="108dp"\n    android:viewportWidth="108" android:viewportHeight="108">\n'
    '    <!-- inside the adaptive icon\'s safe zone -->\n'
    '    <group android:scaleX="3.1" android:scaleY="3.1" android:translateX="29.2" android:translateY="29.2">\n'
    f'        <path android:pathData="{rects(FRAMES["closed"])}"\n            android:fillColor="#43A047"\n'
    '            android:strokeColor="#43A047" android:strokeWidth="0.06" />\n    </group>\n</vector>\n')
for name, frame in FRAMES.items():
    print(name); print('\n'.join((h + h[::-1]).replace('.', ' ') for h in frame))
