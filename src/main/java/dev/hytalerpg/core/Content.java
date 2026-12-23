package dev.hytalerpg.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything a world's RPG content is made of, loaded from JSON (see resources/content/*.json).
 * Plain data: no Hytale types, so the whole game logic can be unit-tested without the server.
 */
public final class Content {
    public String name = "";
    /**
     * Bump this whenever the bundled content changes. A world keeps its own copy of the content file; when
     * the bundled version is newer, the world's copy is replaced (the old one is kept as a .bak file).
     */
    public int contentVersion;
    /**
     * Guild craftsmen who make anything their benches can make: listings come live from the game's own recipes
     * (so they follow game updates), paid with the ingredients or with coins.
     */
    public Map<String, CraftShop> craftShops = new LinkedHashMap<>();
    /** Copper value of crafting materials (item id, or "*ResourceType" for "any log" etc.), for coin prices. */
    public Map<String, Integer> materialValues = new LinkedHashMap<>();
    /** Copper value of a material missing from {@link #materialValues}. */
    public int defaultMaterialValue = 5;
    /** WoW-style bags: bag item id -> backpack slots it adds while worn in one of the 4 bag slots. */
    public Map<String, Integer> bags = new LinkedHashMap<>();

    /** Merchants' shops paid from the wallet (id -> shop); a "shop:<id>" dialogue action opens one. */
    public Map<String, Shop> shops = new LinkedHashMap<>();

    public static final class Shop {
        public String title = "";
        /** Things the merchant sells: you pay {@code price} copper for {@code qty} of {@code item}. */
        public List<Trade> buy = new ArrayList<>();
        /** Things the merchant buys from you: {@code qty} of {@code item} for {@code price} copper. */
        public List<Trade> sell = new ArrayList<>();
    }

    public static final class Trade {
        public String item = "";
        public int qty = 1;
        public int price;
    }

    /** Chests the town plan places at sites "loot_*": site id -> drop list id (filled once per build). */
    public Map<String, String> chestLoot = new LinkedHashMap<>();
    /** Damage multiplier for magic: projectiles from a player holding a staff, wand or spellbook (always on). */
    public double magicDamageMultiplier = 1.6;
    public Leveling leveling = new Leveling();
    public Map<String, Race> races = new LinkedHashMap<>();
    public Map<String, PlayerClass> classes = new LinkedHashMap<>();
    public Map<String, Npc> npcs = new LinkedHashMap<>();
    /** Caravan travel stops by id (see {@link TravelStop}). */
    public Map<String, TravelStop> travel = new LinkedHashMap<>();
    public Map<String, Dialogue> dialogues = new LinkedHashMap<>();
    /** Quests in story order; a quest unlocks when the one before it is done (unless it has {@code requires}). */
    public List<Quest> quests = new ArrayList<>();
    public List<Zone> zones = new ArrayList<>();
    /** Named mob groups that quests spawn (bandit scouts, spiders, the boss...). */
    public Map<String, MobGroup> mobGroups = new LinkedHashMap<>();
    /** The modpack's name, tagline and link: the big banner on a player's first arrival. */
    public Modpack modpack = new Modpack();

    public static final class Modpack {
        /** Shown as the big title when a player first arrives (placeholder until djsaintg picks the name). */
        public String name = "";
        public String tagline = "";
        /** Optional link shown in chat under the banner (e.g. the GitHub repo). */
        public String link = "";
    }

    /** Trainings sold by trainers (dialogue action "train:<id>"). */
    public Map<String, Training> trainings = new LinkedHashMap<>();
    /** Named places (arrival point, inn bed, town centre...). */
    public Map<String, Place> places = new LinkedHashMap<>();
    public Tutorial tutorial = new Tutorial();
    /** Town builder palette: key ("wall", "roof"...) -> Hytale block id. Checked against the game on start. */
    public Map<String, String> palette = new LinkedHashMap<>();

