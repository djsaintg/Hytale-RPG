# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

**Project by:** djsaintg (concept & direction) · Claude/Anthropic (development)

---

## [Unreleased] — 0.1.0 "Brightvale"

### Changed (2026-12-23: ready for a public repo)
- **No third-party or Hypixel files in the repo.** Required mods (Endless Leveling, MMO Skill Tree, Ziggfreed's
  CommonLib; optional Waila, Vein Mining) are listed with links in the README's Requirements, never bundled.
- **Reused vanilla art is built, not stored:** the new `copyVanillaAssets` build step takes the menu slot and the
  Halloween wagon from your own Hytale `Assets.zip`, halves the slot for the 1x size, and paints our shop-sign icons
  (`art/shop-sign-icons/`, our pixels only) onto the vanilla tavern sign. The jar comes out the same as before
  (signs pixel-identical); the build now needs Hytale installed.
- Checked on Hytale **0.8.3** (headless: content checks passed).

### Fixed (2026-12-23: tall furniture vanishing on a section line)
- **Beds, wardrobes, tall chairs and doors could vanish** when they straddled one of the world's 32-block section
  lines: the town builder writes sections in no fixed order, so the section above could clear the piece's top half
  after it was placed, and the game dropped the broken piece (the Regent's apartment floor sat at y 127 in the play-test
  world: its bed, wardrobe and chairs were missing). Multi-block pieces are now written in a second pass, after
  every section's ordinary blocks. Full self-test build of Fairford and Corvenhall passed; the Regent's bed,
  wardrobe and chairs PASSED in game. Capital version 16 (also lifts the windows and banners behind the dais).

### Added (2026-12-23: the Regent's Hall and apartment)
- **The keep is furnished.** Ground floor: the **Regent's Hall**, Corvenhall's civic offices: a blue runner with a
  gold border set into the floor up the middle (the royal carpet's diagonal pattern looked crooked in a row), Lord
  Regent Thorne in front of his throne on the dais with nothing hiding him (banners either side of the throne and
  windows set for the dais level, symmetrical around him; a statue on each corner), his
  desk on a raised side platform to the north, **four clerks**
  at desks along the sides (Edda Marlow, Clerk of Records; Perrin Vale, Tax Clerk; Wenna Fairbrook, Scribe; Osric
  Lowe, Archivist) with bookshelves behind them, benches and plants by the door.
- **Upstairs, the Regent's apartment** (grander than the inn's gold penthouse), in **rooms with marble partition
  walls** off a gallery through the middle: the study where the stair arrives (desk, a wall of books), a dining room
  for eight, a sitting room (royal couches and table), and the bedroom (royal four-poster with clear space round it,
  wardrobe, chest), with statues, paintings and lanterns, and **Hollis Grey, Steward of the Keep**. Royal and Temple
  Light furniture.
