package dev.hytalerpg.core;

import java.util.List;

/**
 * Something the game logic wants to happen in the world. The engine only returns effects; the Hytale
 * layer carries them out (and tests just inspect them).
 */
public sealed interface Effect {
    /** Open a dialogue window (title, paragraphs, buttons) for the player. */
    record ShowDialogue(String dialogueId, Content.Dialogue dialogue) implements Effect {}

    record CloseDialogue() implements Effect {}

    /** Chat line. */
    record Message(String text, String color) implements Effect {}

    /** Big centred title + subtitle. */
    record Title(String title, String subtitle) implements Effect {}

    record GiveItem(String itemId, int count) implements Effect {}

    record TakeItem(String itemId, int count) implements Effect {}

    /** Recalculate and apply the player's stats (race + class + level power). */
    record ApplyStats(Content.Stats stats, double scale) implements Effect {}

    record Teleport(Content.Place place) implements Effect {}

    record SetSpawn(Content.Place place) implements Effect {}

    /** Spawn a named mob group (unless it's already alive). */
    record SpawnGroup(String groupId, Content.MobGroup group) implements Effect {}

    /** Remove any live members of a group (quest abandoned/reset). */
    record DespawnGroup(String groupId) implements Effect {}

    record Sound(String soundId) implements Effect {}

    /** The quest tracker should be redrawn. */
    record RefreshTracker() implements Effect {}

    record LevelUp(int newLevel) implements Effect {}

    /** XP for an external leveling mod (Endless Leveling mode) instead of our own levels. */
    record GrantXp(int amount) implements Effect {}

    /** Open a merchant's trade window (a barter shop asset id). */
    record OpenShop(String shopId) implements Effect {}

    /**
     * A training bought from a trainer: in Endless Leveling mode a lasting bonus to one of its attributes
     * (e.g. "strength"); without EL the engine gives a talent point instead and this is just informational.
     */
    record ApplyTraining(String trainingId, String attribute, double amount) implements Effect {}

    /**
     * Open a game screen: "identity" (race + class; Endless Leveling's registration screen or our ledger),
     * "character" (EL's class menu / our talents), "talents".
     */
    record OpenScreen(String screen) implements Effect {}

    /** Open a guild craftsman's shop (Content.craftShops id). */
    record OpenCraftShop(String shopId) implements Effect {}

    /** The capital inn (2026-12-20): a room of this tier ("copper"/"silver"/"gold") was paid for; give it out. */
    record RentRoom(String tier) implements Effect {}

    /** The capital inn: the guest checks out (rental ends, respawn point goes back). */
    record CheckOut() implements Effect {}

    /** A guard's directions: pin {@code place} on the map/compass until the player gets there. */
    record Directions(String place, String label) implements Effect {}

    /**
     * Something that changes the whole world, not just this player (e.g. "caravans_depart": the caravans leave
     * Fairford and the player rides out with them). Single-player world state; the Hytale layer carries it out once.
     */
    record WorldEvent(String eventId) implements Effect {}

    /** Open the travel window at this stop (its Travel Master was talked to). */
    record OpenTravel(String fromStop) implements Effect {}

    /** Free movement again (tutorial over). */
    record TutorialComplete() implements Effect {}

    static List<Effect> none() {
        return List.of();
    }
}