    public static final class Leveling {
        /** XP needed to go from level n to n+1 = base + perLevel * n + square * n^2. */
        public int base = 50;
        public int perLevel = 25;
        public double square = 2.0;
        public int maxLevel = 60;
        /** Levels above this still count, but add no more power. */
        public int powerCap = 50;
        public double healthPerLevel = 2.0;
        public double damagePerLevel = 0.015;
        public double staminaPerLevel = 0.5;
        public double manaPerLevel = 1.0;
    }

    public static final class Race {
        public String name = "";
        public String blurb = "";
        /** Model scale: 1.0 = normal, 1.12 = tall elf, 0.82 = short dwarf. */
        public double scale = 1.0;
        public Stats stats = new Stats();
    }

    public static final class PlayerClass {
        public String name = "";
        public String blurb = "";
        public Stats stats = new Stats();
        /** Starter kit: "ItemId" or "ItemId xCount". */
        public List<String> kit = new ArrayList<>();
        /** Talents bought with skill points (Hytale has no Pufferfish's Skills, so we ship our own). */
        public List<Talent> talents = new ArrayList<>();
    }

    public static final class Talent {
        public String id = "";
        public String name = "";
        public String description = "";
        public int cost = 1;
        /** Minimum character level to learn it. */
        public int level = 1;
        /** Talent ids that must be learned first. */
        public List<String> requires = new ArrayList<>();
        public Stats stats = new Stats();
    }

    /** Flat bonuses (health, mana, stamina, armor) and multipliers (damage, speed, mining...). */
    public static final class Stats {
        public double health;
        public double mana;
        public double stamina;
        public double armor;
        public double damage;      // multiplier, 0.10 = +10%
        public double spellPower;  // multiplier
        public double speed;       // multiplier
        public double mining;      // multiplier
        public double luck;

        public Stats plus(Stats o) {
            Stats s = new Stats();
            s.health = health + o.health;
            s.mana = mana + o.mana;
            s.stamina = stamina + o.stamina;
            s.armor = armor + o.armor;
            s.damage = damage + o.damage;
            s.spellPower = spellPower + o.spellPower;
            s.speed = speed + o.speed;
            s.mining = mining + o.mining;
            s.luck = luck + o.luck;
            return s;
        }
    }

    /** A caravan travel stop (Travel Master + where the carts stop). */
    public static final class TravelStop {
        public String name = "";
        /** NPC id of the Travel Master here: talking to them unlocks the stop and opens the travel window. */
        public String master = "";
        /** Place where carts stop / riders are set down. */
        public String place = "";
    }

    public static final class Npc {
        public String name = "";
        public String title = "";
        /** Hytale NPC role/model to use for the body (e.g. a villager role). */
        public String model = "";
        public String place = "";
        /** Line said when the NPC has nothing for you. */
        public String idle = "";
        /** Dialogue shown instead of the idle line (merchants: their wares, trainers: their training). */
        public String dialogue = "";
        /** Walked back to its place when it strays farther than this (0 = never; e.g. the caravan horses). */
        public int leash;
        /** Once this quest is done, the NPC opens {@link #afterDialogue} instead of its usual one (e.g. Wexley's ride). */
        public String afterQuest = "";
        public String afterDialogue = "";
        /** World event after which this NPC is gone (e.g. "caravans_depart": the caravan merchants move on). */
        public String leavesOn = "";
        /** World event before which this NPC isn't there yet (e.g. "capital_built": the capital's gate guard). */
        public String arrivesOn = "";

        /** Is this NPC in the world, given the world events that have happened? */
        public boolean present(java.util.Set<String> events) {
            if (leavesOn != null && !leavesOn.isEmpty() && events.contains(leavesOn)) return false;
            return arrivesOn == null || arrivesOn.isEmpty() || events.contains(arrivesOn);
        }
    }

