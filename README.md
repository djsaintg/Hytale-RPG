# ⚔️ Hytale RPG

**Unofficial Hytale RPG plugin:** an MMO-style layer on top of Hytale's world. A starting town that builds
itself, races with real height differences, classes with talents, levels that make you stronger, NPCs you talk
to with dialogue choices, a forced tutorial, and a quest chain that ends with an ogre chief.

`Java 25` `Hytale server plugin` `Update 8 (0.8.x)` `Asset pack included` `Data-driven content`

**v0.1.0 — In development** (builds against Hytale 0.8.3; full fresh-world play-through in progress since
2026-12-20: tutorial, crafting lessons, the Forgotten Gateway, caravan travel)

---

## ✨ What's in v0.1 "Brightvale"
- 🏛️ **Fairford is founded beside the spawn temple**, in front of its doors, with a path out to Wexley's caravan
  stop (arched bridges over any water on the way). It grows with the land: each building on its own ground, paths
  with real stairs and landings.
- 🏘️ **The town**: a two-storey inn with a balcony, a guild hall with crafting, smithing, tailoring, tanning and a
  kitchen (each with its craftsman), a barracks & armory with training grounds and an archery range, a caravan
  market square, a paddock for the caravans' animals, and an old watchtower with battlements. Safe havens: no
  wild creatures inside, quest mobs stay in their camps.
- 🎓 **Tutorial that follows Hytale's own progression**: sign the ledger (race and class, Endless Leveling's
  screen), pick a weapon path and craft your first weapon, train on dummies, spend a talent point, then learn
  survival from the townsfolk (your own Workbench, torches, copper from the caves, a furnace with a copper shield
  and weapon, a campfire and hot food). Gear is earned, not handed out: light leather from the tutorial, no
  starter kits. 📜 **Quest chain**: the farm's rats → the inn's roof → the old watchtower → Trork raiders → **the
  Forgotten Temple Gateway**, where the Trork Chieftain walks bound in stone → step through the portal → the road
  is open. Side quest: **General Gorrak** keeps the chieftain's cause alive. Bosses stay beaten; camps refill.
- ❗ **WoW-style quest markers**: big gold ! and ? floating above quest givers, names with their trade underneath,
  health bars on creatures outside town.
- 🏰 **The world moves on**: tell Wexley the road is clear and ride out with his caravan. Fairford goes quiet and
  you arrive at **the capital**, a walled marble city with blue-roofed towers, canals, a plaza fountain, a keep and a
  chapel, built in the background while you play. 🛤️ **The East Road** joins them, with ring roads round both
  towns, lamp posts all the way and no monsters on it. 🐴 **Caravan travel**: talk to a Travel Master and your
  **world map** opens with every caravan stop pinned (grey until you've met that stop's Travel Master); right-click
  a pin, **Ride to ...**, and a horse-drawn wagon takes you along the road while you sit back.
- 🗺️ **A world map that remembers**: Hytale's map only shows the area around you; Hytale RPG keeps every part
  you've explored on it (per character), and never reveals what you haven't seen.
- 🍺 **The capital's services**: **The Gilded Hearth** inn (rent a room, large room or penthouse until morning; you
  respawn at its bed and only guests can open its door), a two-storey **Artisans' Guild** with free benches,
  **guards who give directions** (a pin on your map and compass), the **Regent's Hall** in the keep (clerks at
  their desks, the Lord Regent's apartment upstairs), specialist shops scattered through the city,
  the **Cinder Row** slums, and **Chapter 1**: the Lord Regent sends you into the Goblin Breaches, with the
  tracker pointing at the nearest one.
- 💰 **WoW-style money** (a purse, not items), a refugee market, guild craftsmen and armory merchants who make
  anything their bench can (pay with materials or coin), loot chests in the Trork camp.
- 🎒 **WoW bags** (4 bag slots, B), a tiered quiver, toolbelt and baldric; cloth armour at the loom and leather
  armour at the tannery.
- 🪟 **WoW-style windows** (C character, N talents, P class, U augments, I dungeons, L quests, B bags) and a
  micro-menu bar; **one quest window** for our quests, Endless Leveling's and MMO Skill Tree's. The tracker follows
  the main story; side quests (like General Gorrak) only join it once you accept them.
