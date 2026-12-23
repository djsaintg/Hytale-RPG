# Slums quarter: inspiration from vanilla worldgen (2026-12-20)

djsaintg asked for a small run-down "slums" neighbourhood in the capital, inspired by the game's own decrepit builds.
Surveyed from Assets.zip `Server/Prefabs` (prefab JSON = list of {x,y,z,name} blocks).

## Builds worth copying the feel of
| Prefab | Size (x,y,z) | Look |
|---|---|---|
| `Npc/Outlander/Houses/Tier0/Outlander_Houses_Tier0_*` | ~9x15x11 | lean-to shack: redwood-trunk frame, deadwood roof, hide-cloth patches, deadwood fence |
| `Npc/Outlander/Houses/Tier1/Outlander_Houses_Tier1_*` | ~11x12x16 | bigger shack: redwood planks + trunks, deadwood roof, stairs, crates, lumberjack platform |
| `Monuments/Encounter/City_Ruins/City/*_Houses_*` | ~14x36x14 | ruined townhouse: deadwood decorative/planks/half planks, ancient beds/shelves |
| `Monuments/Encounter/City_Ruins/Farm/*` | ~16x43x16 | burnt farmhouse: blackwood planks + roof, burnt trunks/branches, hide cloth hanging |
| `Monuments/Encounter/City_Ruins/Small|Large/*` | 88-132 wide | ruined street layout: deadwood fences, basalt/slate rubble, ruin lanterns |

## Palette (real block ids)
- Frames / walls: `Wood_Redwood_Trunk`, `Wood_Redwood_Planks(_Half)`, `Wood_Deadwood_Planks(_Half)`,
  `Wood_Deadwood_Decorative`, `Wood_Blackwood_Planks`, `Wood_Burnt_Trunk`
- Roofs: `Wood_Deadwood_Roof` (+ `_Flat`, `_Hollow`), `Wood_Blackwood_Roof(_Flat)`, patches of
  `Cloth_Roof_Hide_Flat` / `Cloth_Roof_Hide_Vertical`
- Fences / stairs: `Wood_Deadwood_Fence`, `Wood_Deadwood_Stairs`, `Wood_Redwood_Stairs`
- Clutter: `Rubble_Basalt(_Medium)`, `Rubble_Slate(_Medium)`, `Deco_Trash_Pile_Large`, `Deco_Rope`,
  `Furniture_Village_Crate`, `Furniture_Lumberjack_Bed`, `Furniture_Ancient_Bed`, `Furniture_Ancient_Shelf`,
  `Furniture_Human_Ruins_Lantern`, `Metal_Goblin_Iron_Bars`
- Lighting: dim, few lanterns (`Furniture_Human_Ruins_Lantern`), maybe a burning barrel/campfire.

## Two inspirations (djsaintg 2026-12-20)
1. **How Hytale itself builds old / falling-apart buildings** (the prefabs above): which materials, gaps, patches,
   rubble. Inspiration only: we never paste them.
2. **The feel of Stormwind's shabby quarter** (probably Old Town): cramped, run-down, seedier, still part of a
   grand city. Feel only, our own design, like the rest of the capital.

## Plan sketch
Cramped lots (5x5 to 9x9) packed along narrow crooked alleys (2 wide) in one corner inside the walls, shacks
leaning on each other and on the city wall, mixed heights, missing planks (gaps), patched hide roofs, rubble and
trash in the alleys, a few residents (beggar, urchin, shady trader). All our own builds in this style:
never pasted vanilla prefabs (djsaintg's rule).
