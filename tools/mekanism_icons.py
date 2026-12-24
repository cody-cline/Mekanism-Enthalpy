#!/usr/bin/env python3
"""Draws the upgrade icons and ores in Mekanism's style.

Blank cards and ore shapes come from Mekanism's own MIT-licensed sprites, read from the jar in the
Gradle cache. Symbols, processors, fluxes and tools are drawn here with Mekanism's greys and lamp colours.
"""
import io
import sys
import zipfile
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
TEXTURES = ROOT / "src/main/resources/assets/mekenthalpy/textures"
JAR = zipfile.ZipFile(next((Path.home() / ".gradle/caches/modules-2").rglob("Mekanism-1.21.1-10.7.20.86.jar")))
CARDS = "anchor chemical energy filter muffling speed stone_generator".split()


def rgb(value):
    return tuple(int(value[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def mix(a, b, share):
    return tuple(round(p + (q - p) * share) for p, q in zip(a, b))


def mekanism(name):
    return Image.open(io.BytesIO(JAR.read(f"assets/mekanism/textures/{name}.png"))).convert("RGBA")


def light(p):
    return p[0] * .3 + p[1] * .59 + p[2] * .11


def blank_card():
    """What Mekanism's upgrade cards have in common, without their symbols."""
    cards = [mekanism(f"item/upgrade_{name}") for name in CARDS]
    image = Image.new("RGBA", (16, 16))
    for x in range(16):
        for y in range(16):
            seen = [card.getpixel((x, y)) for card in cards]
            grey = [p for p in seen if max(p[:3]) - min(p[:3]) < 9] if y > 2 else seen
            image.putpixel((x, y), max(set(grey), key=grey.count) if grey else rgb("3c3c3c"))
    return image


GREEN, CYAN, ORANGE, PURPLE = (rgb(c) for c in ("42ff9c", "3ae5fe", "ffa04d", "d58bff"))
RED, YELLOW, WHITE = (rgb(c) for c in ("ff5a4a", "ffe14a", "f4fbff"))


def symbol(image, rows, colour, accent=None, at=(4, 4)):
    """'#' is lit, '+' is dim and 'o' takes the accent colour. Lit pixels glow a little on the card."""
    lit = {}
    for y, row in enumerate(rows):
        for x, key in enumerate(row):
            if key != ".":
                lit[x + at[0], y + at[1]] = {"#": colour, "o": accent, "+": mix(rgb("3c3c3c"), colour, .45)}[key]
    out = image.copy()
    for (x, y), c in lit.items():
        for spot in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
            if spot not in lit and light(image.getpixel(spot)) < 90:
                out.putpixel(spot, mix(image.getpixel(spot), c, .12))
    for spot, c in lit.items():
        out.putpixel(spot, c)
    return out


FLASK = ["..####..", "...##...", "...##...", "..#..#..", ".#....#.", ".#++++#.", ".#++++#.", "..####.."]
BOLT = ["....##..", "...##...", "..##....", ".######.", "....##..", "...##...", "..##....", "........"]
FUNNEL = ["########", ".######.", "..####..", "...##...", "...##...", "........", "...oo...", "...oo..."]
WAVES = ["..####..", ".#....#.", "#..##..#", "..#..#..", "........", "...oo...", "..oooo..", "...oo..."]
COIL = [".######.", "......#.", ".######.", ".#......", ".######.", "......#.", ".######.", "........"]
GEM = ["..####..", ".#++++#.", "########", "#.#++#.#", ".#.##.#.", "..#..#..", "...##...", "........"]
SYMBOLS = {  # rows, colour, accent
    "alchemical_amplifier": (["..##..o.", "..##.ooo", "..##..o.", ".#..#...", "#....#..", "#++++#..", "#++++#..", ".####..."], GREEN, WHITE),
    "alchemical_extender": (["########", ".#....#.", "..#++#..", "...##...", "...##...", "..#..#..", ".#++++#.", "########"], GREEN, None),
    "bulk_ejection": (["###.....", "#....#..", "#....##.", "#.######", "#.######", "#....##.", "#....#..", "###....."], GREEN, None),
    "byproduct_enrichment": ([".....o..", "....ooo.", ".##..o..", "####....", "####....", ".##..##.", "....####", ".....##."], GREEN, WHITE),
    "byproduct_overflow": (["...oo...", "...oo...", ".oooooo.", "..oooo..", "#..oo..#", "#......#", "#......#", "########"], GREEN, RED),
    "catalyst_reclamation": (["..####.#", ".#....##", "#....###", "#......o", "o......#", "###....#", "##....#.", "#.####.."], GREEN, GREEN),
    "chemical_capacity": (["..####..", ".#....#.", ".#....#.", ".#++++#.", ".#++++#.", ".#++++#.", ".#++++#.", "..####.."], CYAN, None),
    "creature_processing": ([".######.", "########", "#..##..#", "#..##..#", "###..###", ".######.", ".#.##.#.", "........"], GREEN, None),
    "cyclical_processing": ([".....#..", ".######.", "#....#..", "#......#", "#......#", "..#....#", ".######.", "..#....."], GREEN, None),
    "energy_coil": (COIL, ORANGE, None),
    "factory_energy_capacity": (["...##...", ".######.", ".#....#.", ".#.oo.#.", ".#.oo.#.", ".#.oo.#.", ".#....#.", ".######."], ORANGE, YELLOW),
    "fluid_capacity": (["...##...", "...##...", "..#..#..", ".#....#.", ".#++++#.", ".#++++#.", ".#++++#.", "..####.."], CYAN, None),
    "fluid_filter": (FUNNEL, CYAN, WHITE),
    "gas_burn_rate": (["...#....", "...##...", "..###.#.", ".##.###.", ".#.o.##.", ".#ooo.#.", ".#ooo.#.", "..####.."], ORANGE, YELLOW),
    "generator_efficiency": (["...##.o.", "..##.ooo", ".##...o.", "#####...", "..##....", ".##.....", ".#......", "........"], ORANGE, WHITE),
    "generator_fuel_recovery": (["..####..", ".#....#.", "#..o...#", "#..oo...", "#.ooo.#.", ".#.o.###", "..#...#.", "...##..."], ORANGE, YELLOW),
    "generator_output": (["...##...", "..##....", ".##..o..", "#####oo.", "..##ooo.", ".##..oo.", ".#...o..", "........"], ORANGE, WHITE),
    "generator_throttle": (["..####..", ".#....#.", "#....o.#", "#...o..#", "#..oo..#", "#......#", ".#....#.", "........"], ORANGE, WHITE),
    "heat_recovery": ([".o..o..o", "o..o..o.", ".o..o..o", "o..o..o.", "........", "#......#", "#......#", "########"], ORANGE, RED),
    "high_flux_energy_coil": ([".######.", "......#.", ".######.", ".#......", ".######.", "......#.", ".######.", "........"], RED, None),
    "item_filter": (FUNNEL, GREEN, WHITE),
    "knowledge_concentrator": (["..####..", ".#....#.", "#..oo..#", "#.oooo.#", "#.oooo.#", "#..oo..#", ".#....#.", "..####.."], GREEN, YELLOW),
    "metered_infusion": (["..#....o", ".###..oo", ".###...o", "#####.oo", "#####..o", "#####.oo", ".###...o", "........"], CYAN, WHITE),
    "mining_fortune": (["......o.", "..##.ooo", ".####.o.", "######..", ".####...", "..##....", "........", "........"], PURPLE, WHITE),
    "moonlight_generation": (["..###...", ".##...o.", "##......", "##......", "##......", ".##...#.", "..####..", "........"], YELLOW, WHITE),
    "multi_source": (["##....##", "##....##", "..#..#..", "...##...", "...##...", "..#..#..", "##....##", "##....##"], PURPLE, None),
    "parallel_mining": ([".##..##.", ".##..##.", ".##..##.", "########", "########", ".##..##.", "........", "........"], PURPLE, None),
    "radial_enhancement": (["..####..", ".#....#.", "#......#", "#..oo..#", "#..oo..#", "#......#", ".#....#.", "..####.."], GREEN, WHITE),
    "reconstruction": (["##....#.", "###..###", ".##...##", "..##.##.", "...###..", "..###...", ".###....", "##......"], GREEN, None),
    "remote_efficiency": (["..####..", ".#....#.", "#..##..#", "..#..#..", "....o...", "...oo...", "..oooo..", "...oo..."], PURPLE, YELLOW),
    "remote_vein_resonator": (["..####..", ".#....#.", "#..##..#", "..#..#..", "........", "...oo...", "..oooo..", "...oo..."], PURPLE, WHITE),
    "renewable_generation": (["#..##..#", ".#....#.", "...oo...", "#.oooo.#", "#.oooo.#", "...oo...", ".#....#.", "#..##..#"], YELLOW, WHITE),
    "sawdust_recovery": (["..#..#..", ".######.", "###..###", ".#.oo.#.", ".#.oo.#.", "###..###", ".######.", "..#..#.."], GREEN, WHITE),
    "seed_recovery": ([".....##.", "##..####", "###.###.", ".###.#..", "...##...", "...#....", "...#....", "..ooo..."], GREEN, WHITE),
    "silk_efficiency": (["#..##..#", ".#.##.#.", "..####..", "###..###", "###..###", "..####..", ".#.##.#.", "#..##..#"], PURPLE, None),
    "slag_sorting": (["...##...", "...##...", "..####..", ".##..##.", "##....##", "........", "oo....##", "oo....##"], GREEN, ORANGE),
    "stabilized_energy_coil": (COIL, CYAN, None),
    "vein_conservation": (["########", "#......#", "#..oo..#", "#.oooo.#", "#..oo..#", ".#....#.", "..#..#..", "...##..."], PURPLE, WHITE),
    "vein_resonator": (["#......#", "#..oo..#", "#.oooo.#", "#.oooo.#", "#..oo..#", "#......#", ".#....#.", "........"], PURPLE, WHITE),
    "wireless_charging": ([".######.", "#......#", "..####..", ".#....#.", "...##...", "...##...", "........", "........"], ORANGE, None),
}

FLUXES = {  # colour, rank lamps
    "machine_speed_augment": ("42ff9c", 1), "soul_infused_flux_linkage_amplifier": ("ffc04a", 1),
    "twinite_flux_linkage_amplifier": ("ff7433", 2), "shellite_flux_linkage_amplifier": ("dcaaff", 2),
    "dragonsteel_flux_linkage_amplifier": ("ff4664", 3), "abyssal_flux_linkage_amplifier": ("38e2ff", 3),
    "stellar_flux_linkage_amplifier": ("fff4b8", 3),
}
COMPONENTS = {  # colour, side lamps, dark case
    "hardened": ("ff9a4a", 1, False), "reinforced": ("ffd83f", 2, False), "resonant": ("2ff0b8", 3, False), "atomic": ("bf6bff", 4, False),
    "dragonsteel": ("ff4060", 4, True), "abyssal": ("2fc4ff", 5, True), "melodic": ("ff86ea", 5, True), "stellar": ("ffe9a0", 6, True),
}
ARROWS = ["W...h...", "WW..hh..", "9WW.hbb.", "99WWbbbb", "966.bmm.", "66..mm..", "6...m..."]


def shades(colour):
    """One colour from the brightest edge to the deepest shadow."""
    colour = rgb(colour)
    return {"w": mix(colour, rgb("ffffff"), .86), "h": mix(colour, rgb("ffffff"), .55), "b": colour,
            "m": mix(colour, rgb("1c1c1c"), .26), "d": mix(colour, rgb("141414"), .52), "s": mix(colour, rgb("101010"), .74)}


def flux(colour, rank):
    """A thick card in its tier's colour. White power runs into a coloured arrow in the sunken window."""
    tones = shades(colour)
    image = Image.new("RGBA", (16, 16))
    for x in range(16):
        for y in range(16):
            if (x, y) in ((0, 0), (13, 0), (0, 13), (15, 15), (15, 1), (1, 15)) or max(x, y) > 13 and min(x, y) < 1:
                continue
            if 2 <= x <= 11 and 2 <= y <= 11:
                image.putpixel((x, y), PAINT["0" if min(x, y) == 2 else "1"])
            else:
                key = "d" if 14 in (x, y) else "s" if max(x, y) == 15 else "h" if min(x, y) == 0 else "m" if max(x, y) == 13 else "b"
                image.putpixel((x, y), tones[key])
    for y, row in enumerate(ARROWS):
        for x, key in enumerate(row):
            if key != ".":
                image.putpixel((x + 3, y + 4), PAINT[key] if key in "W96" else tones[key])
    for lamp in range(rank):
        for x in (2, 3):
            image.putpixel((x + 3 * lamp, 13), PAINT["W"])
    for x in (4, 5, 7, 8, 10, 11):
        image.putpixel((x, 14), PAINT["q"])
        image.putpixel((x, 15), PAINT["p"])
    return image


def processor(colour, lamps, dark):
    """A thick processor block lying flat: a core sunk into the lid, lamps on its sides and gold pins below."""
    tones = shades(colour)
    steel = [PAINT[key] for key in ("86543210" if dark else "W9876432")]
    image = Image.new("RGBA", (16, 16))
    for x in range(16):
        left = x < 8
        step = (7 - x if left else x - 8) // 2
        top, front = 1 + step, 8 - step
        for y in range(top, front + 1):
            image.putpixel((x, y), steel[0 if y == top and left else 1 if y in (top, front) else 2])
        for depth in range(1, 6):
            if x in (0, 7, 8, 15):
                shade = steel[3 if left else 5]
            elif depth == 3:
                shade = PAINT["1" if left else "0"]
            else:
                shade = steel[(3 if left else 5) if depth == 1 else (5 if left else 7) if depth == 5 else (4 if left else 6)]
            image.putpixel((x, front + depth), shade)
        if x in (1, 3, 5, 10, 12, 14):
            image.putpixel((x, front + 6), PAINT["p" if left else "q"])
        if 3 <= x <= 12:
            edge = (8 - x if left else x - 7) // 2
            for y in range(2 + edge, 8 - edge):
                key = "w" if y == 3 + edge and left else "h" if y == 3 + edge or left and y == 4 + edge else "m" if y == 7 - edge else "b"
                image.putpixel((x, y), PAINT["0"] if y == 2 + edge else tones[key])
    for start in (1, 3, 5, 9, 11, 13)[:lamps]:
        for x in (start, start + 1):
            image.putpixel((x, 11 - (7 - x if x < 8 else x - 8) // 2), tones["h" if x < 8 else "b"])
    return image


ORES = {  # Mekanism ore whose shape it takes, mirrored or not, colours dark to light
    "nickel": ("tin", True, "6e5036 937650 b39a68 d0bb80 ead9a0 faf6c0"),
    "silver": ("osmium", True, "6d7a88 94a3b0 b9c6cf d5dfe4 ecf3f5 ffffff"),
    "apatite": ("fluorite", True, "1d5f86 2b86b0 41abd0 6ccbe6 a3e6f5 e2fbff"),
    "cinnabar": ("uranium", True, "6e1420 9c1f2c c9313c e65a55 f58d80 ffd0c4"),
    "sulfur": ("lead", True, "8a6a10 b8921a dcb92c f2d84a fbee86 fffbd0"),
}


def toned(p, low, high, colours):
    place = (light(p) - low) / max(1, high - low) * (len(colours) - 1)
    lower = min(len(colours) - 2, int(place))
    return mix(colours[lower], colours[lower + 1], place - lower)


def ore(name, deepslate):
    shape, mirrored, colours = ORES[name]
    colours = [rgb(c) for c in colours.split()]
    prefix = "deepslate_" if deepslate else ""
    image = mekanism(f"block/{prefix}{shape}_ore")
    stone = host(prefix)
    # Both kinds of rock carry the ore in the same places, and other ores show the rock in between.
    spots = [(x, y) for x in range(16) for y in range(16) if image.getpixel((x, y)) != stone.getpixel((x, y))]
    tones = [light(image.getpixel(s)) for s in spots]
    out = stone.copy()
    for s in spots:
        out.putpixel(s, toned(image.getpixel(s), min(tones), max(tones), colours))
    return out.transpose(Image.Transpose.FLIP_LEFT_RIGHT) if mirrored else out


def host(prefix):
    """The rock that Mekanism's ores share."""
    ores = [mekanism(f"block/{prefix}{name}_ore") for name in "tin osmium lead uranium fluorite".split()]
    image = Image.new("RGBA", (16, 16))
    for x in range(16):
        for y in range(16):
            seen = [o.getpixel((x, y)) for o in ores]
            image.putpixel((x, y), max(set(seen), key=lambda p: (seen.count(p), -(max(p[:3]) - min(p[:3])))))
    return image


PAINT = {  # Mekanism's greys from dark to light, its lamps, gold contacts and orange grips
    "0": "1f1f1f", "1": "2e2e2e", "2": "3c3c3c", "3": "4a4a4a", "4": "5e5e5e", "5": "757575", "6": "929292", "7": "ababab",
    "8": "c6c6c6", "9": "dedede", "W": "f4f4f4", "k": "247847", "g": "0bc775", "G": "07f799", "H": "a4ffd9",
    "r": "7c1717", "R": "c92a24", "S": "f04a3a", "T": "ff9d86", "p": "e6ca7c", "q": "c08a5c", "o": "8d5f52",
    "l": "844934", "n": "b45c3e", "m": "d58c44", "c": "0e7f93", "C": "25c6d9", "D": "8df4ff", "v": "8f4fc9", "V": "d58bff",
}
PAINT = {key: rgb(value) for key, value in PAINT.items()}


def draw(rows, only=None):
    image = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows):
        assert len(row) == 16, row
        for x, key in enumerate(row):
            if key != "." and (only is None or key in only):
                image.putpixel((x, y), PAINT[key])
    return image


COIL_ITEM = [
    "................", "....66.66.66....", "..6W9999999984..", "..988888888875..", "..466777776643..", "...3TSSRRRRr2...",
    "...2rrrrrrrr1...", "...3TSSRRRRr2...", "...2rrrrrrrr1...", "...3TSSRRRRr2...", "...2rrrrrrrr1...", "..6W9999999984..",
    "..988888888875..", "..466777776643..", "....33.33.33....", "................",
]
SERVO = [
    "................", "................", "................", "...7W9999984....", "..7W888888875...", "..98311111375...",
    "..981rRRr1375664", "..981RTSR1379984", "..981RSRR1378874", "..981rRRr1375443", "..98311111375...", "..68777777764...",
    "...455555544....", "...p.p..p.p.....", "...o.o..o.o.....", "................",
]
PROSPECTOR = [
    "...........5....", "...........73...", "...........73...", "..3555555556543.", "..5777777777754.", "..5711111111754.",
    "..571VV11G11754.", "..571VVV1111754.", "..5711V111V1754.", "..571G111VV1754.", "..5711111111754.", "..57gggggggg754.",
    "..5666666666654.", "..56g6r655W5W54.", "..3444444444432.", "................",
]
MAGNET = [
    "................", "..6886....6886..", "..8W97....8W97..", "..8997....8997..", "..5775....5775..", "..2331....2331..",
    "..3441....3441..", "..34g1....3g41..", "..34G1....3G41..", "..34g1....3g41..", "..344522225441..", "..234455554431..",
    "...2344444431...", "....23333321....", "......1111......", "................",
]
SATCHEL = [  # x, y and z take the dye
    "................", ".....455554.....", "....45....54....", "...3533333353...", "..3xxxxxxxxxy2..", "..3xyyyyyyyyz2..",
    "..3xyyyyyyyyz2..", "..3yyyyyyyyzz2..", "..23zzz99zzz32..", "..3x3338G333z2..", ".43xyyy66yyyz32.", ".43xyyyyyyyyz32.",
    ".43xyyyyyyyyz32.", ".33yzzzzzzzzz22.", "..122222222221..", "................",
]
PAINT |= {"x": rgb("ffffff"), "y": rgb("e2e2e2"), "z": rgb("bcbcbc")}


def satchel_layers():
    clasp = {(7, 8), (8, 8), (7, 9), (8, 9), (7, 10), (8, 10)}
    whole = draw(SATCHEL)
    layers = {name: Image.new("RGBA", (16, 16)) for name in ("frame", "canvas", "clasp")}
    for y, row in enumerate(SATCHEL):
        for x, key in enumerate(row):
            if key != ".":
                layer = "clasp" if (x, y) in clasp else "canvas" if key in "xyz" else "frame"
                layers[layer].putpixel((x, y), whole.getpixel((x, y)))
    return {f"item/satchel_{name}": image for name, image in layers.items()}


BLADE = [  # one quarter, turned for the others
    "....5...", "....75..", "..5.7787", "..777888", "5.778777", ".7787655", ".7887542", ".787752.",
]


def blade():
    image = Image.new("RGBA", (16, 16))
    greys = "23456789W"
    for y, row in enumerate(BLADE):
        for x, key in enumerate(row):
            if key == ".":
                continue
            for turn in range(4):
                dx, dy = x - 7.5, y - 7.5
                lit = 1 if dx + dy < -5 else -1 if dx + dy > 5 else 0
                shade = greys[max(0, min(len(greys) - 1, greys.index(key) + lit + (key in "78")))]
                image.putpixel((x, y), PAINT[shade])
                x, y = 15 - y, x
    return image


def diagonal(key_at):
    """Draws a tool that points up and to the right. key_at takes the place along and across it."""
    image = Image.new("RGBA", (16, 16))
    for x in range(16):
        for y in range(16):
            key = key_at(x + 15 - y, x - 15 + y)
            if key:
                image.putpixel((x, y), PAINT[key])
    return image


def grip_and_motor(along, across):
    side = abs(across)
    if along <= 6 and side <= 2:
        return "1" if side == 2 or along < 2 else ("m" if across < 0 else "n" if across == 0 else "l")
    if 7 <= along <= 15 and side <= 4 + (9 <= along <= 13):
        if side >= 4 + (9 <= along <= 13) or along in (7, 15):
            return "6" if across < 0 else "4"
        if 10 <= along <= 12 and side <= 1:
            return "G" if across <= 0 else "g"
        if 9 <= along <= 13 and side <= 2:
            return "1"
        return "W" if across < -2 else "9" if across < 2 else "7"
    return None


def saw_at(along, across):
    side = abs(across)
    if 14 <= along <= 27 and side <= (4 if along < 24 else 28 - along):
        if side == 4 or along == 27:
            return "9" if along % 4 == 2 else None
        if side == 3 or along >= 25:
            return "1"
        return "W" if across < 0 else "9" if across == 0 else "6"
    return grip_and_motor(along, across)


def bit(along, across, base, tip, slope):
    side = abs(across)
    if not base <= along <= tip or side > (tip - along) * slope + .6:
        return None
    if (along + across // 2) % 5 == 0:
        return "3"
    return "W" if across < -1 else "9" if across < 1 else "7" if across < 3 else "5"


def drill_at(along, across):
    return bit(along, across, 16, 29, .36) or grip_and_motor(along, across)


def head_at(along, across):
    side = abs(across)
    if 4 <= along <= 9 and side <= 6 - (along == 4):
        if along == 6:
            return "q" if across < 2 else "o"
        return "5" if across < -3 else "3" if across < 3 else "1"
    return bit(along, across, 10, 28, .37)


def core_at(along, across):
    side = abs(across)
    if side > 5 or not 4 <= along <= 26 or side > min(along - 2, 28 - along):
        return None
    if along <= 8 or along >= 22:
        return "W" if across < -2 else "8" if across < 1 else "6" if across < 4 else "4"
    if along in (9, 10, 20, 21):
        return "3" if across < 1 else "1"
    if side >= 4:
        return "c"
    return "D" if side <= 1 and along % 4 else "C" if side <= 2 else "c"


CAPSULE = [  # the creature's mark sits on the glass
    "................", "....56666655....", "...6W9999877....", "....34444432....", "...49DDDDDC64...", "...4DCCCCCCc4...",
    "...4DCCCCCCc4...", "...4DCCCCCCc4...", "...4DCCCCCCc4...", "...4DCCCCCCc4...", "...4DCCCCCCc4...", "...4CCCCCCcc4...",
    "....34444432....", "...6988G88764...", "....56666554....", "................",
]


PLATES = {
    "gear_die": ["...##...", ".#.##.#.", "..####..", "###..###", "###..###", "..####..", ".#.##.#.", "...##..."],
    "packing_2x2_die": ["........", ".##..##.", ".##..##.", "........", "........", ".##..##.", ".##..##.", "........"],
    "packing_3x3_die": ["##.##.##", "##.##.##", "........", "##.##.##", "##.##.##", "........", "##.##.##", "##.##.##"],
    "unpacking_die": ["##....##", "#......#", "...##...", "..####..", "..####..", "...##...", "#......#", "##....##"],
    "forming_mold": ["........", "..######", ".#######", "########", "#######.", "######..", "........", "........"],
    "slot_seal": ["........", "########", "........", "########", "........", "########", "........", "........"],
}


def plate(rows):
    """A steel plate with a pattern sunk into it."""
    image = Image.new("RGBA", (16, 16))
    for x in range(1, 15):
        for y in range(1, 15):
            corner = x in (1, 14) and y in (1, 14)
            if corner:
                continue
            edge = "W" if (x == 1 or y == 1) else "4" if (x == 14 or y == 14) else None
            face = "8" if x + y < 14 else "7"
            image.putpixel((x, y), PAINT[edge or face])
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
        image.putpixel((x, y), PAINT["5"])
    sunk = {(x + 4, y + 4) for y, row in enumerate(rows) for x, key in enumerate(row) if key == "#"}
    for x, y in sunk:
        image.putpixel((x, y), PAINT["2" if (x, y - 1) not in sunk or (x - 1, y) not in sunk else "3"])
        for spot in ((x + 1, y), (x, y + 1)):
            if spot not in sunk:
                image.putpixel(spot, PAINT["W"])
    return image


TEMPLATE = ["##.##.##", "#......#", "........", "#..oo..#", "#..oo..#", "........", "#......#", "##.##.##"]


def odd_items():
    made = {"redstone_flux_coil": draw(COIL_ITEM), "redstone_servo": draw(SERVO), "vein_prospector": draw(PROSPECTOR),
            "flux_magnet": draw(MAGNET), "saw_blade": blade(), "flux_saw": diagonal(saw_at), "flux_drill": diagonal(drill_at),
            "drill_head": diagonal(head_at), "vibrating_core": diagonal(core_at), "capture_capsule": draw(CAPSULE),
            "augment_smithing_template": symbol(blank_card(), TEMPLATE, PAINT["8"], GREEN)}
    made |= {name: plate(rows) for name, rows in PLATES.items()}
    return {f"item/{name}": image for name, image in made.items()} | satchel_layers()


METALS = {"nickel": ("tin", "4a3322 735238 9c8054 c2aa70 e6d49a fbf6c0"), "silver": ("osmium", "3d4650 66737f 97a6b2 c4d0d7 e6eef1 ffffff")}


def ore_steps():
    """Raw metal and the products of ore processing, in the shapes that Mekanism gives its own."""
    made = {}
    for metal, (shape, colours) in METALS.items():
        colours = [rgb(c) for c in colours.split()]
        sources = {f"item/{step}_{metal}": f"item/{step}_{shape}" for step in ("raw", "clump", "shard", "crystal", "dirty_dust")}
        for name, source in (sources | {f"block/raw_{metal}_block": f"block/block_raw_{shape}"}).items():
            image = mekanism("item/dirty_dust" if "dirty" in name else source)
            tones = [light(p) for p in image.get_flattened_data() if p[3]]
            for x in range(16):
                for y in range(16):
                    p = image.getpixel((x, y))
                    if p[3]:
                        image.putpixel((x, y), toned(p, min(tones), max(tones), colours))
            if "dirty" in name:
                image.alpha_composite(mekanism("item/dirty_dust_overlay"))
            made[name] = image
    return made


def textures():
    card = blank_card()
    made = {f"item/{name}_augment": symbol(card, rows, colour, accent) for name, (rows, colour, accent) in SYMBOLS.items()}
    made |= {f"item/{name}": flux(*tier) for name, tier in FLUXES.items()}
    made |= {f"item/{name}_integral_component": processor(*tier) for name, tier in COMPONENTS.items()}
    made |= odd_items() | ore_steps()
    for name in ORES:
        made[f"block/{name}_ore"] = ore(name, False)
        made[f"block/deepslate_{name}_ore"] = ore(name, True)
    return made


if __name__ == "__main__":
    target = Path(sys.argv[1]) if len(sys.argv) > 1 else TEXTURES
    for name, image in textures().items():
        path = target / f"{name}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        image.save(path)