- Works with **Endless Leveling** (levels, races, classes) and **MMO Skill Tree** (skills; its Adventurer's Guide
  stands by the town's campfire); falls back to its own levels and talents without them.

See `CHANGELOG.md` for everything and `docs/` for research (world generation, block catalog, API notes).

## 🧩 Requirements
This repo holds **only our own code, art and docs**. The mods below are other people's work: they are **not
included or redistributed here**. Get each one from its official page and drop it into the same Mods folder.

| Mod | Needed? | Tested with | Where to get it |
|---|---|---|---|
| **Hytale** (Update 8) | ✅ required | 0.8.3 | [hytale.com](https://hytale.com) |
| **Endless Leveling** by Airijko | ⭐ recommended (owns levels, races, classes) | 15.10.2 | [CurseForge](https://www.curseforge.com/hytale/mods/endlessleveling) |
| **MMO Skill Tree & Abilities** by ziggfreed | ⭐ recommended (gathering skills) | 1.8.0 | [CurseForge](https://www.curseforge.com/hytale/mods/mmo-skill-tree) |
| **Ziggfreed's CommonLib** | ⭐ needed by MMO Skill Tree (also draws our ! ? quest markers) | 2.5.4 | [CurseForge](https://www.curseforge.com/hytale/mods/ziggfreeds-commonlib) |
| **Waila** (block/creature tooltip) | optional | 1.0.6 | [original](https://github.com/BbIJABNPOBATEJb/Waila-Hytale) |
| **Vein Mining** | optional | 0.1.1 | [djsaintg/Vein-Mining](https://github.com/djsaintg/Vein-Mining) |

Without Endless Leveling and MMO Skill Tree, Hytale RPG falls back to its own levels and talents. Don't also run
**Objective Tracker** in the same world: Hytale RPG has its own quest window and arrow.

**Hytale's own art:** the pack reuses three vanilla files (a menu slot image and the Halloween wagon's model and
texture). They are Hypixel's, so they aren't in this repo: the build copies them out of **your** Hytale install's
`Assets.zip` (`gradle copyVanillaAssets`, run automatically).

## 📦 Install
1. Build: `gradle build` (needs JDK 25 and **Hytale installed**: the build reads the server API and those three
   vanilla files from your install; set `hytaleDir` in `local.properties` if it isn't in the Flatpak default).
2. Copy `build/libs/HytaleRPG-0.1.0.jar` to your Hytale `UserData/Mods` folder (`gradle installMod` does this
   for the Flatpak launcher).
3. **Enable it for your world** (Hytale starts local mods disabled: world settings › Mods).
4. Join: the first player's spawn becomes the town centre. Admins can move it with `/rpg settown`.

## ⌨️ Commands
| Command | Who | What |
|---|---|---|
| `/rpg talents` | everyone | Open your talent window |
| `/rpg quest` | everyone | Print your current quest |
| `/rpg stats` | everyone | Level, XP and your bonuses |
| `/rpg settown` | creative | Build Fairford centred where you stand |
| `/rpg rebuild` | creative | Rebuild Fairford in place |
| `/rpg capital` / `/rpg rebuildcapital` | creative | Where the capital is (build it now) / rebuild it in place |
| `/rpg roads` | creative | Travel roads status (lay them if missing) |
| `/rpg travel` / `/rpg depart` | creative | Open the travel map / finish the road quest and ride out (testing) |
| `rpgride <stop>` | everyone | What the map's "Ride to ..." runs (only at a Travel Master, to stops you've unlocked) |
| `/rpg check` | creative | Check items, blocks, NPC roles and UI files against the game |
| `/rpg skip` / `/rpg reset` | creative | Skip the tutorial / start your character over |
| `/rpg fixfences` | creative | Turn fences within 48 blocks to run along their neighbours (old bridges) |
| `/rpgtune [key value]` | world owner | Live-tune the caravan wagon (seat, rotation, horse distance, speed) and the title line height |
| `/rpgredo <quest>` | world owner | Reopen quests on an existing save for testing (`crafting`, `tutorial10` shortcuts) |

## 🛠️ Editing the content
Everything players see (races, classes, talents, NPCs, dialogue, quests, rewards, zones, the block palette) is in
`content/brightvale.json`. It's copied to the plugin's data folder on first start: edit that copy and restart.
Content problems (unknown NPCs, dialogues, quests, items, blocks, roles) are listed in the log and by `/rpg check`.

## 🧱 How it's built
- `src/main/java/dev/hytalerpg/core`: the game rules (quests, dialogue, tutorial, zones, leveling, talents, town
  layout). Plain Java with **no Hytale dependency**, covered by unit tests that play the whole chain.
- `src/hytale/java/dev/hytalerpg/hytale`: the Hytale layer (events, NPCs, UI pages, HUD, block writing, stats).
- `src/main/resources`: manifest, content JSON, NPC roles (`Server/NPC/Roles`) and UI files (`Common/UI/Custom`).

## 🙏 Credits

The quest arrow images and arrow maths come from my [Objective Tracker](https://github.com/djsaintg/Objective-Tracker) mod (MIT).
Endless Leveling, MMO Skill Tree, Ziggfreed's CommonLib and Waila belong to their authors; Hytale RPG only talks to
them while they're installed.

*Not affiliated with or endorsed by Hypixel Studios. Hytale is a trademark of Hypixel Studios.*

## 📄 License
MIT © djsaintg

*Code with rhythm. Ship with grace.*
