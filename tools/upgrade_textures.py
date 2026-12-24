#!/usr/bin/env python3
"""Writes the upgrade and metal textures into the mod and draws docs/texture-sheet.png.

Upgrade icons come from texture_preview.py. Ingots, nuggets and dusts take their outline and
shading from the vanilla sprites in the Minecraft client jar in the Gradle cache; gears are drawn
here. Each metal is a seven-colour palette. The new items' models are pointed at their texture.
"""
import io
import json
import re
import zipfile
from pathlib import Path

from PIL import Image

import texture_preview as art

ASSETS = art.ROOT / "src/main/resources/assets/mekenthalpy"
TEXTURES = ASSETS / "textures"
SHEET = art.ROOT / "docs/texture-sheet.png"

# Seven tones, outline to highlight; tone 4 is the main colour.
METALS = {
    "soul_infused": "1f130d 3a2419 583722 7a4e30 9c6b41 c49260 ecc894",
    "twinite": "2a0b06 6a1a0c a02c0e d94e12 fb8026 ffc14a fff3b0",
    "shellite": "2a2036 4e3d63 766093 9f86bd c4abdf e0cdf2 f8effe",
    "dragonsteel": "17060b 36101a 5a1524 861b31 b32a43 d9546a f49aa4",
    "abyssal": "030a14 06142a 0a2142 10376b 126cb4 3fe8f0 d2ffff",
    "prismalium": "3a2a5e 5a4a94 4f86b8 5ccfc0 98ecc8 ffd9ec ffffff",
    "melodium": "170a2b 3a1560 6424a0 9340d8 bd6cf8 ff9fe2 ffe6f6",
    "stellarium": "1b2350 4a50a0 c79a3c ecd187 fff2cc fffdf4 ffffff",
}
# Tones of the older Enthalpy textures, with outlines darkened to vanilla's strength where they were pale.
OLD_METALS = {
    "constantan": "5a2a0e 7f3f17 a26727 b27635 c39243 efc163 fce7b5",
    "electrum": "5f4b1a 83702f a68d3c c3ae50 d9c25f f8f796 fbfbbc",
    "enderium": "011224 011d37 0a3057 0c5e7c 1d7e8c 2ca8af 76f0e5",
    "invar": "2f3b2d 4b5c46 6d7e66 8c9d82 b2c1a5 d1dcc5 eef4e6",
    "lumium": "8a4310 b6641f d3933a eec76a ffef9e fff6c4 fffdf0",
    "nickel": "4e3126 6e4c38 8c6e4e a28960 b9a97c e7d498 f9f5ab",
    "signalum": "650006 930c02 bb1400 d31b00 ef3706 fb6114 ffc787",
    "silver": "2a3246 3c4660 56627c 828eab b3bdd4 d5dcea ffffff",
}
# Materials whose other forms come from vanilla or Mekanism.
GEARS = {
    "bronze": "4a2c24 78493a b5714d e48d53 ffc675 fbe1b3 ffedc1",
    "copper": "6d3421 8a4129 9c4529 c15a36 e77c56 fc9982 fbc3b6",
    "gold": "752802 b26411 dc9613 e9b115 fad64a fdf55f fffde0",
    "iron": "353535 5e5e5e 727272 828282 a8a8a8 d8d8d8 ffffff",
    "lead": "2b2f33 414a4d 546361 647b77 7c9894 9db1ae becac6",
    "netherite": "111111 271c1d 31292a 3c3232 4c4143 5a575a 737173",
    "steel": "1c1c1c 303030 454545 595959 696969 888885 aeaba9",
    "tin": "4c4a4b 6c6a69 979595 b8b4b0 e3d9cb f7edd9 ffffff",
    "diamond": "145e53 11727a 1aaaa7 20c5b5 4aedd9 d5fff6 ffffff",
    "emerald": "002d00 005300 007b18 00aa2c 17dd62 affdcd dbffeb",
    "lapis": "052463 12408b 1a3d8f 1c53a8 345ec3 5a82e2 7497ea",
    "quartz": "4c3638 7d5f5f a98782 c2a49b d9c6ba ede1d6 f9f4ee",
}
NUGGETS = ("copper", "netherite")
SHAPES = ("ingot", "dust", "nugget", "gear", "block")
# Vanilla sprite each shape follows, and the palette tone for each of its shades, darkest first.
VANILLA = {
    "ingot": ("iron_ingot", (0, 1, 1, 2, 2, 3, 4, 6)),
    "dust": ("glowstone_dust", (0, 1, 2, 2, 3, 4, 5)),
    "nugget": ("gold_nugget", (0, 1, 2, 3, 4, 4, 6)),
}
GEAR = [  # rim, sunken web, raised hub; the dark lower-right edge is the wheel's thickness
    "......000.......",
    "..00.05550.00...",
    ".0550054410550..",
    ".05555544445410.",
    "..0542222244110.",
    ".0052266522410..",
    "055426111424440.",
    "0544261..4244310",
    "0444251..3244310",
    ".014224432241110",
    "..0442222254100.",
    ".0544444444430..",
    ".04411444114310.",
    "..0110433100110.",
    "...00.01110.00..",
    ".......000......",
]
OTHER_DUSTS = {  # six tones; the last one is the speckle
    "ancient": "141013 2a2126 453940 63545c 8f808a ff4f5e",
    "soul_sand": "2a1d17 443227 5f483a 7d6250 a88a74 7ff0f2",
    "apatite": "224a62 2c6681 377f9d 4e9cb7 6db7ca d4eddf",
    "cinnabar": "4f252d 763439 9b4046 bb4c50 d96763 f4bfaa",
    "ender_pearl": "142e33 20474b 2f6267 3d8085 58a4a5 bfeee0",
}


