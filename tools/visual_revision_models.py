"""Regenerate the revised industrial equipment JSON models."""
import json
from pathlib import Path

ASSETS = Path("src/main/resources/assets/mekenthalpy")
MODELS = ASSETS / "models"
FACES = ("down", "up", "north", "south", "west", "east")


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf8")


def cube(lo, hi, texture, omit=()):
    return {"from": lo, "to": hi, "faces": {side: {"texture": "#" + texture}
            for side in FACES if side not in omit}}


def model(name, textures, elements, render_type="minecraft:solid"):
    write(MODELS / f"block/{name}.json", {"parent": "minecraft:block/block",
          "render_type": render_type, "ambientocclusion": True,
          "textures": textures, "elements": elements})


def machine(name, parent, extra_textures=None):
    # Same project bodies and north-facing front as the established machines.
    front = f"mekenthalpy:block/machine/{name}"
    write(MODELS / f"block/{name}.json", {
        "parent": f"mekenthalpy:block/{parent}",
        "textures": {"front": front, **(extra_textures or {})}
    })
    write(MODELS / f"block/{name}_active.json", {
        "parent": f"mekenthalpy:block/{name}",
        "textures": {"front": front + "_active"}
    })


machine("autonomous_activator", "pulverizer_body")
machine("terrain_breaker", "pulverizer_body")
machine("creature_encapsulator", "pulverizer_body", {
    "up": "mekanism:block/osmium_compressor/top",
    "down": "mekanism:block/osmium_compressor/bottom",
    "south": "mekanism:block/osmium_compressor/back",
    "east": "mekanism:block/osmium_compressor/left",
    "west": "mekanism:block/osmium_compressor/right",
    "sides": "mekanism:block/osmium_compressor/right"
})

for entity in "blaze chicken cow creeper magma_cube pig sheep slime spider zombie".split():
    write(MODELS / f"item/captured_{entity}.json", {"parent":"minecraft:item/generated",
          "textures":{"layer0":"mekenthalpy:item/capture_capsule","layer1":f"mekenthalpy:item/capsule_mark/{entity}"}})

# The default liquid input of the automation machines is BACK (south on the
# north-facing model). Layer the same rear port into both block states and items.
rear = cube([5,5,15.5], [11,11,15.95], "metal", ("north",))
rear["faces"]["south"] = {"texture":"#socket","uv":[0,0,8,8]}
gasket = {"from":[5,5,15.97],"to":[11,11,15.97],"faces":{
          "south":{"texture":"#gasket","uv":[0,8,8,16]}}}
model("machine/rear_fluid_port", {"metal":"mekanism:block/enrichment_chamber/bottom",
      "socket":"mekanism:block/models/ports","gasket":"mekanism:block/models/ports_led","particle":"#metal"}, [rear,gasket], "minecraft:cutout")
for name in ("arcane_ensorcellator","fluid_fabricator"):
    for active in (False, True):
        front = name + ("_active" if active else "")
        body = {"parent":"mekenthalpy:block/fractionator_body","textures":{"front":"mekenthalpy:block/machine/"+front}}
        write(MODELS / f"block/{front}.json", {"parent":"mekenthalpy:block/fractionator_body","loader":"neoforge:composite",
              "textures":body["textures"], "children":{"chamber":body, "fluid_input":{"parent":"mekenthalpy:block/machine/rear_fluid_port"}}})
