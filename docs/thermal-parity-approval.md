# Mekanism speed ladder: approved plan

Approved on 2026-12-22, and changed on 2026-12-23 after the first playtest: 3 amplifiers instead of 4 with Thermal's own numbers, factories share their speed evenly, and new parts work right away. Only speed gets the hard climb. Everything else stays normal Mekanism, with costlier energy and gas upgrades.

## 1. The design

| Upgrade | Slots | What it does |
|---|---|---|
| Integral component | 1 | Multiplies speed, energy storage and tank size |
| Flux Linkage Amplifier | 3 | Adds speed and changes the power per item |
| Mekanism's energy upgrade | up to 8 | Same item and numbers as now, costlier recipe |
| Mekanism's gas (chemical) upgrade | up to 8 | Same item and numbers as now, costlier recipe |
| Filter, muffling, anchor, stone generator | as now | Unchanged |

Mekanism's own speed upgrade is removed.

| Tier | Integral component | Flux Linkage Amplifier, each | Its power | Full set | Power per item, full set | Ticks for a 200-tick recipe |
|---|---|---|---:|---:|---:|---:|
| 1 | Hardened ×2 | Basic +100% | ×1.1 | ×8 | ×10.6 | 25 |
| 2 | Reinforced ×3 | Soul Infused +110% | ×1.0 | ×12.9 | ×12.9 | 15.5 |
| 3 | Resonant ×4 | Twinite +110% | ×0.9 | ×17.2 | ×12.5 | 11.6 |
| 4 | Dragonsteel ×5 | Shellite +110% | ×0.8 | ×21.5 | ×11.0 | 9.3 |
| 5 | Abyssal ×6 | Dragonsteel +110% | ×0.7 | ×25.8 | ×8.8 | 7.8 |
| 6 | Melodic ×8.5 | Abyssal +110% | ×0.6 | ×36.6 | ×7.9 | 5.5 |
| 7 | Stellar ×12 | Stellar +300% | ×1.5 | ×120 | ×405 | 1.7 |

These are Thermal's own amplifier numbers. Mekanism's max today is ×10, or 20 ticks.

**Rules**

- Speed = component × (1 + all amplifiers added together). Tiers mix freely, and every slot works without the others.
- Power per item = speed × the power factor of every amplifier × Mekanism's energy upgrade factor, which is ×0.1 with 8 energy upgrades.
- Gas per item = speed × Mekanism's gas upgrade factor, on the machines that take the gas upgrade: purification, injection and dissolution, plus their factories. Other machines never use extra chemical.
- A new speed applies right away. The item in progress keeps its finished share.

**What a full speed set costs**, for one machine or one factory lane (1 component and 3 amplifiers), from raw materials:

| Tier | Power | Hard-to-get materials |
|---|---:|---|
| 1 | 0.05 million RF | None |
| 2 | 0.77 million RF | 12 soul sand |
| 3 | 0.92 million RF | 12 soul sand, 6 blaze rod |
| 4 | 2.87 million RF | 19 glowstone, 12 soul sand, 12 shulker shell, 6 blaze rod, 1 dragon head |
| 5 | 5.93 million RF | 51 glowstone, 12 soul sand, 12 shulker shell, 8 echo shard, 6 blaze rod, 1 dragon head |
| 6 | 7.26 million RF | 63 glowstone, 14 shulker shell, 14 echo shard, 12 soul sand, 6 blaze rod, 1 dragon head |
| 7 | 7.76 million RF | 63 glowstone, 17 echo shard, 14 shulker shell, 12 soul sand, 10 netherite ingot, 6 blaze rod, 3 nether star, 1 dragon head |

## 2. Decisions

| Question | Decision |
|---|---|
| Echo shards | Can be grown: 1 echo shard plus 1,000 mB of liquid experience crystallizes into 2. The first one still has to be found |
| Enthalpy's Atomic and Antimatter components | Retired. Existing ones keep working and can be taken out, but can't be crafted |
| Enthalpy's Energy Efficiency augment | Retired, because it would stack with Mekanism's energy upgrade and make power too cheap. Existing ones do nothing and can be taken out |
| Enthalpy's Machine Speed augment | Becomes the Basic Flux Linkage Amplifier |
| Enthalpy's other 52 augments | Left alone, in their own slots on the same screen |
| The grower's speed | Left alone |
| Metals and parts | Match Thermal's energy and running time |
| Silver, nickel and cinnabar ore | Match Thermal's heights and vein sizes. Only new chunks change |
| Dust, nugget and block forms of the new metals | Added |
| Add-ons | Mekanism 10.7.20.86 with the official Generators, Tools and Additions. None of their blocks use the speed upgrade |

