#!/usr/bin/env python3
"""GridWatch asset generator.

Writes every texture, block/item model, blockstate, the mod logo and the project icon
procedurally (deterministic, no randomness), plus preview images in tools/out/ (gitignored):
  tools/out/contact_sheet.png   all textures, nearest-neighbour x16
  tools/out/preview_*.png       software-rendered views of the multi-element models

Run:  ~/opt/py/bin/python tools/gen_assets.py

Grid Display left/right convention (authored for facing=north, screen faces -Z):
  the viewer stands north of the screen looking south (+Z); their LEFT hand points to +X (east),
  their RIGHT hand to -X (west). So bezel_left sits at x=15..16 and bezel_right at x=0..1.
  For any facing F: left neighbour = F.getClockWise(), right neighbour = F.getCounterClockWise().
"""
import json
import math
import os
import re

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "gridwatch")
OUT = os.path.join(ROOT, "tools", "out")
MODID = "gridwatch"


def hx(s, a=255):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), a)


C = {
    "K": hx("0c0e12"),
    "g1": hx("191c21"), "g2": hx("22262c"), "g3": hx("2c3138"), "g4": hx("383e46"),
    "g5": hx("464d56"), "g6": hx("59616b"), "g7": hx("717a85"), "g8": hx("8e98a3"), "g9": hx("b9c1c9"),
    "a0": hx("3d1c04"), "a1": hx("6e3507"), "a2": hx("a5530b"), "a3": hx("d87412"),
    "a4": hx("ff9a2a"), "a5": hx("ffc25e"), "a6": hx("ffeab8"),
    "c0": hx("04141a"), "c1": hx("072a33"), "c2": hx("0b4752"), "c3": hx("117683"),
    "c4": hx("1aabb5"), "c5": hx("4adede"), "c6": hx("b8fff6"),
    "t1": hx("0d5a48"), "t2": hx("17a07a"), "t3": hx("3fe8b0"), "t4": hx("c0ffe8"),
    "gr1": hx("1b6326"), "gr2": hx("2c9e38"), "gr3": hx("5ade55"), "gr4": hx("b6ff9c"),
    "li1": hx("4d7012"), "li2": hx("b0e83a"),
    "r0": hx("350909"), "r1": hx("701212"), "r2": hx("b81f1a"), "r3": hx("ff4532"), "r4": hx("ffa08c"),
    "y1": hx("8a7208"), "y2": hx("ffe02a"),
}
# single-character palette for hand-drawn pixel maps ('.' and ' ' = leave pixel untouched)
CM = {"0": C["K"], "1": C["g1"], "2": C["g2"], "3": C["g3"], "4": C["g4"], "5": C["g5"],
      "6": C["g6"], "7": C["g7"], "8": C["g8"], "9": C["g9"],
      "a": C["a0"], "b": C["a1"], "c": C["a2"], "d": C["a3"], "e": C["a4"], "f": C["a5"], "F": C["a6"],
      "p": C["c0"], "q": C["c1"], "r": C["c2"], "s": C["c3"], "t": C["c4"], "u": C["c5"], "v": C["c6"],
      "A": C["t1"], "B": C["t2"], "D": C["t3"], "E": C["t4"],
      "h": C["gr1"], "i": C["gr2"], "j": C["gr3"], "k": C["gr4"], "l": C["li2"], "L": C["li1"],
      "m": C["r0"], "n": C["r1"], "o": C["r2"], "w": C["r3"], "x": C["r4"],
      "y": C["y1"], "z": C["y2"], "_": (0, 0, 0, 0)}


class T:
    """16x16 RGBA texture with pixel-art helpers (all rect ends exclusive)."""

    def __init__(self, fill=None, w=16, h=16):
        self.w, self.h = w, h
        self.im = Image.new("RGBA", (w, h), fill if fill else (0, 0, 0, 0))

    def px(self, x, y, c):
        if 0 <= x < self.w and 0 <= y < self.h:
            self.im.putpixel((x, y), c)

    def rect(self, x0, y0, x1, y1, c):
        for y in range(y0, y1):
            for x in range(x0, x1):
                self.px(x, y, c)

    def hl(self, x0, x1, y, c):
        self.rect(x0, y, x1, y + 1, c)

    def vl(self, x, y0, y1, c):
        self.rect(x, y0, x + 1, y1, c)

    def box(self, x0, y0, x1, y1, fill, hi, lo, out=None):
        if out:
            self.rect(x0, y0, x1, y1, out)
            x0, y0, x1, y1 = x0 + 1, y0 + 1, x1 - 1, y1 - 1
        self.rect(x0, y0, x1, y1, fill)
        self.hl(x0, x1, y0, hi)
        self.vl(x0, y0, y1, hi)
        self.hl(x0, x1, y1 - 1, lo)
        self.vl(x1 - 1, y0, y1, lo)
        self.px(x1 - 1, y0, fill)
        self.px(x0, y1 - 1, fill)

    def rivet(self, x, y):
        self.px(x, y, C["g8"])
        self.px(x + 1, y + 1, C["g1"])

    def paint(self, x0, y0, rows):
        for j, row in enumerate(rows):
            for i, ch in enumerate(row):
                if ch not in ". ":
                    self.px(x0 + i, y0 + j, CM[ch])


TEX = {}


def tex(name, t, kind="block"):
    TEX[name] = (kind, t.im)


# ---------------------------------------------------------------- shared textures
def tx_steel_plate():
    t = T(C["g3"])
    t.box(0, 0, 16, 16, C["g3"], C["g5"], C["g2"], out=C["g1"])
    t.box(4, 4, 12, 12, C["g3"], C["g2"], C["g4"])
    for x, y in ((2, 2), (12, 2), (2, 12), (12, 12)):
        t.rivet(x, y)
    return t


PORT6 = ["156653",
         "6deec2",
         "6e00b2",
         "6d00b2",
         "6cbba2",
         "322221"]


def tx_port():
    t = T(C["g4"])
    t.box(0, 0, 16, 16, C["g4"], C["g6"], C["g2"])
    t.paint(5, 5, PORT6)
    return t


# ---------------------------------------------------------------- grid monitor
def tx_monitor_base():
    t = T(C["g4"])
    t.box(0, 0, 16, 16, C["g4"], C["g6"], C["g2"], out=C["g1"])
    t.box(3, 3, 13, 13, C["g4"], C["g3"], C["g5"])
    for x, y in ((1, 1), (13, 1), (1, 13), (13, 13)):
        t.rivet(x, y)
    return t


def tx_monitor_base_side():
    t = tx_steel_plate()
    t.paint(0, 12, ["2766666666666672",
                    "24444cdeedc44442",
                    "5555555555555555",
                    "1222222222222221"])
    return t


def tx_monitor_body():
    t = T(C["g4"])
    t.paint(0, 0, ["5666666665",
                   "5100000015",
                   "4455555544",
                   "4100000014",
                   "4455555544",
                   "3100000013",
                   "1222222221"])
    t.paint(0, 7, ["566666666665",
                   "574444444473",
                   "544444444443",
                   "544333333443",
                   "544444444443",
                   "574444444473",
                   "122222222221"])
    return t


