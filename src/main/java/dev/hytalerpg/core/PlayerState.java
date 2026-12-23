package dev.hytalerpg.core;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Everything saved per player. Serialised as JSON by {@link PlayerStore}. */
public final class PlayerState {
    public String race = "";
    public String playerClass = "";
    public int level = 1;
    /** XP into the current level. */
    public int xp;
    public int skillPoints;
    /** questId -> status */
    public Map<String, QuestStatus> quests = new LinkedHashMap<>();
    /** "questId/objectiveIndex" -> progress count */
    public Map<String, Integer> progress = new LinkedHashMap<>();
    public Set<String> flags = new LinkedHashSet<>();
    public Set<String> talents = new LinkedHashSet<>();
    /** Trainings bought from trainers (re-applied on every join). */
    public Set<String> trainings = new LinkedHashSet<>();
    public String zone = "";
    /** Place id of the respawn point, empty = world default. */
    public String spawnPlace = "";
    /** Capital inn rental (2026-12-20): tier paid for ("" = none), until when (game time, epoch seconds), the bed's room id. */
    public String rentalTier = "";
    /** Everything this player has crafted (item id -> how many), so a "craft X" quest taken later still counts it. */
    public java.util.Map<String, Integer> crafted = new java.util.LinkedHashMap<>();
    public long rentalUntil;
    public String rentalRoom = "";
    /** The last tier rented (for "extend your stay" / "upgrade" at the morning pop-up) and the respawn place before renting. */
    public String lastRentalTier = "";
    public String spawnBeforeRent = "";
    public boolean joined;
    /** The wallet, in copper (100c = 1s, 100s = 1g): WoW-style money, not items (djsaintg, 2026-12-17). */
    public long copper;
    /** The 4 bag slots (bag item ids; empty string = no bag). The backpack's size is the sum of their sizes. */
    public java.util.List<String> bags = new java.util.ArrayList<>(java.util.List.of("", "", "", ""));
    /** Set once the vanilla backpack (from Backpack Upgrades used before bags existed) was turned into bags. */
    public boolean bagsMigrated;
    /** The content version this player's quest rewards are up to date with (see Content.LateItems). */
    public int contentSeen;

    public enum QuestStatus { ACTIVE, READY, DONE }

    public QuestStatus status(String questId) {
        return quests.get(questId);
    }

    public int progressOf(String questId, int objective) {
        return progress.getOrDefault(questId + "/" + objective, 0);
    }

    public void setProgress(String questId, int objective, int value) {
        progress.put(questId + "/" + objective, value);
    }

    public boolean hasRace() {
        return race != null && !race.isEmpty();
    }

    public boolean hasClass() {
        return playerClass != null && !playerClass.isEmpty();
    }
}
