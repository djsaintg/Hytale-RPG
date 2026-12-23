package dev.hytalerpg.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class TownPlanTest {
    @Test
    void everyKeyIsInThePalette() throws Exception {
        Content c = ContentLoader.fromResource("/content/brightvale.json");
        TownPlan t = TownPlan.fairford((x, z) -> 64);
        assertEquals(List.of(), t.missingKeys(c.palette));
    }

    @Test
    void sitesCoverEveryNpcPlace() throws Exception {
        Content c = ContentLoader.fromResource("/content/brightvale.json");
        TownPlan t = TownPlan.fairford((x, z) -> 64);
        Set<String> sites = t.sites().stream().map(TownPlan.Site::id).collect(Collectors.toSet());
        for (Content.Npc n : c.npcs.values()) {
            assertTrue(sites.contains(n.place), "no site for npc place " + n.place);
        }
        for (Content.MobGroup g : c.mobGroups.values()) {
            assertTrue(sites.contains(g.place), "no site for mob place " + g.place);
        }
    }

    @Test
    void buildingsSitOnThePlazaLevelAndTowerOnItsHill() {
        // flat town at 64, but a hill around the watchtower
        TownPlan t = TownPlan.fairford((x, z) -> (Math.abs(x - 78) < 10 && Math.abs(z + 143) < 10) ? 90 : 64);
        assertEquals(64, t.plazaY());
        TownPlan.Site tower = t.sites().stream().filter(s -> s.id().equals("tower")).findFirst().orElseThrow();
        assertEquals(91, tower.y(), "tower floor sits on top of its hill");
        TownPlan.Site inn = t.sites().stream().filter(s -> s.id().equals("inn")).findFirst().orElseThrow();
        assertEquals(65, inn.y());
    }

    @Test
    void doorsAreNotBlocked() {
        TownPlan t = TownPlan.fairford((x, z) -> 64);
        // nothing may be written over a doorway's upper half after the door (the game puts the door top there)
        for (TownPlan.Block b : t.blocks()) {
            if (b.key().equals("door")) {
                int doorAt = t.blocks().lastIndexOf(b);
                for (int i = doorAt + 1; i < t.blocks().size(); i++) {
                    TownPlan.Block o = t.blocks().get(i);
                    assertTrue(!(o.x() == b.x() && o.y() == b.y() + 1 && o.z() == b.z()), "door at " + b + " is built over by " + o);
                }
            }
        }
    }

    /** What each cell ends up as (later writes win, like the builder). */
    private static Map<String, TownPlan.Block> finalBlocks(TownPlan t) {
        Map<String, TownPlan.Block> m = new HashMap<>();
        for (TownPlan.Block b : t.blocks()) m.put(b.x() + "," + b.y() + "," + b.z(), b);
        return m;
    }

    private static String keyAt(Map<String, TownPlan.Block> m, int x, int y, int z) {
        TownPlan.Block b = m.get(x + "," + y + "," + z);
        return b == null ? null : b.key();
    }

    @Test
    void footprintsTurnLikeTheGame() {
        // Rotation.Ninety.rotateY maps (x, z) -> (z, -x): a workbench (x-1..0) facing east covers z..z+1
        var cells = TownPlan.footprint(new TownPlan.Block(0, 0, 0, "workbench", TownPlan.EAST));
        assertEquals(Set.of("0,0", "0,1"), cells.stream().map(c -> c[0] + "," + c[2]).collect(Collectors.toSet()));
        assertEquals(12, TownPlan.footprint(new TownPlan.Block(0, 0, 0, "bed", TownPlan.WEST)).size());
    }

    @Test
    void multiBlockFurnitureHasRoom() {
        TownPlan t = TownPlan.fairford((x, z) -> 64);
        Map<String, TownPlan.Block> m = finalBlocks(t);
        Map<String, TownPlan.Block> owner = new HashMap<>();
        for (TownPlan.Block b : m.values()) {
            if (!TownPlan.FOOTPRINT.containsKey(b.key())) continue;
            for (int[] c : TownPlan.footprint(b)) {
                String k = c[0] + "," + c[1] + "," + c[2];
                TownPlan.Block other = owner.put(k, b);
                assertTrue(other == null, b + " overlaps " + other + " at " + k);
                if (c[0] == b.x() && c[1] == b.y() && c[2] == b.z()) continue;
                String at = keyAt(m, c[0], c[1], c[2]);
                assertTrue(at == null || at.equals(TownPlan.AIR), b + " has '" + at + "' inside it at " + k);
            }
        }
    }

    @Test
    void doorsAndWindowsLineUpWithTheirWall() {
        TownPlan t = TownPlan.fairford((x, z) -> 64);
        Map<String, TownPlan.Block> m = finalBlocks(t);
        int checked = 0;
        for (TownPlan.Block b : m.values()) {
            if (!b.key().equals("door") && !b.key().equals("window")) continue;
            String w = keyAt(m, b.x() - 1, b.y(), b.z()), e = keyAt(m, b.x() + 1, b.y(), b.z());
            String n = keyAt(m, b.x(), b.y(), b.z() - 1), s = keyAt(m, b.x(), b.y(), b.z() + 1);
            boolean alongX = w != null && e != null && !w.equals(TownPlan.AIR) && !e.equals(TownPlan.AIR);
            boolean alongZ = n != null && s != null && !n.equals(TownPlan.AIR) && !s.equals(TownPlan.AIR);
            if (alongX == alongZ) continue;   // a door's upper neighbours can be the door top; skip unclear spots
            assertEquals(alongX ? 0 : 1, b.rot() & 1, b + " is turned across its wall");
            checked++;
        }
        assertTrue(checked > 20, "only " + checked + " doors/windows checked");
    }

    @Test
    void fenceRunsFollowTheirLine() {
        TownPlan t = TownPlan.fairford((x, z) -> 64);
        Map<String, TownPlan.Block> m = finalBlocks(t);
        for (TownPlan.Block b : m.values()) {
            if (!b.key().equals("fence")) continue;
            boolean xLine = "fence".equals(keyAt(m, b.x() - 1, b.y(), b.z())) && "fence".equals(keyAt(m, b.x() + 1, b.y(), b.z()));
            boolean zLine = "fence".equals(keyAt(m, b.x(), b.y(), b.z() - 1)) && "fence".equals(keyAt(m, b.x(), b.y(), b.z() + 1));
            if (xLine) assertEquals(TownPlan.ALONG_X, b.rot(), b.toString());
            if (zLine) assertEquals(TownPlan.ALONG_Z, b.rot(), b.toString());
        }
    }

    @Test
    void foundationsReachLowGround() {
        // a small hollow under the guild hall's south-east corner; the hall's level stays at 64
        TownPlan t = TownPlan.fairford((x, z) -> (x >= 33 && x <= 36 && z >= 5 && z <= 8) ? 58 : 64);
        Map<String, TownPlan.Block> m = finalBlocks(t);
        for (int y = 59; y < 64; y++) assertEquals("foundation", keyAt(m, 35, y, 7), "guild foundation at y" + y);
        assertEquals(null, keyAt(m, 35, 58, 7), "the terrain itself is left alone");
    }

    @Test
    void buildingsFollowTheLand() {
        // the land climbs 1 block every 4 to the east
        TownPlan t = TownPlan.fairford((x, z) -> 64 + Math.floorDiv(x, 4));
        int inn = site(t, "inn").y(), guild = site(t, "guild").y(), plaza = site(t, "plaza").y();
        assertTrue(guild >= plaza + 5, "guild (east, uphill) is higher than the square: " + guild + " vs " + plaza);
        assertTrue(Math.abs(inn - plaza) <= 1, "inn is north of the square, same height band");
        assertTrue(site(t, "arrival").y() < plaza - 5, "caravan stop (west, downhill) is lower");
    }

    @Test
    void pathsStepAtMostOneBlockAndMeetTheDoors() {
        TownPlan t = TownPlan.fairford((x, z) -> 64 + Math.floorDiv(x, 4) + (int) (3 * Math.sin(z / 5.0)));
        Map<String, TownPlan.Block> m = finalBlocks(t);
        // walk the east road (z = 0) from the square to the guild door: neighbouring path tops differ by <= 1
        int prev = Integer.MIN_VALUE;
        for (int x = 13; x <= 19; x++) {
            int top = Integer.MIN_VALUE;
            for (int y = 40; y < 120; y++) if ("path".equals(keyAt(m, x, y, 0))) top = y;
            assertTrue(top > Integer.MIN_VALUE, "east road missing at x" + x);
            if (prev != Integer.MIN_VALUE) assertTrue(Math.abs(top - prev) <= 1, "step at x" + x + ": " + prev + " -> " + top);
            prev = top;
        }
        assertEquals(site(t, "guild").y() - 1, prev, "the road arrives at the guild's floor level");
    }

    @Test
    void pathHeightsFollowTerrainWithinOneStep() {
        int[] h = TownPlan.pathHeights(8, 64, 66, i -> new int[] {64, 70, 70, 60, 60, 66, 66, 66}[i]);
        assertEquals(64, h[0]);
        assertEquals(66, h[7]);
        for (int i = 1; i < h.length; i++) assertTrue(Math.abs(h[i] - h[i - 1]) <= 1, java.util.Arrays.toString(h));
    }

    private static TownPlan.Site site(TownPlan t, String id) {
        return t.sites().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void roomsAreLitWithHangingLanterns() {
        TownPlan t = TownPlan.fairford((x, z) -> 64);
        Map<String, TownPlan.Block> m = finalBlocks(t);
        int guild = 0, inn = 0, post = 0;
        for (TownPlan.Block b : m.values()) {
            if (!b.key().equals("ceiling_lamp")) continue;
            String above = keyAt(m, b.x(), b.y() + 1, b.z());
            assertTrue("beam".equals(above) || (above != null && above.startsWith("awning")), "lantern at " + b + " hangs from a beam or awning, not " + above);
            if (b.x() > 20 && b.x() < 36 && b.z() > -8 && b.z() < 8) guild++;
            if (b.x() > -8 && b.x() < 8 && b.z() > -34 && b.z() < -20) inn++;
            if (b.x() > -5 && b.x() < 5 && b.z() > 22 && b.z() < 30) post++;
        }
        assertEquals(9, guild, "guild hall: a 3x3 grid of lanterns");
        assertEquals(7, inn, "inn: 4 in the common room + 1 per guest room");
        assertEquals(2, post, "guard post");
    }
}
