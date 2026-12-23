# World generation research: placing Fairford "like vanilla" (Hytale 0.8.3)

_Research 2026-12-17. Sources: `Assets.zip` (latest = 0.8.3), 0.8.2 server sources in `reference/src`, the 0.8.3
`HytaleServer.jar` (checked with `javap`), `reference/llms-full.txt`, and the current save `Saves/HyTale RPG/`
(read only). Scratch copies of the assets were in `/tmp/wgresearch`._

## TL;DR

- **djsaintg's worlds do not use the node-based `HytaleGenerator`.** `universe/worlds/default/config.json` says
  `"WorldGen": {"Type": "HytaleAssets", "Config": "Default"}`. That's the older zone/biome generator
  (`Server/WorldGen/**`, code in `builtin/worldgen`). `HytaleAssets` is the default provider
  (`WorldGenPlugin.registerWorldGenProviders`, `Priority.DEFAULT.before(1)`). `Server/HytaleGenerator/**` (Positions,
  Assignments, Density...) only applies to worlds whose config says `"Type": "HytaleGenerator"`, plus some instances.
- **The "spawn temple" is `Server/Prefabs/Spawn/Room/Spawn_Room_001.prefab.json`, not the Start Camp.** It's a quartzite
  brick and stone room with Emerald temple doors, statues and braziers. The player spawns inside it.
  `Monuments/Unique/Start_Camp/*` is a 10x7x11 campfire site that **no asset JSON in either generator references**.
- A mod asset pack **can** add to or override worldgen assets and prefabs (later packs override the base pack). This
  only affects chunks that haven't been generated yet, so in practice it means **new worlds**.
- The best "vanilla" hook: vanilla's spawn room already spawns child prefabs (`Spawn.Layouts.*`, `Spawn.Pathways.*`)
  through `Prefab_Spawner_Block`s. Overriding the 4 tiny Layout prefabs to add Fairford spawners puts the town beside
  the temple at a fixed offset. Each building gets its own ground height, generated together with the terrain.

---

## 1. How spawn and the spawn structure are made (HytaleAssets generator)

**Spawn zone.** `Server/WorldGen/ClimateMasks/Continents.json` → `UniqueZones`:
- `Zone1_Spawn`: colour `#ff0000`, `Radius 35`, searched within `Distance 3000` of (0,0) for a climate match
  (continent ~0, temperature 0.5, intensity 0.1). **Spawn is not at 0,0.** It's wherever the search lands.
- `Zone1_Temple` (parent Zone1_Spawn): `MinDistance 250`, `Distance 400`. This holds the Forgotten Temple portal
  (`Monuments.Unique.Temple.Portal.Grasslands_Spawn.*`, about 1.6 MB of blocks), 250 to 400 blocks from spawn. It's
  the other thing djsaintg might call a "temple". Worth confirming in game.
- Zone file `Server/WorldGen/Zones/Zone1/Zone1_Spawn.json`. Biome `Biomes/Zone1_Spawn/Tile_Plains_Spawn.json`:
  gentle plains (`TerrainHeightThreshold` 104 to 125, water up to y=114, plus a river variant
  `Custom_River_Plains_Spawn`). Its only scatter is bushes and small rocks
  (`PrefabPatterns/Zone1_Spawn/Plains_Spawn/*`), **no trees**. That's open, buildable land around spawn.
- I couldn't work out how big `Radius 35` is in blocks (climate-space units plus a fade). Measure it in game
  (`/locate zone`).

**Spawn structure.** `Server/WorldGen/UniquePrefabs/Zone1_Spawn/Spawn_Room.json` (asset key `Spawn_Room`):
`Prefab "Spawn.Room.*"`, `Mask Replace_All_For_Quartzite_Rocks`, `Rotations [ROTATION_270]`, `IsSpawn true`,
`SpawnOffset (0,3,16)`, `ExclusionRadius 300`, `BorderExclusion 30`, `MaxDistance 30`.
- Code: `ChunkGenerator.generateUniquePrefabs(seed)` → `UniquePrefabContainer.generate(seed, position, gen)` →
  `UniquePrefabGenerator.generate`. **In a unique zone `position != null`, so `forceUniqueZonePlacement` is used.**
  The prefab goes at the zone centre (de-warped) at `chunkGenerator.getHeight(x,z)`. Anchor, MaxDistance and
  BiomeMask only matter for non-unique zones (`tryPlacement`: random point within MaxDistance, then exclusion, biome,
  border, height and parent-block checks, up to `MaxAttempts`, default 5000).
