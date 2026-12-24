#!/usr/bin/env python3
"""Draws the proposed textures and the approval sheet.

Every sprite is original pixel art, written below as character rows plus a palette.
Writes run/texture-preview/sprites/ and docs/texture-preview.png. Nothing goes into src/.
"""
import json
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "run/texture-preview/sprites"
SHEET = ROOT / "docs/texture-preview.png"


def rgb(value):
    return tuple(int(value[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def ramp(keys, colours):
    return dict(zip(keys, map(rgb, colours.split())))


def paint(rows, palette, base=None, at=(0, 0)):
    """'.' keeps what is underneath."""
    image = base.copy() if base else Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows):
        for x, key in enumerate(row):
            if key != ".":
                image.putpixel((at[0] + x, at[1] + y), palette[key])
    return image


# ---------------------------------------------------------------- blocks

STEEL = ramp("01234567", "11151a 1c2229 29313a 38434e 4c5964 667481 8796a2 afbcc6")
COPPER = ramp("abcdef", "38190f 6b321b a2532a cf7d3e eeaa60 ffdca6")
GLASS = ramp("GHIJ", "0b1416 12211f 1c3230 3d5f5c")
PLANT = ramp("opqrs", "2c4a29 477438 6fa347 9ccc5c d2ec86")
SOIL = ramp("mn", "24160f 3f291a")
# Corner brackets: outer light, body, shade. Copper on machines, tier colour on factories.
TIERS = {
    "copper": ramp("XYZW", "ffdca6 e39a53 b1602f 6b321b"),
    "ultimate": ramp("XYZW", "ffdcff dc84f2 9d46c4 552372"),
}

CASING = [
    "6555555555555553",
    "5XXY44444444XYZ1",
    "5XZ3333333333ZW1",
    "5Y30000000000Z21",
    "5430222222222521",
    "5430222222222521",
    "5430222222222521",
    "5430222222222521",
    "5430222222222521",
    "5430222222222521",
    "5430222222222521",
    "5430222222222521",
    "5Y32222222222521",
    "5XZ5555555555YW1",
    "5YZZ22222222ZWW1",
    "3111111111111110",
]

SIDE = [
    "4444444444",
    "4555555552",
    "4500000042",
    "4533333342",
    "4500000042",
    "4533333342",
    "4500000042",
    "4533333342",
    "4544444442",
    "4222222221",
]

TOP = [
    "4444444444",
    "4edddddcc2",
    "4dGGGGGGc2",
    "4dGJJHHHc2",
    "4dGJHHHIc2",
    "4dGHHHIIc2",
    "4dGHHIIHb2",
    "4cGHIIHHb2",
    "4ccbbbbbb2",
    "4222222221",
]

BOTTOM = [
    "3333333333",
    "3622222263",
    "3242222423",
    "3224224223",
    "3222442223",
    "3222442223",
    "3224224223",
    "3242222423",
    "3622222263",
    "3333333333",
]

LIGHT = ramp("KLMNO", "fffee6 f7f7a0 d6ec78 a4d65a 6db548") | ramp("tuvwx", "143d22 236b31 3f9a3b ff7a4d ffc46b")
LAMPS = ramp("RQ", "5b2a22 9dff6a")

# Rows 2 to 13 of the front, all 12 columns between the frame edges.
GROWER_IDLE = [
    ".7777777766.",
    "701133331104",
    "7GGGGGGGGGG4",
    "7GJJHHHHHHG4",
    "7GJHHHHHHIG4",
    "7GHHHHHHIIG4",
    "7GHHqHpHIHG4",
    "7GHHpqpqHHG4",
    "7GHHHpoHHHG4",
    "edddmnnmdccb",
    "cbbbbbbbbbba",
    ".5553RR3555.",
]

# Leaves sway and sparks rise; played 0, 1, 2, 1.
GROWER_ACTIVE = [
    [
        ".7777777766.",
        "7LKKKKKKKKL6",
        "NLLLKKKKLLLN",
        "NMLvLLLvuLMN",
        "NMvuvLvutLMN",
        "NNLutvutLvNN",
        "ONvLtutLvuNO",
        "ONuvLtuvutNO",
        "OOOutttutOOO",
        "feeemnnmeedc",
        "cbbbbbbbbbba",
        ".5553QQ3555.",
    ],
    [
        ".7777777766.",
        "7KKKKKKKKKK6",
        "NLLKKKKKKLLN",
        "NMLvvLLvLLMN",
        "NMLuvvLuvLMN",
        "NKLutvutLvNN",
        "ONvLtutLvuNO",
        "ONuvLtuvutKO",
        "OOOutttutOOO",
        "feeemnnmeedc",
        "cbbbbbbbbbba",
        ".5553QQ3555.",
    ],
    [
        ".7777777766.",
        "7LKKKKKKKKL6",
        "NLLLKKKKLLLN",
        "NKLLvLLLvvMN",
        "NMLvuvLvuLMN",
        "NNLutvutLLKN",
        "ONvLtutLLvNO",
        "ONuvLtuvuuNO",
        "OOOutttutOOO",
        "feeemnnmeedc",
        "cbbbbbbbbbba",
        ".5553QQ3555.",
    ],
]


def casing(trim):
    return paint(CASING, STEEL | TIERS[trim])


def face(rows, trim="copper", extra=None):
    """10-wide art is a recessed panel, 12-wide art replaces the frame's inner ring too."""
    inset = 8 - len(rows[0]) // 2
    return paint(rows, ALL | TIERS[trim] | (extra or {}), casing(trim), (inset, inset))


ALL = STEEL | COPPER | GLASS | PLANT | SOIL | LIGHT | LAMPS

# One 2x1 lamp per lane, three under each plant.
FACTORY_IDLE = [
    ".7777777766.",
    "7033G033GG34",
    "7JHHHJHHHJH4",
    "7HqHHqHHHHq4",
    "7qpGGpqGGqp4",
    "eddmmddmmdcb",
    "111111111111",
    "0PP00PP00PP0",
    "111111111111",
    "0PP00PP00PP0",
    "111111111111",
    ".PP00PP00PP.",
]

# The brightest row of lamps steps down frame by frame.
FACTORY_ACTIVE = [[
    ".7777777766.",
    "7KKKKKKKKKK6",
    plants[0],
    plants[1],
    "NtuNutNNutNO",
    "feemmeemmedc",
    "111111111111",
    f"0{lamps[0]}00{lamps[0]}00{lamps[0]}0",
    "111111111111",
    f"0{lamps[1]}00{lamps[1]}00{lamps[1]}0",
    "111111111111",
    f".{lamps[2]}00{lamps[2]}00{lamps[2]}.",
] for plants, lamps in (
    (("NvLLLvLLLvLN", "NuvLvuLLvuMN"), ("XX", "YY", "YY")),
    (("NLvLLLvLLLvN", "NuvLLuvLLuvN"), ("YY", "XX", "YY")),
    (("NvLLLvLLLvLN", "NvuLvuLLvuMN"), ("YY", "YY", "XX")),
)]
UNLIT = ramp("P", "4d2b5a")

# ---------------------------------------------------------------- items

MATERIALS = {
    #             outline, dark to light                              glow, dark to light
    "steel":       ("171c22 2e363f 47525d 67747f 8c99a3 b3bec6 dde4e8", "6b3018 b5602d ea9a4e ffd699"),
    "reinforced":  ("2a170c 55300f 8a5218 bd7d26 e0a63d f6cf6b fff0b0", "5c1f16 a53d26 e8703a ffb36b"),
    "soul":        ("1f130d 3f281a 5f3d25 835633 a87446 cc9a63 ecc894", "6a3a0c b56a14 f2a52c ffe08a"),
    "resonant":    ("07221f 0d403b 14645b 1f8d7e 3bb8a2 74dcc4 c0f7e6", "6b4310 b97f22 f0bd4a fff0a8"),
    "twinite":     ("2a0b06 5a160b 8f2611 c53c18 ea5f28 ff9148 ffc98a", "8a3208 e0741a ffc23a fff4a8"),
    "dragonsteel": ("17060b 36101a 5a1524 861b31 b32a43 d9546a f49aa4", "7a2a12 d2601c ffb23e fff0b0"),
    "shellite":    ("2a2036 4e3d63 766093 9f86bd c4abdf e0cdf2 f8effe", "6b2c7a b04fc4 ec8df5 ffe0ff"),
    "abyssal":     ("030a14 07182a 0c2b45 124566 1a668a 2f93b5 6cc9dd", "0b5a72 12a0b8 3fe8f0 d2ffff"),
    "melodic":     ("170a2b 301553 4e2485 7038b8 9457dd b987f5 e3c7ff", "7a1f6b c93fa0 ff84cf ffe0f4"),
    "stellar":     ("3a2c14 7d6230 b8954c e2c67c f6e6b0 fff8dc ffffff", "c98a1e ffc845 ffe99a ffffff"),
}


def material(name):
    metal, glow = MATERIALS[name]
    recess = "1b2350" if name == "stellar" else "0c0f14"
    return ramp("k123456", metal) | ramp("abcd", glow) | ramp("0", recess) | ramp("CDEF", "4f2a1c a85a2c e6a155 ffe2a8")


CUBE = [
    "................",
    "......kkkk......",
    "....kk6666kk....",
    "..kk66555566kk..",
    ".k666544445566k.",
    ".k556654456644k.",
    ".k435566664422k.",
    ".k433355442221k.",
    ".k433335422221k.",
    ".k433335422221k.",
    ".k433335422221k.",
    ".k223335422211k.",
    "..kk22354211kk..",
    "....kk2211kk....",
    "......kkkk......",
    "................",
]

# Bands wrap both sides, top to bottom: (first row, left keys, right keys).
# The clasp sits on the front edge at (column, row). Edits change the outline: row -> 16 characters.
COMPONENTS = {
    "hardened": ("steel", [(7, "dcb", "cba")], None, {}),
    "reinforced": ("reinforced", [(6, "cb", "ba"), (9, "cb", "ba")], None, {
        5: "..6..........4..", 8: "..6....55....4..", 11: "..5....54....3.."}),
    "resonant": ("resonant", [(7, "cb", "ba")], (5, 7, [".dddc.", "d3443c", "d4654b", "c4553b", "c3432b", ".cbbb."]), {
        1: "..cb........cb..", 2: ".c............b.", 3: ".b............a.",
        12: ".c............b.", 13: ".b............a.", 14: "..cb........ba.."}),
    "dragonsteel": ("dragonsteel", [], None, {
        0: ".k............k.", 1: "k6k..........k5k", 2: "k65k........k43k", 3: "k54k........k32k", 4: "......bccb......",
        7: "......c0.c0.c0..", 8: ".....d0.d0.d0...", 9: "....d0.d0.d0....", 10: "...c0.d0.d0.....",
        11: ".....c0.c0......", 12: ".......b........"}),
    "abyssal": ("abyssal", [], None, {
        2: "......cccc......", 3: "....cc3333bb....", 4: "..cc33bddb33bb..", 5: "..ddcc3bb3bbbb..", 6: "..c1ddccccbb1b..",
        7: "..c111ddcc111b..", 8: "..c1111dc1111a..", 9: "..b1111dc1111a..", 10: "..b1111cb1111a..", 11: "..cb111cb111aa..",
        12: "....cb1cb1aa....", 13: "......ccba......"}),
    "melodic": ("melodic", [(9, "cb", "ba")], (5, 8, ["..kk..", ".kddk.", "kdccbk", "kccbbk", ".kbak.", "..kk.."]), {
        0: "...........k....", 1: "..........k6k.k.", 2: "..........k54k6k", 3: "..........k43k5k", 4: "...........k3k4k"}),
    "stellar": ("stellar", [], None, {
        0: ".............c..", 1: "............cdc.", 2: ".............c..", 3: "......0000......", 4: "....00cddc00....", 5: "......0000......",
        6: "...0........0...", 7: "...000333000d...", 8: "...0d0032000....", 9: "...ddd32000.....", 10: "...0d032c000....",
        11: "....0032000.....", 12: "......320.......", 13: "..c...22........", 14: ".cdc............", 15: "..c............."}),
}


def outline(image, rows, palette):
    return paint([rows.get(y, "") for y in range(16)], palette, image)


def component(tier):
    name, bands, clasp, extra = COMPONENTS[tier]
    palette = material(name)
    image = paint(CUBE, palette)
    for first, left, right in bands:
        for x in range(6):
            for step in range(len(left)):
                y = first + step + x // 2
                image.putpixel((2 + x, y), palette[left[step]])
                image.putpixel((13 - x, y), palette[right[step]])
    if clasp:
        image = paint(clasp[2], palette, image, clasp[:2])
    return outline(image, extra, palette)


CARD = [
    "................",
    "...EF..EF..EF...",
    "...DE..DE..DE...",
    ".kkCDkkCDkkCDkk.",
    ".k666555555554k.",
    ".k600000000503k.",
    ".k600000000503k.",
    ".k500000000403k.",
    ".k500000000403k.",
    ".k500000000403k.",
    ".k400000000302k.",
    ".k400000000302k.",
    ".k444333333322k.",
    ".k322222222211k.",
    "..kkkkkkkkkkkk..",
    "................",
]

AMPLIFIERS = {
    "basic": ("steel", 1, "........ .bcd.... ..bcd... ...bcd.. ..bcd... .bcd.... ........", {}),
    "soul_infused": ("soul", 2, "........ bd..bd.. .bd..bd. ..bd..bd .bd..bd. bd..bd.. ........", {
        3: ".~k..........k~.", 4: ".kk..........kk.", 13: ".kk..........kk.", 14: "..~k........k~.."}),
    "twinite": ("twinite", 3, "........ bbccdd.. .bbccdd. ..bbccdd .bbccdd. bbccdd.. ........", {
        5: "kk............kk", 6: "k5............3k", 7: "kk............kk", 8: "k5............3k",
        9: "kk............kk", 10: "k4............2k", 11: "kk............kk"}),
    "shellite": ("shellite", 4, ".bbbbbb. .......b .cccc..b c....d.b c..ddd.b c......b .ccbbbb.", {
        3: ".~~k........k~~.", 4: ".~k6........4k~.", 5: ".k6..........4k.", 12: ".k4..........1k.", 13: ".~k3........1k~.", 14: "..~k........k~.."}),
    "dragonsteel": ("dragonsteel", 5, "..c..c.c .cd.cd.d .d..d.cd cd.cd.d. d..d.cd. d.cd.d.. c.c..c..", {
        0: "k..............k", 1: "6k............k5", 2: "65k..........k43", 3: "k54..........42k",
        12: "k4............1k", 13: "k3............1k", 14: ".kk..........kk."}),
    "abyssal": ("abyssal", 6, "..bbbb.. .b....b. b..cc..b b.cddc.b b..cc..b .b....b. ..bbbb..", {
        4: "..cccccccccccb..", 5: "..c..........b..", 6: "..c..........b..", 7: "..c..........b..", 8: "..c..........b..",
        9: "k4b..........b2k", 10: "43b..........b21", 11: "k3b..........a1k", 12: "43bbbbbbaaaaaa11",
        13: "k2............1k", 14: ".kk..........kk."}),
    "stellar": ("stellar", 7, "b..dd..b ...dd... ..cddc.. dddddddd ..cddc.. ...dd... b..dd..b", {
        3: ".~k..........k~.", 4: ".kk..........kk.", 6: "k..............k", 7: "46............32", 8: "56............32",
        9: "k..............k", 13: ".kk..........kk.", 14: "..~k..3322..k~..", 15: "......k33k......"}),
}


def amplifier(tier):
    name, level, emblem, extra = AMPLIFIERS[tier]
    palette = material(name) | {"~": (0, 0, 0, 0)}
    image = paint(emblem.split(), palette, paint(CARD, palette), (3, 5))
    for step in range(7):  # tier gauge: one more light per tier
        image.putpixel((12, 11 - step), palette["d" if step == level - 1 else "c" if step < level else "1"])
    return outline(image, extra, palette)


# ---------------------------------------------------------------- text

# Hand-made 5x7 font; g j p q y hang two rows below the line.
FONT = {}
for block in """
A .###. #...# #...# ##### #...# #...# #...#|B ####. #...# ####. #...# #...# #...# ####.|C .#### #.... #.... #.... #.... #.... .####
D ####. #...# #...# #...# #...# #...# ####.|E ##### #.... ###.. #.... #.... #.... #####|F ##### #.... ###.. #.... #.... #.... #....
G .#### #.... #..## #...# #...# #...# .###.|H #...# #...# ##### #...# #...# #...# #...#|I ### .#. .#. .#. .#. .#. ###
L #.... #.... #.... #.... #.... #.... #####|M #...# ##.## #.#.# #...# #...# #...# #...#|N #...# ##..# #.#.# #..## #...# #...# #...#
O .###. #...# #...# #...# #...# #...# .###.|P ####. #...# #...# ####. #.... #.... #....|R ####. #...# ####. #...# #...# #...# #...#
S .#### #.... .###. ....# ....# #...# .###.|T ##### ..#.. ..#.. ..#.. ..#.. ..#.. ..#..|U #...# #...# #...# #...# #...# #...# .###.
W #...# #...# #...# #...# #.#.# ##.## #...#|K #...# #..#. ###.. #..#. #...# #...# #...#|V #...# #...# #...# #...# .#.#. .#.#. ..#..
X #...# .#.#. ..#.. .#.#. #...# #...# #...#|Y #...# .#.#. ..#.. ..#.. ..#.. ..#.. ..#..|Z ##### ....# ...#. ..#.. .#... #.... #####
a ..... ..... .###. ....# .#### #...# .####|b #.... #.... #.##. ##..# #...# #...# ####.|c ..... ..... .###. #...# #.... #...# .###.
d ....# ....# .##.# #..## #...# #...# .####|e ..... ..... .###. #...# ##### #.... .####|f ..## .#.. #### .#.. .#.. .#.. .#..
g ..... ..... .#### #...# #...# .#### ....# ####.|h #.... #.... #.##. ##..# #...# #...# #...#|i # . # # # # #|j ....# ..... ....# ....# ....# #...# #...# .###.
k #... #... #..# #.#. ##.. #.#. #..#|l #. #. #. #. #. #. .#|m ..... ..... ##.#. #.#.# #.#.# #...# #...#|n ..... ..... ####. #...# #...# #...# #...#
o ..... ..... .###. #...# #...# #...# .###.|p ..... ..... #.##. ##..# #...# ####. #.... #....|q ..... ..... .##.# #..## #...# .#### ....# ....#
r ..... ..... #.##. ##..# #.... #.... #....|s ..... ..... .#### #.... .###. ....# ####.|t .#. .#. ### .#. .#. .#. ..#|u ..... ..... #...# #...# #...# #...# .####
v ..... ..... #...# #...# #...# .#.#. ..#..|w ..... ..... #...# #...# #.#.# #.#.# .####|x ..... ..... #...# .#.#. ..#.. .#.#. #...#
y ..... ..... #...# #...# #...# .#### ....# ####.|z ..... ..... ##### ...#. ..#.. .#... #####
0 .###. #...# #..## #.#.# ##..# #...# .###.|1 ..#.. .##.. ..#.. ..#.. ..#.. ..#.. #####|2 .###. #...# ....# ..##. .#... #...# #####
3 .###. #...# ....# ..##. ....# #...# .###.|4 ...## ..#.# .#..# #...# ##### ....# ....#|5 ##### #.... ####. ....# ....# #...# .###.
6 ..##. .#... #.... ####. #...# #...# .###.|7 ##### #...# ....# ...#. ..#.. ..#.. ..#..|8 .###. #...# #...# .###. #...# #...# .###.
9 .###. #...# #...# .#### ....# ...#. .##..|+ ..... ..#.. ..#.. ##### ..#.. ..#.. .....|% #...# #..#. ...#. ..#.. .#... .#..# #...#
/ ....# ...#. ...#. ..#.. .#... .#... #....|? .###. #...# ....# ...#. ..#.. ..... ..#..|- ..... ..... ..... ##### ..... ..... .....
. . . . . . . #|, . . . . . . # #|: . . # . . . #|' # # . . . . .|( ..# .#. #.. #.. #.. .#. ..#|) #.. .#. ..# ..# ..# .#. #..
""".strip().replace("\n", "|").split("|"):
    glyph, *art = block.split()
    FONT[glyph] = art


def text(image, x, y, words, colour, shadow=None, scale=1):
    draw = ImageDraw.Draw(image)
    for offset, tint in ((scale, shadow), (0, colour)):
        if not tint:
            continue
        cursor = x + offset
        for letter in words:
            if letter == " ":
                cursor += 4 * scale
                continue
            art = FONT[letter]
            for row, line in enumerate(art):
                for column, dot in enumerate(line):
                    if dot == "#":
                        left, top = cursor + column * scale, y + offset + row * scale
                        draw.rectangle((left, top, left + scale - 1, top + scale - 1), fill=tint)
            cursor += (len(art[0]) + 1) * scale


def width(words, scale=1):
    return sum(4 if c == " " else len(FONT[c][0]) + 1 for c in words) * scale - scale


INK, DIM = (rgb(c) for c in ("e8edf0", "9fb0bb"))


def box(image, x, y, w, h, fill, top, bottom):
    draw = ImageDraw.Draw(image)
    draw.rectangle((x, y, x + w - 1, y + h - 1), fill=fill)
    draw.line((x, y, x + w - 2, y), fill=top)
    draw.line((x, y, x, y + h - 2), fill=top)
    draw.line((x + 1, y + h - 1, x + w - 1, y + h - 1), fill=bottom)
    draw.line((x + w - 1, y + 1, x + w - 1, y + h - 1), fill=bottom)


# ---------------------------------------------------------------- sheet

BACK, CARD_BACK = rgb("24262b"), rgb("2f3238")
NAMES = [
    ("Hardened x2", "hardened", "Basic +100%", "basic"),
    ("Reinforced x3", "reinforced", "Soul Infused +110%", "soul_infused"),
    ("Resonant x4", "resonant", "Twinite +110%", "twinite"),
    ("Dragonsteel x5", "dragonsteel", "Shellite +110%", "shellite"),
    ("Abyssal x6", "abyssal", "Dragonsteel +110%", "dragonsteel"),
    ("Melodic x8.5", "melodic", "Abyssal +110%", "abyssal"),
    ("Stellar x12", "stellar", "Stellar +300%", "stellar"),
]


def cube(front, side, top, s):
    """Inventory-style view; every output pixel samples the real 16x16 face."""
    half, rise, tall = 16 * s, 8 * s, round(16 * s * 1.225)
    image = Image.new("RGBA", (2 * half, 2 * rise + tall))
    for y in range(image.height):
        for x in range(2 * half):
            a, b = (x + 0.5 - half) / half, (y + 0.5) / rise
            u, v = (b + a) / 2, (b - a) / 2
            if 0 <= u < 1 and 0 <= v < 1:
                sprite, tu, tv, light = top, u, v, 1.0
            else:
                sprite, light = (front, 0.86) if x < half else (side, 0.64)
                tu = (x + 0.5) / half % 1
                tv = (y + 0.5 - rise - rise * (tu if x < half else 1 - tu)) / tall
                if not 0 <= tv < 1:
                    continue
            r, g, b_, _ = sprite.getpixel((int(tu * 16), int(tv * 16)))
            image.putpixel((x, y), (int(r * light), int(g * light), int(b_ * light), 255))
    return image


def grey_slot():
    image = Image.new("RGBA", (18, 18))
    box(image, 0, 0, 18, 18, rgb("8b8b8b"), rgb("373737"), rgb("ffffff"))
    return image


def strip(frames):
    image = Image.new("RGBA", (16, 16 * len(frames)))
    for index, frame in enumerate(frames):
        image.paste(frame, (0, 16 * index))
    return image


def main():
    growing = [face(rows) for rows in GROWER_ACTIVE]
    infusing = [face(rows, "ultimate") for rows in FACTORY_ACTIVE]
    factory_idle = face(FACTORY_IDLE, "ultimate", UNLIT)
    sides = {trim: [face(rows, trim) for rows in (SIDE, TOP, BOTTOM)] for trim in TIERS}
    sprites = {
        "block/organic_infuser": face(GROWER_IDLE), "block/organic_infuser_active": strip(growing),
        "block/machine_casing_side": sides["copper"][0], "block/organic_infuser_top": sides["copper"][1],
        "block/machine_casing_bottom": sides["copper"][2],
        "block/ultimate_organic_infusing_factory": factory_idle,
        "block/ultimate_organic_infusing_factory_active": strip(infusing),
        "block/ultimate_factory_side": sides["ultimate"][0], "block/ultimate_organic_infusing_factory_top": sides["ultimate"][1],
        "block/ultimate_factory_bottom": sides["ultimate"][2],
    }
    sprites |= {f"item/{tier}_integral_component": component(tier) for tier in COMPONENTS}
    sprites |= {f"item/{'machine_speed_augment' if tier == 'basic' else tier + '_flux_linkage_amplifier'}": amplifier(tier)
                for tier in AMPLIFIERS}
    for name, image in sprites.items():
        (OUT / name).parent.mkdir(parents=True, exist_ok=True)
        image.save(OUT / f"{name}.png")
    for name, frames in (("organic_infuser", [0, 1, 2, 1]), ("ultimate_organic_infusing_factory", [0, 1, 2])):
        (OUT / f"block/{name}_active.png.mcmeta").write_text(
            json.dumps({"animation": {"frametime": 6, "frames": frames}}, indent=2) + "\n")

    sheet = Image.new("RGBA", (1680, 1376), BACK)
    draw = ImageDraw.Draw(sheet)

    def put(image, x, y, scale=1):
        image = image.resize((image.width * scale, image.height * scale), Image.Resampling.NEAREST)
        sheet.alpha_composite(image, (x, y))

    def label(words, centre, y, colour=INK, scale=2):
        text(sheet, centre - width(words, scale=scale) // 2, y, words, colour, scale=scale)

    def section(y, words):
        text(sheet, 32, y, words, COPPER["e"], rgb("11151a"), scale=3)
        draw.rectangle((32, y + 30, 1647, y + 31), fill=COPPER["b"])

    text(sheet, 32, 26, "Enthalpy texture preview", INK, rgb("11151a"), scale=4)
    text(sheet, 660, 36, "Original 16x16 pixel art, drawn from scratch. Nothing here is in the mod yet.", DIM, scale=2)

    def machine(y, words, idle, running, casing_faces):
        section(y, words)
        side, top, bottom = casing_faces
        for index, (front, state) in enumerate(((idle, "Idle"), (running[0], "Running"))):
            sheet.alpha_composite(cube(front, side, top, 8), (32 + 288 * index, y + 48))
            label(state, 160 + 288 * index, y + 346)
        faces = [("Idle", idle), ("Running", running[0]), ("Frame 2", running[1]), ("Frame 3", running[2]),
                 ("Side, back", side), ("Top", top), ("Bottom", bottom)]
        for index, (name, image) in enumerate(faces):
            x, row = 640 + 156 * (index % 4), y + 48 + 162 * (index // 4)
            put(image, x, row, 8)
            label(name, x + 64, row + 134, DIM)
        draw.rectangle((1284, y + 48, 1647, y + 333), fill=CARD_BACK)
        for size, cy in ((3, 62), (2, 188), (1, 280)):
            for index, front in enumerate((idle, running[0])):
                view = cube(front, side, top, size)
                sheet.alpha_composite(view, (1396 + 140 * index - view.width // 2, y + cy))
        label("Seen from further away", 1466, y + 346, DIM)

    machine(84, "1  Grower", face(GROWER_IDLE), growing, sides["copper"])
    machine(476, "2  Grower, ultimate factory (9 lanes, 9 lamps)", factory_idle, infusing, sides["ultimate"])

    section(868, "3  Upgrade tiers, shown at 8x, 2x and true size")
    for index, (one, tier, two, amp) in enumerate(NAMES):
        x = 32 + 232 * index
        draw.rectangle((x, 914, x + 223, 1356), fill=CARD_BACK)
        centre = x + 112
        label(f"Tier {index + 1}", centre, 924, COPPER["e"])
        for y, sprite, words in ((948, component(tier), one), (1112, amplifier(amp), two)):
            put(sprite, centre - 64, y, 8)
            label(words, centre, y + 136)
        for offset, sprite in ((-66, component(tier)), (4, amplifier(amp))):
            put(grey_slot(), centre + offset, 1276, 2)
            put(sprite, centre + offset + 2, 1278, 2)
            put(grey_slot(), centre + offset + 40, 1294)
            put(sprite, centre + offset + 41, 1295)
        label("Component  Amplifier", centre, 1328, DIM)

    SHEET.parent.mkdir(exist_ok=True)
    sheet.convert("RGB").save(SHEET)


if __name__ == "__main__":
    main()