def tx_monitor_shell():
    t = T(C["g4"])
    for y in range(16):
        c = (C["g2"], C["g5"], C["g4"], C["g4"])[y % 4]
        t.hl(0, 16, y, c)
    t.vl(0, 0, 16, C["g3"])
    t.vl(15, 0, 16, C["g3"])
    return t


def tx_monitor_front():
    t = T(C["g4"])
    t.paint(2, 1, ["677777777776"])
    for y in range(2, 10):
        t.px(2, y, C["g6"])
        t.px(13, y, C["g3"])
    t.paint(2, 10, ["644444444ue3",
                    "533333333332"])
    return t


def tx_monitor_screen():
    t = T(C["c1"])
    x0, y0, w, h = 3, 2, 10, 8
    for x in range(16):
        for y in range(16):
            if (x - x0) % 3 == 2 and (y - y0) % 3 == 1:
                t.px(x, y, C["c2"])
    t.hl(0, 16, y0, C["c0"])
    t.px(x0 + 1, y0, C["a4"])
    t.hl(x0 + 3, x0 + 6, y0, C["c3"])
    t.px(x0 + 8, y0, C["gr3"])
    curve = [6, 6, 5, 4, 4, 5, 3, 3, 2, 2]
    for i, cy in enumerate(curve):
        x = x0 + i
        for y in range(y0 + cy + 1, y0 + h):
            t.px(x, y, C["c3"] if y == y0 + cy + 1 else C["c2"])
        t.px(x, y0 + cy, C["c6"] if i == w - 1 else C["c5"])
    return t


# ---------------------------------------------------------------- network partition
def tx_partition_end():
    t = T(C["g3"])
    t.box(2, 2, 14, 14, C["g4"], C["g6"], C["g2"], out=C["g1"])
    for x, y in ((4, 4), (10, 4), (4, 10), (10, 10)):
        t.paint(x, y, ["75", "51"])
    t.paint(5, 5, PORT6)
    return t


def tx_partition_flange_side():
    t = T(C["g3"])
    t.paint(0, 0, ["6777777777777776",
                   "4484444444444844",
                   "2222222222222222"])
    return t


def tx_partition_frame():
    t = T(C["g4"])
    for y in range(3, 13):
        t.px(0, y, C["g6"])
        t.px(1, y, C["g3"])
    for y in (3, 12):
        t.px(0, y, C["g5"])
        t.px(1, y, C["g2"])
    for y in (5, 10):
        t.px(0, y, C["g8"])
    t.hl(4, 12, 0, C["g6"])
    t.hl(4, 12, 1, C["g2"])
    t.box(4, 4, 12, 12, C["g4"], C["g6"], C["g2"])
    return t


def tx_partition_core():
    t = T(C["a1"])
    row_w = ["b", "c", "e", "d", "c", "b"]
    for y in range(16):
        for i in range(6):
            c = CM[row_w[i]] if y % 2 == 0 else (C["a0"] if i in (0, 5) else C["a1"])
            t.px(5 + i, y, c)
    return t


def tx_partition_band(on):
    t = T(C["t2"] if on else C["r2"])
    rows = (["BDDEEDDB", "ABBDDBBA"] if on else ["owwxxwwo", "noowwoon"])
    t.paint(0, 0, rows)
    t.rect(4, 4, 12, 12, C["t3"] if on else C["r3"])
    return t


# ---------------------------------------------------------------- grid controller
def tx_controller_frame():
    t = T(C["g4"])
    t.paint(0, 0, ["7666666666666667",
                   "6333333dd3333336"])
    for y in range(2, 14):
        t.paint(0, y, "762" + "...." * 2 + "..54" + "5")
    for y in (3, 12):
        t.px(1, y, C["g8"])
        t.px(14, y, C["g7"])
    for y in range(5, 11):
        t.px(2, y, C["a3"] if 6 <= y <= 9 else C["a2"])
        t.px(13, y, C["a3"] if 6 <= y <= 9 else C["a2"])
    t.paint(0, 14, ["6555555555555556",
                    "5222222222222225"])
    return t


def tx_controller_top(on):
    t = T(C["g4"])
    t.box(0, 0, 16, 16, C["g4"], C["g6"], C["g2"])
    t.box(1, 1, 15, 15, C["g4"], C["g5"], C["g3"])
    t.box(4, 4, 12, 12, C["g2"], C["g1"], C["g5"])
    glow = [C["a2"], C["a4"], C["a4"], C["a4"], C["a4"], C["a2"]] if on else [C["g3"]] * 6
    for y in (6, 8, 10):
        for i, c in enumerate(glow):
            t.px(5 + i, y - 1, C["K"])
            t.px(5 + i, y, c)
    for x, y in ((2, 2), (12, 2), (2, 12), (12, 12)):
        t.rivet(x, y)
    return t


def tx_controller_side():
    t = T(C["g3"])
    t.hl(0, 16, 2, C["g1"])
    t.paint(3, 3, ["2000000002",
                   "2555555552",
                   "2000000002"])
    t.paint(5, 6, PORT6)
    t.paint(3, 12, ["2000000002",
                    "2555555552"])
    t.vl(3, 6, 12, C["g2"])
    t.vl(12, 6, 12, C["g4"])
    return t


def tx_controller_inner():
    t = T(C["g2"])
    t.hl(0, 16, 2, C["K"])
    t.hl(0, 16, 3, C["g1"])
    t.vl(3, 0, 16, C["g1"])
    t.vl(12, 0, 16, C["g1"])
    return t


def tx_controller_core_frame():
    t = T(C["g5"])
    t.hl(4, 12, 2, C["g7"])
    t.hl(4, 12, 10, C["g6"])
    t.px(11, 10, C["g4"])
    for y in range(3, 10):
        t.px(11, y, C["g6"])
        t.px(4, y, C["g3"])
    t.px(11, 6, C["g8"])
    t.px(4, 6, C["g2"])
    return t


CORE_ON = ["cdeedc",
           "deffed",
           "efFFfe",
           "eFFFFe",
           "efFFfe",
           "deffed",
           "cdeedc"]


def tx_controller_core(on):
    t = T(C["a2"] if on else C["a0"])
    rows = CORE_ON
    if not on:
        dim = {"c": "a", "d": "a", "e": "b", "f": "b", "F": "c"}
        rows = ["".join(dim[ch] for ch in r) for r in rows]
    t.paint(5, 3, rows)
    for x in range(5, 11):
        t.px(x, 5, C["a2"] if on else C["g2"])
        t.px(x, 7 + 1, C["a2"] if on else C["g2"])
    return t


def tx_controller_panel():
    t = T(C["g4"])
    t.paint(3, 1, ["6666666666",
                   "4d47474u44"])
    t.paint(3, 11, ["1000000001",
                    "1000000001",
                    "5555555555"])
    t.paint(13, 11, ["43", "43", "42"])
    t.paint(1, 11, ["65", "65", "64"])
    return t


def tx_controller_lamps(on):
    t = T()
    rows = ["j.l.z.e.w", "i.L.y.d.o"] if on else ["h.L.y.b.n", "h.L.y.a.m"]
    t.paint(0, 0, rows)
    return t