- Spawn point: `ChunkGenerator.getSpawnPoints(seed)` takes every entry with `isSpawnLocation()`, rotates
  `SpawnOffset` by the entry rotation, and adds the position + 0.5.
- Pasting: `PrefabPopulator.generateUniquePrefabs` → `PrefabPasteUtil.generate` runs per chunk while the chunk is
  generated. Unique prefabs paste **after** the normal scatter (`generatePrefabs`), so they overwrite bushes and rocks.
- **No terrain blending or flattening in this generator.** The prefab carries its own terrain: Spawn_Room_001 is
  8,590 blocks, 5,346 of them `Rock_Stone` plus grass and dirt, an artificial mound. Its `Empty` blocks carve the
  inside. The only "adaptation" options are `FitHeightmap` (each column is shifted by the terrain-height difference,
  which warps buildings), `Submerge`, `OnWater` and the replace mask.
- Size: Spawn_Room_001 spans x -12..12, y -8..18, z -6..23 relative to its anchor (anchor 0,8,-9). That's
  **25 x 27 x 30**, about 8 blocks sunk below ground.
- Children: it holds two `Prefab_Spawner_Block`s with `components.Components.PrefabSpawner`:
  - `Spawn.Pathways.*` (FitHeightmap true): a 5x9 dirt and gravel path out of the door.
  - `Spawn.Layouts.*` (FitHeightmap true): 4 layouts, each just 5 to 16 more spawner blocks for oak/birch trees and
    rocks, out to about 40 blocks away. **This is how vanilla dresses the area around the temple.**
  - The door and exit side is prefab −Z (spawners at relative z −6/−4). The whole thing is rotated 270° in the world.
- The room also contains an entity `SpawnSuppression: Spawn_Camp` (NPC_Spawn_Marker model, hidden from players), so
  hostile mobs don't spawn near the temple.