def tones(image):
    """Every texture read here is indexed art: its colours, darkest first."""
    return sorted({p for p in image.get_flattened_data() if p[3]}, key=lambda p: p[0] * 3 + p[1] * 6 + p[2])


def vanilla(name):
    with zipfile.ZipFile(Path.home() / ".gradle/caches/neoformruntime/artifacts/minecraft_1.21.1_client.jar") as jar:
        return Image.open(io.BytesIO(jar.read(f"assets/minecraft/textures/item/{name}.png"))).convert("RGBA")


def metal_item(shape, colours):
    palette = [art.rgb(c) for c in colours.split()]
    if shape == "gear":
        return art.paint(GEAR, dict(zip("0123456", palette)))
    source, steps = VANILLA[shape]
    image = vanilla(source)
    swap = {shade: palette[tone] for shade, tone in zip(tones(image), steps, strict=True)}
    image.putdata([swap.get(p, (0, 0, 0, 0)) for p in image.get_flattened_data()])
    return image


def recolour(name, colours):
    image = Image.open(TEXTURES / f"{name}.png").convert("RGBA")
    swap = dict(zip(tones(image), map(art.rgb, colours.split())))
    image.putdata([swap.get(p, (0, 0, 0, 0)) for p in image.get_flattened_data()])
    return image


CORE = "030a14 071a2c 0a2a42 0d3b58 11506f 166a88 1f93a8 3fd9e0 d2ffff"
COIL_PALETTE = art.material("steel") | art.ramp("wxyz", "4a0f12 8f1d1c d2362b ff8a63")
COIL = [
    "......kkkk......",
    "......kEDk......",
    "..kkkkkkkkkkkk..",
    "..k6655555443k..",
    "..kk33222211kk..",
    "...kyzzyyyxxk...",
    "...kwwwwwwwwk...",
    "...kyzzyyyxxk...",
    "...kwwwwwwwwk...",
    "...kyzzyyyxxk...",
    "...kwwwwwwwwk...",
    "...kyzzyyyxxk...",
    "..kkkkkkkkkkkk..",
    "..k5544444332k..",
    "..kk22221111kk..",
    "...kkkkkkkkkk...",
]
TEMPLATE = [  # a plate with an amplifier-shaped cut-out
    "..kkkkkkkkkkkk..",
    ".k666666655554k.",
    ".k655555555443k.",
    ".k65kk5kk5kk43k.",
    ".k65..5..5..43k.",
    ".k6k........43k.",
    ".k6k...FE...43k.",
    ".k5k..FEED..43k.",
    ".k5k.FEEDDC.43k.",
    ".k5k...ED...43k.",
    ".k5k...ED...43k.",
    ".k546666666643k.",
    ".k544444433332k.",
    ".k433333322222k.",
    "..kkkkkkkkkkkk..",
    "................",
]
INVAR = art.ramp("k123456", "1e242a 3a4a48 52665f 6f867d 8fa69b b3c6bb dfeae2")