# ---------------------------------------------------------------- grid display
def tx_display_glass():
    t = T()
    cells = [[(12, 17, 28, 255), (9, 13, 22, 255)], [(8, 11, 19, 255), (7, 10, 17, 255)]]
    for y in range(16):
        for x in range(16):
            t.px(x, y, cells[y % 2][x % 2])
    return t


def tx_display_back():
    t = T(C["g3"])
    t.box(0, 0, 16, 16, C["g3"], C["g4"], C["g2"], out=C["g1"])
    t.box(2, 6, 14, 10, C["g4"], C["g5"], C["g2"])
    for x in (3, 12):
        t.paint(x, 7, ["0", "6"])
    for x, y in ((2, 2), (12, 2), (2, 12), (12, 12)):
        t.rivet(x, y)
    return t


def tx_display_edge():
    t = T(C["g3"])
    t.hl(0, 16, 0, C["g6"])
    t.hl(0, 16, 1, C["g4"])
    t.hl(0, 16, 2, C["g2"])
    t.vl(15, 0, 16, C["g6"])
    t.vl(14, 0, 16, C["g4"])
    t.vl(13, 0, 16, C["g2"])
    return t


def tx_display_bezel():
    # uniform on purpose: strips overlap at corners and continue across joined panels
    return T(C["g6"])


# ---------------------------------------------------------------- analyzer item
def tx_analyzer():
    """Diagonal handheld scanner: grip bottom-left, teal screen, steel probe with amber tip top-right."""
    t = T()
    body = {}
    for y in range(16):
        for x in range(16):
            a, b = x - y, x + y
            if -10 <= a <= 3 and 12 <= b <= 19:
                if a == -10 and b in (12, 19):
                    continue
                if -4 <= a <= 1 and 14 <= b <= 17:
                    c = C["c2"]
                    if b == 14 or a == -4:
                        c = C["c1"]
                    if (a, b) in ((-4, 16), (-3, 15), (-2, 14), (-1, 15), (0, 16)):
                        c = C["c5"]
                    if (a, b) == (1, 15):
                        c = C["c6"]
                elif a <= -8:
                    c = C["g6"] if b <= 12 else C["g2"] if b >= 18 else (C["g2"] if a % 2 else C["g4"])
                    if a == -9 and 14 <= b <= 17:
                        c = C["a3"]
                else:
                    c = C["g6"] if b <= 12 else C["g2"] if b >= 18 else C["g4"]
                    if b == 12 and a > -8:
                        c = C["g7"]
                    if a == -6 and b == 14:
                        c = C["gr3"]
                    if a == -6 and b == 16:
                        c = C["a4"]
                    if a == -5 and b == 17:
                        c = C["r3"]
                    if a in (2, 3) and 13 <= b <= 17:
                        c = C["g5"] if b < 16 else C["g3"]
                body[(x, y)] = c
            elif 4 <= a <= 8 and 15 <= b <= 16:
                body[(x, y)] = C["g8"] if b == 15 else C["g5"]
            elif 9 <= a <= 12 and 14 <= b <= 17 and not (a == 12 and b in (14, 17)):
                body[(x, y)] = C["a6"] if (a >= 11 and b <= 15) else C["a5"] if b <= 15 else C["a4"] if b == 16 else C["a2"]
    for (x, y), c in body.items():
        t.px(x, y, c)
    for (x, y) in list(body):
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            q = (x + dx, y + dy)
            if q not in body:
                t.px(q[0], q[1], C["K"])
    return t


# ---------------------------------------------------------------- models
DIRS = ("north", "south", "east", "west", "up", "down")


def default_uv(d, f, t):
    if d == "north":
        return [16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]]
    if d == "south":
        return [f[0], 16 - t[1], t[0], 16 - f[1]]
    if d == "east":
        return [16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]]
    if d == "west":
        return [f[2], 16 - t[1], t[2], 16 - f[1]]
    if d == "up":
        return [f[0], f[2], t[0], t[2]]
    return [f[0], 16 - t[2], t[0], 16 - f[2]]


def on_boundary(d, f, t):
    return {"north": f[2] == 0, "south": t[2] == 16, "west": f[0] == 0, "east": t[0] == 16,
            "down": f[1] == 0, "up": t[1] == 16}[d]


def num(v):
    v = round(v, 4)
    return int(v) if v == int(v) else v


def E(f, t, texname, faces=DIRS, uv=None, rot=None, light=False, cull=True):
    el = {"from": [num(v) for v in f], "to": [num(v) for v in t]}
    if rot:
        el["rotation"] = {"origin": [num(v) for v in rot[0]], "axis": rot[1], "angle": rot[2]}
    if light:
        el["shade"] = False
        el["neoforge_data"] = {"block_light": 15, "sky_light": 15, "ambient_occlusion": False}
    fs = {}
    for d in faces:
        tn = texname if isinstance(texname, str) else texname.get(d, texname.get("*"))
        u = (uv or {}).get(d) or (uv or {}).get("*") or default_uv(d, f, t)
        fe = {"uv": [num(v) for v in u], "texture": "#" + tn}
        if cull and not rot and on_boundary(d, f, t):
            fe["cullface"] = d
        fs[d] = fe
    el["faces"] = fs
    return el


MODELS = {}


def model(path, elements, particle, cutout=False, parent="minecraft:block/block", extra=None):
    used = []
    for el in elements:
        for fe in el["faces"].values():
            k = fe["texture"][1:]
            if k not in used:
                used.append(k)
    j = {"parent": parent}
    if cutout:
        j["render_type"] = "minecraft:cutout"
    j["textures"] = {"particle": f"{MODID}:block/{particle}"}
    for k in used:
        j["textures"][k] = f"{MODID}:block/{k}"
    if extra:
        j.update(extra)
    j["elements"] = elements
    MODELS[path] = j