**Start Camp.** `Monuments/Unique/Start_Camp/Unique_Start_Camp_SpawnCamp_001..006` (about 10x7x11, anchors around
(0,2,0), 500 to 600 blocks) plus `Start_Den`, `Start_Mine`. No reference found in `Server/WorldGen`,
`Server/HytaleGenerator` or the 0.8.2 Java sources. (I couldn't grep the compressed 0.8.3 classes for strings.) It
looks like an unused or future asset. **HANDOFF's assumption that the Start Camp is the spawn structure is wrong for
these worlds.**

**The new generator, for completeness.** `HytaleGenerator/Positions/Spawns_Default.json` makes a 40-block grid
inside ±500 (exported `Spawns-Default`). Region WorldStructures use it as `SpawnPositions`.
`Density/Maps/Map_Default_Spawn.json` (`Biome-Map-Spawn`) shapes the biome map around those positions
(PositionsCellNoise). No spawn structure prefab is assigned there either.

## 2. How other prefabs get placed (HytaleAssets)

- **Scatter / POIs:** `Server/WorldGen/PrefabPatterns/**`. Each file has a `GridGenerator` (seed, scale, density,
  jitter), `HeightThreshold`, `Mask`, `MaxSize`, `ExclusionRadius`, optional `BaseChecks`, and a `Biomes[]`
  membership list (biome → prefab path with wildcards like `Monuments.Encounter.Zone1.Tier1.Outpost.*`).
  Code: `PrefabPopulator.collectPrefab`.
- **Spacing:**
  - Pattern vs unique: `isWithinUniquePrefabExclusionRange` uses the pattern's own `ExclusionRadius`, and only if its
    category priority is lower.
  - Unique vs unique: `ExclusionRadius` in `tryPlacement`.
  - Overlapping candidates: `invalidatePrefabs` drops the lower-priority one (AABB test).
  - Spawn's `ExclusionRadius 300` keeps other **unique** prefabs 300 blocks away. It does not stop bushes or rocks.
- **Terrain checks:** `isBaseValid` samples the terrain height at 4 points in a plus shape and rejects the spot if
  any is lower than the prefab's base minus `HeightTolerance`. That's a slope/cliff test, not flattening.
- **Rotation:** a `Rotations` list (random pick), or `PrefabRotation` from the pattern. Child spawner rotations add
  to the parent's.
- **Prefab lookup:** `WorldGenPrefabLoader` resolves dotted keys (`A.B.*` = folder `Server/Prefabs/A/B/`) across
  **all asset packs** (`AssetFileSystem.selectAssetPacks`: user packs from highest priority down, base pack last).
  The same relative path in a mod **overrides** vanilla.
- **Child prefabs:** `PrefabPasteUtil.generateChild`, recursion depth 10. If the **parent** has FitHeightmap, the
  child's origin moves to the terrain height at the child's own x,z. The child's own `FitHeightmap` decides whether
  its columns then follow the terrain. Chunk bounds include children recursively (`WorldGenPrefabSupplier.getBounds`),
  so big child prefabs aren't cut off at chunk edges. (Y bounds aren't tracked, but that's harmless.)
- New generator (`HytaleGenerator`): Positions → Assignments → Props, e.g.
  `Assignments/Zone1_Drifting_Plains/Trork/...Watchtower.json` uses a `Locator` (PlacementCap) with a `RandomRotator`
  around a `Prefab` prop (`WeightedPrefabPaths`) and a `Linear` Y `Scanner` + `Pattern` to find ground. That's
  powerful, but it doesn't apply to our worlds unless the world config is switched.

## 3. Can our asset pack hook into generation?

**Yes.** Our manifest already has `"IncludesAssetPack": true`, and `src/main/resources/Server/...` ships as a pack.
- WorldGen assets are `HytaleAssetStore`s registered in `WorldGenPlugin`: `WorldGen/UniquePrefabs`,
  `PrefabPatterns`, `Zones`, `Biomes`, `BlockMasks`, `Worlds`... They're keyed by file name. A new file **adds** an
  asset. The same key **replaces** the vanilla one, as the official docs say ("Assets that exist inside of Asset
  Packs override the asset from the base game", `llms-full.txt` ~94551).
- Memberships are declared from the child side (a UniquePrefab names its `Zones`, a PrefabPattern names its
  `Biomes`), so additions don't need vanilla files edited.
- Reload: `registerAssetGeneratorReload(...)` rebuilds the generator when these assets change. **Chunks already
  generated are never regenerated**, so the effect is "new worlds", or far-away land not explored yet.
- **Gotcha for a 2nd unique prefab in `Zone1_Spawn`:** every generator in a unique zone is force-placed at the
  **same** zone centre. A new `UniquePrefabs/...json` with `Zone: Zone1_Spawn` would land on top of the temple.
  The only workaround is a prefab whose anchor sits far outside its blocks. Use child spawners instead (see 5A).
- The world-config side needs nothing (`HytaleAssets`/`Default` stays). `mods/Hytale_HytaleGenerator/biome_editor.json`
  in the save is only the biome-editor viewport config, not a worldgen pack choice. Mods are enabled per world in
  the save's `config.json` `"Mods"`.
- Third-party examples: none locally. EndlessLeveling, MMOSkillTree and ZiggfreedCommon ship no `Server/WorldGen`,
  `HytaleGenerator` or `Prefabs`. I didn't search online (no network).

## 4. The prefab format and the runtime API

`*.prefab.json` (vanilla files are `version 8`, `blockIdVersion 11`):
```json
{ "version": 8, "blockIdVersion": 11, "anchorX": 0, "anchorY": 8, "anchorZ": -9,
  "blocks":  [ {"x":-12,"y":0,"z":-3,"name":"Rock_Stone"},
               {"x":-6,"y":14,"z":-10,"name":"Rock_Stone_Stalactite_Large","rotation":8,"filler":31744},
               {"x":0,"y":11,"z":-13,"name":"Prefab_Spawner_Block","components":{"Components":{"PrefabSpawner":
                 {"PrefabPath":"Spawn.Layouts.*","FitHeightmap":true,"InheritSeed":false,"InheritHeightCondition":false}}}} ],
  "fluids":  [ {"x":..,"y":..,"z":..,"name":"Water_Source","level":..} ],
  "entities":[ {"Components":{"Transform":{...},"SpawnSuppression":{"SpawnSuppression":"Spawn_Camp"},"Model":{...},...}} ] }
```
- Coordinates are file coordinates. The loader subtracts the anchor (`BsonPrefabBufferDeserializer`, "bake in the
  anchor offset").
- `"Empty"` entries carve air. Omitted cells leave the world as it is.
- Optional keys: `rotation` (int, default 0), `filler` (int, for the extra cells of multi-block blocks), `support`,
  `components` (block entity state, e.g. doors, chests, PrefabSpawner).
- Block-state names keep their state form, e.g. `*Furniture_Temple_Emerald_Door_..._CloseDoorIn`.
- Rotation ints look like the same rotation index our `BlockOperations.setBlock` calls use (I didn't fully confirm
  this against `RotationTuple`).
- **Filler is a risk for exporting TownPlan directly.** Vanilla files list filler cells explicitly. I didn't confirm
  whether omitted filler cells get created on paste. Safer: build the town once, then save it with the builder tools.
- Entities: any entity components. Vanilla uses this for the SpawnSuppression marker. Worldgen pastes them via
  `execution.getEntityChunk().addEntities`.

Runtime API (signatures confirmed in the 0.8.3 jar with `javap`):
- Load: `PrefabBufferUtil.getCached(Path)` / `loadBuffer(Path)`. Find the path with
  `PrefabStore.get().findAssetPrefabPath(key)` or `getAssetPrefabFromAnyPack(key)` (a `BlockSelection`).
- Paste: `PrefabUtil.paste(IPrefabBuffer, World, Vector3i, Rotation, Random, int pasteFlags, int setBlockSettings,
  ComponentAccessor<EntityStore>)`. Flags in `PrefabUtil.Flags` (FORCE, TECHNICAL, NO_ENTITIES, ANCHOR_BLOCK). Fires
  `PrefabPasteEvent` / `PrefabPlaceEntityEvent`. Also `canPlacePrefab`, `prefabMatchesAtPosition`, `remove`, and
  `loadPasteRegionAsync` to preload the chunks.
- Save: `PrefabStore.savePrefabToPack(pack, key, BlockSelection, overwrite)`; build a selection with
  `BlockSelection.addBlockAtLocalPos(x,y,z,blockId,rotation,filler,support[,holder])`, `addFluidAtLocalPos`,
  `addEntityHolderRaw`. Or write the JSON yourself from `core` (TownPlan is plain Java, so a Gradle task can do it).
- Compared with our block-by-block writing: paste works per section with a cached accessor and handles block
  entities and entities. It does **not** do worldgen's FitHeightmap or child spawners (I think spawners just paste as
  blocks at runtime; unconfirmed), so per-site heights stay our job.
- **Finding the temple exactly at runtime:** `world.getChunkStore().getGenerator()` instanceof
  `builtin.worldgen.chunk.ChunkGenerator` → `getUniquePrefabs((int) world.getWorldConfig().getSeed())` → the entry
  with `isSpawnLocation()` gives `getPosition()`, `getRotation()`, and `getLow/HighBoundX/Y/Z()` (footprint including
  children). `ChunkGenerator.getHeight(seed,x,z)` gives the generator's terrain height anywhere. (`LocatePrefabCommand`
  uses the same call. In game: `/locate prefab`.)

## 5. Recommendation

### A. Generated with the world: Fairford as child prefabs of the spawn temple's layout (most vanilla)
- Ship `Server/Prefabs/HytaleRPG/Fairford/<Site>/*.prefab.json`: one prefab per site (inn, barracks compound,
  market square, guild, houses, watchtower, gate), each with a foundation skirt (stone/dirt about 6 deep) and an
  `Empty` volume above the floor. That's the same trick as Spawn_Room_001's mound. Roads and paths are separate small
  prefabs with `FitHeightmap: true`, like `Spawn_Zone1_Pathway_*`.
- Override the 4 vanilla `Server/Prefabs/Spawn/Layouts/Layout_*.prefab.json` (2 to 9 KB each, copied as-is) and add
  our `Prefab_Spawner_Block`s with `FitHeightmap: false` at fixed offsets. The layout itself is FitHeightmap, so each
  site lands at the terrain height of its own origin. Trees and rocks from the layout stay. Leave a ~10-block gap
  past the room's bounds.
- Plugin: on world start, read the spawn entry (section 4). If Fairford's marker block (e.g. a unique block at the
  square) exists at `pos + rot(offset)`, set `anchor.json` from it. Compute `siteY` with `getHeight` or by scanning
  each site's floor. NPCs and quests stay dynamic: `Spawner` keeps spawning townsfolk at `Content.places`, which
  `Anchor.applySiteHeights` re-bases. Optionally embed a SpawnSuppression entity in the square prefab instead of
  placing our own suppressor.