## 3. Every machine

| Machines | How speed works |
|---|---|
| Machines with a progress bar, including the Pressurized Reaction Chamber, crystallizer, oxidizer and dissolution chamber | The table above |
| All Mekanism and Enthalpy factories | The table above. The lanes share the total evenly |
| Chemical Infuser, Washer, Electrolytic Separator, Isotopic Centrifuge, Rotary Condensentrator, Pigment Mixer | Their own curve, because Mekanism already runs these at up to 256 operations per tick |
| Electric Pump, Fluidic Plenisher, Digital Miner, Formulaic Assemblicator | Shorter delay by the same factor, down to one action per tick |
| QIO Importer and Exporter | More items and item types per transfer |
| Dimensional Stabilizer | Nothing changes. It never took the speed upgrade |

**Chemical machines, operations per tick:**

| Mekanism's max today | Tier 1 | 2 | 3 | 4 | 5 | 6 | 7 |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 256 | 150 | 330 | 440 | 550 | 660 | 936 | 3,072 |

**The Electrolytic Separator always costs the normal power per operation**, as in Mekanism. Otherwise burning the hydrogen could make free power.

## 4. Factories, the screen and old upgrades

**Factories.** The component and each amplifier slot hold a stack up to the lane count (3, 5, 7 or 9). A stack of 4 in a 9-lane factory adds the speed of 4 lanes, spread evenly over all 9. Only a full stack gives every lane the full speed. Energy and gas upgrades cover the whole machine, as they do now. Power, water, gas and fertilizer are counted per lane. All 52 factory recipes stay as they are.

**One screen** holds the component, the amplifiers, Enthalpy's extra augments and Mekanism's own upgrades. It shows how many lanes each stack covers.

**Old speed upgrades** can no longer be crafted and are hidden. Installed ones go to your inventory the first time you open the machine, or drop at your feet if it's full. Energy and gas upgrades stay installed. An amplifier left in the former fourth slot has no effect and comes back the same way.

**Grower.** Runs on only power and water. Fertilizer is optional.

## 5. Where this differs from Thermal

| Thermal | Here |
|---|---|
| Four general augment slots, so four amplifiers fit | Three amplifier slots |
| Endergy's Melodic component skips the hard tiers | Built on the Abyssal component |
| Endergy's Efficiency Nullifier uses melodium plates | The last amplifier uses stellarium ingots and is built on the Abyssal one |
| Pristine component ×6 | Left out. It's as strong as Abyssal |
| Energy and catalyst augments | Mekanism's energy and gas upgrades, made with the Flux Efficiency and Catalytic Reclamation Chamber recipes |

Every other recipe is the same as Thermal's.

## 6. Materials

Everything traces back to vanilla or Mekanism materials, and all of it is obtainable in survival. No new machines or mob drops are needed.

**Add 21 items:** redstone servo, redstone flux coil, abyssal gear, abyssal ingot, ancient dust, smithing template, dragonsteel gear, dragonsteel ingot, shellite gear, shellite ingot, soul infused gear, soul infused ingot, soul sand dust, twinite gear, twinite ingot, melodium gear, melodium ingot, prismalium gear, prismalium ingot, stellarium ingot, vibrating core.

**Fix existing recipes to match Thermal:**

| Recipe | Enthalpy now | Thermal |
|---|---|---|
| Invar | 4,800 J | 12,000 J |
| Constantan, electrum | 4,800 J | 8,000 J |
| Hardened glass | 4,800 J | 12,000 J |
| Pressed gears | 2,000 to 2,400 J | 6,000 J |
| Plates | 1,600 J, and needs a forming mold | 6,000 J, no mold |
| Liquid glowstone from 1 dust (250 mB) | 80,000 J | 200,000 J |
| Liquid glowstone from 1 block (1,000 mB) | 320,000 J | 200,000 J |
| Gear die | A second, cheap recipe (iron plates and flint) | Invar plates and a diamond gear only |

**Ores:**

| Ore | Enthalpy now | Thermal |
|---|---|---|
| Silver | Y −56 to 44, size 6, 3 per chunk, most in the middle | Y −60 to 40, size 8, 4 per chunk, even spread |
| Nickel | Y −40 to 104, size 6, 3 per chunk, most in the middle | Y −40 to 120, size 8, 4 per chunk, even spread |
| Cinnabar | Y −36 to 43, size 5, 2 per chunk | Y −16 to 48, size 5, 1 per chunk |