    public static final class Dialogue {
        public String speaker = "";
        public List<String> text = new ArrayList<>();
        public List<Choice> choices = new ArrayList<>();
        /** False for screens the player must answer (race/class choice). */
        public boolean canClose = true;
    }

    public static final class Choice {
        public String label = "";
        public String tooltip = "";
        /** Actions run in order, e.g. "accept:spiders", "set_race:elf", "dialogue:class", "close". */
        public List<String> actions = new ArrayList<>();
    }

    public static final class Quest {
        public String id = "";
        public String title = "";
        /** NPC who offers it; null/empty = starts automatically when unlocked. */
        public String giver = "";
        /** Dialogue the giver shows to offer the quest (its choice should run "accept:<id>"). */
        public String offer = "";
        /** Offer dialogue used instead when an external leveling mod (Endless Leveling) owns races/classes. */
        public String offerExternal = "";
        /** Dialogue the giver shows while the quest is active. */
        public String waiting = "";
        public List<Objective> objectives = new ArrayList<>();
        /** NPC to return to; empty = completes as soon as the objectives are done. */
        public String turnIn = "";
        /** Dialogue shown on turn-in (its choice should run "turnin:<id>"). */
        public String complete = "";
        /** Turn-in dialogue used instead in Endless Leveling mode (e.g. different screens/hotkeys). */
        public String completeExternal = "";
        public Reward reward = new Reward();
        /**
         * Different groups depending on the player's choices: quest id -> groups, used instead of {@link #spawns}
         * when the player has that quest active or done (e.g. ranged weapon paths train on the archery range).
         */
        public Map<String, List<String>> spawnsIf = new LinkedHashMap<>();
        /** Mob groups spawned when the quest is accepted (and re-spawned if they vanish). */
        public List<String> spawns = new ArrayList<>();
        /** Quest ids that must be done first (default: the previous quest in the list). */
        public List<String> requires;
        /** At least one of these must be done too (e.g. any of the class weapon paths). */
        public List<String> requiresAny = new ArrayList<>();
        /** Only started by a dialogue action ("accept:<id>"), never automatically or by its giver. */
        public boolean manual;
        /** Quests sharing a branch are alternatives: taking one closes the others (abandoning reopens them). */
        public String branch = "";
        /** Part of the tutorial: the player can't leave the starting area until these are done. */
        public boolean tutorial;
        /** Sidebar hint (where to go). */
        public String hint = "";
        /**
         * Place the tracker points at when an objective has no place of its own (2026-12-20: "goblin_breach", kept
         * on the nearest active Goblin Breach by the plugin). Empty = none.
         */
        public String track = "";
        /** Hint used instead in Endless Leveling mode. */
        public String hintExternal = "";
        /** One or two sentences about the quest, shown when it isn't the focused one. */
        public String summary = "";
        /** Items a dialogue "gift:<who>" action hands out while this quest is active (once per player). */
        public Gift gift;
        /** Suggested level (0 = follow the quest chain order); the lowest-level active quest gets the focus. */
        public int level;
        /**
         * Optional side quest (2026-12-23, djsaintg: General Gorrak): it only joins the tracker once accepted (main
         * quests show as soon as they can be picked up). Same level order as main quests; main wins a tie.
         */
        public boolean side;
    }

    public static final class Objective {
        /** talk | kill | collect | reach | event */
        public String type = "";
        /** NPC id (talk), mob tag (kill), item id (collect), place id (reach), event name (event). */
        public String target = "";
        public int count = 1;
        public String label = "";
        /** For collect: take the items on turn-in. */
        public boolean consume = true;
    }

    public static final class Reward {
        public int xp;
        public List<String> items = new ArrayList<>();
        public int skillPoints;
        /** Place id to set as the player's respawn point ("a night of rest"). */
        public String spawnAt = "";
        public String message = "";
        /**
         * Reward items added in a content update: players who finished the quest on an older content
         * version get them on their next join ({@code since} = the content version that added them).
         */
        public LateItems late;
    }

