package dev.hytalerpg.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hytalerpg.core.PlayerState.QuestStatus;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GameEngineTest {
    private Content content;
    private GameEngine engine;
    private PlayerState p;
    private final Map<String, Integer> bag = new HashMap<>();
    private final GameEngine.Inventory inv = id -> bag.getOrDefault(id, 0);

    @BeforeEach
    void setUp() throws Exception {
        content = ContentLoader.fromResource("/content/brightvale.json");
        ContentLoader.anchor(content, 1000, 70, -500);
        engine = new GameEngine(content);
        p = new PlayerState();
    }

    @Test
    void bundledContentIsValid() {
        assertEquals(List.of(), ContentLoader.validate(content));
    }

    @Test
    void anchorShiftsPlacesAndZones() {
        Content.Place plaza = content.places.get("plaza");
        assertEquals(1000, plaza.x, 1e-9);
        assertEquals(71, plaza.y, 1e-9);
        assertEquals(-500, plaza.z, 1e-9);
        assertEquals("fairford", engine.zoneAt(1000, -500, null).id);
        assertEquals("brightvale", engine.zoneAt(1200, -500, null).id);
    }

    /** Plays v0.1 from the first join to the final turn-in, the way a player would. */
    @Test
    void fullPlaythrough() {
        List<Effect> e = engine.onJoin(p);
        assertTrue(has(e, Effect.Teleport.class), "first join teleports to the arrival point");
        assertTrue(engine.inTutorial(p));
        assertEquals('!', engine.npcMarkers(p).get("harbour"));

        // the ledger: welcome -> race -> class
        e = engine.onInteract(p, "harbour", inv);
        assertEquals("welcome", dialogue(e));
        e = engine.onChoice(p, "welcome", 0, inv);
        assertEquals("race", dialogue(e));
        e = engine.onChoice(p, "race", 2, inv);          // dwarf
        assertEquals("dwarf", p.race);
        assertEquals(0.82, ((Effect.ApplyStats) first(e, Effect.ApplyStats.class)).scale(), 1e-9);
        assertEquals("class", dialogue(e));
        e = engine.onChoice(p, "class", 0, inv);         // warrior
        assertEquals("warrior", p.playerClass);
        assertTrue(count(e, Effect.GiveItem.class) >= 4, "warrior kit handed out");
        assertEquals(QuestStatus.DONE, p.status("arrival"));
        assertEquals(QuestStatus.ACTIVE, p.status("guild"), "guild quest starts by itself");
        assertEquals("signed", dialogue(e));

        // can't leave town during the tutorial
        Content.Place plaza = content.places.get("plaza");
        e = engine.onMove(p, plaza.x + 200, 70, plaza.z, null);
        assertTrue(has(e, Effect.Teleport.class), "tutorial leash pulls the player back");

        // guild trainer
        e = engine.onInteract(p, "trainer", inv);
        assertEquals("trainer", dialogue(e));
        // choose a weapon path: ranger (third button), then change your mind to warrior
        e = engine.onChoice(p, "trainer", 2, inv);
        assertEquals(QuestStatus.DONE, p.status("guild"));
        assertEquals(QuestStatus.ACTIVE, p.status("path_ranger"));
        assertTrue(engine.inTutorial(p));
        assertEquals("path_ranger_wait", dialogue(engine.onInteract(p, "trainer", inv)));
        e = engine.onChoice(p, "path_ranger_wait", 1, inv);
        assertEquals("trainer", dialogue(e), "abandoning shows the choice again");
        engine.onChoice(p, "trainer", 0, inv);
        assertEquals(QuestStatus.ACTIVE, p.status("path_warrior"));
        assertEquals(null, p.status("path_ranger"));
        assertFalse(engine.isAvailable(p, engine.content().quests.stream().filter(q -> q.id.equals("path_rogue")).findFirst().orElseThrow()),
            "one path at a time");

        // craft a Crude Sword, show it to Fairbanks
        bag.put("Weapon_Sword_Crude", 1);
        assertEquals("path_warrior_done", dialogue(engine.onInteract(p, "trainer", inv)));
        e = engine.onChoice(p, "path_warrior_done", 0, inv);
        assertEquals(QuestStatus.DONE, p.status("path_warrior"));
        assertFalse(has(e, Effect.TakeItem.class), "you keep the sword");
        assertTrue(e.stream().anyMatch(x -> x instanceof Effect.GiveItem g && g.itemId().equals("Weapon_Shield_Wood")));
        assertEquals(QuestStatus.ACTIVE, p.status("training"));
        assertTrue(has(e, Effect.SpawnGroup.class), "training dummies spawn");

        // three dummies, then the captain
        for (int i = 0; i < 3; i++) {
            engine.onKill(p, "training_dummy", 1);
        }
        assertEquals(QuestStatus.READY, p.status("training"));
        assertEquals('?', engine.npcMarkers(p).get("captain"));
        e = engine.onInteract(p, "captain", inv);
        assertEquals("captain_tut", dialogue(e));
        engine.onChoice(p, "captain_tut", 0, inv);
        assertEquals(1, p.skillPoints);
        assertEquals(QuestStatus.ACTIVE, p.status("talents"));

        // learn a talent -> tutorial over
        assertFalse(engine.learnable(p).isEmpty());
        e = engine.learn(p, "warrior_toughness");
        assertTrue(p.talents.contains("warrior_toughness"));
        assertTrue(has(e, Effect.TutorialComplete.class));
        assertFalse(engine.inTutorial(p));
        assertTrue(engine.onMove(p, plaza.x + 200, 70, plaza.z, null).stream().noneMatch(x -> x instanceof Effect.Teleport));

        // spiders
        e = engine.onInteract(p, "farmer", inv);
        assertEquals("farmer_offer", dialogue(e));
        e = engine.onChoice(p, "farmer_offer", 0, inv);
        assertTrue(has(e, Effect.SpawnGroup.class));
        assertEquals("farmer_wait", dialogue(engine.onInteract(p, "farmer", inv)));
        for (int i = 0; i < 5; i++) {
            engine.onKill(p, "barley_spider", 2);
        }
        assertEquals("farmer_done", dialogue(engine.onInteract(p, "farmer", inv)));
        engine.onChoice(p, "farmer_done", 0, inv);
        assertEquals(QuestStatus.DONE, p.status("spiders"));

        // thatch: needs 8 fibre in the bag
        assertEquals("inn_offer", dialogue(engine.onInteract(p, "inn", inv)));
        engine.onChoice(p, "inn_offer", 0, inv);
        bag.put("Ingredient_Fibre", 5);
        assertEquals("inn_wait", dialogue(engine.onInteract(p, "inn", inv)));
        bag.put("Ingredient_Fibre", 9);
        assertEquals("inn_done", dialogue(engine.onInteract(p, "inn", inv)));
        e = engine.onChoice(p, "inn_done", 0, inv);
        Effect.TakeItem take = (Effect.TakeItem) first(e, Effect.TakeItem.class);
        assertEquals(8, take.count());
        assertTrue(has(e, Effect.SetSpawn.class), "a night of rest");
        assertEquals("inn_bed", p.spawnPlace);

        // watchtower: reach + talk
        assertEquals("captain_tower", dialogue(engine.onInteract(p, "captain", inv)));
        engine.onChoice(p, "captain_tower", 0, inv);
        Content.Place tower = content.places.get("tower");
        engine.onMove(p, tower.x, 80, tower.z, null);
        e = engine.onInteract(p, "scout", inv);
        assertEquals("scout_found", dialogue(e), "Reed has something to say");
        assertFalse(e.stream().anyMatch(x -> x instanceof Effect.Message m && m.text().contains("return to")),
            "no 'return to Ranger Reed' while talking to her");
        e = engine.onChoice(p, "scout_found", 0, inv);
        assertEquals(QuestStatus.DONE, p.status("watchtower"));
        assertEquals("scout_offer", dialogue(e), "then she offers the next quest");

        // bandits -> chief -> captain
        engine.onChoice(p, "scout_offer", 0, inv);
        for (int i = 0; i < 4; i++) {
            engine.onKill(p, "bandit_scout", 4);
        }
        assertEquals("scout_done", dialogue(engine.onInteract(p, "scout", inv)));
        e = engine.onChoice(p, "scout_done", 0, inv);
        assertEquals("scout_chief", dialogue(e));
        engine.onChoice(p, "scout_chief", 0, inv);
        assertEquals(QuestStatus.ACTIVE, p.status("chief"));
        engine.onKill(p, "bandit_chief", 6);
        assertEquals("captain_done", dialogue(engine.onInteract(p, "captain", inv)));
        e = engine.onChoice(p, "captain_done", 0, inv);
        assertEquals(QuestStatus.DONE, p.status("chief"));
        assertEquals("captain_road", dialogue(e), "one more errand");
        engine.onChoice(p, "captain_road", 0, inv);
        assertEquals("wexley_road", dialogue(engine.onInteract(p, "harbour", inv)));
        engine.onChoice(p, "wexley_road", 0, inv);
        assertEquals(QuestStatus.DONE, p.status("east_road"));
        assertTrue(p.level >= 5, "the chain levels you to at least 5 (was " + p.level + ")");
        assertEquals(List.of("supplies"), engine.tracker(p).quests().stream().map(Tracker.Entry::id).toList(),
            "only the clerk's side quest is left (it isn't part of the story chain)");
    }

    @Test
    void cantPickRaceTwice() {
        engine.onJoin(p);
        engine.onInteract(p, "harbour", inv);
        engine.onChoice(p, "welcome", 0, inv);
        engine.onChoice(p, "race", 1, inv);
        engine.onChoice(p, "race", 2, inv);
        assertEquals("elf", p.race);
    }

    @Test
    void killsOnlyCountForActiveQuests() {
        engine.onJoin(p);
        engine.onKill(p, "barley_spider", 2);
        assertEquals(0, p.progressOf("spiders", 0));
    }

    @Test
    void trackerShowsCounts() {
        engine.onJoin(p);
        p.quests.put("arrival", QuestStatus.DONE);
        p.quests.put("guild", QuestStatus.DONE);
        p.quests.put("path_warrior", QuestStatus.DONE);
        p.quests.put("training", QuestStatus.ACTIVE);
        p.setProgress("training", 0, 2);
        Tracker t = engine.tracker(p);
        assertEquals("Tutorial: Training", t.focused().title());
        assertEquals("Training Dummies: 2/3", t.focused().lines().get(0).text());
        // the arrow points at the training yard, where the dummies are
        Content.Place yard = engine.content().places.get(engine.content().mobGroups.values().stream()
            .filter(g -> g.tag.equals("training_dummy")).findFirst().orElseThrow().place);
        assertEquals(yard.x, t.focused().target()[0], 1e-9);
        assertEquals(yard.z, t.focused().target()[2], 1e-9);
    }

    @Test
    void trackerListsEveryQuestWithTheStoryFirst() {
        engine.onJoin(p);
        for (String q : new String[] {"arrival", "guild", "path_warrior", "training", "talents"}) p.quests.put(q, QuestStatus.DONE);
        p.quests.put("thatch", QuestStatus.ACTIVE);
        p.quests.put("spiders", QuestStatus.READY);
        Tracker t = engine.tracker(p);
        assertEquals(List.of("spiders", "thatch"), t.quests().stream().map(Tracker.Entry::id).limit(2).toList(),
            "both active quests, in chain order (no levels set)");
        assertEquals("Return to " + engine.content().npcs.get("farmer").name, t.focused().lines().get(0).text());
        assertTrue(!t.quests().get(1).summary().isEmpty(), "other quests carry a short description");

        // a lower suggested level takes the focus
        engine.content().quests.stream().filter(q -> q.id.equals("thatch")).findFirst().orElseThrow().level = -1;
        assertEquals("thatch", engine.tracker(p).focused().id());
    }

    @Test
    void nextQuestToPickUpIsFocusedWhenNothingIsActive() {
        engine.onJoin(p);
        for (String q : new String[] {"arrival", "guild", "path_warrior", "training", "talents"}) p.quests.put(q, QuestStatus.DONE);
        p.quests.remove("spiders");
        Tracker.Entry f = engine.tracker(p).focused();
        assertTrue(f.available(), "not accepted yet: " + f.id());
        assertTrue(f.lines().get(0).text().startsWith("Talk to "));
        assertTrue(f.target() != null, "points at the quest giver");
    }

    @Test
    void zoneTitleOnlyWhenZoneChanges() {
        Content.Place plaza = content.places.get("plaza");
        assertTrue(has(engine.onMove(p, plaza.x, 70, plaza.z, null), Effect.Title.class));
        assertFalse(has(engine.onMove(p, plaza.x + 1, 70, plaza.z, null), Effect.Title.class));
        assertTrue(has(engine.onMove(p, plaza.x + 100, 70, plaza.z, null), Effect.Title.class));
    }

    @Test
    void talentsNeedPointsLevelAndPrerequisites() {
        p.playerClass = "warrior";
        p.skillPoints = 5;
        assertTrue(engine.learnable(p).stream().noneMatch(t -> t.id.equals("warrior_bulwark")), "needs level 3 + toughness");
        p.level = 3;
        engine.learn(p, "warrior_toughness");
        assertTrue(engine.learnable(p).stream().anyMatch(t -> t.id.equals("warrior_bulwark")));
        engine.learn(p, "warrior_bulwark");
        Effect.ApplyStats s = engine.stats(p);
        assertEquals(10 /* class */ + 10 /* toughness */ + 2 * 2.0 /* levels 2-3 */, s.stats().health, 1e-9);
    }

    /** Endless Leveling mode: EL owns race/class/levels; quests hand it XP; tutorial waits on EL events. */
    @Test
    void externalLevelingMode() {
        engine.setExternalLeveling(true);
        engine.onJoin(p);
        assertEquals("welcome_el", dialogue(engine.onInteract(p, "harbour", inv)));
        engine.onChoice(p, "welcome_el", 0, inv);
        assertEquals(QuestStatus.ACTIVE, p.status("arrival"));
        // the Hytale layer fires this when EL reports a race + class
        engine.onEvent(p, "character_created");
        assertEquals(QuestStatus.DONE, p.status("arrival"));
        List<Effect> e = engine.addXp(p, 120);
        assertTrue(has(e, Effect.GrantXp.class), "XP goes to EL");
        assertEquals(1, p.level, "our own level doesn't move");
        // finishing a quest with skill points doesn't give our talent points
        p.quests.put("guild", QuestStatus.DONE);
        p.quests.put("path_warrior", QuestStatus.DONE);
        p.quests.put("training", QuestStatus.READY);
        engine.onChoice(p, "captain_tut", 0, inv);
        assertEquals(0, p.skillPoints);
        engine.onEvent(p, "talent_learned");
        assertFalse(engine.inTutorial(p));
    }

    private static boolean has(List<Effect> e, Class<?> type) {
        return e.stream().anyMatch(type::isInstance);
    }

    private static long count(List<Effect> e, Class<?> type) {
        return e.stream().filter(type::isInstance).count();
    }

    private static Effect first(List<Effect> e, Class<?> type) {
        Effect f = e.stream().filter(type::isInstance).findFirst().orElse(null);
        assertNotNull(f, "expected a " + type.getSimpleName() + " in " + e);
        return f;
    }

    /** Id of the last dialogue shown, or null. */
    private static String dialogue(List<Effect> e) {
        String id = null;
        for (Effect x : e) {
            if (x instanceof Effect.ShowDialogue d) {
                id = d.dialogueId();
            }
        }
        return id;
    }

    @Test
    void payingTakesAllCoinsAndGivesChange() {
        bag.put(GameEngine.GOLD, 1);
        bag.put(GameEngine.COPPER, 30);
        List<Effect> out = new java.util.ArrayList<>();
        assertTrue(GameEngine.pay(inv, 150, out), "1g 30c covers 1s 50c");
        // 10030 - 150 = 9880 copper back: 98 silver, 80 copper
        assertTrue(out.contains(new Effect.TakeItem(GameEngine.GOLD, 1)));
        assertTrue(out.contains(new Effect.TakeItem(GameEngine.COPPER, 30)));
        assertTrue(out.contains(new Effect.GiveItem(GameEngine.SILVER, 98)));
        assertTrue(out.contains(new Effect.GiveItem(GameEngine.COPPER, 80)));
        assertEquals("1g 2s 3c", GameEngine.money(10203));
        assertEquals("0c", GameEngine.money(0));
    }

    @Test
    void trainingCostsCoinsAndIsBoughtOnce() {
        engine.onJoin(p);
        bag.put(GameEngine.COPPER, 100);
        engine.onChoice(p, "captain_training", 0, inv);   // weapon drills: 1s 50c
        assertTrue(p.trainings.isEmpty(), "too poor");
        bag.put(GameEngine.SILVER, 2);
        int points = p.skillPoints;
        engine.onChoice(p, "captain_training", 0, inv);
        assertTrue(p.trainings.contains("weapon_drills"));
        assertEquals(points + 1, p.skillPoints, "without Endless Leveling a training is a talent point");
        List<Effect> again = engine.onChoice(p, "captain_training", 0, inv);
        assertFalse(has(again, Effect.TakeItem.class), "no charge for a training you already have");
    }

    @Test
    void trainingsBecomeAttributeBonusesUnderEndlessLeveling() {
        engine.setExternalLeveling(true);
        engine.onJoin(p);
        bag.put(GameEngine.SILVER, 5);
        List<Effect> e = engine.onChoice(p, "captain_training", 1, inv);   // shield drills
        Effect.ApplyTraining t = (Effect.ApplyTraining) e.stream().filter(x -> x instanceof Effect.ApplyTraining).findFirst().orElseThrow();
        assertEquals("defense", t.attribute());
        assertTrue(has(engine.onJoin(p), Effect.ApplyTraining.class), "re-applied on every join");
    }

    @Test
    void merchantsOfferTheirWares() {
        engine.onJoin(p);
        assertEquals("grocer_shop", dialogue(engine.onInteract(p, "grocer", inv)));
        List<Effect> e = engine.onChoice(p, "grocer_shop", 0, inv);
        assertTrue(e.contains(new Effect.OpenShop("Rpg_Grocer")));
    }

    @Test
    void oldSavesSkipQuestsInsertedBeforeTheirProgress() {
        // a save from before the "gear" tutorial step: training already done
        for (String q : new String[] {"arrival", "guild", "training", "talents", "spiders"}) p.quests.put(q, QuestStatus.DONE);
        p.joined = true;
        engine.onJoin(p);
        assertEquals(QuestStatus.DONE, p.status("path_warrior"), "one weapon path counts as done");
        assertEquals(null, p.status("path_rogue"), "only one");
        assertFalse(engine.inTutorial(p), "not leashed back into the tutorial");
    }

    @Test
    void elModeUsesItsOwnTurnInAndHint() {
        engine.setExternalLeveling(true);
        engine.onJoin(p);
        for (String q : new String[] {"arrival", "guild", "path_ranger"}) p.quests.put(q, QuestStatus.DONE);
        p.quests.put("training", QuestStatus.READY);
        assertEquals("captain_tut_el", dialogue(engine.onInteract(p, "captain", inv)));
        List<Effect> e = engine.onChoice(p, "captain_tut_el", 0, inv);
        assertTrue(e.stream().anyMatch(x -> x instanceof Effect.OpenScreen o && o.screen().equals("talents")));
        assertTrue(engine.tracker(p).focused().hint().contains("K"), "hint names the Attributes key");
    }

    @Test
    void elLedgerOpensTheRaceAndClassScreen() {
        engine.setExternalLeveling(true);
        engine.onJoin(p);
        assertEquals("welcome_el", dialogue(engine.onInteract(p, "harbour", inv)));
        List<Effect> e = engine.onChoice(p, "welcome_el", 0, inv);
        assertTrue(e.stream().anyMatch(x -> x instanceof Effect.OpenScreen o && o.screen().equals("identity")));
        assertEquals(QuestStatus.ACTIVE, p.status("arrival"));
    }

    @Test
    void rewardsAddedLaterReachPlayersWhoFinishedEarlier() {
        for (String q : new String[] {"arrival", "guild", "path_warrior", "training", "talents", "spiders", "thatch"}) p.quests.put(q, QuestStatus.DONE);
        p.joined = true;
        List<Effect> e = engine.onJoin(p);
        assertTrue(e.stream().anyMatch(x -> x instanceof Effect.GiveItem g && g.itemId().equals("Upgrade_Backpack_1")),
            "the innkeeper's bag (added in content version 2) is sent");
        assertFalse(engine.onJoin(p).stream().anyMatch(x -> x instanceof Effect.GiveItem), "only once");
    }
}