**Ancient dust:** 1 dragon head pulverizes into 1, and 1 dust plus 1,000 mB of liquid glowstone crystallizes into 2. One dragon head is enough forever.

## 7. Risks

- **Factories that count their parts per lane are the biggest change.** Save data gets a new version that still reads the old one.
- **19 Mekanism machines had no Enthalpy support before.** Each one needs its own hook.
- **The numbers haven't been played.** Expect to adjust them after the in-game check. They live in the component and amplifier data files.

## Appendix A. Recipe and full cost of every upgrade

Power and raw materials are for one, with every part made from scratch. Machines and the gear die are not counted.

| Upgrade | Recipe | Total power | Raw materials |
|---|---|---:|---|
| Hardened component | 4 invar ingot, 2 glass, 2 redstone dust, 1 gold gear | 8,800 RF | 4 gold ingot, 2.667 iron ingot, 2 glass, 2 redstone dust, 1.333 raw nickel |
| Reinforced component | 4 electrum ingot, 2 nether quartz, 2 signalum gear, 1 Hardened component | 44,000 RF | 10 redstone dust, 6 gold ingot, 6 copper ingot, 4 raw silver, 2.667 iron ingot, 2 nether quartz, 2 glass, 1.333 raw nickel |
| Resonant component | 4 enderium ingot, 2 hardened glass, 2 lumium gear, 1 Reinforced component | 109,600 RF | 10 redstone dust, 6 lead ingot, 6 tin ingot, 6 raw silver, 6 gold ingot, 6 copper ingot, 4 ender pearl, 4 glowstone dust, 3 nether quartz, 2.667 iron ingot, 2 diamond dust, 2 glass, 1.333 raw nickel, 1 obsidian, 1 sand |
| Dragonsteel component | 4 ancient dust, 4 dragonsteel gear, 1 Resonant component | 1,981,600 RF | 19 glowstone, 18 lead ingot, 12 ender pearl, 10 redstone dust, 8 cinnabar, 6 diamond dust, 6 tin ingot, 6 raw silver, 6 gold ingot, 6 copper ingot, 4 glowstone dust, 3 nether quartz, 2.667 iron ingot, 2 glass, 1.333 raw nickel, 1 obsidian, 1 sand, 1 dragon head |
| Abyssal component | 4 ancient dust, 4 abyssal gear, 1 Dragonsteel component | 3,829,600 RF | 39 glowstone, 18 lead ingot, 12 ender pearl, 10 redstone dust, 8 netherite dust, 8 echo shard, 8 cinnabar, 6 diamond dust, 6 tin ingot, 6 raw silver, 6 gold ingot, 6 copper ingot, 4 glowstone dust, 3 nether quartz, 2.667 iron ingot, 2 glass, 1.333 raw nickel, 1 obsidian, 1 sand, 1 dragon head |
| Melodic component | 4 melodium ingot, 2 shulker shell, 2 prismalium gear, 1 Abyssal component | 3,994,400 RF | 39 glowstone, 18 lead ingot, 12 prismarine shard, 12 ender pearl, 10 gold ingot, 10 redstone dust, 9.333 raw nickel, 8 amethyst shard, 8 chorus fruit, 8 netherite dust, 8 echo shard, 8 cinnabar, 6 diamond dust, 6 tin ingot, 6 raw silver, 6 copper ingot, 4 prismarine crystals, 4 glowstone dust, 3 nether quartz, 2.667 iron ingot, 2 shulker shell, 2 glass, 1 obsidian, 1 sand, 1 dragon head |
| Stellar component | 4 stellarium ingot, 2 clay, 2 melodium gear, 1 Melodic component | 4,191,200 RF | 39 glowstone, 24 amethyst shard, 24 chorus fruit, 18 gold ingot, 18 lead ingot, 12 prismarine shard, 12 ender pearl, 10 redstone dust, 9.333 raw nickel, 8 netherite dust, 8 echo shard, 8 cinnabar, 6 diamond dust, 6 tin ingot, 6 raw silver, 6 copper ingot, 4 netherite ingot, 4 clay ball, 4 prismarine crystals, 4 glowstone dust, 3 nether quartz, 2.667 iron ingot, 2 clay, 2 shulker shell, 2 glass, 1 nether star, 1 obsidian, 1 sand, 1 dragon head |
| Basic Flux Linkage Amplifier | 2 lead gear, 2 electrum plate, 1 redstone flux coil | 12,800 RF | 8 lead ingot, 2 gold ingot, 2 redstone dust, 1 raw silver |
| Soul Infused Flux Linkage Amplifier | 1 smithing template, 1 Basic Flux Linkage Amplifier, 1 soul infused gear | 240,800 RF | 8 lead ingot, 4.667 iron ingot, 4 redstone dust, 4 soul sand, 3 gold ingot, 2 copper ingot, 1.333 raw nickel, 1 raw silver |
| Twinite Flux Linkage Amplifier | 1 smithing template, 1 Soul Infused Flux Linkage Amplifier, 1 twinite gear | 268,800 RF | 8 lead ingot, 7.333 iron ingot, 6 redstone dust, 4 gold ingot, 4 soul sand, 4 tin ingot, 2.667 raw nickel, 2 copper ingot, 2 blaze rod, 2 obsidian, 1 raw silver |
| Shellite Flux Linkage Amplifier | 1 smithing template, 1 Twinite Flux Linkage Amplifier, 1 shellite gear | 296,800 RF | 10 iron ingot, 10 lead ingot, 8 redstone dust, 6 raw nickel, 5 gold ingot, 4 soul sand, 4 tin ingot, 4 shulker shell, 2 copper ingot, 2 blaze rod, 2 obsidian, 1 raw silver |
| Dragonsteel Flux Linkage Amplifier | 1 smithing template, 1 Shellite Flux Linkage Amplifier, 1 dragonsteel gear | 660,800 RF | 13 lead ingot, 12.67 iron ingot, 10 redstone dust, 7.333 raw nickel, 6 gold ingot, 4 soul sand, 4 tin ingot, 4 shulker shell, 3 glowstone, 2 copper ingot, 2 blaze rod, 2 obsidian, 2 cinnabar, 2 ender pearl, 1 raw silver, 1 diamond dust, 1 dragon head |
| Abyssal Flux Linkage Amplifier | 1 smithing template, 1 Dragonsteel Flux Linkage Amplifier, 1 abyssal gear | 1,048,800 RF | 15.33 iron ingot, 13 lead ingot, 12 redstone dust, 8.667 raw nickel, 7 gold ingot, 7 glowstone, 4 soul sand, 4 tin ingot, 4 shulker shell, 2 copper ingot, 2 blaze rod, 2 obsidian, 2 cinnabar, 2 ender pearl, 2 netherite dust, 2 echo shard, 1 raw silver, 1 diamond dust, 1 dragon head |
| Stellar Flux Linkage Amplifier | 2 enderium gear, 2 stellarium ingot, 1 vibrating core, 1 Abyssal Flux Linkage Amplifier | 1,149,600 RF | 25 lead ingot, 15.33 iron ingot, 12 redstone dust, 10 ender pearl, 9 gold ingot, 8.667 raw nickel, 7 glowstone, 5 diamond dust, 4 soul sand, 4 tin ingot, 4 shulker shell, 3 echo shard, 2 netherite ingot, 2 clay ball, 2 copper ingot, 2 blaze rod, 2 obsidian, 2 cinnabar, 2 netherite dust, 1 raw silver, 1 dragon head, 0.5 nether star |
| Mekanism energy upgrade | 2 nickel gear, 2 lumium plate, 1 redstone flux coil | 15,600 RF | 8 raw nickel, 2 redstone dust, 1.5 tin ingot, 1 glowstone dust, 1 gold ingot, 0.5 raw silver |
| Mekanism gas upgrade | 2 constantan gear, 2 lead plate, 1 redstone servo | 22,400 RF | 4 copper ingot, 4 raw nickel, 2 lead ingot, 2 redstone dust, 1 iron ingot |

