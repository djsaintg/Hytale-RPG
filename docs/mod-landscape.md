# Existing Hytale mods vs what we build (researched 2026-12-15, Hytale Update 8 / 0.8)

Hytale mods live on CurseForge (Modrinth has no Hytale support). Almost all are "All Rights Reserved": we can
*use* them alongside ours, not copy their code.

**Decided 2026-12-16 (djsaintg): use Endless Leveling (races, classes, leveling, skills) + MMO Skill Tree & Abilities (gathering skills).** Our plugin keeps the world/quest side and hands leveling to EL automatically when it's installed.

| Need | Existing mod | Our plugin | Decision (djsaintg) |
|---|---|---|---|
| Leveling, XP = power | RPG Leveling And Stats (580K, 0.8, stat points, mob scaling, 6 classes) · Endless Leveling (235K, 12 races, 17 classes) | ✅ built in (levels, power per level, talents) | Ours by default; could hand leveling to one of these instead |
| Races | Endless Leveling | ✅ 3 races (Human, Wood Elf, Dwarf) with height + stats | Ours |
| Classes + talents | RPG Leveling, Endless Leveling, AscendRPG | ✅ 4 classes, 16 talents, starter kits | Ours |
| Quests, dialogue, journal, tracker | QuestLines Core (8K, 0.8, data-driven, `/journal`, HUD) · NPC Dialog (stale) | ✅ data-driven quests + dialogue windows + tracker HUD + markers | Ours (it's tied to the tutorial, zones and rewards) |
| Mob level scaling | MMO Mob Scaling · LevelingCore · HyRPG · RPGMobs | ⚠️ quest mobs only (level/health per group) | Use a scaling mod for the open world, or extend ours |
| Bosses | Ultimate Boss Fights, Adathan's Boss Library, Boss Arena | ⚠️ boss = beefed-up quest mob | Revisit for v0.2 |
| Gathering skills (RuneScape-style) | **MMO Skill Tree & Abilities** (489K, 20 skills incl. Mining/Woodcutting/Fishing/Harvesting, abilities, capes) | ❌ not yet | **Strong candidate**: try it with ours |
| Graves | GlymeraDeadChest, itsHyrican's Death Chest (old builds) | ❌ | Check for a 0.8 build, or add a small one to ours |
| Zone titles on screen | none found (region mods only post chat messages) | ✅ big title on zone change, "Safe haven" for towns | Ours |
| Item level requirements | none found | ❌ roadmap | Ours, later |
| Hand-designed world map | none (only biome overhauls: Grand Orbis, BetterWorldGen) | ⚠️ town builds itself at an anchor in the generated world | World-Gen V2 pack later (roadmap) |

**Warning:** the big progression mods (RPG Leveling, Endless Leveling) say not to combine them with other
progression mods. Running one of them *and* our leveling would double up. Pick one leveling owner.

Sources: CurseForge project pages (links in the research summary in HANDOFF.md), hytalemodding.dev official docs.