def build_monitor():
    # screen faces north (-Z); housing tilted back 22.5 deg around X at its bottom-front edge
    rot = ([8, 4, 2], "x", 22.5)
    side_uv = {"north": [0, 14, 16, 16], "south": [0, 14, 16, 16], "east": [0, 14, 16, 16], "west": [0, 14, 16, 16]}
    step_uv = {"north": [1, 12, 15, 14], "south": [1, 12, 15, 14], "east": [1, 12, 15, 14], "west": [1, 12, 15, 14]}
    els = [
        E([0, 0, 0], [16, 2, 16], {"*": "monitor_base_side", "up": "monitor_base", "down": "steel_plate"}, uv=side_uv),
        E([1, 2, 1], [15, 4, 15], {"*": "monitor_base_side", "up": "monitor_base", "down": "steel_plate"}, uv=step_uv),
        E([2, 4, 5], [14, 11, 15], {"*": "monitor_body", "up": "monitor_shell", "down": "monitor_shell"},
          uv={"east": [0, 0, 10, 7], "west": [0, 0, 10, 7], "south": [0, 7, 12, 14], "north": [0, 7, 12, 14]}),
    ]
    for x in (4, 6, 9, 11):
        els.append(E([x, 11, 10], [x + 1, 12.5, 14], "monitor_front", faces=("north", "south", "east", "west", "up"),
                     uv={"north": [0, 0, 1, 1.5], "south": [0, 0, 1, 1.5], "east": [2, 1, 6, 2.5], "west": [2, 1, 6, 2.5],
                         "up": [2, 1, 3, 5]}))
    pf = {"*": "port", "east": "port"}
    els += [
        E([0, 5, 5], [2, 11, 11], pf, uv={"west": [5, 5, 11, 11]}),
        E([14, 5, 5], [16, 11, 11], pf, uv={"east": [5, 5, 11, 11]}),
        E([5, 5, 15], [11, 11, 16], pf, uv={"south": [5, 5, 11, 11]}),
        E([2, 4, 2], [14, 15, 4.5], {"*": "monitor_shell", "north": "monitor_front"}, rot=rot),
        E([2, 14, 1.5], [14, 15, 2], "monitor_front", rot=rot, faces=("north", "up", "down", "east", "west")),
        E([2, 4, 1.5], [14, 6, 2], "monitor_front", rot=rot, faces=("north", "up", "east", "west")),
        E([2, 6, 1.5], [3, 14, 2], "monitor_front", rot=rot, faces=("north", "east", "west")),
        E([13, 6, 1.5], [14, 14, 2], "monitor_front", rot=rot, faces=("north", "east", "west")),
        E([3, 6, 1.75], [13, 14, 2], "monitor_screen", rot=rot, faces=("north",), light=True),
    ]
    model("block/grid_monitor", els, "monitor_base_side")


def build_partition():
    side = {d: [2, 0, 14, 3] for d in ("north", "south", "east", "west")}
    pil = {d: [0, 3, 2, 13] for d in ("north", "south", "east", "west")}
    core = {d: [5, 3, 11, 13] for d in ("north", "south", "east", "west")}
    col = {d: [4, 0, 12, 1] for d in ("north", "south", "east", "west")}
    band = {d: [0, 0, 8, 2] for d in ("north", "south", "east", "west")}
    for state in ("on", "off"):
        els = [
            E([2, 0, 2], [14, 3, 14], {"*": "partition_flange_side", "up": "partition_end", "down": "partition_end"}, uv=side),
            E([2, 13, 2], [14, 16, 14], {"*": "partition_flange_side", "up": "partition_end", "down": "partition_end"}, uv=side),
            E([5, 3, 5], [11, 13, 11], "partition_core", faces=("north", "south", "east", "west"), uv=core),
            E([4, 4, 4], [12, 5, 12], "partition_frame", uv=col),
            E([4, 11, 4], [12, 12, 12], "partition_frame", uv=col),
        ]
        for x, z in ((3, 3), (11, 3), (3, 11), (11, 11)):
            els.append(E([x, 3, z], [x + 2, 13, z + 2], "partition_frame", faces=("north", "south", "east", "west"), uv=pil))
        els.append(E([4, 7, 4], [12, 9, 12], f"partition_band_{state}", uv=band, light=True))
        model(f"block/network_partition_{state}", els, "partition_end")
    # redstone socket for levers/buttons/torches, authored on the north face; rotated per side in the blockstate
    model("block/network_partition_socket", [
        E([4, 4, 0], [12, 12, 1], {"*": "steel_plate", "north": "port"}, uv={"north": [4, 4, 12, 12]}),
        E([6, 6, 1], [10, 10, 5], "partition_frame", faces=("east", "west", "up", "down")),
    ], "steel_plate")


def build_controller():
    for state in ("on", "off"):
        fr = "controller_frame"
        top = f"controller_top_{state}"
        els = [
            E([1, 0, 0], [15, 2, 16], {"*": fr, "down": "steel_plate", "up": fr}),
            E([0, 0, 1], [16, 2, 15], {"*": fr, "down": "steel_plate", "up": fr}),
            E([1, 14, 0], [15, 16, 16], {"*": fr, "up": top, "down": fr}),
            E([0, 14, 1], [16, 16, 15], {"*": fr, "up": top, "down": fr}),
        ]
        for (x0, x1, nx0, nx1), (z0, z1, nz0, nz1) in (
                ((1, 3, 0, 3), (0, 3, 1, 3)), ((13, 15, 13, 16), (0, 3, 1, 3)),
                ((1, 3, 0, 3), (13, 16, 13, 15)), ((13, 15, 13, 16), (13, 16, 13, 15))):
            els.append(E([x0, 2, z0], [x1, 14, z1], fr, faces=("north", "south", "east", "west")))
            els.append(E([nx0, 2, nz0], [nx1, 14, nz1], fr, faces=("north", "south", "east", "west")))
        els += [
            E([1, 2, 3], [15, 14, 15], {"*": "controller_side", "north": "controller_inner"},
              faces=("north", "south", "east", "west")),
            E([4, 5, 1], [12, 6, 3], "controller_core_frame", faces=("north", "up", "down", "east", "west")),
            E([4, 13, 1], [12, 14, 3], "controller_core_frame", faces=("north", "down", "east", "west")),
            E([4, 6, 1], [5, 13, 3], "controller_core_frame", faces=("north", "east", "west")),
            E([11, 6, 1], [12, 13, 3], "controller_core_frame", faces=("north", "east", "west")),
            E([5, 6, 1.5], [11, 13, 3], f"controller_core_{state}", faces=("north",), light=(state == "on")),
            E([3, 2, 1], [13, 5, 3], "controller_panel", faces=("north", "up", "east", "west")),
            E([3.5, 3, 0.9], [12.5, 5, 0.9], f"controller_lamps_{state}", faces=("north",),
              uv={"north": [0, 0, 9, 2]}, light=(state == "on")),
        ]
        model(f"block/grid_controller_{state}", els, "controller_frame", cutout=True)


DISPLAY_STRIPS = {  # authored for facing=north: viewer looks toward +Z, viewer's left = +X
    "up": ([0, 15, 12], [16, 16, 13]),
    "down": ([0, 0, 12], [16, 1, 13]),
    "left": ([15, 0, 12], [16, 16, 13]),
    "right": ([0, 0, 12], [1, 16, 13]),
}


def display_base_el(z0=13, z1=16, cull=True):
    eu = {"east": [13, 0, 16, 16], "west": [16, 0, 13, 16], "up": [0, 0, 16, 3], "down": [0, 3, 16, 0]}
    return E([0, 0, z0], [16, 16, z1], {"*": "display_edge", "north": "display_glass", "south": "display_back"},
             uv=eu, cull=cull)


def build_display():
    model("block/grid_display_base", [display_base_el()], "display_back")
    for side, (f, t) in DISPLAY_STRIPS.items():
        model(f"block/grid_display_bezel_{side}", [E(f, t, "display_bezel")], "display_bezel")
    els = [display_base_el(7.5, 10.5, cull=False)]
    for side, (f, t) in DISPLAY_STRIPS.items():
        els.append(E([f[0], f[1], 6.5], [t[0], t[1], 7.5], "display_bezel", cull=False))
    item = {"parent": "minecraft:block/block", "textures": {}, "elements": els}
    for el in els:
        for fe in el["faces"].values():
            k = fe["texture"][1:]
            item["textures"][k] = f"{MODID}:block/{k}"
    item["textures"]["particle"] = f"{MODID}:block/display_bezel"
    MODELS["item/grid_display"] = item