## Appendix B. Every ingredient and how it is made

All 53 ingredients on the ladder. "Exists" means the item is already in Enthalpy.

| Item | Enthalpy today | Every way to get it (Thermal) | Energy |
|---|---|---|---|
| Cinnabar | Matches | Mining: 1 Cinnabar Ore → 1.5 Cinnabar on average |  |
|  |  | Mining: 1 Deepslate Cinnabar Ore → 1.5 Cinnabar on average |  |
|  |  | Pulverizer: 1 cinnabar ores → 2.5 Cinnabar on average + 0.2 gravel on average | 4,000 RF |
|  |  | Induction smelter: 1 cinnabar ores → 1.5 Cinnabar on average + 0.15 rich slag on average | 3,200 RF |
|  |  | Furnace: 1 Cinnabar Ore → 1 Cinnabar |  |
|  |  | Crystallizer: 1 cinnabar dust, 500 mB Water → 1 Cinnabar | 5,000 RF |
| Cinnabar Ore | Exists; fix ore generation (section 6) | World generation | |
| Constantan Gear | Exists; fix press energy | Press: 4 constantan ingot, Gearworking Die (not used up) → 1 Constantan Gear | 2,400 RF |
|  |  | Crafting: 4 constantan ingot, 1 iron nugget → 1 Constantan Gear |  |
| Constantan Ingot | Exists; fix smelter energy | Induction smelter: 1 copper ingot (or dust), 1 nickel ingot (or dust) → 2 Constantan Ingot | 3,200 RF |
|  |  | Crafting: 1 copper ingot (or dust), 1 nickel ingot (or dust), 1 Fire Charge → 2 Constantan Ingot |  |
|  |  | Induction smelter: 1 constantan dust → 1 Constantan Ingot | 1,600 RF |
|  |  | Induction smelter: 1 constantan plate → 1 Constantan Ingot | 1,600 RF |
|  |  | Furnace: 1 Constantan Blend → 1 Constantan Ingot |  |
| Deepslate Cinnabar Ore | Exists; fix ore generation (section 6) | World generation | |
| Deepslate Nickel Ore | Exists; fix ore generation (section 6) | World generation | |
| Deepslate Silver Ore | Exists; fix ore generation (section 6) | World generation | |
| Diamond Gear | Matches | Crafting: 4 diamond, 1 iron nugget → 1 Diamond Gear |  |
| Electrum Ingot | Exists; fix smelter energy | Induction smelter: 1 gold ingot (or dust), 1 silver ingot (or dust) → 2 Electrum Ingot | 3,200 RF |
|  |  | Crafting: 1 gold ingot (or dust), 1 silver ingot (or dust), 1 Fire Charge → 2 Electrum Ingot |  |
|  |  | Induction smelter: 1 electrum dust → 1 Electrum Ingot | 1,600 RF |
|  |  | Induction smelter: 1 electrum plate → 1 Electrum Ingot | 1,600 RF |
|  |  | Furnace: 1 Electrum Blend → 1 Electrum Ingot |  |
| Electrum Plate | Exists; fix energy, drop the forming mold | Press: 1 electrum ingot → 1 Electrum Plate | 2,400 RF |
| Enderium Gear | Exists; fix press energy | Press: 4 enderium ingot, Gearworking Die (not used up) → 1 Enderium Gear | 2,400 RF |
|  |  | Crafting: 4 enderium ingot, 1 iron nugget → 1 Enderium Gear |  |
| Enderium Ingot | Matches | Induction smelter: 3 lead ingot (or dust), 1 diamond dust, 2 ender pearls → 2 Enderium Ingot | 16,000 RF |
|  |  | Crafting: 3 lead ingot (or dust), 1 diamond dust, 2 ender pearls, 1 Fire Charge → 2 Enderium Ingot |  |
|  |  | Induction smelter: 1 enderium dust → 1 Enderium Ingot | 1,600 RF |
|  |  | Induction smelter: 1 enderium plate → 1 Enderium Ingot | 1,600 RF |
|  |  | Furnace: 1 Enderium Blend → 1 Enderium Ingot |  |
| Energized Glowstone | Exists; fix energy (now 32,000 RF per dust, 128,000 RF per block) | Crucible: 1 Glowstone → 1,000 mB | 80,000 RF |
|  |  | Crucible: 1 glowstone dust → 250 mB | 80,000 RF |
| Gold Gear | Exists; fix press energy | Press: 4 gold ingot, Gearworking Die (not used up) → 1 Gold Gear | 2,400 RF |
|  |  | Crafting: 4 gold ingot, 1 iron nugget → 1 Gold Gear |  |
| Invar Ingot | Exists; fix smelter energy | Induction smelter: 2 iron ingot (or dust), 1 nickel ingot (or dust) → 3 Invar Ingot | 4,800 RF |
|  |  | Crafting: 2 iron ingot (or dust), 1 nickel ingot (or dust), 1 Fire Charge → 3 Invar Ingot |  |
|  |  | Induction smelter: 1 invar dust → 1 Invar Ingot | 1,600 RF |
|  |  | Induction smelter: 1 invar plate → 1 Invar Ingot | 1,600 RF |
|  |  | Furnace: 1 Invar Blend → 1 Invar Ingot |  |
| Invar Plate | Exists; fix energy, drop the forming mold | Press: 1 invar ingot → 1 Invar Plate | 2,400 RF |
| Lead Gear | Exists; fix press energy | Press: 4 lead ingot, Gearworking Die (not used up) → 1 Lead Gear | 2,400 RF |
|  |  | Crafting: 4 lead ingot, 1 iron nugget → 1 Lead Gear |  |
| Lead Plate | Exists; fix energy, drop the forming mold | Press: 1 lead ingot → 1 Lead Plate | 2,400 RF |
| Lumium Gear | Exists; fix press energy | Press: 4 lumium ingot, Gearworking Die (not used up) → 1 Lumium Gear | 2,400 RF |
|  |  | Crafting: 4 lumium ingot, 1 iron nugget → 1 Lumium Gear |  |
| Lumium Ingot | Matches | Induction smelter: 3 tin ingot (or dust), 1 silver ingot (or dust), 2 glowstone dust → 4 Lumium Ingot | 12,000 RF |
|  |  | Crafting: 3 tin ingot (or dust), 1 silver ingot (or dust), 2 glowstone dust, 1 Fire Charge → 4 Lumium Ingot |  |
|  |  | Induction smelter: 1 lumium dust → 1 Lumium Ingot | 1,600 RF |
|  |  | Induction smelter: 1 lumium plate → 1 Lumium Ingot | 1,600 RF |
|  |  | Furnace: 1 Lumium Blend → 1 Lumium Ingot |  |
| Lumium Plate | Exists; fix energy, drop the forming mold | Press: 1 lumium ingot → 1 Lumium Plate | 2,400 RF |
| Nickel Gear | Exists; fix press energy | Press: 4 nickel ingot, Gearworking Die (not used up) → 1 Nickel Gear | 2,400 RF |
|  |  | Crafting: 4 nickel ingot, 1 iron nugget → 1 Nickel Gear |  |
| Nickel Ingot | Matches | Furnace: 1 Raw Nickel → 1 Nickel Ingot |  |
|  |  | Induction smelter: 1 nickel ores → 1 Nickel Ingot + 0.2 Copper Ingot on average + 0.2 rich slag on average | 3,200 RF |
|  |  | Induction smelter: 1 nickel raw → 1.5 Nickel Ingot on average + 1 Copper Nugget | 3,200 RF |
|  |  | Furnace: 1 Deepslate Nickel Ore → 1 Nickel Ingot |  |
|  |  | Furnace: 1 Nickel Ore → 1 Nickel Ingot |  |
|  |  | Induction smelter: 1 nickel dust → 1 Nickel Ingot | 1,600 RF |
|  |  | Induction smelter: 1 nickel plate → 1 Nickel Ingot | 1,600 RF |
|  |  | Furnace: 1 Nickel Dust → 1 Nickel Ingot |  |
| Nickel Ore | Exists; fix ore generation (section 6) | World generation | |
| Hardened Glass | Exists; fix smelter energy | Induction smelter: 1 obsidian, 1 quartz (or dust), 1 sand → 2 Hardened Glass | 4,800 RF |
|  |  | Crafting: 1 obsidian, 1 quartz dust, 1 sand, 1 Fire Charge → 2 Hardened Glass |  |
| Gearworking Die | Matches; remove the cheap iron + flint recipe | Crafting: 4 invar plate, 1 diamond gear → 1 Gearworking Die |  |
| Raw Nickel | Matches | Mining: 1 Nickel Ore → 1 Raw Nickel |  |
|  |  | Mining: 1 Deepslate Nickel Ore → 1 Raw Nickel |  |
| Raw Silver | Matches | Mining: 1 Silver Ore → 1 Raw Silver |  |
|  |  | Mining: 1 Deepslate Silver Ore → 1 Raw Silver |  |
| Redstone Servo | **Add** | Crafting: 2 redstone, 1 iron ingot → 1 Redstone Servo |  |
| Redstone Flux Coil | **Add** | Crafting: 2 redstone, 1 gold ingot → 1 Redstone Flux Coil |  |
| Signalum Gear | Exists; fix press energy | Press: 4 signalum ingot, Gearworking Die (not used up) → 1 Signalum Gear | 2,400 RF |
|  |  | Crafting: 4 signalum ingot, 1 iron nugget → 1 Signalum Gear |  |
| Signalum Ingot | Matches | Induction smelter: 3 copper ingot (or dust), 1 silver ingot (or dust), 4 redstone → 4 Signalum Ingot | 12,000 RF |
|  |  | Crafting: 3 copper ingot (or dust), 1 silver ingot (or dust), 4 redstone, 1 Fire Charge → 4 Signalum Ingot |  |
|  |  | Induction smelter: 1 signalum dust → 1 Signalum Ingot | 1,600 RF |
|  |  | Induction smelter: 1 signalum plate → 1 Signalum Ingot | 1,600 RF |
|  |  | Furnace: 1 Signalum Blend → 1 Signalum Ingot |  |
| Silver Ingot | Matches | Furnace: 1 Raw Silver → 1 Silver Ingot |  |
|  |  | Induction smelter: 1 silver raw → 1.5 Silver Ingot on average + 1 Lead Nugget | 3,200 RF |
|  |  | Induction smelter: 1 silver ores → 1 Silver Ingot + 0.2 Lead Ingot on average + 0.2 rich slag on average | 3,200 RF |
|  |  | Furnace: 1 Deepslate Silver Ore → 1 Silver Ingot |  |
|  |  | Furnace: 1 Silver Ore → 1 Silver Ingot |  |
|  |  | Induction smelter: 1 silver dust → 1 Silver Ingot | 1,600 RF |
|  |  | Induction smelter: 1 silver plate → 1 Silver Ingot | 1,600 RF |
|  |  | Furnace: 1 Silver Dust → 1 Silver Ingot |  |
| Silver Ore | Exists; fix ore generation (section 6) | World generation | |
| Abyssal Gear | **Add** | Press: 4 abyssal ingot, Gearworking Die (not used up) → 1 Abyssal Gear | 4,000 RF |
|  |  | Crafting: 4 abyssal ingot, 1 iron nugget → 1 Abyssal Gear |  |
| Abyssal Ingot | **Add** | Induction smelter: 2 Ancient Dust, 1 netherite dust, 1 Echo Shard → 2 Abyssal Ingot | 4,000 RF |
|  |  | Induction smelter: 1 abyssal dust → 1 Abyssal Ingot | 4,000 RF |
|  |  | Furnace: 1 Abyssal Dust → 1 Abyssal Ingot |  |
| Ancient Dust | **Add** | Pulverizer: 1 Dragon Head → 1 Ancient Dust | 50,000 RF |
|  |  | Crystallizer: 1 Ancient Dust, 1,000 mB liquid glowstone → 2 Ancient Dust | 10,000 RF |
| Augment Smithing Template | **Add** | Crafting: 4 invar plate, 1 Redstone Flux Coil → 1 Augment Smithing Template |  |
| Dragonsteel Gear | **Add** | Press: 4 dragonsteel ingot, Gearworking Die (not used up) → 1 Dragonsteel Gear | 4,000 RF |
|  |  | Crafting: 4 dragonsteel ingot, 1 iron nugget → 1 Dragonsteel Gear |  |
| Dragonsteel Ingot | **Add** | Induction smelter: 2 Ancient Dust, 1 cinnabar, 1 enderium ingot → 2 Dragonsteel Ingot | 4,000 RF |
|  |  | Induction smelter: 1 dragonsteel dust → 1 Dragonsteel Ingot | 4,000 RF |
|  |  | Furnace: 1 Dragonsteel Dust → 1 Dragonsteel Ingot |  |
| Shellite Gear | **Add** | Press: 4 shellite ingot, Gearworking Die (not used up) → 1 Shellite Gear | 4,000 RF |
|  |  | Crafting: 4 shellite ingot, 1 iron nugget → 1 Shellite Gear |  |
| Shellite Ingot | **Add** | Induction smelter: 2 Shulker Shell, 1 lead ingot, 1 nickel ingot → 2 Shellite Ingot | 4,000 RF |
|  |  | Induction smelter: 1 shellite dust → 1 Shellite Ingot | 4,000 RF |
|  |  | Furnace: 1 Shellite Dust → 1 Shellite Ingot |  |
| Soul Infused Gear | **Add** | Press: 4 soul infused ingot, Gearworking Die (not used up) → 1 Soul Infused Gear | 4,000 RF |
|  |  | Crafting: 4 soul infused ingot, 1 iron nugget → 1 Soul Infused Gear |  |
| Soul Infused Ingot | **Add** | Induction smelter: 2 soul sand dust, 1 iron ingot, 1 copper ingot → 2 Soul Infused Ingot | 4,000 RF |
|  |  | Induction smelter: 1 soul infused dust → 1 Soul Infused Ingot | 4,000 RF |
|  |  | Furnace: 1 Soul Infused Dust → 1 Soul Infused Ingot |  |
| Soul Sand Dust | **Add** | Pulverizer: 1 soul sand or soul soil → 1 Soul Sand Dust | 50,000 RF |
| Twinite Gear | **Add** | Press: 4 twinite ingot, Gearworking Die (not used up) → 1 Twinite Gear | 4,000 RF |
|  |  | Crafting: 4 twinite ingot, 1 iron nugget → 1 Twinite Gear |  |
| Twinite Ingot | **Add** | Induction smelter: 2 tin ingot, 1 blaze rod, 1 obsidian → 2 Twinite Ingot | 4,000 RF |
|  |  | Induction smelter: 1 twinite dust → 1 Twinite Ingot | 4,000 RF |
|  |  | Furnace: 1 Twinite Dust → 1 Twinite Ingot |  |
| Melodium Gear | **Add** | Press: 4 melodium ingot, Gearworking Die (not used up) → 1 Melodium Gear | 2,400 RF |
|  |  | Crafting: 4 melodium ingot, 1 iron nugget → 1 Melodium Gear |  |
| Melodium Ingot | **Add** | Induction smelter: 4 amethyst shard, 4 Chorus Fruit, 2 gold ingot (or dust) → 2 Melodium Ingot | 32,000 RF |
|  |  | Furnace: 1 melodium dust → 1 Melodium Ingot |  |
| Prismalium Gear | **Add** | Press: 4 prismalium ingot, Gearworking Die (not used up) → 1 Prismalium Gear | 2,400 RF |
|  |  | Crafting: 4 prismalium ingot, 1 iron nugget → 1 Prismalium Gear |  |
| Prismalium Ingot | **Add** | Induction smelter: 1 prismarine crystals, 3 prismarine shard, 2 nickel ingot (or dust) → 2 Prismalium Ingot | 24,000 RF |
|  |  | Furnace: 1 prismalium dust → 1 Prismalium Ingot |  |
| Stellarium Ingot | **Add** | Induction smelter: 4 netherite ingot (or dust), 1 nether star, 4 Clay Ball → 4 Stellarium Ingot | 64,000 RF |
|  |  | Furnace: 1 stellarium dust → 1 Stellarium Ingot |  |
| Vibrating Core | **Add** | Crafting: 2 gold ingot, 1 Echo Shard → 1 Vibrating Core |  |

