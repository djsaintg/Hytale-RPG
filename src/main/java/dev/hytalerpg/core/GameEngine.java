package dev.hytalerpg.core;

import dev.hytalerpg.core.PlayerState.QuestStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The whole RPG ruleset: quests, dialogue, tutorial, zones, XP and talents. Every method takes the
 * player's state, changes it, and returns the {@link Effect}s the world should show. Nothing here
 * touches Hytale, so it's fully unit-testable.
 */
public final class GameEngine {
    /** What the engine needs to know about a player's inventory. */
    public interface Inventory {
        int count(String itemId);
    }

    /**
     * An objective target can name several things separated by "|" (2026-12-20: "any copper weapon", "any cooked
     * food"). True if {@code what} is one of them.
     */
    public static boolean matches(String target, String what) {
        if (target == null || what == null) return false;
        if (target.equals(what)) return true;
        if (target.indexOf('|') < 0) return false;
        for (String t : target.split("\\|")) if (t.equals(what)) return true;
        return false;
    }

    /** How many of an objective's target(s) the inventory holds (alternatives added up). */
    public static int countOf(Inventory inv, String target) {
        if (inv == null || target == null) return 0;
        if (target.indexOf('|') < 0) return inv.count(target);
        int n = 0;
        for (String t : target.split("\\|")) n += inv.count(t);
        return n;
    }

    private final Content content;
    private final Leveling leveling;
    /** True when another mod (Endless Leveling) owns levels, races, classes and talents. */
    private boolean externalLeveling;

    public GameEngine(Content content) {
        this.content = content;
        this.leveling = new Leveling(content.leveling);
    }

    public Content content() {
        return content;
    }

    public Leveling leveling() {
        return leveling;
    }

    /** Fairford stands beside the spawn temple: no arrival teleport, the player walks in (route C). */
    private boolean walkIn;

    public void setWalkIn(boolean walkIn) {
        this.walkIn = walkIn;
    }

    public boolean externalLeveling() {
        return externalLeveling;
    }

    /** Hand levels/XP/races/classes/talents to an external mod; quests, dialogue, zones stay ours. */
    public void setExternalLeveling(boolean external) {
        this.externalLeveling = external;
    }

    // ---- joining --------------------------------------------------------------------------------

    public List<Effect> onJoin(PlayerState p) {
        List<Effect> out = new ArrayList<>();
        backfillNewQuests(p);
        out.addAll(lateRewards(p));
        if (!p.joined) {
            p.joined = true;
            Content.Place arrival = content.places.get(content.tutorial.arrival);
            if (arrival != null) {
                // beside the spawn temple the player walks out and finds the town; otherwise they're brought in
                if (!walkIn) out.add(new Effect.Teleport(arrival));
                out.add(new Effect.SetSpawn(arrival));
            }
            Content.Modpack mp = content.modpack;
            boolean hasPack = mp != null && !mp.name.isBlank();
            out.add(new Effect.Title(hasPack ? mp.name : content.name,
                hasPack && !mp.tagline.isBlank() ? mp.tagline : "Your journey begins"));
            if (hasPack && !mp.link.isBlank()) out.add(new Effect.Message(mp.name + ": " + mp.link, "#8fb8e6"));
            startAutoQuests(p, out);
        } else if (!p.spawnPlace.isEmpty() && content.places.containsKey(p.spawnPlace)) {
            out.add(new Effect.SetSpawn(content.places.get(p.spawnPlace)));
        }
        out.add(stats(p));
        out.addAll(trainingEffects(p));
        respawnQuestMobs(p, out);
        out.add(new Effect.RefreshTracker());
        return out;
    }

    /**
     * "gift:<who>": once per player, the items of the first active quest that has a {@code gift}, with that gift's
     * dialogue. Already given -> dialogue "<who>_again"; no quest with a gift active -> "<who>_none".
     */
    private boolean gift(PlayerState p, String who, List<Effect> out) {
        String flag = "gift:" + who;
        if (p.flags.contains(flag)) return show(who + "_again", out);
        for (Content.Quest q : content.quests) {
            if (q.gift == null || p.status(q.id) != QuestStatus.ACTIVE) continue;
            p.flags.add(flag);
            for (String item : q.gift.items) out.add(parseItem(item, false));
            out.add(new Effect.RefreshTracker());
            return show(q.gift.dialogue, out);
        }
        return show(who + "_none", out);
    }

    /** Another quest of the same branch was taken (active or done), so this alternative is closed. */
    boolean branchTaken(PlayerState p, Content.Quest q) {
        if (q.branch == null || q.branch.isEmpty() || p.status(q.id) != null) return false;
        for (Content.Quest o : content.quests) {
            if (o != q && q.branch.equals(o.branch) && p.status(o.id) != null) return true;
        }
        return false;
    }

    /** Items a content update added to rewards of quests this player had already finished. */
    List<Effect> lateRewards(PlayerState p) {
        List<Effect> out = new ArrayList<>();
        for (Content.Quest q : content.quests) {
            Content.LateItems late = q.reward == null ? null : q.reward.late;
            if (late == null || late.since <= p.contentSeen || p.status(q.id) != QuestStatus.DONE) continue;
            for (String item : late.items) out.add(parseItem(item, false));
            out.add(new Effect.Message(late.message.isEmpty() ? q.title + ": you've been sent something you were owed." : late.message, "#7fd7ff"));
        }
        p.contentSeen = Math.max(p.contentSeen, content.contentVersion);
        return out;
    }