def build_items():
    MODELS["item/grid_monitor"] = {"parent": f"{MODID}:block/grid_monitor"}
    MODELS["item/network_partition"] = {"parent": f"{MODID}:block/network_partition_on"}
    MODELS["item/grid_controller"] = {"parent": f"{MODID}:block/grid_controller_on"}
    MODELS["item/grid_analyzer"] = {"parent": "minecraft:item/handheld",
                                    "textures": {"layer0": f"{MODID}:item/grid_analyzer"}}


HFACE = {"north": 0, "east": 90, "south": 180, "west": 270}


def validate():
    for path, m in MODELS.items():
        for el in m.get("elements", []):
            assert all(-16 <= v <= 32 for v in el["from"] + el["to"]), path
            assert all(el["from"][i] <= el["to"][i] for i in range(3)), path
            r = el.get("rotation")
            assert not r or r["angle"] in (-45, -22.5, 0, 22.5, 45), path
            for d, fe in el["faces"].items():
                assert all(0 <= v <= 16 for v in fe["uv"]), (path, d)
                assert fe["texture"][1:] in m["textures"], (path, fe["texture"])
                assert fe["texture"][1:] in TEX, fe["texture"]


def blockstates():
    bs = {}
    bs["grid_monitor"] = {"variants": {f"facing={f}": dict({"model": f"{MODID}:block/grid_monitor"}, **({"y": r} if r else {}))
                                       for f, r in HFACE.items()}}
    v = {}
    for active in ("false", "true"):
        m = f"{MODID}:block/network_partition_{'on' if active == 'true' else 'off'}"
        v[f"active={active},axis=x"] = {"model": m, "x": 90, "y": 90}
        v[f"active={active},axis=y"] = {"model": m}
        v[f"active={active},axis=z"] = {"model": m, "x": 90}
    parts = []
    for active in ("false", "true"):
        m = f"{MODID}:block/network_partition_{'on' if active == 'true' else 'off'}"
        for axis, rot in (("x", {"x": 90, "y": 90}), ("y", {}), ("z", {"x": 90})):
            parts.append({"when": {"active": active, "axis": axis}, "apply": dict({"model": m}, **rot)})
    sock = f"{MODID}:block/network_partition_socket"
    for side, rot in (("north", {}), ("east", {"y": 90}), ("south", {"y": 180}), ("west", {"y": 270}), ("up", {"x": 270}), ("down", {"x": 90})):
        parts.append({"when": {side: "true"}, "apply": dict({"model": sock}, **rot)})
    bs["network_partition"] = {"multipart": parts}
    v = {}
    for active in ("false", "true"):
        for f, r in HFACE.items():
            e = {"model": f"{MODID}:block/grid_controller_{'on' if active == 'true' else 'off'}"}
            if r:
                e["y"] = r
            v[f"active={active},facing={f}"] = e
    bs["grid_controller"] = {"variants": v}
    parts = []
    for f, r in HFACE.items():
        a = {"model": f"{MODID}:block/grid_display_base"}
        if r:
            a["y"] = r
        parts.append({"when": {"facing": f}, "apply": a})
    for side in ("up", "down", "left", "right"):
        for f, r in HFACE.items():
            a = {"model": f"{MODID}:block/grid_display_bezel_{side}"}
            if r:
                a["y"] = r
            parts.append({"when": {"facing": f, side: "false"}, "apply": a})
    bs["grid_display"] = {"multipart": parts}
    return bs


# ---------------------------------------------------------------- software preview renderer
def rot_pt(p, axis, ang, o):
    a = math.radians(ang)
    c, s = math.cos(a), math.sin(a)
    x, y, z = p[0] - o[0], p[1] - o[1], p[2] - o[2]
    if axis == "x":
        y, z = y * c - z * s, y * s + z * c
    elif axis == "y":
        x, z = x * c + z * s, -x * s + z * c
    else:
        x, y = x * c - y * s, x * s + y * c
    return (x + o[0], y + o[1], z + o[2])


def face_geom(d, f, t):
    fx, fy, fz = f
    tx_, ty, tz = t
    return {
        "north": ((tx_, ty, fz), (fx - tx_, 0, 0), (0, fy - ty, 0), (0, 0, -1)),
        "south": ((fx, ty, tz), (tx_ - fx, 0, 0), (0, fy - ty, 0), (0, 0, 1)),
        "east": ((tx_, ty, tz), (0, 0, fz - tz), (0, fy - ty, 0), (1, 0, 0)),
        "west": ((fx, ty, fz), (0, 0, tz - fz), (0, fy - ty, 0), (-1, 0, 0)),
        "up": ((fx, ty, fz), (tx_ - fx, 0, 0), (0, 0, tz - fz), (0, 1, 0)),
        "down": ((fx, fy, tz), (tx_ - fx, 0, 0), (0, 0, fz - tz), (0, -1, 0)),
    }[d]


def model_elements(path):
    m = MODELS[path]
    els = m.get("elements")
    if els is None and "parent" in m:
        return model_elements(m["parent"].split(":", 1)[1])
    return els


def scene_faces(items):
    """items: (model_path, xrot, yrot, (bx,by,bz)) -> list of world-space faces."""
    out = []
    for path, xr, yr, off in items:
        for el in model_elements(path):
            f, t = el["from"], el["to"]
            rot = el.get("rotation")
            light = "neoforge_data" in el
            for d, fe in el["faces"].items():
                p0, U, V, N = face_geom(d, f, t)
                pts = [p0, tuple(p0[i] + U[i] for i in range(3)), tuple(p0[i] + V[i] for i in range(3))]
                n = N
                if rot:
                    pts = [rot_pt(p, rot["axis"], rot["angle"], rot["origin"]) for p in pts]
                    n = rot_pt(n, rot["axis"], rot["angle"], (0, 0, 0))
                pts = [rot_pt(rot_pt(p, "x", -xr, (8, 8, 8)), "y", -yr, (8, 8, 8)) for p in pts]
                n = rot_pt(rot_pt(n, "x", -xr, (0, 0, 0)), "y", -yr, (0, 0, 0))
                pts = [(p[0] + off[0] * 16, p[1] + off[1] * 16, p[2] + off[2] * 16) for p in pts]
                img = TEX[fe["texture"][1:]][1]
                out.append((pts, n, fe["uv"], img, light))
    return out


