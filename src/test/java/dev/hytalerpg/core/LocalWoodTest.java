package dev.hytalerpg.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

class LocalWoodTest {
    @Test
    void picksTheCommonestOrdinaryWood() {
        assertEquals("Wood_Oak_Trunk", LocalWood.pick(Map.of()));
        assertEquals("Wood_Birch_Trunk", LocalWood.pick(Map.of("Wood_Birch_Trunk", 5, "Wood_Oak_Trunk", 2, "Wood_Burnt_Trunk", 9)));
        assertEquals("Wood_Oak_Trunk", LocalWood.pick(Map.of("Wood_Birch_Trunk", 2)), "too few trees: keep oak");
        assertEquals("Wood_Oak_Trunk", LocalWood.pick(Map.of("Wood_Ash_Trunk", 4, "Wood_Oak_Trunk", 4)), "ties go to oak");
    }

    @Test
    void rewritesTheLogQuestAndMirasLines() throws Exception {
        Content c = ContentLoader.fromResource("/content/brightvale.json");
        assertTrue(LocalWood.apply(c, "Wood_Birch_Trunk") > 0);
        Content.Quest q = c.quests.stream().filter(x -> x.id.equals("supplies")).findFirst().orElseThrow();
        assertEquals("Wood_Birch_Trunk", q.objectives.get(0).target);
        assertEquals("Birch logs", q.objectives.get(0).label);
        assertTrue(q.hint.contains("birch"));
        for (Content.Dialogue d : c.dialogues.values()) {
            for (String t : d.text) assertTrue(!t.toLowerCase().contains("oak"), "still says oak: " + t);
        }
        assertEquals("Wood_Birch_Trunk", c.shops.get("Rpg_General_Store").sell.get(0).item);
        assertEquals(0, LocalWood.apply(ContentLoader.fromResource("/content/brightvale.json"), "Wood_Oak_Trunk"));
    }
}