    /**
     * A content update can insert a quest before ones the player has already finished (e.g. a new tutorial
     * step). Such a quest counts as done, so old saves aren't sent back (or leashed) to it.
     */
    void backfillNewQuests(PlayerState p) {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int i = 0; i < content.quests.size(); i++) {
                Content.Quest q = content.quests.get(i);
                if (p.status(q.id) != null || p.flags.contains("redo:" + q.id)) continue;   // /rpgredo reopened it
                for (int j = 0; j < content.quests.size(); j++) {
                    Content.Quest later = content.quests.get(j);
                    List<String> req = later.requires != null ? later.requires
                        : j == 0 ? List.of() : List.of(content.quests.get(j - 1).id);
                    boolean needed = req.contains(q.id) || (later.requiresAny != null && !later.requiresAny.isEmpty()
                        && later.requiresAny.get(0).equals(q.id)
                        && later.requiresAny.stream().noneMatch(r -> p.status(r) == QuestStatus.DONE));
                    if (needed && p.status(later.id) == QuestStatus.DONE) {
                        p.quests.put(q.id, QuestStatus.DONE);
                        changed = true;
                        break;
                    }
                }
            }
        }
    }

    /**
     * Testing (/rpgredo): forgets a quest so it can be taken again, and keeps {@link #backfillNewQuests} from marking
     * it done (it would, if a later quest is already done). False if there's no such quest.
     */
    public boolean redo(PlayerState p, String questId) {
        if (quest(questId) == null) return false;
        p.quests.remove(questId);
        p.progress.keySet().removeIf(k -> k.startsWith(questId + "/"));
        p.flags.add("redo:" + questId);
        return true;
    }

    // ---- talking to NPCs ------------------------------------------------------------------------

    public List<Effect> onInteract(PlayerState p, String npcId, Inventory inv) {
        List<Effect> out = new ArrayList<>();
        Content.Npc npc = content.npcs.get(npcId);
        if (npc == null) {
            return out;
        }
        // 1. "talk to X" objectives
        for (Content.Quest q : content.quests) {
            if (p.status(q.id) != QuestStatus.ACTIVE) {
                continue;
            }
            for (int i = 0; i < q.objectives.size(); i++) {
                Content.Objective o = q.objectives.get(i);
                if (o.type.equals("talk") && o.target.equals(npcId) && p.progressOf(q.id, i) < o.count) {
                    p.setProgress(q.id, i, o.count);
                    // turning in to the NPC we're talking to: no "return to X" line, the turn-in opens below
                    checkComplete(p, q, out, npcId.equals(q.turnIn));
                }
            }
        }
        // 2. turn-ins (collect objectives are checked against the inventory now)
        for (Content.Quest q : content.quests) {
            if (!npcId.equals(q.turnIn)) {
                continue;
            }
            if (p.status(q.id) == QuestStatus.ACTIVE && collectReady(p, q, inv)) {
                markCollectDone(p, q);
                checkComplete(p, q, out);
            }
            if (p.status(q.id) == QuestStatus.READY) {
                show(completeOf(q), out);
                return out;
            }
        }
        // 3. quest in progress from this giver
        for (Content.Quest q : content.quests) {
            QuestStatus st = p.status(q.id);
            if (st == QuestStatus.ACTIVE && (npcId.equals(q.giver) || npcId.equals(q.turnIn)) && !q.waiting.isEmpty()) {
                show(q.waiting, out);
                return out;
            }
        }
        // 4. new quest on offer
        for (Content.Quest q : content.quests) {
            if (npcId.equals(q.giver) && isAvailable(p, q)) {
                show(externalLeveling && !q.offerExternal.isEmpty() ? q.offerExternal : q.offer, out);
                return out;
            }
        }
        if (!out.isEmpty()) {
            return out;
        }
        // a Travel Master: this stop is unlocked by talking to them here, then the travel window opens
        for (var stop : content.travel.entrySet()) {
            if (!npcId.equals(stop.getValue().master)) continue;
            out.addAll(unlockTravel(p, stop.getKey()));
            out.add(new Effect.OpenTravel(stop.getKey()));
            return out;
        }
        if (npc.afterQuest != null && !npc.afterQuest.isEmpty() && p.status(npc.afterQuest) == QuestStatus.DONE
                && npc.afterDialogue != null && !npc.afterDialogue.isEmpty()) {
            show(npc.afterDialogue, out);
            return out;
        }
        if (npc.dialogue != null && !npc.dialogue.isEmpty()) {
            show(npc.dialogue, out);
            return out;
        }
        out.add(new Effect.Message(npc.name + ": " + npc.idle, "#e6e9ee"));
        return out;
    }

    /** Marks a travel stop as discovered for this player (flag "travel:<id>"); a message the first time. */
    public List<Effect> unlockTravel(PlayerState p, String stopId) {
        Content.TravelStop s = content.travel.get(stopId);
        if (s == null || !p.flags.add("travel:" + stopId)) return List.of();
        return List.of(new Effect.Message("New travel point: " + s.name, "#7fd7ff"), new Effect.Sound("SFX_Discovery_Z1_Medium"));
    }

    /** The travel stops this player has discovered, in content order. */
    public List<String> unlockedStops(PlayerState p) {
        List<String> out = new ArrayList<>();
        for (String id : content.travel.keySet()) if (p.flags.contains("travel:" + id)) out.add(id);
        return out;
    }

    /** A button in a dialogue window was clicked. */
    public List<Effect> onChoice(PlayerState p, String dialogueId, int choice, Inventory inv) {
        List<Effect> out = new ArrayList<>();
        Content.Dialogue d = content.dialogues.get(dialogueId);
        if (d == null || choice < 0 || choice >= d.choices.size()) {
            return out;
        }
        boolean opened = false;
        for (String action : d.choices.get(choice).actions) {
            opened |= runAction(p, action, inv, out);
        }
        if (!opened) {
            out.add(new Effect.CloseDialogue());
        }
        return out;
    }

    /** Returns true if the action opened another dialogue or window (so the dialogue isn't closed after it). */
    private boolean runAction(PlayerState p, String action, Inventory inv, List<Effect> out) {
        int colon = action.indexOf(':');
        String verb = colon < 0 ? action : action.substring(0, colon);
        String arg = colon < 0 ? "" : action.substring(colon + 1);
        switch (verb) {
            case "dialogue" -> {
                return show(arg, out);
            }
            case "close" -> out.add(new Effect.CloseDialogue());
            case "accept" -> accept(p, quest(arg), out);
            case "turnin" -> turnIn(p, quest(arg), inv, out);
            case "set_race" -> {
                if (content.races.containsKey(arg) && !p.hasRace()) {
                    p.race = arg;
                    out.add(new Effect.Message("You are a " + content.races.get(arg).name + ".", "#6fcf73"));
                    out.add(stats(p));
                }
            }
            case "set_class" -> {
                Content.PlayerClass c = content.classes.get(arg);
                if (c != null && !p.hasClass()) {
                    p.playerClass = arg;
                    for (String item : c.kit) {
                        out.add(parseItem(item, false));
                    }
                    out.add(new Effect.Message("You are a " + c.name + ". Your starter kit is in your inventory.", "#6fcf73"));
                    out.add(stats(p));
                }
            }
            case "event" -> out.addAll(onEvent(p, arg));
            case "flag" -> p.flags.add(arg);
            case "world" -> out.add(new Effect.WorldEvent(arg));
            case "give" -> out.add(parseItem(arg, false));
            // no CloseDialogue first: closing (SetPage None) and opening in the same tick let the client's close
            // reply dismiss the new window, so it never showed (2026-12-20). Opening a page replaces the dialogue.
            case "shop" -> {
                out.add(new Effect.OpenShop(arg));
                return true;   // a window replaced the dialogue: onChoice mustn't close it again (that shut the shop at once)
            }
            case "train" -> train(p, arg, inv, out);
            case "gift" -> {
                return gift(p, arg, out);
            }
            case "abandon" -> {
                Content.Quest q = quest(arg);
                if (q != null && p.status(q.id) != QuestStatus.DONE) {
                    p.quests.remove(q.id);
                    for (int i = 0; i < q.objectives.size(); i++) p.progress.remove(q.id + "/" + i);
                    out.add(new Effect.Message("Quest abandoned: " + q.title, "#ff9b6a"));
                    out.add(new Effect.RefreshTracker());
                }
            }
            // no CloseDialogue first: closing (SetPage None) and opening in the same tick let the client's close
            // reply dismiss the new window, so it never showed (2026-12-20). Opening a page replaces the dialogue.
            case "craft" -> {
                out.add(new Effect.OpenCraftShop(arg));
                return true;   // same as "shop"
            }
            case "rent" -> rent(p, "same".equals(arg) ? p.lastRentalTier : arg, out);
            case "checkout" -> out.add(new Effect.CheckOut());
            case "innupgrade" -> {
                // the morning pop-up's "upgrade": the room types they don't have (one dialogue per current tier)
                String t = p.lastRentalTier == null || p.lastRentalTier.isEmpty() ? "copper" : p.lastRentalTier;
                return show("inn_upgrade_" + t, out);
            }
            case "directions" -> {
                int bar = arg.indexOf('|');
                String place = bar < 0 ? arg : arg.substring(0, bar);
                if (content.places.containsKey(place)) out.add(new Effect.Directions(place, bar < 0 ? place : arg.substring(bar + 1)));
            }
            case "open" -> {
                // a game screen: "identity" (race + class), "character", "talents"
                out.add(new Effect.CloseDialogue());
                out.add(new Effect.OpenScreen(arg));
            }
            default -> out.add(new Effect.Message("[RPG] unknown action: " + action, "#ff6060"));
        }
        return false;
    }

    // ---- quests -----------------------------------------------------------------------------------

    public boolean isAvailable(PlayerState p, Content.Quest q) {
        if (p.status(q.id) != null || branchTaken(p, q)) {
            return false;
        }
        if (q.requiresAny != null && !q.requiresAny.isEmpty()
                && q.requiresAny.stream().noneMatch(r -> p.status(r) == QuestStatus.DONE)) {
            return false;
        }
        List<String> req = q.requires;
        if (req == null) {
            int i = content.quests.indexOf(q);
            req = i <= 0 ? List.of() : List.of(content.quests.get(i - 1).id);
        }
        for (String r : req) {
            if (p.status(r) != QuestStatus.DONE) {
                return false;
            }
        }
        return true;
    }

    private void accept(PlayerState p, Content.Quest q, List<Effect> out) {
        if (q == null || !isAvailable(p, q)) {
            return;
        }
        p.quests.put(q.id, QuestStatus.ACTIVE);
        for (int i = 0; i < q.objectives.size(); i++) {
            p.setProgress(q.id, i, 0);
        }
        out.add(new Effect.Message("Quest started: " + q.title, "#e0b85a"));
        spawnFor(p, q, out);
        checkComplete(p, q, out);
        out.add(new Effect.RefreshTracker());
    }

    private void startAutoQuests(PlayerState p, List<Effect> out) {
        for (Content.Quest q : content.quests) {
            if ((q.giver == null || q.giver.isEmpty()) && !q.manual && isAvailable(p, q)) {
                accept(p, q, out);
            }
        }
    }

    private void checkComplete(PlayerState p, Content.Quest q, List<Effect> out) {
        checkComplete(p, q, out, false);
    }

    private void checkComplete(PlayerState p, Content.Quest q, List<Effect> out, boolean quiet) {
        if (p.status(q.id) != QuestStatus.ACTIVE) {
            return;
        }
        for (int i = 0; i < q.objectives.size(); i++) {
            if (p.progressOf(q.id, i) < q.objectives.get(i).count && !q.objectives.get(i).type.equals("collect")) {
                return;
            }
            if (q.objectives.get(i).type.equals("collect") && p.progressOf(q.id, i) < q.objectives.get(i).count) {
                return;
            }
        }
        if (q.turnIn == null || q.turnIn.isEmpty()) {
            p.quests.put(q.id, QuestStatus.READY);
            finish(p, q, out);
        } else {
            p.quests.put(q.id, QuestStatus.READY);
            if (quiet) {
                out.add(new Effect.RefreshTracker());
                return;
            }
            Content.Npc npc = content.npcs.get(q.turnIn);
            out.add(new Effect.Message(q.title + ": return to " + (npc == null ? q.turnIn : npc.name) + ".", "#6fcf73"));
            out.add(new Effect.Sound("SFX_Discovery_Z1_Medium"));
            out.add(new Effect.RefreshTracker());
        }
    }

    private void turnIn(PlayerState p, Content.Quest q, Inventory inv, List<Effect> out) {
        if (q == null || p.status(q.id) != QuestStatus.READY) {
            return;
        }
        for (Content.Objective o : q.objectives) {
            if (o.type.equals("collect") && o.consume) {
                if (inv != null && countOf(inv, o.target) < o.count) {
                    p.quests.put(q.id, QuestStatus.ACTIVE);
                    out.add(new Effect.Message("You need " + o.count + " " + o.label + ".", "#ff9b6a"));
                    return;
                }
                out.add(new Effect.TakeItem(o.target, o.count));
            }
        }
        finish(p, q, out);
    }

    private void finish(PlayerState p, Content.Quest q, List<Effect> out) {
        p.quests.put(q.id, QuestStatus.DONE);
        Content.Reward r = q.reward;
        out.add(new Effect.Title("Quest complete", q.title));
        long coins = 0;
        for (String item : r.items) {
            Effect give = parseItem(item, false);
            if (give instanceof Effect.GiveItem g && coinValue(g.itemId()) > 0) {
                coins += (long) g.count() * coinValue(g.itemId());   // money goes to the wallet, not the bag
            } else {
                out.add(give);
            }
        }
        if (coins > 0) {
            p.copper += coins;
            out.add(new Effect.Message("+" + money((int) coins), "#e0b85a"));
        }
        if (r.skillPoints > 0 && !externalLeveling) {
            p.skillPoints += r.skillPoints;
            out.add(new Effect.Message("+" + r.skillPoints + " skill point" + (r.skillPoints > 1 ? "s" : "")
                + ". Open your talents with /rpg talents.", "#7fd7ff"));
        }
        if (!r.spawnAt.isEmpty() && content.places.containsKey(r.spawnAt)) {
            p.spawnPlace = r.spawnAt;
            out.add(new Effect.SetSpawn(content.places.get(r.spawnAt)));
        }
        if (!r.message.isEmpty()) {
            out.add(new Effect.Message(r.message, "#7fd7ff"));
        }
        out.addAll(addXp(p, r.xp));
        boolean wasTutorial = q.tutorial;
        startAutoQuests(p, out);
        if (wasTutorial && !inTutorial(p)) {
            out.add(new Effect.TutorialComplete());
            out.add(new Effect.Title("Training complete", "The road is open"));
        }
        out.add(new Effect.RefreshTracker());
    }

    private boolean collectReady(PlayerState p, Content.Quest q, Inventory inv) {
        boolean any = false;
        for (int i = 0; i < q.objectives.size(); i++) {
            Content.Objective o = q.objectives.get(i);
            if (o.type.equals("collect")) {
                any = true;
                if (inv == null || countOf(inv, o.target) < o.count) {
                    return false;
                }
            } else if (p.progressOf(q.id, i) < o.count) {
                return false;
            }
        }
        return any;
    }

    /**
     * About once a second (2026-12-20): "have the item" objectives follow the inventory live, so the tracker counts
     * up as you gather/cook, and once everything is done the quest says to return to the giver. (Before, they were
     * only checked when talking to the turn-in NPC, so the tracker sat at 0 and looked broken.) Turn-in still
     * re-checks consumed items.
     */
    public List<Effect> onInventory(PlayerState p, Inventory inv) {
        List<Effect> out = new ArrayList<>();
        if (inv == null) return out;
        for (Content.Quest q : content.quests) {
            if (p.status(q.id) != QuestStatus.ACTIVE) continue;
            boolean changed = false;
            for (int i = 0; i < q.objectives.size(); i++) {
                Content.Objective o = q.objectives.get(i);
                if (o.type.equals("craft")) {
                    // made before the quest was taken (the crafting quests open together, so you may have built
                    // the furnace already), or simply holding one: counts (djsaintg 2026-12-20)
                    int have = Math.min(o.count, craftedOf(p, o.target) + countOf(inv, o.target));
                    if (have > p.progressOf(q.id, i)) {
                        p.setProgress(q.id, i, have);
                        changed = true;
                    }
                    continue;
                }
                if (!o.type.equals("collect")) continue;
                int have = Math.min(o.count, countOf(inv, o.target));
                if (have != p.progressOf(q.id, i)) {
                    p.setProgress(q.id, i, have);
                    changed = true;
                }
            }
            if (changed) {
                out.add(new Effect.RefreshTracker());
                checkComplete(p, q, out);
            }
        }
        return out;
    }

    private static int craftedOf(PlayerState p, String target) {
        if (p.crafted == null || p.crafted.isEmpty()) return 0;
        int n = 0;
        for (var e : p.crafted.entrySet()) if (matches(target, e.getKey())) n += e.getValue();
        return n;
    }

    private void markCollectDone(PlayerState p, Content.Quest q) {
        for (int i = 0; i < q.objectives.size(); i++) {
            if (q.objectives.get(i).type.equals("collect")) {
                p.setProgress(q.id, i, q.objectives.get(i).count);
            }
        }
    }

    // ---- world events -------------------------------------------------------------------------------

    /** The player killed a mob carrying {@code tag} (its mob-group tag or role id). */
    public List<Effect> onKill(PlayerState p, String tag, int mobLevel) {
        List<Effect> out = new ArrayList<>(progressType(p, "kill", tag));
        return out;
    }

    /**
     * The player made something (2026-12-20): {@code qty} of {@code itemId}, at a bench or bought from a guild
     * craftsman. Moves "craft" objectives on by that many.
     */
    public List<Effect> onCraft(PlayerState p, String itemId, int qty) {
        List<Effect> out = new ArrayList<>();
        if (p.crafted == null) p.crafted = new java.util.LinkedHashMap<>();
        p.crafted.merge(itemId, Math.max(1, qty), Integer::sum);
        for (Content.Quest q : content.quests) {
            if (p.status(q.id) != QuestStatus.ACTIVE) continue;
            for (int i = 0; i < q.objectives.size(); i++) {
                Content.Objective o = q.objectives.get(i);
                if (!o.type.equals("craft") || !matches(o.target, itemId) || p.progressOf(q.id, i) >= o.count) continue;
                p.setProgress(q.id, i, Math.min(o.count, p.progressOf(q.id, i) + Math.max(1, qty)));
                out.add(new Effect.RefreshTracker());
                checkComplete(p, q, out);
            }
        }
        return out;
    }

    /** A named game event happened (e.g. "character_created", "ability_used"). */
    public List<Effect> onEvent(PlayerState p, String name) {
        return progressType(p, "event", name);
    }

    private List<Effect> progressType(PlayerState p, String type, String target) {
        List<Effect> out = new ArrayList<>();
        for (Content.Quest q : content.quests) {
            if (p.status(q.id) != QuestStatus.ACTIVE) {
                continue;
            }
            for (int i = 0; i < q.objectives.size(); i++) {
                Content.Objective o = q.objectives.get(i);
                if (o.type.equals(type) && matches(o.target, target) && p.progressOf(q.id, i) < o.count) {
                    p.setProgress(q.id, i, p.progressOf(q.id, i) + 1);
                    out.add(new Effect.RefreshTracker());
                    checkComplete(p, q, out);
                }
            }
        }
        return out;
    }

    /**
     * Called about once a second with the player's position. Handles zone titles, "reach" objectives
     * and the tutorial leash.
     */
    public List<Effect> onMove(PlayerState p, double x, double y, double z, String biome) {
        List<Effect> out = new ArrayList<>();
        Content.Zone zone = zoneAt(x, z, biome);
        String id = zone == null ? "" : zone.id;
        if (zone != null && !id.equals(p.zone)) {
            p.zone = id;
            String levels = zone.minLevel == zone.maxLevel ? "Level " + zone.minLevel
                : "Levels " + zone.minLevel + "-" + zone.maxLevel;
            out.add(new Effect.Title(zone.name, zone.safe ? levels + " - Safe haven" : levels));
        }
        for (Content.Quest q : content.quests) {
            if (p.status(q.id) != QuestStatus.ACTIVE) {
                continue;
            }
            for (int i = 0; i < q.objectives.size(); i++) {
                Content.Objective o = q.objectives.get(i);
                if (o.type.equals("reach") && p.progressOf(q.id, i) < o.count) {
                    Content.Place pl = content.places.get(o.target);
                    if (pl != null && dist2(pl, x, z) <= pl.radius * pl.radius) {
                        p.setProgress(q.id, i, o.count);
                        out.add(new Effect.RefreshTracker());
                        checkComplete(p, q, out);
                    }
                }
            }
        }
        Content.Place centre = content.places.get(content.tutorial.centre);
        if (centre != null && dist2(centre, x, z) <= content.tutorial.radius * content.tutorial.radius) p.flags.add("in_town");
        // the leash only holds once you've been in town (a player walking in from the spawn temple isn't pulled)
        if (inTutorial(p) && p.flags.contains("in_town")) {
            Content.Place c = centre;
            if (c != null && dist2(c, x, z) > content.tutorial.radius * content.tutorial.radius) {
                out.add(new Effect.Teleport(c));
                out.add(new Effect.Message("Finish your training before leaving town.", "#ffd36a"));
            }
        }
        return out;
    }

    public Content.Zone zoneAt(double x, double z, String biome) {
        for (Content.Zone zone : content.zones) {
            for (int[] a : zone.areas) {
                if (x >= Math.min(a[0], a[2]) && x <= Math.max(a[0], a[2]) && z >= Math.min(a[1], a[3]) && z <= Math.max(a[1], a[3])) {
                    return zone;
                }
            }
        }
        if (biome != null && !biome.isEmpty()) {
            for (Content.Zone zone : content.zones) {
                if (zone.biomes.contains(biome)) {
                    return zone;
                }
            }
        }
        return null;
    }

    public boolean inTutorial(PlayerState p) {
        for (Content.Quest q : content.quests) {
            if (q.tutorial && p.status(q.id) != QuestStatus.DONE && !branchTaken(p, q)) {
                return true;
            }
        }
        return false;
    }

    // ---- XP and talents ---------------------------------------------------------------------------

    public List<Effect> addXp(PlayerState p, int amount) {
        List<Effect> out = new ArrayList<>();
        if (externalLeveling) {
            if (amount > 0) out.add(new Effect.GrantXp(amount));
            out.add(new Effect.RefreshTracker());
            return out;
        }
        int gained = leveling.addXp(p, amount);
        if (gained > 0) {
            p.skillPoints += gained;
            out.add(new Effect.LevelUp(p.level));
            out.add(new Effect.Title("Level up!", "You are now level " + p.level));
            out.add(new Effect.Sound("SFX_Discovery_Z1_Short"));
            out.add(new Effect.Message("+" + gained + " skill point" + (gained > 1 ? "s" : "") + " (/rpg talents)", "#7fd7ff"));
            out.add(stats(p));
        }
        out.add(new Effect.RefreshTracker());
        return out;
    }

    /** Talents the player could learn right now (enough points, level, prerequisites). */
    public List<Content.Talent> learnable(PlayerState p) {
        List<Content.Talent> list = new ArrayList<>();
        Content.PlayerClass c = content.classes.get(p.playerClass);
        if (c == null) {
            return list;
        }
        for (Content.Talent t : c.talents) {
            if (!p.talents.contains(t.id) && p.skillPoints >= t.cost && p.level >= t.level && p.talents.containsAll(t.requires)) {
                list.add(t);
            }
        }
        return list;
    }

    public List<Effect> learn(PlayerState p, String talentId) {
        List<Effect> out = new ArrayList<>();
        for (Content.Talent t : learnable(p)) {
            if (t.id.equals(talentId)) {
                p.skillPoints -= t.cost;
                p.talents.add(t.id);
                out.add(new Effect.Message("Learned " + t.name + ".", "#6fcf73"));
                out.add(stats(p));
                out.add(new Effect.RefreshTracker());
                out.addAll(onEvent(p, "talent_learned"));
                return out;
            }
        }
        out.add(new Effect.Message("You can't learn that yet.", "#ff9b6a"));
        return out;
    }

    /** Race + class + level + talents. */
    public Effect.ApplyStats stats(PlayerState p) {
        Content.Stats s = leveling.totalStats(content, p);
        Content.PlayerClass c = content.classes.get(p.playerClass);
        if (c != null) {
            for (Content.Talent t : c.talents) {
                if (p.talents.contains(t.id)) {
                    s = s.plus(t.stats);
                }
            }
        }
        return new Effect.ApplyStats(s, leveling.scale(content, p));
    }

    // ---- quest mobs -----------------------------------------------------------------------------------

    /** Groups that should currently exist for this player (the Hytale layer spawns missing ones). */
    public List<String> wantedGroups(PlayerState p) {
        List<String> wanted = new ArrayList<>();
        for (Content.Quest q : content.quests) {
            if (p.status(q.id) == QuestStatus.ACTIVE) {
                wanted.addAll(spawnsOf(p, q));
            }
        }
        return wanted;
    }

    private void respawnQuestMobs(PlayerState p, List<Effect> out) {
        for (String g : wantedGroups(p)) {
            Content.MobGroup group = content.mobGroups.get(g);
            if (group != null) {
                out.add(new Effect.SpawnGroup(g, group));
            }
        }
    }

    /** The groups this quest spawns for this player (its spawnsIf entry for a quest they've taken, else spawns). */
    List<String> spawnsOf(PlayerState p, Content.Quest q) {
        for (var e : q.spawnsIf.entrySet()) {
            QuestStatus st = p.status(e.getKey());
            if (st == QuestStatus.ACTIVE || st == QuestStatus.DONE || st == QuestStatus.READY) return e.getValue();
        }
        return q.spawns;
    }

    private void spawnFor(PlayerState p, Content.Quest q, List<Effect> out) {
        for (String g : spawnsOf(p, q)) {
            Content.MobGroup group = content.mobGroups.get(g);
            if (group != null) {
                out.add(new Effect.SpawnGroup(g, group));
            }
        }
    }

    // ---- tracker ----------------------------------------------------------------------------------

    /** What the quest tracker HUD shows: the current quest, its objectives with counts, and a hint. */
    /**
     * Everything the tracker shows: every active quest and every quest waiting to be picked up, focused one
     * first. Focus = tutorial first, then the lowest suggested level, then main story before side quests at the
     * same level, then the quest chain's own order. Main-story quests show up as soon as they can be picked up
     * ("Talk to ..."); side quests ("side": true) only join the tracker once accepted (djsaintg 2026-12-23).
     */
    public Tracker tracker(PlayerState p) {
        List<Tracker.Entry> active = new ArrayList<>(), waiting = new ArrayList<>();
        List<Integer> activeKeys = new ArrayList<>(), waitingKeys = new ArrayList<>();
        for (int idx = 0; idx < content.quests.size(); idx++) {
            Content.Quest q = content.quests.get(idx);
            QuestStatus st = p.status(q.id);
            int key = (q.tutorial ? -1_000_000 : 0) + q.level * 1000 + (q.side ? 500 : 0) + idx;   // < 500 quests
            if (st == QuestStatus.ACTIVE || st == QuestStatus.READY) {
                List<Tracker.Line> lines = new ArrayList<>();
                double[] target = null;
                if (st == QuestStatus.READY && q.turnIn != null && !q.turnIn.isEmpty()) {
                    lines.add(new Tracker.Line("Return to " + npcName(q.turnIn), false));
                    target = npcPlace(q.turnIn);
                } else {
                    for (int i = 0; i < q.objectives.size(); i++) {
                        Content.Objective o = q.objectives.get(i);
                        int have = p.progressOf(q.id, i);
                        String text = o.count > 1 ? o.label + ": " + Math.min(have, o.count) + "/" + o.count : o.label;
                        lines.add(new Tracker.Line(text, have >= o.count));
                        if (target == null && have < o.count) target = objectivePlace(p, o, q);
                    }
                }
                insert(active, activeKeys, key, new Tracker.Entry(q.id, q.title, summaryOf(q), lines, hintOf(q), target, false, ""));
            } else if (!q.side && isAvailable(p, q) && q.giver != null && !q.giver.isEmpty()) {
                insert(waiting, waitingKeys, key, new Tracker.Entry(q.id, q.title, summaryOf(q),
                    List.of(new Tracker.Line("Talk to " + npcName(q.giver), false)), hintOf(q), npcPlace(q.giver), true, ""));
            }
        }
        List<Tracker.Entry> all = new ArrayList<>(active);
        // with nothing active, the next quest to pick up takes the focus (and the arrow)
        all.addAll(waiting);
        return new Tracker(all, p.level, leveling.barFill(p), p.skillPoints);
    }

    private static void insert(List<Tracker.Entry> list, List<Integer> keys, int key, Tracker.Entry e) {
        int i = 0;
        while (i < keys.size() && keys.get(i) <= key) i++;
        list.add(i, e);
        keys.add(i, key);
    }


    /** Turn-in dialogue for the current mode (Endless Leveling can have its own). */
    String completeOf(Content.Quest q) {
        return externalLeveling && q.completeExternal != null && !q.completeExternal.isEmpty() ? q.completeExternal : q.complete;
    }

    /** Tracker hint for the current mode. */
    String hintOf(Content.Quest q) {
        return externalLeveling && q.hintExternal != null && !q.hintExternal.isEmpty() ? q.hintExternal : q.hint;
    }

    private String summaryOf(Content.Quest q) {
        return q.summary == null || q.summary.isEmpty() ? hintOf(q) : q.summary;
    }

    /** Where an objective happens: the NPC to talk to, the mobs' camp, the place to reach. */
    private double[] objectivePlace(PlayerState p, Content.Objective o, Content.Quest q) {
        switch (o.type) {
            case "talk":
                return npcPlace(o.target);
            case "reach":
                return placeXyz(o.target);
            case "kill":
            case "collect":
                // the group this player is actually fighting (e.g. the archery range for ranged paths)
                for (String gid : spawnsOf(p, q)) {
                    Content.MobGroup g = content.mobGroups.get(gid);
                    if (g != null && o.target.equals(g.tag)) return placeXyz(g.place);
                }
                for (Content.MobGroup g : content.mobGroups.values()) {
                    if (o.target.equals(g.tag)) return placeXyz(g.place);
                }
                return reachPlaceOf(q);   // e.g. "role:Golem_Crystal_Earth" at the Forgotten Temple Gateway
            case "event":
                return reachPlaceOf(q);
            default:
                return null;
        }
    }

    /** The place of the quest's first "reach" objective (where its game-world mobs / events are). */
    private double[] reachPlaceOf(Content.Quest q) {
        if (q.track != null && !q.track.isEmpty() && content.places.containsKey(q.track)) return placeXyz(q.track);
        for (Content.Objective o : q.objectives) if (o.type.equals("reach")) return placeXyz(o.target);
        return null;
    }

    private double[] npcPlace(String npcId) {
        Content.Npc n = content.npcs.get(npcId);
        return n == null ? null : placeXyz(n.place);
    }

    private double[] placeXyz(String placeId) {
        Content.Place pl = placeId == null ? null : content.places.get(placeId);
        return pl == null ? null : new double[] {pl.x, pl.y, pl.z};
    }

    // ---- money (100 copper = 1 silver, 100 silver = 1 gold) ----------------------------------------

    public static final String COPPER = "Rpg_Coin_Copper", SILVER = "Rpg_Coin_Silver", GOLD = "Rpg_Coin_Gold";

    /** Everything the player carries, in copper. */
    public static int wallet(Inventory inv) {
        return inv.count(COPPER) + 100 * inv.count(SILVER) + 10000 * inv.count(GOLD);
    }

    /** "1g 2s 30c" style. */
    /** Capital inn prices in copper (djsaintg 2026-12-20): 5 copper, 1 silver, 1 gold a night. */
    public static int roomPrice(String tier) {
        return switch (tier == null ? "" : tier) {
            case "copper" -> 5;
            case "silver" -> 100;
            case "gold" -> 10000;
            default -> -1;
        };
    }

    private void rent(PlayerState p, String tier, List<Effect> out) {
        int price = roomPrice(tier);
        if (price < 0) return;
        if (p.copper < price) {
            out.add(new Effect.Message("You can't afford that room (" + money(price) + " a night).", "#ff9b6a"));
            return;
        }
        p.copper -= price;
        out.add(new Effect.Message("-" + money(price), "#e0b85a"));
        out.add(new Effect.RentRoom(tier));
    }

    /** A dialogue by id, as effects (for the plugin's own pop-ups, e.g. the inn's morning call). */
    public List<Effect> dialogue(String id) {
        List<Effect> out = new ArrayList<>();
        show(id, out);
        return out;
    }

    public static String money(int copper) {
        int g = copper / 10000, s = copper / 100 % 100, c = copper % 100;
        StringBuilder b = new StringBuilder();
        if (g > 0) b.append(g).append("g ");
        if (s > 0) b.append(s).append("s ");
        if (c > 0 || b.length() == 0) b.append(c).append("c");
        return b.toString().strip();
    }

    /** Spends {@code cost} copper from the wallet; false (nothing spent) if there isn't enough. */
    public static boolean spend(PlayerState p, long cost) {
        if (p.copper < cost) return false;
        p.copper -= cost;
        return true;
    }

    /** Copper value of a coin item (0 = not a coin). */
    public static int coinValue(String itemId) {
        return switch (itemId) {
            case COPPER -> 1;
            case SILVER -> 100;
            case GOLD -> 10000;
            default -> 0;
        };
    }

    /**
     * WoW-style money: any coin items in the inventory (loot, sold goods...) go into the wallet. Called every
     * second by the plugin; returns the effects (take the coins, a small "+1s 20c" line) or nothing.
     */
    public List<Effect> bankCoins(PlayerState p, Inventory inv) {
        List<Effect> out = new ArrayList<>();
        if (inv == null) return out;
        long gained = 0;
        for (String coin : new String[] {COPPER, SILVER, GOLD}) {
            int n = inv.count(coin);
            if (n <= 0) continue;
            out.add(new Effect.TakeItem(coin, n));
            gained += (long) n * coinValue(coin);
        }
        if (gained > 0) {
            p.copper += gained;
            out.add(new Effect.Message("+" + money((int) Math.min(Integer.MAX_VALUE, gained)), "#e0b85a"));
            out.add(new Effect.RefreshTracker());
        }
        return out;
    }

    /**
     * Pays {@code cost} copper: takes all the player's coins and gives the change back in the largest coins
     * (so any mix of copper, silver and gold works). Returns false (and changes nothing) if they can't afford it.
     */
    static boolean pay(Inventory inv, int cost, List<Effect> out) {
        int have = wallet(inv);
        if (have < cost) return false;
        for (String coin : new String[] {COPPER, SILVER, GOLD}) {
            int n = inv.count(coin);
            if (n > 0) out.add(new Effect.TakeItem(coin, n));
        }
        int change = have - cost;
        if (change / 10000 > 0) out.add(new Effect.GiveItem(GOLD, change / 10000));
        if (change / 100 % 100 > 0) out.add(new Effect.GiveItem(SILVER, change / 100 % 100));
        if (change % 100 > 0) out.add(new Effect.GiveItem(COPPER, change % 100));
        return true;
    }

    private void train(PlayerState p, String id, Inventory inv, List<Effect> out) {
        Content.Training t = content.trainings.get(id);
        if (t == null) {
            out.add(new Effect.Message("[RPG] unknown training: " + id, "#ff6060"));
            return;
        }
        if (p.trainings.contains(id)) {
            out.add(new Effect.Message("You've already completed " + t.name + ".", "#9aa3b2"));
            return;
        }
        if (!externalLeveling && p.level < t.level) {
            out.add(new Effect.Message(t.name + " needs level " + t.level + ".", "#e0b85a"));
            return;
        }
        if (!spend(p, t.cost)) {
            out.add(new Effect.Message(t.name + " costs " + money(t.cost) + ". You have " + money((int) p.copper) + ".", "#e0b85a"));
            return;
        }
        p.trainings.add(id);
        if (externalLeveling) {
            out.add(new Effect.ApplyTraining(id, t.attribute, t.amount));
        } else {
            p.skillPoints++;
        }
        out.add(new Effect.Message("Training complete: " + t.name + ". " + t.description, "#6fcf73"));
        out.add(new Effect.Sound("SFX_Discovery_Z1_Short"));
        out.add(new Effect.RefreshTracker());
    }

    /** Re-applies bought trainings (Endless Leveling keeps external bonuses only while the server runs). */
    public List<Effect> trainingEffects(PlayerState p) {
        List<Effect> out = new ArrayList<>();
        if (!externalLeveling) return out;
        for (String id : p.trainings) {
            Content.Training t = content.trainings.get(id);
            if (t != null) out.add(new Effect.ApplyTraining(id, t.attribute, t.amount));
        }
        return out;
    }

    /** NPC ids that have something for the player right now (for the "!" / "?" markers). */
    public Map<String, Character> npcMarkers(PlayerState p) {
        Map<String, Character> m = new java.util.LinkedHashMap<>();
        for (Content.Quest q : content.quests) {
            QuestStatus st = p.status(q.id);
            if (st == QuestStatus.READY && q.turnIn != null && !q.turnIn.isEmpty()) {
                m.put(q.turnIn, '?');
            } else if (st == QuestStatus.ACTIVE) {
                for (Content.Objective o : q.objectives) {
                    if (o.type.equals("talk")) {
                        m.putIfAbsent(o.target, '?');
                    }
                    // (no "?" over the giver while you're still gathering: it shows once the quest is READY, djsaintg
                    // 2026-12-20; the live inventory check makes it READY the moment you have everything)
                }
            } else if (isAvailable(p, q) && q.giver != null && !q.giver.isEmpty()) {
                m.putIfAbsent(q.giver, '!');
            }
        }
        return m;
    }

    // ---- helpers ------------------------------------------------------------------------------------

    private boolean show(String dialogueId, List<Effect> out) {
        Content.Dialogue d = content.dialogues.get(dialogueId);
        if (d == null) {
            return false;
        }
        out.add(new Effect.ShowDialogue(dialogueId, d));
        return true;
    }

    private Content.Quest quest(String id) {
        for (Content.Quest q : content.quests) {
            if (q.id.equals(id)) {
                return q;
            }
        }
        return null;
    }

    private String npcName(String id) {
        Content.Npc n = content.npcs.get(id);
        return n == null ? id : n.name;
    }

    private static double dist2(Content.Place pl, double x, double z) {
        double dx = pl.x - x, dz = pl.z - z;
        return dx * dx + dz * dz;
    }

    /** "Weapon_Sword_Iron" or "Food_Bread x8". */
    static Effect parseItem(String spec, boolean take) {
        String id = spec.trim();
        int count = 1;
        int x = id.lastIndexOf(" x");
        if (x > 0) {
            try {
                count = Integer.parseInt(id.substring(x + 2).trim());
                id = id.substring(0, x).trim();
            } catch (NumberFormatException ignored) {
                // keep the whole string as the id
            }
        }
        return take ? new Effect.TakeItem(id, count) : new Effect.GiveItem(id, count);
    }
}