def render(items, cam=(1, 0.82, -1), S=10, pad=12, bg=None):
    L = math.sqrt(sum(c * c for c in cam))
    cd = tuple(c / L for c in cam)
    fw = tuple(-c for c in cd)
    r = (fw[1] * 0 - fw[2] * 1, fw[2] * 0 - fw[0] * 0, fw[0] * 1 - fw[1] * 0)
    rl = math.sqrt(sum(c * c for c in r))
    r = tuple(c / rl for c in r)
    up = (r[1] * fw[2] - r[2] * fw[1], r[2] * fw[0] - r[0] * fw[2], r[0] * fw[1] - r[1] * fw[0])

    def proj(p):
        return (sum(p[i] * r[i] for i in range(3)) * S, -sum(p[i] * up[i] for i in range(3)) * S,
                sum(p[i] * fw[i] for i in range(3)))

    faces = scene_faces(items)
    pf = []
    for pts, n, uv, img, light in faces:
        if sum(n[i] * fw[i] for i in range(3)) >= -1e-6:
            continue
        pf.append(([proj(p) for p in pts], n, uv, img, light))
    xs = [q[0] for f in pf for q in f[0]] + [f[0][1][0] + f[0][2][0] - f[0][0][0] for f in pf]
    ys = [q[1] for f in pf for q in f[0]] + [f[0][1][1] + f[0][2][1] - f[0][0][1] for f in pf]
    minx, miny = min(xs) - pad, min(ys) - pad
    W, H = int(max(xs) - minx + pad), int(max(ys) - miny + pad)
    zb = [1e9] * (W * H)
    im = Image.new("RGBA", (W, H), bg or (0, 0, 0, 0))
    pix = im.load()
    for (s0, s1, s2), n, uv, img, light in pf:
        ox, oy, oz = s0[0] - minx, s0[1] - miny, s0[2]
        ax, ay, az = s1[0] - s0[0], s1[1] - s0[1], s1[2] - s0[2]
        bx, by, bz = s2[0] - s0[0], s2[1] - s0[1], s2[2] - s0[2]
        det = ax * by - ay * bx
        if abs(det) < 1e-9:
            continue
        cx = [ox, ox + ax, ox + bx, ox + ax + bx]
        cy = [oy, oy + ay, oy + by, oy + ay + by]
        tw, th = img.size
        ip = img.load()
        shade = 1.0 if light else min(1.0, n[0] ** 2 * 0.6 + n[2] ** 2 * 0.8 + n[1] ** 2 * (1.0 if n[1] > 0 else 0.5))
        for py in range(max(0, int(min(cy))), min(H, int(max(cy)) + 1)):
            for px_ in range(max(0, int(min(cx))), min(W, int(max(cx)) + 1)):
                dx, dy = px_ + 0.5 - ox, py + 0.5 - oy
                s = (dx * by - dy * bx) / det
                t_ = (ax * dy - ay * dx) / det
                if not (0 <= s < 1 and 0 <= t_ < 1):
                    continue
                z = oz + s * az + t_ * bz
                k = py * W + px_
                if z >= zb[k] - 1e-4:
                    continue
                u = uv[0] + s * (uv[2] - uv[0])
                v = uv[1] + t_ * (uv[3] - uv[1])
                iu = min(tw - 1, max(0, int(math.floor(u * tw / 16 - (1e-6 if uv[2] < uv[0] else 0)))))
                iv = min(th - 1, max(0, int(math.floor(v * th / 16 - (1e-6 if uv[3] < uv[1] else 0)))))
                c = ip[iu, iv]
                if c[3] < 128:
                    continue
                zb[k] = z
                pix[px_, py] = (int(c[0] * shade), int(c[1] * shade), int(c[2] * shade), 255)
    return im


