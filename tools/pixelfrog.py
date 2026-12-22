"""Draws the pixel frog frames as VectorDrawables, 32x32, traced from the line frog (res/drawable/frog_line_*.xml).

Each path of a line frame is sampled densely, every sample snapped to its cell, and an L-shaped corner cell dropped
where the line steps diagonally, so a line stays one pixel thick. The left half is traced; the right half mirrors it,
so the frog stays symmetric. The round eyes are 15% bigger than the line frog's: in pixels they looked small
(user, 2026-12-20); the sad eyes sit a little lower, clear of the brows. Run: python3 tools/pixelfrog.py app/src/main/res
The launcher icon is not drawn here: it is the line frog on green (branding, 2026-12-20).
"""
import math, re, sys, pathlib
import xml.etree.ElementTree as ET

RES = pathlib.Path(sys.argv[1])
A = '{http://schemas.android.com/apk/res/android}'
N = 32
# the line frog's outline spans x 2.6..97.4 and y 8.6..87 in its 100-unit box, plus half its 3.5 stroke
X0, X1, Y0, Y1 = 1.5, 98.5, 7.5, 88.5
STATES = ['closed', 'open', 'happy', 'sad', 'asleep', 'blink']


def rings(r, cy=30):
    """Both eyes as circles around the eye domes' centres, (24,30) and (76,30)."""
    return ' '.join(f'M{cx - r},{cy} a{r},{r} 0 1,0 {2 * r},0 a{r},{r} 0 1,0 {-2 * r},0' for cx in (24, 76))


# per frame: the index of a path (in drawing order) and what is drawn in its place
FLAT = ' '.join(f'M{cx - 12.7 * 1.15},30 a{12.7 * 1.15},0.6 0 1,0 {2 * 12.7 * 1.15},0 a{12.7 * 1.15},0.6 0 1,0 {-2 * 12.7 * 1.15},0' for cx in (24, 76))
EYES = {'blink': {1: FLAT}, 'closed': {1: rings(12.7 * 1.15)}, 'open': {1: rings(12.7 * 1.15)}, 'sad': {1: rings(8.5, 32.5)}}


def arc(x1, y1, rx, ry, large, sweep, x2, y2, n=200):
    """Points of an SVG arc (no rotation), by the endpoint-to-centre conversion of the SVG spec."""
    dx, dy = (x1 - x2) / 2, (y1 - y2) / 2
    lam = dx * dx / rx / rx + dy * dy / ry / ry
    if lam > 1: rx, ry = rx * math.sqrt(lam), ry * math.sqrt(lam)
    num = rx * rx * ry * ry - rx * rx * dy * dy - ry * ry * dx * dx
    co = math.sqrt(max(0, num / (rx * rx * dy * dy + ry * ry * dx * dx))) * (-1 if large == sweep else 1)
    cxp, cyp = co * rx * dy / ry, -co * ry * dx / rx
    cx, cy = cxp + (x1 + x2) / 2, cyp + (y1 + y2) / 2
    ang = lambda ux, uy, vx, vy: math.atan2(ux * vy - uy * vx, ux * vx + uy * vy)
    t1 = ang(1, 0, (dx - cxp) / rx, (dy - cyp) / ry)
    dt = ang((dx - cxp) / rx, (dy - cyp) / ry, (-dx - cxp) / rx, (-dy - cyp) / ry)
    if not sweep and dt > 0: dt -= 2 * math.pi
    if sweep and dt < 0: dt += 2 * math.pi
    return [(cx + rx * math.cos(t1 + dt * i / n), cy + ry * math.sin(t1 + dt * i / n)) for i in range(1, n + 1)]