### Dust forms of the new metals (D7)

Nine nuggets make an ingot and nine ingots make a block, both ways.

| Form | Recipe | Energy |
|---|---|---|
| Soul Infused Dust | Crafting: 2 soul sand dust, 1 iron dust, 1 copper dust → 2 Soul Infused Dust |  |
| Soul Infused Dust | Pulverizer: 1 soul infused ingot → 1 Soul Infused Dust | 5,000 RF |
| Twinite Dust | Crafting: 2 tin dust, 1 Blaze Powder, 1 obsidian dust → 2 Twinite Dust |  |
| Twinite Dust | Pulverizer: 1 twinite ingot → 1 Twinite Dust | 5,000 RF |
| Shellite Dust | Crafting: 2 Shulker Shell, 1 lead dust, 1 nickel dust → 2 Shellite Dust |  |
| Shellite Dust | Pulverizer: 1 shellite ingot → 1 Shellite Dust | 5,000 RF |
| Dragonsteel Dust | Crafting: 2 Ancient Dust, 1 cinnabar dust, 1 enderium dust → 2 Dragonsteel Dust |  |
| Dragonsteel Dust | Pulverizer: 1 dragonsteel ingot → 1 Dragonsteel Dust | 5,000 RF |
| Abyssal Dust | Crafting: 2 Ancient Dust, 1 netherite dust, 1 Echo Shard → 2 Abyssal Dust |  |
| Abyssal Dust | Pulverizer: 1 abyssal ingot → 1 Abyssal Dust | 5,000 RF |
| Prismalium Dust | Pulverizer: 1 prismalium ingot → 1 Prismalium Dust | 2,000 RF |
| Melodium Dust | Pulverizer: 1 melodium ingot → 1 Melodium Dust | 2,000 RF |
| Stellarium Dust | Pulverizer: 1 stellarium ingot → 1 Stellarium Dust | 2,000 RF |