    public static final class CraftShop {
        /** Window title. */
        public String title = "";
        /** Benches whose recipes are sold, as "BenchId:tier" (e.g. "Workbench:1"; tier = the bench level assumed). */
        public List<String> benches = new ArrayList<>();
        /** Coin price = material value x this. */
        public double markup = 1.5;
        /** Only items whose id starts with one of these (empty = everything the benches make). */
        public List<String> include = new ArrayList<>();
    }

    /** A one-time present tied to an active quest: the items, and the dialogue the giver says with them. */
    public static final class Gift {
        public List<String> items = new ArrayList<>();
        public String dialogue = "";
    }

    public static final class LateItems {
        public int since;
        public List<String> items = new ArrayList<>();
        public String message = "";
    }

    public static final class Zone {
        public String id = "";
        public String name = "";
        public int minLevel = 1;
        public int maxLevel = 1;
        /** Axis-aligned areas (x1, z1, x2, z2); a zone can have several. Checked in order, first match wins. */
        public List<int[]> areas = new ArrayList<>();
        /** Alternative to areas: biome/zone names from the world generator that belong to this zone. */
        public List<String> biomes = new ArrayList<>();
        /** Towns are safe: hostile mobs are pushed out. */
        public boolean safe;
        /** Which town's anchor the areas are relative to ("" = Fairford, "capital"). */
        public String town = "";
    }

    /** Paid training: a lasting attribute bonus (Endless Leveling) or a talent point (own leveling). */
    public static final class Training {
        public String name = "";
        public String description = "";
        /** Price in copper (100 copper = 1 silver, 100 silver = 1 gold). */
        public int cost;
        /** Endless Leveling attribute key, e.g. "strength", "defense", "haste". */
        public String attribute = "";
        public double amount;
        /** Player level needed. */
        public int level = 1;
    }

    public static final class MobGroup {
        /** Hytale NPC role id of the mob. */
        public String role = "";
        public String name = "";
        /** Tag that kill objectives count (e.g. "barley_spider"). */
        public String tag = "";
        public String place = "";
        public int count = 1;
        public int spread = 6;
        /** How far from their place the group may roam before being walked back (0 = spread + 6). */
        public int leash;
        /** Fixed spots (dx, dz from the place) instead of random ones in the spread, one per member. */
        public List<int[]> points = new ArrayList<>();
        public int level = 1;
        public double health;
        public boolean boss;
        /**
         * A camp that refills (djsaintg 2026-12-20): missing members come back after {@link #respawnSeconds}, quest or no
         * quest, inside their leash area. Bosses never do this: they only spawn while their quest is active, so once
         * it's done they stay dead.
         */
        public boolean ambient;
        public int respawnSeconds = 120;

        /** The same group with a different head count (topping up a camp). */
        public MobGroup withCount(int n) {
            MobGroup g = new MobGroup();
            g.role = role; g.name = name; g.tag = tag; g.place = place; g.count = n; g.spread = spread; g.leash = leash;
            g.points = points; g.level = level; g.health = health; g.boss = boss; g.ambient = ambient; g.respawnSeconds = respawnSeconds;
            return g;
        }
    }

    public static final class Place {
        public double x, y, z;
        /** Extra shift after the town plan sets x/z (e.g. half a block to stand centred in a 4-wide stall). */
        public double nudgeX, nudgeZ;
        public float yaw;
        public double radius = 6;
        /** Which town's anchor this place is relative to: "" = Fairford, "capital" = the capital (built later). */
        public String town = "";
        /** Out in the wilds (2026-12-23): y is set to the ground there (the world generator's height + 1). */
        public boolean ground;
    }

    public static final class Tutorial {
        /** Place players arrive at on first join. */
        public String arrival = "";
        /** Centre and radius of the area the tutorial keeps players in. */
        public String centre = "";
        public double radius = 72;
        /** Dialogue opened by the first NPC (the ledger: race then class). */
        public String firstDialogue = "";
    }
}