- Effort: medium-high. You need to export the TownPlan into site prefabs (easiest: build in a flat test world with
  the existing builder, then `/prefab save` each site; or a Gradle exporter), override the Layouts, and add detection
  code.
- Risks:
  - New worlds only. Existing worlds still need the runtime builder as a fallback.
  - The offset is fixed per seed, so a river or the zone edge can cut through the town (Plains_Spawn has a river
    variant; keep the town close, within 60 to 120 blocks).
  - Overriding vanilla Layout files can break when Hypixel changes them.
  - Content updates (new stalls etc.) to an existing generated town still need runtime patches.
  - The fixed `ROTATION_270` of the room applies to our children too: design the prefabs with that in mind.
  - Unconfirmed: priority/overwrite order between bushes or rocks and our children at the same cells, and whether a
    ~240-block-wide child set causes any chunk-extent limits (bounds look recursive, so probably fine).

### B. Runtime paste of site prefabs, next to the temple using the generator's data (best value now)
- Keep the first-join build, but:
  - Get the temple's exact AABB from `getUniquePrefabs` and choose sites outside it plus a gap, door side first.
    This replaces HANDOFF's idea of scanning for non-natural blocks.
  - Use `ChunkGenerator.getHeight` for pristine ground (no trees, no player edits).
  - Paste site prefabs with `PrefabUtil.paste` instead of ~70k `setBlock` calls.