def vibrating_core():
    """Enthalpy's experience crystal as an echo shard in a gold band."""
    image = recolour("item/experience_crystal", CORE)
    gold = [art.rgb(c) for c in "fff3b0 ffdf6a f2b632 c98425 8a5216".split()]
    for x in range(16):
        for y in range(16):
            across = x - y
            if image.getpixel((x, y))[3] and -2 <= across <= 3:
                edge = across in (-2, 3)
                image.putpixel((x, y), art.rgb("4a2a0c") if edge else gold[max(0, min(4, (x + y - 11) // 2))])
    return art.paint([
        "................", "...bb...........", "..b.............", ".b...c..........", ".b..c...........", "...c............",
        "................", "................", "................", "................", "............c...", "...........c..b.",
        "..........c...b.", ".............b..", "...........bb...", "................",
    ], art.ramp("bc", "12a0b8 25c8d8"), image)


def textures():
    made = {f"item/{tier}_integral_component": art.component(tier) for tier in art.COMPONENTS}
    for tier in art.AMPLIFIERS:
        made["item/machine_speed_augment" if tier == "basic" else f"item/{tier}_flux_linkage_amplifier"] = art.amplifier(tier)
    for metal, colours in METALS.items():
        made[f"block/{metal}_block"] = recolour("block/silver_block", colours)
    for metal, colours in (METALS | OLD_METALS).items():
        for shape in ("ingot", "dust", "nugget", "gear"):
            if (metal, shape) != ("stellarium", "gear"):
                made[f"item/{metal}_{shape}"] = metal_item(shape, colours)
    for metal, colours in GEARS.items():
        made[f"item/{metal}_gear"] = metal_item("gear", colours)
    for metal in NUGGETS:
        made[f"item/{metal}_nugget"] = metal_item("nugget", GEARS[metal])
    for metal in ("invar", "silver"):  # follow the shifted ingot colours
        for name in (f"item/{metal}_plate", f"item/{metal}_coin", f"block/{metal}_block"):
            made[name] = recolour(name, OLD_METALS[metal])
    for name, colours in OTHER_DUSTS.items():
        made[f"item/{name}_dust"] = metal_item("dust", colours)
    made["item/redstone_flux_coil"] = art.paint(COIL, COIL_PALETTE)
    made["item/augment_smithing_template"] = art.paint(TEMPLATE, COIL_PALETTE | INVAR)
    made["item/vibrating_core"] = vibrating_core()
    return made


def point_models(made):
    for name in made:
        folder, item = name.split("/", 1)
        path = ASSETS / f"models/{folder}/{item}.json"
        old = path.read_text()
        new = re.sub(r'("(?:layer0|all)": ")[^"]*', rf"\1mekenthalpy:{name}", old)
        if new != old:
            path.write_text(new)


def check_models():
    """Every Enthalpy texture named by an Enthalpy model must exist."""
    for path in ASSETS.glob("models/**/*.json"):
        for value in json.loads(path.read_text()).get("textures", {}).values():
            if isinstance(value, str) and value.startswith("mekenthalpy:"):
                assert (TEXTURES / f"{value[12:]}.png").is_file(), f"{path.name}: {value}"


def mekanism(shape, metals):
    """For comparison on the sheet only."""
    jar = next(Path.home().glob(".gradle/caches/modules-2/files-2.1/mekanism/Mekanism/1.21.1-10.7.20.86/*/*.86.jar"))
    with zipfile.ZipFile(jar) as archive:
        return [Image.open(io.BytesIO(archive.read(f"assets/mekanism/textures/item/{shape}_{m}.png"))).convert("RGBA") for m in metals.split()]


def sheet(made):
    image = Image.new("RGBA", (1500, 1500), art.BACK)

    def cell(sprite, x, y, scale=5):
        """The sprite in a grey slot, enlarged, with a true-size copy beside it."""
        for size, left, top in ((scale, x, y), (1, x + 18 * scale + 3, y + 18 * (scale - 1))):
            slot = art.grey_slot()
            slot.alpha_composite(sprite.resize((16, 16)), (1, 1))
            image.alpha_composite(slot.resize((18 * size, 18 * size), Image.Resampling.NEAREST), (left, top))

    def label(words, x, y, colour=art.INK):
        art.text(image, x, y, words, colour, scale=2)

    label("Component", 32, 90, art.DIM)
    label("Amplifier", 32, 200, art.DIM)
    for index, (one, tier, two, amp) in enumerate(art.NAMES):
        x = 190 + 184 * index
        label(f"Tier {index + 1}", x, 24, art.COPPER["e"])
        cell(made[f"item/{tier}_integral_component"], x, 50)
        label(one.split(" x")[0], x, 146)
        cell(made["item/machine_speed_augment" if amp == "basic" else f"item/{amp}_flux_linkage_amplifier"], x, 176)
        label(two.split(" +")[0], x, 272)
    def grid(rows, x, y, step=76):
        """Rows of sprites in slots at 4x."""
        for row, sprites in enumerate(rows):
            for column, sprite in enumerate(sprites):
                if sprite:
                    slot = art.grey_slot()
                    slot.alpha_composite(sprite, (1, 1))
                    image.alpha_composite(slot.resize((72, 72), Image.Resampling.NEAREST), (x + step * column, y + 76 * row))

    def forms(metals):
        return [[made.get(f"{'block' if shape == 'block' else 'item'}/{metal}_{shape}") for metal in metals] for shape in SHAPES]

    label("New metals", 32, 316, art.COPPER["e"])
    grid(forms(METALS), 32, 342)
    label("Parts and dusts", 690, 316, art.COPPER["e"])
    parts = "ancient_dust soul_sand_dust augment_smithing_template redstone_flux_coil vibrating_core".split()
    grid([[made[f"item/{name}"] for name in parts]], 690, 342)
    label("Existing metals, new shapes", 32, 740, art.COPPER["e"])
    grid(forms(OLD_METALS)[:4], 32, 766)
    label("Vanilla", 740, 740, art.COPPER["e"])
    grid([[vanilla(f"{m}_ingot") for m in ("iron", "gold", "copper", "netherite")], [vanilla("glowstone_dust"), vanilla("redstone")],
          [vanilla("iron_nugget"), vanilla("gold_nugget")]], 740, 766)
    label("Gears and nuggets of vanilla and Mekanism materials", 32, 1088, art.COPPER["e"])
    grid([[made[f"item/{m}_gear"] for m in GEARS] + [made[f"item/{m}_nugget"] for m in NUGGETS]], 32, 1114)
    label("True size and double, with vanilla and Mekanism ones last", 32, 1212, art.COPPER["e"])
    everything = METALS | OLD_METALS
    others = {
        "ingot": [vanilla(f"{m}_ingot") for m in ("iron", "gold", "copper", "netherite")]
        + mekanism("ingot", "bronze lead osmium refined_glowstone refined_obsidian steel tin uranium"),
        "dust": [vanilla(n) for n in ("glowstone_dust", "redstone", "gunpowder", "sugar")]
        + mekanism("dust", "bronze lead osmium gold refined_obsidian steel tin uranium"),
        "nugget": [vanilla("iron_nugget"), vanilla("gold_nugget"), made["item/copper_nugget"], made["item/netherite_nugget"]]
        + mekanism("nugget", "bronze lead osmium refined_glowstone refined_obsidian steel tin uranium"),
        "gear": [made[f"item/{m}_gear"] for m in GEARS],
    }
    for row, (shape, rest) in enumerate(others.items()):
        for column, sprite in enumerate([made.get(f"item/{m}_{shape}") for m in everything] + rest):
            if sprite:
                slot = art.grey_slot()
                slot.alpha_composite(sprite, (1, 1))
                gap = 12 * (column >= len(METALS)) + 12 * (column >= len(everything))
                image.alpha_composite(slot.resize((36, 36), Image.Resampling.NEAREST), (32 + 38 * column + gap, 1238 + 62 * row))
                image.alpha_composite(slot, (41 + 38 * column + gap, 1276 + 62 * row))
    image.convert("RGB").save(SHEET)


if __name__ == "__main__":
    made = textures()
    for name, image in made.items():
        path = TEXTURES / f"{name}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        image.save(path)
    point_models(made)
    check_models()
    sheet(made)