def subpaths(d):
    """Polylines of a path that uses M L Q C A Z, absolute or relative."""
    toks = re.findall(r'[MmLlQqCcAaZz]|-?\d*\.?\d+', d)
    i, cmd, cur, start, out, pts = 0, None, (0.0, 0.0), (0.0, 0.0), [], []
    while i < len(toks):
        if toks[i].isalpha(): cmd = toks[i]; i += 1
        if cmd in 'Zz':
            pts.append(start); cur = start; continue
        rel, c = cmd.islower(), cmd.upper()
        k = {'M': 2, 'L': 2, 'Q': 4, 'C': 6, 'A': 7}[c]
        v = [float(t) for t in toks[i:i + k]]; i += k
        at = lambda x, y: (x + cur[0], y + cur[1]) if rel else (x, y)
        steps = [j / 200 for j in range(1, 201)]
        if c == 'M':
            if pts: out.append(pts)
            cur = start = at(*v); pts = [cur]; cmd = 'l' if rel else 'L'; continue
        if c == 'L':
            p = at(*v); pts += [(cur[0] + (p[0] - cur[0]) * t, cur[1] + (p[1] - cur[1]) * t) for t in steps]
        elif c == 'Q':
            q, p = at(v[0], v[1]), at(v[2], v[3])
            pts += [tuple((1 - t) ** 2 * cur[j] + 2 * (1 - t) * t * q[j] + t * t * p[j] for j in (0, 1)) for t in steps]
        elif c == 'C':
            q1, q2, p = at(v[0], v[1]), at(v[2], v[3]), at(v[4], v[5])
            pts += [tuple((1 - t) ** 3 * cur[j] + 3 * (1 - t) ** 2 * t * q1[j] + 3 * (1 - t) * t * t * q2[j] + t ** 3 * p[j]
                          for j in (0, 1)) for t in steps]
        else:
            p = at(v[5], v[6]); pts += arc(cur[0], cur[1], v[0], v[1], int(v[3]), int(v[4]), p[0], p[1])
        cur = p
    if pts: out.append(pts)
    return out


def one_pixel_thick(cells):
    out = []
    for c in cells:
        if out and out[-1] == c: continue
        out.append(c)
        if len(out) >= 3:
            a, b, z = out[-3:]
            if abs(a[0] - z[0]) == 1 and abs(a[1] - z[1]) == 1 and (b[0] == a[0] or b[1] == a[1]): out.pop(-2)
    return out


def trace(state):
    # the blink is the closed frog with its round eyes pressed flat, as frog_line_blink does it in motion
    root = ET.parse(RES / 'drawable' / f"frog_line_{'closed' if state == 'blink' else state}.xml").getroot()
    group = root.find('group')
    s = N / (X1 - X0)
    oy = (N - round((Y1 - Y0) * s)) / 2
    lift = round(-float(group.get(A + 'translateY', '0')) * s)   # the croaking frame hops, as the line one does
    grid = [[False] * N for _ in range(N)]
    for index, path in enumerate(root.iter('path')):
        for line in subpaths(EYES.get(state, {}).get(index, path.get(A + 'pathData'))):
            cells = one_pixel_thick([(min(N - 1, max(0, int((x - X0) * s))), int((y - Y0) * s + oy) - lift) for x, y in line])
            for cx, cy in cells:
                if 0 <= cy < N and cx < N // 2: grid[cy][cx] = True
    for row in grid:
        for c in range(N // 2): row[N - 1 - c] = row[c]
    return grid


def rects(grid):
    parts = []
    for r, row in enumerate(grid):
        c = 0
        while c < N:
            if row[c]:
                start = c
                while c < N and row[c]: c += 1
                parts.append(f"M{start},{r}h{c - start}v1h-{c - start}z")
            else: c += 1
    return ''.join(parts)


HEAD = f'<?xml version="1.0" encoding="utf-8"?>\n<!-- SPDX-License-Identifier: GPL-3.0-only -->\n<!-- generated by tools/pixelfrog.py: the pixel frog, {N}x{N}, traced from the line frog -->\n'
def vector(size, grid):
    return (HEAD + f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            f'    android:width="{size}dp" android:height="{size}dp"\n    android:viewportWidth="{N}" android:viewportHeight="{N}">\n'
            f'    <path android:pathData="{rects(grid)}"\n        android:fillColor="@color/ai_frog"\n'
            f'        android:strokeColor="@color/ai_frog" android:strokeWidth="0.06" />\n</vector>\n')


frames = {state: trace(state) for state in STATES}
for state, grid in frames.items():
    (RES / 'drawable' / f'frog_{state}.xml').write_text(vector(96, grid))
(RES / 'drawable' / 'ic_frog.xml').write_text(vector(24, frames['closed']))
for state, grid in frames.items():
    print(state); print('\n'.join(''.join('#' if v else ' ' for v in row).rstrip() for row in grid))