- `anchor.json` works as today (`set`, `siteY` from the chosen heights). Quests and NPCs are unchanged. Works in
  existing worlds and the generated look matches A, because it's the same prefabs.
- Effort: medium (prefab export + paste glue). Risks: still after generation (trees need clearing, as now). Filler
  and rotation correctness depends on how the prefabs were made (use builder-tool saves).

### C. Keep TownBuilder, borrow the vanilla rules (smallest step)
- Exclusion from the spawn entry bounds, `getHeight` for terrain, skirts instead of the crude fill, a
  Pathway-style dirt and gravel path from the temple door (prefab −Z rotated by the entry rotation) to the caravan
  stop, and no teleport.
- Effort: low (about one evening). It fixes "builds over the temple" now. Blending improves, but the town is still
  code-written.

**Suggested order:** C now (fixes the bug), B next (prefabs become the single source of the town's look), then A as
an option for new worlds, reusing the same prefabs, with B as the fallback for old worlds.

## Not determined / to check in game
- That djsaintg's "temple" is the Spawn Room (very likely) rather than the Forgotten Temple portal 250 to 400 blocks away.
- The spawn zone's real size in blocks, and how often rivers cross it.
- Whether runtime `PrefabUtil.paste` triggers `Prefab_Spawner_Block` children, and whether omitted filler cells are
  auto-filled.
- Pack priority order between our mod and other mods for the same overridden Layout paths (base pack always loses).
- Whether 0.8.3 changed anything in `builtin/worldgen` beyond what `javap` showed (class and method names match 0.8.2).