def checker(w, h, a=(52, 56, 62), b=(60, 64, 70), s=16):
    im = Image.new("RGBA", (w, h))
    p = im.load()
    for y in range(h):
        for x in range(w):
            p[x, y] = (a if ((x // s) + (y // s)) % 2 else b) + (255,)
    return im


def label_font(size=14):
    try:
        return ImageFont.load_default(size)
    except TypeError:
        return ImageFont.load_default()


def compose(tiles, cols, title=None, bg=(40, 44, 50)):
    font = label_font(14)
    cw = max(t[1].size[0] for t in tiles) + 16
    ch = max(t[1].size[1] for t in tiles) + 32
    rows = (len(tiles) + cols - 1) // cols
    top = 30 if title else 0
    sheet = Image.new("RGBA", (cw * cols, ch * rows + top), bg + (255,))
    d = ImageDraw.Draw(sheet)
    if title:
        d.text((8, 6), title, fill=(220, 225, 230), font=label_font(18))
    for i, (name, im) in enumerate(tiles):
        x, y = (i % cols) * cw, (i // cols) * ch + top
        sheet.alpha_composite(checker(*im.size), (x + 8, y + 24))
        sheet.alpha_composite(im, (x + 8, y + 24))
        d.text((x + 8, y + 4), name, fill=(200, 205, 210), font=font)
    return sheet


def previews():
    os.makedirs(OUT, exist_ok=True)
    tiles = [(n, im.resize((im.size[0] * 16, im.size[1] * 16), Image.NEAREST)) for n, (k, im) in sorted(TEX.items())]
    compose(tiles, 6, "GridWatch textures (x16)").save(os.path.join(OUT, "contact_sheet.png"))

    views = [((1, 0.82, -1), "front-right (inventory view)"), ((-1, 0.82, -1), "front-left"), ((-1, 0.9, 1), "back-left")]
    blocks = ["block/grid_monitor", "block/grid_controller_on", "block/grid_controller_off",
              "block/network_partition_on", "block/network_partition_off", "item/grid_display"]
    tiles = []
    for b in blocks:
        for cam, vn in views:
            tiles.append((f"{b.split('/')[1]} - {vn}", render([(b, 0, 0, (0, 0, 0))], cam=cam, S=12)))
    compose(tiles, 3, "GridWatch models").save(os.path.join(OUT, "preview_models.png"))

    # display wall 3x2 facing north + 2x1 facing east, with multipart resolution
    bsd = blockstates()["grid_display"]["multipart"]

    def display_parts(facing, conn, off):
        st = dict(facing=facing, **{k: ("true" if v else "false") for k, v in conn.items()})
        res = []
        for part in bsd:
            if all(st.get(k) == v for k, v in part["when"].items()):
                a = part["apply"]
                res.append((a["model"].split(":", 1)[1], a.get("x", 0), a.get("y", 0), off))
        return res

    scene = []
    W_, H_ = 3, 2
    for i in range(W_):
        for j in range(H_):
            # facing north: viewer's left = +X, so the panel at larger x is to the viewer's left
            conn = {"up": j < H_ - 1, "down": j > 0, "left": i < W_ - 1, "right": i > 0}
            scene += display_parts("north", conn, (i, j, 0))
    for k in range(2):
        # facing east: viewer at +X looks toward -X, their left is +Z (south)
        conn = {"up": False, "down": False, "left": k == 0, "right": k == 1}
        scene += display_parts("east", conn, (-2, 0, k - 1))
    scene += display_parts("north", {"up": False, "down": False, "left": False, "right": False}, (5, 0, 0))
    a = render(scene, cam=(0.55, 0.45, -1), S=8)
    b = render(scene, cam=(-1, 0.5, -0.6), S=8)
    compose([("display wall (3x2 north, 2x1 east, single)", a), ("same, from west", b)], 2).save(
        os.path.join(OUT, "preview_display_wall.png"))

    # rotations / scene
    sc = []
    for k, (f, r) in enumerate(HFACE.items()):
        sc.append(("block/grid_monitor", 0, r, (k * 2, 0, 3)))
    sc += [("block/network_partition_on", 0, 0, (0, 0, 0)), ("block/network_partition_on", 90, 0, (2, 0, 0)),
           ("block/network_partition_off", 90, 90, (4, 0, 0)), ("block/grid_controller_on", 0, 90, (6, 0, 0))]
    compose([("facings: monitor N/E/S/W; partition y,z,x(off); controller east", render(sc, cam=(1, 0.9, -1.2), S=8))], 1).save(
        os.path.join(OUT, "preview_rotations.png"))

    # inventory-size view: block items at 32px & 64px plus analyzer
    inv = []
    for b in ["block/grid_monitor", "block/grid_controller_on", "block/network_partition_on", "item/grid_display"]:
        im = render([(b, 0, 0, (0, 0, 0))], cam=(1, 0.82, -1), S=6, pad=2)
        sq = Image.new("RGBA", (max(im.size),) * 2)
        sq.alpha_composite(im, ((sq.size[0] - im.size[0]) // 2, (sq.size[1] - im.size[1]) // 2))
        inv.append((b.split("/")[1] + " 32px", sq.resize((32, 32), Image.LANCZOS).resize((128, 128), Image.NEAREST)))
    an = TEX["grid_analyzer"][1]
    inv.append(("grid_analyzer x8", an.resize((128, 128), Image.NEAREST)))
    compose(inv, 5, "inventory scale").save(os.path.join(OUT, "preview_inventory.png"))


# ---------------------------------------------------------------- logo + icon
GLYPHS = {
    "G": [".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".###."],
    "r": [".....", ".....", "#.##.", "##..#", "#....", "#....", "#...."],
    "i": ["#", ".", "#", "#", "#", "#", "#"],
    "d": ["....#", "....#", ".####", "#...#", "#...#", "#...#", ".####"],
    "W": ["#...#", "#...#", "#...#", "#.#.#", "#.#.#", "##.##", "#...#"],
    "a": [".....", ".....", ".###.", "....#", ".####", "#...#", ".####"],
    "t": [".#..", ".#..", "####", ".#..", ".#..", ".#..", "..##"],
    "c": [".....", ".....", ".####", "#....", "#....", "#....", ".####"],
    "h": ["#....", "#....", "#.##.", "##..#", "#...#", "#...#", "#...#"],
    "F": ["#####", "#....", "#....", "####.", "#....", "#....", "#...."],
    "E": ["#####", "#....", "#....", "####.", "#....", "#....", "#####"],
    "N": ["#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#", "#...#"],
    "T": ["#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."],
    "O": [".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."],
    "R": ["####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"],
    "K": ["#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"],
    "M": ["#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"],
    "I": ["###", ".#.", ".#.", ".#.", ".#.", ".#.", "###"],
    "/": ["....#", "...#.", "...#.", "..#..", ".#...", ".#...", "#...."],
    " ": ["..", "..", "..", "..", "..", "..", ".."],
}


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(len(a)))


def text_image(segments, scale, outline=C["K"], shadow=(0, 0, 0, 150)):
    """segments: [(text, top_colour, bottom_colour)] -> pixel-font image with outline and drop shadow."""
    cells = []
    x = 2
    for txt, ct, cb in segments:
        for ch in txt:
            g = GLYPHS[ch]
            for yy, row in enumerate(g):
                for xx, v in enumerate(row):
                    if v == "#":
                        cells.append((x + xx, yy + 2, lerp(ct, cb, yy / 6)))
            x += len(g[0]) + 1
    w, h = x + 3, 7 + 6
    small = Image.new("RGBA", (w, h))
    p = small.load()
    filled = {(cx, cy) for cx, cy, _ in cells}
    for cx, cy in filled:
        for dx in (-1, 0, 1, 2):
            for dy in (-1, 0, 1, 2):
                if (cx + dx, cy + dy) not in filled:
                    if dx == 2 or dy == 2:
                        if p[cx + dx, cy + dy][3] == 0:
                            p[cx + dx, cy + dy] = shadow
                    else:
                        p[cx + dx, cy + dy] = outline
    for cx, cy, col in cells:
        p[cx, cy] = col
    return small.resize((w * scale, h * scale), Image.NEAREST)


def emblem(size, ss=4):
    S = size * ss
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    c = S / 2

    def circ(r, **kw):
        d.ellipse([c - r, c - r, c + r, c + r], **kw)

    R = S * 0.48
    circ(R, fill=C["K"])
    circ(R * 0.955, fill=C["g8"])
    d.ellipse([c - R * 0.93 + S * 0.006, c - R * 0.93 + S * 0.01, c + R * 0.93 + S * 0.006, c + R * 0.93 + S * 0.01], fill=C["g5"])
    circ(R * 0.80, fill=C["K"])
    steps = 24
    for i in range(steps):
        rr = R * 0.77 * (1 - i / steps)
        circ(rr, fill=lerp(C["c0"], C["c2"], (i / steps) ** 1.6))
    for i in range(24):
        a = math.radians(i * 15)
        r0, r1 = (R * 0.835, R * 0.925) if i % 2 == 0 else (R * 0.86, R * 0.90)
        col = C["a4"] if i % 6 == 0 else C["g2"]
        d.line([c + math.cos(a) * r0, c + math.sin(a) * r0, c + math.cos(a) * r1, c + math.sin(a) * r1],
               fill=col, width=max(1, int(S * (0.016 if i % 6 == 0 else 0.008))))
    for k in (0.33, 0.55):
        rr = R * k
        d.ellipse([c - rr, c - rr, c + rr, c + rr], outline=C["c3"], width=max(1, int(S * 0.006)))
    lw = max(1, int(S * 0.005))
    d.line([c - R * 0.77, c, c + R * 0.77, c], fill=C["c2"], width=lw)
    d.line([c, c - R * 0.77, c, c + R * 0.77], fill=C["c2"], width=lw)
    sweep = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    sd = ImageDraw.Draw(sweep)
    a_end = -40
    for i in range(30):
        a0 = a_end - 70 + i * (70 / 30)
        col = C["c5"][:3] + (int(8 + 110 * (i / 29) ** 2),)
        sd.pieslice([c - R * 0.77, c - R * 0.77, c + R * 0.77, c + R * 0.77], a0, a_end, fill=col)
    im.alpha_composite(sweep)
    ae = math.radians(a_end)
    d.line([c, c, c + math.cos(ae) * R * 0.77, c + math.sin(ae) * R * 0.77], fill=C["c6"], width=max(1, int(S * 0.012)))
    nodes = [(-0.50, -0.30), (0.52, 0.22), (-0.38, 0.50), (0.25, -0.55), (0.10, 0.62)]
    edges = [(0, 3), (0, 2), (1, 4), (2, 4), (3, 1)]
    pts = [(c + x * R, c + y * R) for x, y in nodes]
    for i, j in edges:
        d.line([pts[i], pts[j]], fill=C["K"], width=int(S * 0.028))
        d.line([pts[i], pts[j]], fill=C["c4"], width=int(S * 0.012))
    for x, y in pts:
        rr = S * 0.038
        d.ellipse([x - rr, y - rr, x + rr, y + rr], fill=C["K"])
        rr = S * 0.027
        d.ellipse([x - rr, y - rr, x + rr, y + rr], fill=C["c5"])
        rr = S * 0.012
        d.ellipse([x - rr, y - rr, x + rr, y + rr], fill=C["c6"])
    bolt = [(0.05, -0.95), (0.47, -0.95), (0.17, -0.20), (0.55, -0.20), (-0.26, 0.98), (-0.04, 0.14), (-0.44, 0.14)]
    br = R * 0.60
    bp = [(c + x * br, c + y * br) for x, y in bolt]
    d.line(bp + [bp[0], bp[1]], fill=C["K"], width=int(S * 0.05), joint="curve")
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).polygon(bp, fill=255)
    grad = Image.new("RGBA", (S, S))
    gd = ImageDraw.Draw(grad)
    y0, y1 = c - br, c + br
    for y in range(S):
        tt = min(1, max(0, (y - y0) / (y1 - y0)))
        col = lerp(C["a6"], C["a4"], tt / 0.45) if tt < 0.45 else lerp(C["a4"], C["a2"], (tt - 0.45) / 0.55)
        gd.line([0, y, S, y], fill=col)
    im.paste(grad, (0, 0), mask)
    hl = [bp[0], bp[1], (bp[1][0] - S * 0.02, bp[1][1] + S * 0.02), (bp[0][0] + S * 0.005, bp[0][1] + S * 0.02)]
    d.polygon(hl, fill=C["a6"])
    return im.resize((size, size), Image.LANCZOS)


def make_icon(size=256):
    ss = 4
    S = size * ss
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.2), fill=255)
    bg = Image.new("RGBA", (S, S))
    bd = ImageDraw.Draw(bg)
    for y in range(S):
        bd.line([0, y, S, y], fill=lerp(hx("2b313a"), hx("0f1216"), y / S))
    im.paste(bg, (0, 0), mask)
    d = ImageDraw.Draw(im)
    w = int(S * 0.018)
    d.rounded_rectangle([w // 2, w // 2, S - 1 - w // 2, S - 1 - w // 2], radius=int(S * 0.2), outline=C["g6"], width=w)
    d.rounded_rectangle([w * 2, w * 2, S - 1 - w * 2, S - 1 - w * 2], radius=int(S * 0.18), outline=hx("0a0c0f"), width=max(1, w // 2))
    im = im.resize((size, size), Image.LANCZOS)
    e = emblem(int(size * 0.9))
    im.alpha_composite(e, ((size - e.size[0]) // 2, (size - e.size[1]) // 2))
    return im


def make_logo():
    W, H = 512, 192
    im = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    e = emblem(176)
    im.alpha_composite(e, (6, 8))
    title = text_image([("Grid", hx("dfe6ec"), hx("7f8a96")), ("Watch", C["a5"], C["a2"])], 6)
    im.alpha_composite(title, (186, 34))
    sub = text_image([("FE / RF  NETWORK  MONITOR", C["c5"], C["c3"])], 2)
    im.alpha_composite(sub, (186 + (title.size[0] - sub.size[0]) // 2, 34 + title.size[1] + 8))
    return im


# ---------------------------------------------------------------- main
def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as fh:
        txt = json.dumps(obj, indent=2)
        txt = re.sub(r"\[\s+([-0-9.,\s]+?)\s+\]", lambda m: "[" + ", ".join(m.group(1).split()).replace(",,", ",") + "]", txt)
        fh.write(txt + "\n")


def main():
    tex("steel_plate", tx_steel_plate())
    tex("port", tx_port())
    tex("monitor_base", tx_monitor_base())
    tex("monitor_base_side", tx_monitor_base_side())
    tex("monitor_body", tx_monitor_body())
    tex("monitor_shell", tx_monitor_shell())
    tex("monitor_front", tx_monitor_front())
    tex("monitor_screen", tx_monitor_screen())
    tex("partition_end", tx_partition_end())
    tex("partition_flange_side", tx_partition_flange_side())
    tex("partition_frame", tx_partition_frame())
    tex("partition_core", tx_partition_core())
    tex("partition_band_on", tx_partition_band(True))
    tex("partition_band_off", tx_partition_band(False))
    tex("controller_frame", tx_controller_frame())
    tex("controller_top_on", tx_controller_top(True))
    tex("controller_top_off", tx_controller_top(False))
    tex("controller_side", tx_controller_side())
    tex("controller_inner", tx_controller_inner())
    tex("controller_core_frame", tx_controller_core_frame())
    tex("controller_core_on", tx_controller_core(True))
    tex("controller_core_off", tx_controller_core(False))
    tex("controller_panel", tx_controller_panel())
    tex("controller_lamps_on", tx_controller_lamps(True))
    tex("controller_lamps_off", tx_controller_lamps(False))
    tex("display_glass", tx_display_glass())
    tex("display_back", tx_display_back())
    tex("display_edge", tx_display_edge())
    tex("display_bezel", tx_display_bezel())
    tex("grid_analyzer", tx_analyzer(), kind="item")

    build_monitor()
    build_partition()
    build_controller()
    build_display()
    build_items()
    validate()

    for name, (kind, im) in TEX.items():
        p = os.path.join(ASSETS, "textures", kind, name + ".png")
        os.makedirs(os.path.dirname(p), exist_ok=True)
        im.save(p)
    for path, j in MODELS.items():
        write_json(os.path.join(ASSETS, "models", path + ".json"), j)
    for name, j in blockstates().items():
        write_json(os.path.join(ASSETS, "blockstates", name + ".json"), j)

    make_logo().save(os.path.join(RES, "gridwatch_logo.png"))
    icon = make_icon(256)
    icon.save(os.path.join(ROOT, "icon.png"))

    previews()
    os.makedirs(OUT, exist_ok=True)
    ic = Image.new("RGBA", (560, 300), (0, 0, 0, 0))
    for i, bgc in enumerate([(24, 26, 30, 255), (236, 238, 240, 255)]):
        ic.paste(Image.new("RGBA", (280, 300), bgc), (i * 280, 0))
        ic.alpha_composite(icon.resize((128, 128), Image.LANCZOS), (i * 280 + 20, 20))
        ic.alpha_composite(icon.resize((64, 64), Image.LANCZOS), (i * 280 + 170, 20))
        ic.alpha_composite(icon.resize((32, 32), Image.LANCZOS), (i * 280 + 170, 100))
        ic.alpha_composite(icon.resize((32, 32), Image.LANCZOS).resize((96, 96), Image.NEAREST), (i * 280 + 170, 150))
    ic.save(os.path.join(OUT, "preview_icon.png"))
    lg = Image.new("RGBA", (512, 384), (24, 26, 30, 255))
    lg.paste(Image.new("RGBA", (512, 192), (236, 238, 240, 255)), (0, 192))
    logo = Image.open(os.path.join(RES, "gridwatch_logo.png"))
    lg.alpha_composite(logo, (0, 0))
    lg.alpha_composite(logo, (0, 192))
    lg.save(os.path.join(OUT, "preview_logo.png"))
    print("wrote", len(TEX), "textures,", len(MODELS), "models")


if __name__ == "__main__":
    main()