- **The Regent's own guard:** two knights in full mithril (Ser Aldric Vance and Dame Corra Hale, Knights of the
  Regent's Guard) stand either side of him on the dais, a step above the door guards. New NPC role
  `Rpg_Townsfolk_Regent_Guard` (the game's Temple_Mithril_Guard appearance, referenced by id).
- Checked against the city plan: no furniture overlaps, every NPC has room and can be walked up to, the stair
  reaches every room, a clear view from the door to the Regent. Content version 37; capital version 14 (rebuilds once).

### Changed (2026-12-23: Cinder Row you can walk through)
- **The slum alleys are walkable again** (you had to climb over roofs to get two blocks on). Clutter (trash, rubble,
  crates) now only goes against a wall, never in a one-block passage, and each piece only if every alley cell and
  every door can still be reached on foot (a walk over the whole district while it's built). All 13 shack doors
  reachable, the strip along the south wall clear.
- **Lanterns hang from the walls** now: one beside every shack door, from a deadwood beam sticking out of the wall
  at the eaves (the ruins lantern's hanging version), instead of on posts standing in the alleys (a fence arm was
  tried first and looked odd). Content version 34; capital version 10 (rebuilds once, signs included).

### Changed (2026-12-23: signs above the doors)
- The capital's hanging signs (inn, guild, bank, barracks and every shop) now hang **straight above their door**
  instead of two blocks along the wall (all 11 checked against the city plan). Capital version 8: an existing
  Corvenhall rebuilds itself once on the next start ("Capital: city built" in the log). The signs themselves
  passed in game (Waila names them, e.g. "Inn Sign").

### Added (2026-12-23: the world map is the travel map, and it remembers)
- **Talking to a Travel Master opens the game's own world map** (click-and-drag, wheel zoom) with every caravan
  stop pinned: red wagon wheel = unlocked, grey = locked (hover for the name). **Right-click an unlocked pin ->
  Ride to ...** starts the caravan (`rpgride <stop>`, checked on the server: you must be at a Travel Master and have
  unlocked the stop). The pins only show while you're there (until you walk 24 blocks away or 10 minutes pass), so
  your normal world map stays clean. Tested in game: locked stops can't be picked, talking to their Travel Master
  unlocks them.
- **Explored-map memory.** Hytale 0.8's world map only keeps the area around you and forgets the rest. Hytale RPG
  keeps a copy of every map tile the game drew near you (only what you've actually seen), per character and world
  (`explored/<world>/<uuid>.bin`, gzip), and puts those tiles back on your map once the game drops them. Re-showing
  a tile never loads or generates a chunk; tiles refresh when you're near them again. The map shows **8 chunks
  (256 blocks)** around you (a view-radius override; the default follows your view distance and showed far more
  than you'd explored).
- **Caravan Routes** (now the backup, if the world map can't be opened): a small copy of your explored map with zoom
  `-` / `+` and pan `<` `^` `v` `>` buttons (mod windows get no drag or wheel events), every stop pinned (locked ones
  grey and disabled), a blue square for you, names above their pins and an outlined road. Its "Open world map"
  button opens the real map with the pins.
- Places can say `"ground": true` (out in the wilds): their height comes from the world generator's ground there,
  set on the first join.
- Townsfolk deleted from the content are now removed from the world (once their chunk is loaded), instead of being
  left behind as strays.
- Our own art: wagon-wheel map pins (`Rpg_Travel_Stop.png`, `Rpg_Travel_Locked.png`).
- Note for modders: a map marker's ContextMenuItem command must have **no leading slash**; "/cmd" does nothing.
- Content version 32.

### Changed (2026-12-23: side quests stay out of the tracker until accepted)
- New quest flag `"side": true` (General Gorrak has it). **Main-story quests still show up as soon as they can be
  picked up** ("Talk to the Lord Regent" for Out of the Breach); **side quests only join the tracker once
  accepted**. Their givers still get the gold "!". Order is unchanged: tutorial, then lowest level, with main story
  winning a tie over a side quest of the same level. Content version 30 (worlds update their copy on next start).

### Added (2026-12-20: shops across the capital, Cinder Row)
- **The capital's armourers and weaponsmiths** each have their own shop in a house somewhere in the city: heavy,
  leather and cloth armour, shields, swords, daggers, bows. Ask a guard for directions.
- **Cinder Row**: a run-down corner of the capital, with crooked alleys, patched shacks, and a few locals,
  including Vesk, who sells remedies and asks no questions.

### Changed (2026-12-20: tutorial polish from the first full play-through)
- No starter weapons or armour from Endless Leveling: gear comes from the quests, starting with light leather
  pieces from the tutorial.
- P opens character creation (or your classes once you've picked).
- The crafting lessons open together with the farm's rat problem, and things you crafted earlier count.
- The "?" over a quest giver only shows once you can hand the quest in.
- Fairford: Little Bramble plays on the grass, the inn's east beds face the right way, and the inn balcony has
  tables with parasols.

### Changed (2026-12-20: Fairford's market)
- **The corner stalls stand on the square** again, close to the side stalls with a gap to walk through.

### Added (2026-12-20: the capital's inn, guild and guards)
- **The Gilded Hearth**: a three-storey inn in the capital with a restaurant and check-in counter. Rent a room
  (5 copper), a large room (1 silver) or the penthouse (1 gold) until morning; you respawn at its bed, and only
  guests can open its door. In the morning, stay another night, upgrade, or check out.
- **The Artisans' Guild**: two floors of working benches with a trainer at each, free to use.
- **Ask a guard**: the capital's guards give directions to shops, the inn, the bank, the guild and landmarks,
  with a marker on your map and compass.

### Changed (2026-12-20: bosses, camps, nameplates, the wagon)
- **Bosses stay beaten**: once their quest is done, the Trork Chieftain at the gateway and General Gorrak don't
  come back.
- **The Trork camp refills**: fallen Trork warriors return after a couple of minutes, inside their camp.
- **Creature nameplates** show just the name with a health bar, and the gateway guardian keeps its name.
- **The caravan wagon** faces forward, and you sit higher with the horse further ahead, so you can see the road.

### Fixed (2026-12-20)
- **Shop and craftsman windows open** (they closed again the moment they opened).
- **Quest item counts update as you gather**: "bring/have" objectives count up live instead of waiting until you
  talk to the quest giver.

### Changed (2026-12-20: the tutorial follows Hytale's own progression)
- **Learn the basics from the townsfolk**: once you've joined the guild, Orrin, Mira, Brenna and Pip each teach a
  step of survival: your own Workbench, torches, copper from the caves, a furnace with a copper shield and weapon,
  and a campfire with hot food. The watchtower opens once you've learned them all.
- **The tutorial boss is the guardian of the Forgotten Temple Gateway**: the Trork Chieftain went down into the
  caverns beneath it and now walks them bound in stone. Defeat him and step through the gateway.
- **General Gorrak**: a new side quest after the tutorial. The chieftain's general is keeping the cause alive at
  the old camp.
- **Chapter 1 in the capital**: the Lord Regent sends you into the goblin breaches for scrap, leading into the
  game's own Chapter 1.

### Changed / fixed (2026-12-20: nameplates, quest markers, city fixes)
- **Cleaner nameplates**: townsfolk show their name with their shop or title on a line underneath. Creatures
  outside towns show their name with a health bar instead of a number.
- **Big floating quest markers**: a gold "!" (quest to pick up) or "?" (something to hand in) spins above the
  townsperson's head instead of sitting in front of their name.
- **Innkeepers and friends dressed up**: the shirtless Klops townsfolk now wear merchant and gentleman outfits.
- **The keep's great hall is open**: the tower no longer stands in the middle of the hall.
- **Bridge railings in the capital** stand on the bridge instead of over the water.
- **Bridge fences** run along the bridge edge (existing worlds: admins can run `/rpg fixfences` nearby).
- **The travel map** shows the road between stops and fits the town names.
- `/rpgcart` is now `/rpgtune`.

### Changed / fixed (2026-12-20: smoother caravan rides, shops open)
- **Caravan rides are smooth**: the cart follows a smoothed road, turns gently through corners instead of whipping
  the camera, rolls up steps instead of jumping, eases in and out, and trots at a calmer speed.
- **A horse and wagon** instead of the minecart: a wooden wagon pulled by a trotting horse. Admins can fine-tune the
  look with `/rpgcart`.
- **Shop windows open**: choosing a merchant's (or craftsman's) shop option opened nothing; it now opens the shop.

### Added (2026-12-19: the capital, the East Road, caravan travel)
- **The capital city** behind the gate: white marble walls and towers with blue tiled roofs, a statue-lined
  causeway between two ponds, a canal ring round a plaza with a great fountain and a market, a keep, a chapel with
  a tall spire, halls, an inn, a bank and streets of houses. People to meet, and the merchants who left Fairford
  have stalls here. Worlds with the old gate get the city built in place.
- **The East Road** from Fairford to the capital, with ring roads round both towns: lamp posts all the way,
  bridges over water, and no monsters spawning on it.
- **Caravan travel**: talk to Travel Master Wexley at either caravan yard to unlock it and open the travel map. Pick
  a stop and a cart takes you there along the road while you sit back. Riding out of Fairford now uses the cart too.
- **Real roof tiles** on Fairford's houses and in the capital (Fairford updates with `/rpg rebuild`).
- Admin commands `/rpg rebuildcapital`, `/rpg roads`, `/rpg travel`.

### Added (2026-12-19: the world moves on after the Fairford chain)
- **Ride out with Wexley's caravan**: telling Wexley the road is clear now ends with "Ride out with the caravan"
  (or "Not yet", and he asks again later). A title card, then you arrive at the gate of **the capital**, about 600
  blocks east, and your home point moves there.
- **The capital's gate** is built quietly in the background while you play through Fairford: a walled gate with
  two towers, a forecourt, an approach road and a gate guard. The city behind it comes next.
- **Fairford goes quiet**: once the caravans leave, the travelling merchants and their animals are gone and their
  stalls stand empty. Mira and Hollin stay.
- Admin commands `/rpg capital` and `/rpg depart` for testing.

### Changed (2026-12-18: menu bar, log quest, market layout)
- **Menu bar looks like a little hotbar**: seven slots on the game's own slot art at the bottom right, with each
  window's key in the corner. No more see-through strip across the whole screen.
- **"Stocking the Shelves" asks for the wood that grows near town**: when Fairford is built, the trees within 50
  blocks of the town's edge are counted and Mira asks for the most common kind (oak if there's no clear winner).
  Older towns get the count on the next join.
- **Market stalls no longer face each other's sides**: the square is 3 blocks wider east and west and the corner
  stalls moved out into it, so every stall looks over the open square. The square's campfire is gone to make
  room. `/rpg rebuild` updates an existing town.

### Fixed (2026-12-18)
- **The temple bridge starts at the door**: it used to begin up at the height of the temple's porch roof, so
  you walked out under it into the water. It now starts one step up from the doorway (new worlds).

### Changed (2026-12-17: tutorial for Endless Leveling, hotkeys, the chain past the watchtower)
- **Ranger Reed talks again** (and the market merchants appear in older worlds): townsfolk spawned far from any
  player (the watchtower is ~150 blocks out) were saved without the mod knowing who they were, so F did nothing.
  Missing townsfolk are now spawned when you come near, and a stranded copy is re-linked instead of doubled.
- **Content updates reach existing worlds**: the content file has a `contentVersion`; when the mod's is newer, the
  world's copy is replaced (old copy kept as `brightvale.json.bak-v<N>`). Quests added before ones you've already
  finished count as done, so old saves aren't sent back into the tutorial.
- **Choose your weapon path** (tutorial): Magister Fairbanks asks what kind of fighter you are, and each answer is
  its own crafting quest before the training dummies: **Warrior** Crude Sword in Pocket Crafting (+ her old Wooden
  Shield), **Rogue** Crude Daggers at a Workbench, **Ranger** Crude Shortbow + Crude Arrows at a Workbench (+ a Crude
  Quiver and 20 arrows), **Mage** sticks, fiber and tree sap she carves into a Wooden Earth Staff. One path at a
  time; you can switch by telling her you'd rather use a different weapon. All paths lead back to the main line.
  In Endless Leveling mode no class kit is handed out, so this is where your first weapon comes from.
- **Endless Leveling wording**: the caravan ledger button opens EL's race and class screen directly; Captain
  Greaves points you at the Attributes page (K) for your skill point; hints name the right keys per mode.
- **Hotkeys** (rebind in Settings > Controls): **J** character (EL race/class or our talents), **L** quest details
  in chat, and EL's "Open Attributes" gets **K** by default (it ships unbound). `/rpg help` lists them with EL's
  own Tab (inventory) and CapsLock (menu wheel).
- **Past the watchtower**: Ranger Reed now explains what happened before sending you after the Trorks, and after
  Gorrak a last quest, "The Road Is Open", takes the news back to Caravan Master Wexley (Backpack Upgrade 2).
- **The caravan market**: the square is the market now, with eight stalls (counter in a "]" between four posts
  holding a cloth roof), two per side. Five caravans are in town: Mira, Hollin, Doran, Sefa (moved in from the
  caravan stop) and a new travelling alchemist, Lys Corrin, each with their cart parked behind the stall and
  their horse (Sefa: a camel) unhitched beside it, tied at a hitching post. Three stalls wait for the next caravan.
- **WoW-style windows and menu bar**: Endless Leveling's pages open one per key, like WoW: C character, N talents
  (attributes), P class & race, U augments, I dungeons, plus L quests and B bags; a micro-menu bar at the bottom
  right shows them with icons and keys. Tab opens the normal inventory again (EL's tabbed screen has no key; bind
  it in Controls if you want it). Keys can be rebound in Settings > Controls.
- **WoW-style money**: coins are a purse, not items. Quest rewards, loot and sold goods go straight into it
  ("+1s 20c"), shops, craftsmen and trainers charge it, and the quest window shows it. The market has its own shop
  window (click a card to buy or sell); the money changer is gone (nothing needs change any more).
- **Bags, WoW style**: four bag slots; right-click a bag to wear it and your backpack grows by its size. The old
  Backpack Upgrades are now 9-slot packs (saves keep their space), plus a 4-slot Linen Pouch (12 plant fiber,
  pocket crafting) and a 6-slot Leather Satchel. The Bags window (B) shows your bags and purse; click a bag to
  take it off (its slots must be empty).
- **One quest window, MMO Skill Tree included**: its quests (with objective progress) show in our window and its
  own tracker is switched off, so nothing overlaps. "Getting Started" is no longer pinned: the Adventurer's Guide
  by the campfire offers it.
- The temple path always enters Fairford past Wexley's caravan stop (quest #1), and sites with the temple on that
  side are tried first.
- Fixed: Fairford was founded behind the spawn temple. The door side now comes from the temple prefab's own
  rotation (its doors face the prefab's -Z), and the path starts just outside the doors.
- **Bridges** never need a jump: the deck rises and falls at most one block per step, with a landing on each bank.
- **Bridges**: where the temple path crosses a river or pond, an arched plank bridge spans it bank to bank
  (wooden stairs up and down the arch, railings, posts down to the bed).
- **The inn's balcony**: the porch roof is now a railed balcony, reached by a door in the upstairs study's corner
  beside the bookcases.
- **Loot in the Trork camp**: three chests (by the fire and in two tents) hold a little loot: copper coins plus
  a few of copper ore or ingots, arrows, raw meat, hides, leather, torches, a healing potion, and a rare copper
  sword or daggers. The quest reward stays the main prize.
- **Training by class**: warriors and rogues knock down the dummies in the training grounds; rangers and mages
  find them down the archery range at three distances, to shoot from behind the counter.
- The caravan horses and camel are kept inside their paddock.
- **Quest mobs stay put**: the Trork raiders, Gorrak, the barley rats and the dummies are kept near their camp
  (one that wanders past its leash is walked back, like a mob resetting), and quest mobs can't hurt each other.
- **Real stairs**: where a path steps up or down it uses cobblestone stairs facing the climb, and the inn's
  staircase is wooden stairs (no more full blocks as steps).
- Fixed: fences along north-south lines (the barracks compound, the paddock stalls, the inn's stair railing) faced
  the wrong way.
- `docs/block-catalog.md`: every placeable block in the game (shapes per material, furniture sets, light
  sources), generated by `tools/make_block_catalog.py`, for picking the right piece when building.
- **Better light everywhere**: every room is lit on its own (lanterns are placed after a room's walls, and a row
  gets one more lantern near the far wall when it would stop short); no spot indoors is more than 5 blocks from a
  lantern. The inn's main-floor lanterns hang nearer the porch door.
- **The inn's upstairs** has four guest rooms (two per side of the hallway); the three tiny east rooms were too small.
- **Magic is viable from the start**: spells (projectiles from a staff, wand or spellbook) deal 60% more damage,
  and staff casts cost 15 mana (the Wooden Earth Staff's charged cast cost 50, the standard staff cast 25).
- **Fairford is founded beside the spawn temple**: it reads where the world generator put the spawn temple,
  builds just outside it on the door side (never over it), lays a dirt path from the temple to the town, and
  doesn't teleport you: you walk out and find it. (The tutorial's "stay in town" leash starts once you've arrived.)
- **Landings on every path**: two flat blocks at the foot of a climb and two at the door, steps only in between;
  buildings sit only as high as such a path allows.
- **The old watchtower** is a home: table, chairs and oven downstairs, a bedroom halfway up the ladder, and a
  castle-wall lookout with a torch on every corner. It's a safe haven of its own.
- **Health bars** on creatures outside towns (none on townsfolk or inside safe zones).
- **Combat skills** (MMO Skill Tree: swords, daggers, staves, archery...): a level-up refills health and mana.
- Guild: the long counters moved two blocks (more room for the artisan and smith, a smaller kitchen); market
  merchants stand centred in their stalls so posts cut their names less (the client draws nameplates behind
  blocks; there's no server setting to put them on top).
- **The caravans' paddock** north-west of the square: a fenced field with a gate, horse stalls with hay under a
  lean-to, a water trough and hay bales; the caravans' horses and Sefa's camel graze and wander in it (the carts
  stay behind the market stalls).
- Fixed: the caravan animals and a merchant spawned in the well, and the market merchants stood at the old
  stall spots. The town plan is now the one source of where everyone stands (the content file follows it).
- **Easter egg**: someone small is playing by one of the caravans. Talk to them while you're making your first
  weapon.
- **Cloth and leather armour can be made** (Hytale 0.8.3 ships them on a placeholder bench): cloth armour at the
  Loom (vanilla's ingredients), leather armour at the Tannery (leather of the set's kind + logs for a chest, wool
  bolts for legs, plant fiber for a hood, sticks for gloves; heavy and raven sets need tannery tier 2).
- **Tailor and tanner**: the guild hall grew by three blocks for a tailoring & tanning corner, Marla Weft at the
  Loom and Garrick Hyde at the Tannery (each works their own station); the Watch armory gained a cloth armour and
  a leather armour seller.
- **A refugee market**: each caravan merchant sells one or two everyday things they got away with, plus one of the
  makings of a first weapon, cheap: Mira (torches, sticks, changes coin; buys oak logs), Hollin (wheat, carrots
  and their seed bags; buys raw meat), Sefa (lavender, red orchids, plant fiber), Doran (crude arrows, stone
  rubble, stone; buys iron ingots), Lys (lesser health potions, antidotes, tree sap). Magister Fairbanks points
  new adventurers to the market for their weapon's makings. Weapons, armour, quivers, bags, belts and food now
  come from the Watch armory and the guild craftsmen.
- **Barracks & armory** (replaces the guard post and the training yard), south of the square: Captain Greaves
  behind a U counter, five armory sellers (armour, shields, swords, daggers, bows & arrows; same click/right-click
  cards as the guild), a side door into the fenced training grounds (the dummies), and an archery range with a
  shooting counter and targets on hay bales.
- **The Riverside Inn, two storeys**: a covered porch, the innkeeper behind a corner counter, three tables with
  stools, stairs up to a landing; upstairs five guest rooms off a hallway and a small study (bookcase, desk,
  chair). Your respawn room is upstairs.
- The square's workbench and furnace moved into the guild's crafting corner (Orrin also makes anything a furnace
  makes); MMO Skill Tree's Adventurer's Guide now stands by the square's campfire (when MMO Skill Tree is installed).
- **The guild hall, refitted** (djsaintg's sketch): a U-shaped counter with the staff behind it. Front-left the
  crafting corner (workbench, desk and chair, wall shelf, books, inkwell, scroll, a painting), back-left the
  blacksmith's corner (armorer's workbench and anvil), Magister Fairbanks centre-back in front of the
  bookshelves, and a kitchen back-right (chef's stove, prep counter, oven).
- **Guild craftsmen**: Orrin Hale (anything from a workbench or pocket crafting), Brenna Hearth (anything from the
  anvil or armorer's bench) and Pip Marlow (anything from the chef's stove) make items for you. Their lists come
  straight from the game's recipes (tier 1 benches), so they follow game updates. Each item is one card showing
  all its ingredients: click to pay with the ingredients (any log, any stone, any fish... whatever kind you
  have, as in crafting; if the kind you paid with makes its own version of the item, you get that version), or
  right-click to pay the coin price on the card (ingredient values in the content file x 1.5).
- **Quiver tiers** (following vanilla's gear ladder): Crude Quiver (2 stacks; 8 Plant Fiber + 4 Sticks in
  Pocket Crafting or at a Workbench, or 40c from Doran Flint: an archer's quiver on day one), then Copper-Bound
  (3), Leather/iron (4), Thorium-Bound (5), Cobalt-Bound (6), Adamantite-Bound (7), Mithril-Bound (8) at the
  Armor Bench (thorium/cobalt need bench tier 2, adamantite/mithril tier 3, like vanilla armour).
- Fixed: the quiver couldn't be crafted anywhere (its recipe named a bench `ArmorBench`; the real id is `Armor_Bench`).
- **Late rewards**: when an update adds items to a quest's reward, players who already finished it get them on
  their next join (the innkeeper's Backpack Upgrade for saves from before it existed).
- Fixed: the map/compass quest markers threw "Assert not in thread" every few seconds (the world map runs on its
  own thread).
- Builds against Hytale 0.8.3 (patch release: connection fixes only, no API changes).

### Changed (after the first play test, 2026-12-16)
- **Fairford grows with the land**: each building stands on the natural ground of its own patch; only the town
  square, the farm, the training yard and the caravan stop are levelled (each at its own height); paths run from
  the square to every doorstep, following the terrain one block step at a time.
- **Built the way Hytale builds**: blocks get their rotation (doors, windows, fences, ladders and furniture face the
  right way, rules taken from the game's own prefabs), multi-block furniture (beds, tables, benches) gets room for
  its whole footprint, fences/doors run the game's connected-block rules (corners and T-joints), water goes into
  the fluid layer as `Water_Source` (it was a solid "ice" block), lanterns sit on beam posts instead of fences.
- Ground is found by reading real blocks after loading every section the surface can be in (cubic worlds), and
  skips trees; this was the cause of the floating town. Foundations reach down to the terrain.
- Arrival teleport loads the chunk first and picks a real standing spot (no more falling into ungenerated ground).
- **Fairford isn't founded in a lake**: on first join it checks the town area for water and slope and, if the
  spawn is wet or steep, picks the nearest dry, gentle spot (rings of 8 directions out to 320 blocks). Open air
  inside buildings and over paths also pushes water out.
- **Money**: copper, silver and gold coins (100c = 1s, 100s = 1g), earned from quests and by selling goods;
  your money shows in the quest window.
- **Fairford market**: three stalls on the square (general goods with a money changer, produce, forge &
  armoury) and a caravan trader with rotating stock, using Hytale's own trade window. New side quest from the
  general store. Captain Greaves sells training (lasting Endless Leveling attribute bonuses, or talent points).
- **Toolbelt and Baldric**: wear them like the quiver; swing at a block with an empty hand and the right tool
  comes out of the toolbelt, attack a creature with an empty hand and your weapon comes out of the baldric;
  switch slots and it goes back.
- **WoW-style nameplates**: players blue, townsfolk white, quest givers gold, neutral creatures yellow,
  hostile creatures red. Quest markers (gold `!`, `?` and the focused target) on the map and compass.
- **Arrival banner** from the content file's `modpack` block (name, tagline, link).
- **Quiver**: the leather quiver (Armor Bench: 2 wood trunks + 4 iron bars) now holds 4 stacks of arrows
  (right-click to open, wear it in a utility slot) and bows draw from it first, so arrows don't need an
  inventory slot.
- **Bags**: the innkeeper's quest also gives a Backpack Upgrade (+9 bag slots).
- Admin commands (`/rpg rebuild`, `settown`...) work for the owner of a single-player world.
- **Lit rooms**: tie beams across every room's ceiling with hanging lanterns about 5 blocks apart (guild hall 9,
  inn common room 4, each guest room 1, guard post 2, two in the watchtower shaft); Hytale light fades fast, so
  one lantern per room wasn't enough.
- **One quest window** (Zygor-guide style): the focused quest (tutorial first, then lowest suggested level,
  then the story order) with its objectives, a navigation arrow and the distance; below it every other quest,
  ours and Endless Leveling's, as a title + one or two sentences. Endless Leveling's own quest guide and
  objective panel step aside while Hytale RPG runs (a session hold; your EL settings aren't changed). The
  arrow images and arrow maths come from Objective Tracker (same author, MIT).
- Quests have a `summary` and an optional `level` in the content file.
- **Whole trees**: any tree the town touches is removed completely (trunk, branches, its own canopy), so no
  floating leaves or half trunks are left; neighbouring trees are kept.
- **Fairford is a safe haven**: no wild creatures spawn inside (a vanilla-style spawn suppressor, radius 70),
  and any that wander in are walked back out past the edge; townsfolk and quest mobs are unaffected.
- Joining works even when the game reports the player ready before their entity exists (a once-a-second
  check joins them as soon as they are really there); this left some worlds without a town.
- The first join never fails silently: errors are logged, and the build logs when it starts; each chunk load
  has a 45 s timeout.
- HUD text is plain ASCII: XP shows as "XP 45%" (the font has no bar glyphs), nameplates are one line.

### Added
- **Game engine** (plain Java, unit-tested): data-driven quests (talk / kill / collect / reach / event objectives,
  givers, turn-ins, rewards, quest chains), dialogue trees with choice actions, a forced tutorial with a leash,
  zone titles with level ranges and safe havens, character levels where XP is never spent and every level adds
  power, race + class stats, talents bought with skill points, quest mob groups, NPC "!"/"?" markers, tracker data.
- **Brightvale content** (`content/brightvale.json`): the town of Fairford, 6 NPCs, 22 dialogue screens,
  3 races (Human, Wood Elf, Dwarf), 4 classes (Warrior, Ranger, Mage, Rogue) with 16 talents, a 4-step tutorial and
  a 5-quest chain ending with Gorrak Redhand, the ogre chief of a goblin camp. Ported from the Minecraft prototype
  (bandits became goblins, the barge became a caravan, wheat became plant fibre).
- Content validation: unknown NPCs, dialogues, quests, places and actions are reported on load.
- **Hytale layer** (built against Hytale 0.8.2 from the official Maven repo): town builder that writes Fairford
  onto the real terrain, townsfolk you talk to with **F** (custom NPC action), dialogue and talent windows,
  quest tracker HUD with level/XP bar, `[ ! ]`/`[ ? ]` markers on NPC names, quest mob groups that respawn while
  needed, XP for every kill, a damage multiplier from level/race/class/talents, max health/mana/stamina bonuses,
  race height via entity scale, respawn at the inn, zone titles, tutorial leash.
- **Endless Leveling mode**: when the Endless Leveling plugin is installed it owns levels, races, classes and
  skills; quests grant XP through its API, zones set its mob level ranges, quest mobs are pinned to their level,
  and the tutorial follows EL's race/class choice and skill points. Works without EL too (own systems).
- `/rpg talents|quest|stats|help` and admin `settown|rebuild|check|skip|reset`.
- All content ids verified against the real game assets (Hytale 0.8.2): tavern/village furniture, planks,
  lanterns, linen armour, Trork raiders and the Trork Chieftain boss, Klops/Feran/Kweebec townsfolk.
- Dialogue and talent windows use the game's own button templates and modal frame.
- Rebuilds reuse the first build's terrain heights; spawns load their chunk first.
- Startup checks of items, blocks, NPC roles and UI files against the game, with fallbacks so a wrong id never
  blocks a quest.
