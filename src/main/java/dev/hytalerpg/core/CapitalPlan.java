package dev.hytalerpg.core;

import static dev.hytalerpg.core.TownPlan.AIR;
import static dev.hytalerpg.core.TownPlan.EAST;
import static dev.hytalerpg.core.TownPlan.NORTH;
import static dev.hytalerpg.core.TownPlan.SOUTH;
import static dev.hytalerpg.core.TownPlan.WEST;

/**
 * The capital (djsaintg 2026-12-19): a walled city about the size of one Stormwind district, Stormwind in feel only
 * (white stone, blue roofs, a statue-lined causeway to the gate, canals, a keep), our own layout and names.
 * Coordinates are relative to the capital's anchor; the west wall (with the gate) is at x 0..2.
 * <pre>
 *   x -40 ring road | -34..-20 caravan yard (north of the approach) | -35..-19 approach | -18..-8 causeway
 *   between two ponds | -7..-1 forecourt | 0..140 the city inside its walls, z -70..70
 *   inside: gate avenue (z -3..3) -> canal ring (x 46..104, z -32..32) round the central plaza with the fountain
 *   and the market -> the keep (x 112..134); chapel north-east, barracks south-east, houses on lanes north and
 *   south, guard house + houses in the west quarter.
 * </pre>
 */
public final class CapitalPlan {
    private CapitalPlan() {}

    /** Areas the build touches (relative x1, z1, x2, z2) and the part that should be dry, fairly flat land. */
    public static final int[][] AREAS = {{-40, -80, 148, 80}};
    public static final int[] CORE = {-20, -70, 140, 70};
    /** Ring road round the city (relative corners), the yard where carts stop, and the yard's spur off the ring. */
    public static final int RING_W = -40, RING_E = 148, RING_N = -80, RING_S = 80;
    public static final int[] YARD_STOP = {-27, -13};   // was -18: you landed 2 blocks from Wexley, face to face (djsaintg 2026-12-20)
    public static final int[] YARD_JUNCTION = {RING_W, -18};
    /** Where the road from Fairford meets the ring (and the approach street starts). */
    public static final int[] GATE_JUNCTION = {RING_W, 0};

    public static TownPlan capital(TownPlan.Ground ground) {
        TownPlan t = new TownPlan(ground);
        int y = t.median(3, -67, 137, 67);
        // ---- 0. the ground: levelled inside the walls and in front of them; the old step-1 gate area cleared high ----
        level(t, ground, -36, -28, 143, 73, y, "cap_ground");
        level(t, ground, -1, -73, 143, -28, y, "cap_ground");
        t.fill(-30, y + 1, -20, 20, y + 24, 20, AIR);
        // ---- 1. walls, towers, the gate ----
        walls(t, y);
        // ---- 2. outside: forecourt, causeway with statues between two ponds, approach, caravan yard ----
        outside(t, y);
        // ---- 3. inside: streets, canal ring, plaza, fountain, market ----
        streets(t, y);
        canals(t, y);
        plaza(t, y);
        // ---- 4. buildings ----
        buildings(t, y);
        // spawn suppressors (Rpg_Town_Safe, radius 70) spread over the city so its corners are covered too
        t.site("suppress_1", 70, y, 0);
        t.site("suppress_2", 35, y, -40);
        t.site("suppress_3", 35, y, 40);
        t.site("suppress_4", 105, y, -40);
        t.site("suppress_5", 105, y, 40);
        t.site("suppress_6", -20, y, 0);
        return t;
    }

    // ---- ground -------------------------------------------------------------------------------------

    /** Flat ground at y: solid down to the terrain, surface block, and open air above up past the old terrain. */
    static void level(TownPlan t, TownPlan.Ground ground, int x1, int z1, int x2, int z2, int y, String top) {
        t.foundation(x1, z1, x2, z2, y - 1, "cap_foundation");
        t.fill(x1, y, z1, x2, y, z2, top);
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                int high = Math.min(y + 40, Math.max(y + 5, ground.surface(x, z) + 8));
                t.fill(x, y + 1, z, x, high, z, AIR);
            }
        }
    }

    // ---- walls --------------------------------------------------------------------------------------

    static final int WALL_H = 12, TOWER_H = 17;

    static void walls(TownPlan t, int y) {
        int top = y + WALL_H;
        // the four walls, 3 thick, with a walkway and battlements on the outer edge
        wallRun(t, 0, -70, 2, 70, y, top, true);       // west
        wallRun(t, 138, -70, 140, 70, y, top, true);   // east
        wallRun(t, 0, -70, 140, -68, y, top, false);   // north
        wallRun(t, 0, 68, 140, 70, y, top, false);     // south
        // the gate: a grand arch, 5 wide, 6 high, with a carved band over it
        t.fill(0, y, -2, 2, y, 2, "cap_street");
        t.fill(0, y + 1, -2, 2, y + 6, 2, AIR);
        t.fill(0, y + 7, -1, 2, y + 7, 1, AIR);
        t.fill(-1, y + 8, -3, -1, y + 8, 3, "cap_trim");
        t.set(-1, y + 9, 0, "cap_banner", WEST);
        // towers: the corners, the middle of three sides, and a pair flanking the gate
        int[][] towers = {{1, -69}, {139, -69}, {1, 69}, {139, 69}, {70, -69}, {70, 69}, {139, 0}, {1, -7}, {1, 7}};
        for (int[] c : towers) tower(t, c[0], c[1], y);
    }

    static void wallRun(TownPlan t, int x1, int z1, int x2, int z2, int y, int top, boolean alongZ) {
        t.foundation(x1, z1, x2, z2, y, "cap_foundation");
        t.fill(x1, y + 1, z1, x2, top - 1, z2, "cap_wall");
        t.fill(x1, top, z1, x2, top, z2, "cap_wall_smooth");   // walkway
        if (alongZ) {
            int outer = x1 == 0 ? x1 : x2;
            for (int z = z1; z <= z2; z++) {
                t.set(outer, top + 1, z, "cap_wall");
                if ((z & 1) == 0) t.set(outer, top + 2, z, "cap_wall");
            }
            t.fill(x1, y + 4, z1, x2, y + 4, z2, "cap_trim");    // a carved band along the outside
        } else {
            int outer = z1 == -70 ? z1 : z2;
            for (int x = x1; x <= x2; x++) {
                t.set(x, top + 1, outer, "cap_wall");
                if ((x & 1) == 0) t.set(x, top + 2, outer, "cap_wall");
            }
            t.fill(x1, y + 4, z1, x2, y + 4, z2, "cap_trim");
        }
    }

    /** A 7x7 marble tower centred on (cx, cz): pillar corners, a lantern ring, and a steep blue tiled roof. */
    static void tower(TownPlan t, int cx, int cz, int y) {
        int top = y + TOWER_H;
        t.foundation(cx - 3, cz - 3, cx + 3, cz + 3, y, "cap_foundation");
        t.fill(cx - 3, y + 1, cz - 3, cx + 3, top, cz + 3, "cap_wall");
        for (int[] c : new int[][] {{cx - 3, cz - 3}, {cx + 3, cz - 3}, {cx - 3, cz + 3}, {cx + 3, cz + 3}}) {
            t.set(c[0], y + 1, c[1], "cap_pillar_base");
            t.fill(c[0], y + 2, c[1], c[0], top, c[1], "cap_pillar");
        }
        t.fill(cx - 3, top - 1, cz - 3, cx + 3, top - 1, cz + 3, "cap_trim");
        // narrow windows on each face
        for (int h : new int[] {y + 6, y + 11}) {
            t.set(cx, h, cz - 3, "cap_window", TownPlan.ALONG_X);
            t.set(cx, h, cz + 3, "cap_window", TownPlan.ALONG_X);
            t.set(cx - 3, h, cz, "cap_window", TownPlan.ALONG_Z);
            t.set(cx + 3, h, cz, "cap_window", TownPlan.ALONG_Z);
        }
        // the roof: a pyramid of blue tiles (two gables crossing make the hipped look the connect pass shapes)
        t.gable(cx - 3, cz - 3, cx + 3, cz + 3, top + 1, true, "cap_roof", "cap_wall");
        t.gable(cx - 3, cz - 3, cx + 3, cz + 3, top + 1, false, "cap_roof", "cap_wall");
        for (int[] c : new int[][] {{cx - 4, cz - 4}, {cx + 4, cz - 4}, {cx - 4, cz + 4}, {cx + 4, cz + 4}}) {
            t.set(c[0], top, c[1], "cap_lamp");
        }
    }

    // ---- outside the gate ---------------------------------------------------------------------------

    static void outside(TownPlan t, int y) {
        // forecourt
        t.fill(-7, y, -8, -1, y, 8, "cap_plaza");
        t.site("capital_guard", -4, y + 1, 4);
        t.site("capital_guard2", -4, y + 1, -4);
        // two ponds either side of the causeway, rimmed with a marble rail
        for (int[] p : new int[][] {{-18, -16, -8, -4}, {-18, 4, -8, 16}}) {
            t.fill(p[0], y - 3, p[1], p[2], y - 3, p[3], "cap_wall");
            t.fill(p[0], y - 2, p[1], p[2], y, p[3], "water");
            t.fill(p[0] - 1, y, p[1] - 1, p[2] + 1, y, p[1] - 1, "cap_trim");
            t.fill(p[0] - 1, y, p[3] + 1, p[2] + 1, y, p[3] + 1, "cap_trim");
            t.fill(p[0] - 1, y, p[1], p[0] - 1, y, p[3], "cap_trim");
            t.fill(p[2] + 1, y, p[1], p[2] + 1, y, p[3], "cap_trim");
        }
        // the causeway: paved, statues on plinths facing the road every 3 blocks, lanterns between
        t.fill(-19, y, -3, -8, y, 3, "cap_street");
        for (int x = -18; x <= -9; x += 3) {
            t.set(x, y + 1, -3, "cap_pillar_base");
            t.set(x, y + 2, -3, "cap_statue", SOUTH);
            t.set(x, y + 1, 3, "cap_pillar_base");
            t.set(x, y + 2, 3, "cap_statue", NORTH);
        }
        // the approach street from the ring road, with lamp posts
        t.fill(-36, y, -3, -20, y, 3, "cap_street");
        for (int x = -34; x <= -22; x += 6) {
            lampPost(t, x, -4, y);
            lampPost(t, x, 4, y);
        }
        t.site("capital_gate", -26, y + 1, 0);
        // the caravan yard (Travel Master Wexley, where the carts stop), north of the approach
        t.fill(-34, y, -26, -20, y, -10, "cap_street");
        t.fill(-30, y, -9, -24, y, -4, "cap_street");
        for (int x = -34; x <= -20; x++) {
            if (Math.abs(x + 27) > 2) t.set(x, y + 1, -27, "fence", TownPlan.ALONG_X);
        }
        // west fence with a gap where the ring road's spur comes in (z -20..-16)
        t.fill(-35, y + 1, -26, -35, y + 1, -21, "fence", TownPlan.ALONG_Z);
        t.fill(-35, y + 1, -15, -35, y + 1, -10, "fence", TownPlan.ALONG_Z);
        t.put(-22, y + 1, -25, "cart", SOUTH);
        t.set(-20, y + 1, -25, "hay");
        t.set(-20, y + 1, -24, "hay");
        t.put(-33, y + 1, -25, "crate", SOUTH);
        t.set(-33, y + 1, -23, "barrel");
        for (int[] c : new int[][] {{-34, -11}, {-20, -11}, {-34, -26}, {-20, -26}}) lampPost(t, c[0], c[1], y);
        t.site("capital_yard", -27, y + 1, -20);
        t.site("capital_yard_stop", YARD_STOP[0], y + 1, YARD_STOP[1]);
    }

    static void lampPost(TownPlan t, int x, int z, int y) {
        t.foundation(x, z, x, z, y, "cap_foundation");
        t.fill(x, y + 1, z, x, y + 2, z, "cap_pillar");
        t.set(x, y + 3, z, "cap_lamp");
    }

    // ---- inside: streets, canals, plaza ----------------------------------------------------------------

    static void streets(TownPlan t, int y) {
        // the gate avenue to the canal, and on from the plaza to the keep
        t.fill(3, y, -3, 45, y, 3, "cap_street");
        t.fill(105, y, -3, 111, y, 3, "cap_street");
        // north and south streets along the residential lanes, and the cross street (north-south through the plaza)
        t.fill(3, y, -38, 137, y, -34, "cap_street");
        t.fill(3, y, 34, 137, y, 38, "cap_street");
        t.fill(73, y, -67, 77, y, 67, "cap_street");
        // west quarter street (north-south behind the gate)
        t.fill(25, y, -67, 27, y, 67, "cap_street");
        // lanes between the house rows
        t.fill(3, y, -56, 104, y, -53, "cap_street");
        t.fill(3, y, 53, 104, y, 56, "cap_street");
        for (int x = 8; x <= 44; x += 8) {
            lampPost(t, x, -5, y);
            lampPost(t, x, 5, y);
        }
        for (int x : new int[] {12, 40, 60, 90, 115, 130}) {
            lampPost(t, x, -39, y);
            lampPost(t, x, 39, y);
        }
    }

    /** Canal ring (x 46..104, z -32..32 outer, 50..100 / -28..28 inner): water a step below the street, rails, 4 bridges. */
    static void canals(TownPlan t, int y) {
        int x1 = 46, x2 = 104, z1 = -32, z2 = 32;
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                boolean inner = x >= x1 + 4 && x <= x2 - 4 && z >= z1 + 4 && z <= z2 - 4;
                if (inner) continue;
                t.set(x, y - 4, z, "cap_wall");
                t.fill(x, y - 3, z, x, y - 1, z, "water");
                t.set(x, y, z, AIR);
            }
        }
        // rails along both banks
        t.ring(x1 - 1, z1 - 1, x2 + 1, z2 + 1, y + 1, "cap_rail");
        t.ring(x1 + 4, z1 + 4, x2 - 4, z2 - 4, y + 1, "cap_rail");
        // bridges: the avenue (west and east) and the cross street (north and south), decks at street level
        bridge(t, x1, -3, x1 + 3, 3, y, true);
        bridge(t, x2 - 3, -3, x2, 3, y, true);
        bridge(t, 73, z1, 77, z1 + 3, y, false);
        bridge(t, 73, z2 - 3, 77, z2, y, false);
    }

    /**
     * A bridge over the canal: deck at street level, gaps in the rails where the street meets it, side rails.
     * The side rails stand one block outside the street, so the deck is one block wider on each side to carry them
     * (before 2026-12-20 they stood over the canal's open water, hovering beside the bridge).
     */
    static void bridge(TownPlan t, int x1, int z1, int x2, int z2, int y, boolean alongX) {
        if (alongX) t.fill(x1, y, z1 - 1, x2, y, z2 + 1, "cap_trim");
        else t.fill(x1 - 1, y, z1, x2 + 1, y, z2, "cap_trim");
        t.fill(x1, y, z1, x2, y, z2, "cap_street");
        if (alongX) {
            t.fill(x1 - 1, y + 1, z1, x1 - 1, y + 1, z2, AIR);
            t.fill(x2 + 1, y + 1, z1, x2 + 1, y + 1, z2, AIR);
            t.fill(x1, y + 1, z1 - 1, x2, y + 1, z1 - 1, "cap_rail", TownPlan.ALONG_X);
            t.fill(x1, y + 1, z2 + 1, x2, y + 1, z2 + 1, "cap_rail", TownPlan.ALONG_X);
        } else {
            t.fill(x1, y + 1, z1 - 1, x2, y + 1, z1 - 1, AIR);
            t.fill(x1, y + 1, z2 + 1, x2, y + 1, z2 + 1, AIR);
            t.fill(x1 - 1, y + 1, z1, x1 - 1, y + 1, z2, "cap_rail", TownPlan.ALONG_Z);
            t.fill(x2 + 1, y + 1, z1, x2 + 1, y + 1, z2, "cap_rail", TownPlan.ALONG_Z);
        }
    }

    static void plaza(TownPlan t, int y) {
        t.fill(50, y, -28, 100, y, 28, "cap_street");
        t.fill(56, y, -12, 94, y, 12, "cap_plaza");
        // the fountain: a rimmed basin, a pillar in the middle with a statue on top, lanterns at its corners
        int cx = 75;
        t.fill(cx - 6, y - 1, -6, cx + 6, y - 1, 6, "cap_wall");
        t.fill(cx - 5, y, -5, cx + 5, y, 5, "water");
        t.ring(cx - 6, -6, cx + 6, 6, y + 1, "cap_trim");
        t.fill(cx - 6, y, -6, cx + 6, y, -6, "cap_trim");
        t.fill(cx - 6, y, 6, cx + 6, y, 6, "cap_trim");
        t.fill(cx - 6, y, -6, cx - 6, y, 6, "cap_trim");
        t.fill(cx + 6, y, -6, cx + 6, y, 6, "cap_trim");
        t.fill(cx - 1, y, -1, cx + 1, y + 3, 1, "cap_pillar");
        t.fill(cx - 1, y + 4, -1, cx + 1, y + 4, 1, "cap_trim");
        t.set(cx, y + 5, 0, "cap_statue", WEST);
        for (int[] c : new int[][] {{cx, -9}, {cx, 9}, {cx - 9, 0}, {cx + 9, 0}}) lampPost(t, c[0], c[1], y);
        t.site("capital_plaza", cx - 12, y + 1, 0);
        // the market: the caravan merchants from Fairford set up here after the caravans leave
        t.stall(60, -9, y, SOUTH, "awning_blue", "cap_stall_smith");
        t.stall(66, -9, y, SOUTH, "awning_white", "cap_stall_trader");
        t.stall(84, -9, y, SOUTH, "awning_blue", "cap_stall_alchemist");
        t.stall(90, -9, y, SOUTH, "awning_white", "cap_stall_empty");
        t.stall(60, 9, y, NORTH, "awning_white", "cap_stall_empty2");
        t.stall(90, 9, y, NORTH, "awning_blue", "cap_stall_empty3");
        // benches round the plaza
        for (int x = 58; x <= 92; x += 34) {
            t.put(x, y + 1, -1, "cap_bench", EAST);
            t.put(x, y + 1, 1, "cap_bench", EAST);
        }
    }

    // ---- buildings ----------------------------------------------------------------------------------

    static void buildings(TownPlan t, int y) {
        // inside the canal ring, at its four corners
        hall(t, 52, -26, 68, -15, y, 's', 7, "cap_banker", 60, -20);       // the bank
        inn(t, y);                                                          // the inn (3 storeys, rooms to rent)
        guild(t, y);                                                        // the artisans' guild (2 storeys)
        hall(t, 82, 15, 98, 26, y, 'n', 7, "cap_champion", 90, 21);        // hall of champions
        // west quarter: the guard house by the gate (north) and the gate inn (south), houses behind
        hall(t, 6, -24, 22, -9, y, 's', 6, "cap_captain", 14, -16);
        hall(t, 6, 9, 22, 24, y, 'n', 6, "cap_stablemaster", 14, 16);
        house(t, 30, -24, 42, -12, y, 's');
        house(t, 30, 12, 42, 24, y, 'n');
        // residential rows north and south (two rows each, facing the lane between them)
        // 9 wide, a gap between; clear of the west-quarter street (x 25..27), the cross street (73..77), the corner
        // towers (x <= 4) and, in the rows by the walls, the middle towers (x 67..73)
        for (int x1 : new int[] {6, 16, 30, 41, 52, 63, 80, 91}) {
            boolean byMidTower = x1 == 63;
            boolean slums = x1 < 25;   // the south-west corner is Cinder Row, the slums (2026-12-20)
            if (!byMidTower) house(t, x1, -66, x1 + 8, -58, y, 's');
            house(t, x1, -51, x1 + 8, -43, y, 'n');
            if (!byMidTower && !slums) house(t, x1, 58, x1 + 8, 66, y, 'n');
            if (!slums) house(t, x1, 43, x1 + 8, 51, y, 's');
        }
        slums(t, y);
        shops(t, y);
        keep(t, y);
        chapel(t, y);
        // the barracks (south-east)
        hall(t, 110, 44, 134, 62, y, 'w', 8, "cap_barracks", 120, 53);
        // hanging signs by the big doors (the shops get theirs in shops())
        sign(t, 88, -13, 's', y, "sign_inn");
        sign(t, 62, 14, 'n', y, "sign_guild");
        sign(t, 60, -15, 's', y, "sign_bank");
        sign(t, 110, 53, 'w', y, "sign_barracks");
    }

    // ---- specialist shops scattered through the city (djsaintg 2026-12-20) -----------------------------------------

    /** A shop: the house it took over (x1, z1, x2, z2, door side) and its merchant's site. */
    public record ShopSpec(String site, int x1, int z1, int x2, int z2, char door) {}

    /** The specialist merchants, each in its own house. Fairford keeps its armory; the capital spreads them out. */
    static final String[] SHOP_SITES = {"cap_shop_armor", "cap_shop_leather", "cap_shop_cloth", "cap_shop_shields",
        "cap_shop_swords", "cap_shop_daggers", "cap_shop_bows"};

    /**
     * Which house each shop takes: picked seeded-randomly (always the same city) from the houses spread over the
     * WHOLE capital, two from each quarter (one from the south-west, which is half slums), so the player walks the
     * city instead of finding every shop on the square, and the outer houses aren't empty filler.
     */
    public static java.util.List<ShopSpec> shopHouses() {
        java.util.List<int[]> nw = new java.util.ArrayList<>(), ne = new java.util.ArrayList<>(),
            sw = new java.util.ArrayList<>(), se = new java.util.ArrayList<>();
        for (int x1 : new int[] {6, 16, 30, 41, 52, 63, 80, 91}) {
            boolean byMidTower = x1 == 63, slums = x1 < 25;
            java.util.List<int[]> north = x1 < 45 ? nw : ne, south = x1 < 45 ? sw : se;
            if (!byMidTower) north.add(new int[] {x1, -66, x1 + 8, -58, 's'});
            north.add(new int[] {x1, -51, x1 + 8, -43, 'n'});
            if (!byMidTower && !slums) south.add(new int[] {x1, 58, x1 + 8, 66, 'n'});
            if (!slums) south.add(new int[] {x1, 43, x1 + 8, 51, 's'});
        }
        nw.add(new int[] {30, -24, 42, -12, 's'});
        sw.add(new int[] {30, 12, 42, 24, 'n'});
        java.util.Random r = new java.util.Random(20261220L);
        java.util.List<int[]> picked = new java.util.ArrayList<>();
        int[][] take = {{0, 2}, {1, 2}, {2, 1}, {3, 2}};   // nw, ne, sw, se
        java.util.List<java.util.List<int[]>> quarters = java.util.List.of(nw, ne, sw, se);
        for (int[] tk : take) {
            java.util.List<int[]> q = new java.util.ArrayList<>(quarters.get(tk[0]));
            java.util.Collections.shuffle(q, r);
            picked.addAll(q.subList(0, tk[1]));
        }
        java.util.List<ShopSpec> out = new java.util.ArrayList<>();
        for (int i = 0; i < SHOP_SITES.length; i++) {
            int[] h = picked.get(i);
            out.add(new ShopSpec(SHOP_SITES[i], h[0], h[1], h[2], h[3], (char) h[4]));
        }
        return out;
    }

    /** Turns each picked house into a shop: a counter across the back, the merchant behind it, shelves, goods, light. */
    static void shops(TownPlan t, int y) {
        for (ShopSpec sp : shopHouses()) {
            int x1 = sp.x1() + 1, x2 = sp.x2() - 1, z1 = sp.z1() + 1, z2 = sp.z2() - 1, mx = (sp.x1() + sp.x2()) / 2;
            boolean doorSouth = sp.door() == 's';
            int back = doorSouth ? z1 : z2, step = doorSouth ? 1 : -1;
            int face = doorSouth ? SOUTH : NORTH;
            t.fill(x1, y + 1, z1, x2, y + 3, z2, AIR);   // keeps the ceiling lamps (y + 4)
            // shelves along the back wall, the counter two rows in front with a gap at one end to get behind it
            t.fill(x1, y + 2, back, x2, y + 2, back, "wall_shelf", face);
            t.fill(x1 + 1, y + 1, back + 2 * step, x2, y + 1, back + 2 * step, "counter");
            t.set(x1 + 2, y + 2, back + 2 * step, "lamp");
            t.set(x2 - 1, y + 2, back + 2 * step, "lamp");
            // goods by the door: crates and a barrel
            int front = doorSouth ? z2 : z1;
            t.set(x1, y + 1, front, "crate");
            t.set(x1, y + 2, front, "crate");
            t.set(x2, y + 1, front, "barrel");
            t.set(x2, y + 1, front - step, "crate");
            // a banner outside beside the door, so the shop reads from the street
            int oz = doorSouth ? sp.z2() + 1 : sp.z1() - 1;
            t.set(mx + 2, y + 3, oz, "cap_banner", face);
            // and a hanging sign on the other side with a picture of what it sells (djsaintg 2026-12-20, Stormwind-style)
            sign(t, mx, doorSouth ? sp.z2() : sp.z1(), sp.door(), y, "sign_" + sp.site().substring("cap_shop_".length()));
            t.site(sp.site(), mx, y + 1, back + step);
        }
    }

    /**
     * A WoW-style hanging sign (our HytaleRPG_ShopSign_* blocks: the Tavern sign's bracket and board with a picture
     * painted on) for the door at (dx, dz) in a wall facing {@code side}: straight above the door (djsaintg
     * 2026-12-23; it used to hang two blocks along the wall), one block out, just over the door's top, its arm
     * sticking out into the street so the board is read by people walking along it.
     */
    static void sign(TownPlan t, int dx, int dz, char side, int y, String key) {
        int ox = side == 'e' ? 1 : side == 'w' ? -1 : 0, oz = side == 's' ? 1 : side == 'n' ? -1 : 0;
        t.set(dx + ox, y + 3, dz + oz, key, oz != 0 ? EAST : SOUTH);
    }

    // ---- Cinder Row, the slums (djsaintg 2026-12-20; docs/slums-inspiration.md) ---------------------------------------

    /** Alley cells you can walk to from the street (the district's north row), with cell (bx, bz) blocked too (-1 = none). */
    static int walkable(boolean[][] blocked, int bx, int bz) {
        int w = blocked.length, h = blocked[0].length, n = 0;
        boolean[][] seen = new boolean[w][h];
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        for (int x = 0; x < w; x++) {
            if (!blocked[x][0] && !(x == bx && bz == 0)) { seen[x][0] = true; q.add(new int[] {x, 0}); }
        }
        while (!q.isEmpty()) {
            int[] c = q.poll();
            n++;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = c[0] + d[0], z = c[1] + d[1];
                if (x < 0 || z < 0 || x >= w || z >= h || seen[x][z] || blocked[x][z] || (x == bx && z == bz)) continue;
                seen[x][z] = true;
                q.add(new int[] {x, z});
            }
        }
        return n;
    }

    /** Shacks: x1, z1, x2, z2, wall height, door side ('n','s','e','w'). Our own design, never pasted prefabs. */
    static final int[][] SHACKS = {
        {3, 40, 8, 44, 4, 'e'}, {3, 46, 7, 51, 5, 'e'}, {3, 53, 8, 57, 3, 'e'}, {3, 59, 7, 66, 4, 'e'},
        {13, 40, 18, 44, 4, 'w'}, {20, 40, 24, 45, 3, 's'}, {15, 46, 20, 50, 5, 'w'}, {22, 47, 24, 50, 3, 'w'},
        {16, 53, 21, 58, 4, 'n'}, {10, 59, 15, 66, 4, 'n'}, {18, 60, 24, 66, 5, 'w'}, {10, 53, 13, 57, 3, 'e'},
        {22, 53, 24, 57, 3, 'n'}};

    /**
     * The south-west corner inside the walls (x 3..24, z 39..67): cramped shacks of deadwood and redwood leaning on
     * the city walls and on each other, crooked dirt alleys between them, hide patches on sagging flat roofs, gaps
     * in the planks, rubble and trash against the walls, and only a few dim lanterns. Inspired by how Hytale builds
     * its own ruins (deadwood, hide, rubble) and by the feel of Stormwind's shabby quarter.
     */
    static void slums(TownPlan t, int y) {
        java.util.Random r = new java.util.Random(1312L);
        int X1 = 3, Z1 = 39, X2 = 24, Z2 = 67;
        // the ground: churned dirt, mud and gravel instead of paving (the lane through here ends at the west street)
        for (int x = X1; x <= X2; x++) {
            for (int z = Z1; z <= Z2; z++) {
                int n = r.nextInt(10);
                t.set(x, y, z, n < 5 ? "slum_dirt" : n < 8 ? "slum_mud" : "slum_gravel");
                t.fill(x, y + 1, z, x, y + 8, z, AIR);
            }
        }
        boolean[][] taken = new boolean[X2 - X1 + 1][Z2 - Z1 + 1];
        java.util.Set<String> doorways = new java.util.HashSet<>();   // the cells outside each door stay clear
        java.util.List<int[]> doors = new java.util.ArrayList<>();     // {outside x, z, door x, z, shack height}
        for (int[] s : SHACKS) {
            int[] out = shack(t, r, y, s[0], s[1], s[2], s[3], s[4], (char) s[5]);
            doorways.add(out[0] + "," + out[1]);
            doorways.add((2 * out[0] - out[2]) + "," + (2 * out[1] - out[3]));
            doors.add(new int[] {out[0], out[1], out[2], out[3], s[4]});
            for (int x = s[0]; x <= s[2]; x++) for (int z = s[1]; z <= s[3]; z++) taken[x - X1][z - Z1] = true;
        }
        // clutter in the alleys (djsaintg 2026-12-23: you had to climb over roofs to get two blocks on): only against
        // a wall, never in a one-block-wide passage, and each piece only if every alley cell and every door can
        // still be reached on foot from the street (checked with a walk over the whole district).
        boolean[][] blocked = new boolean[X2 - X1 + 1][Z2 - Z1 + 1];
        for (int x = X1; x <= X2; x++) for (int z = Z1; z <= Z2; z++) blocked[x - X1][z - Z1] = taken[x - X1][z - Z1];
        int open = walkable(blocked, -1, -1);
        for (int x = X1; x <= X2; x++) {
            for (int z = Z1 + 1; z <= Z2; z++) {
                if (taken[x - X1][z - Z1] || doorways.contains(x + "," + z)) continue;
                boolean byWall = x == X1 || z == Z2 || (x > X1 && taken[x - 1 - X1][z - Z1]) || (x < X2 && taken[x + 1 - X1][z - Z1]);
                if (!byWall) continue;
                int n = r.nextInt(100);
                if (n >= 17) continue;
                boolean narrowX = (x == X1 || blocked[x - 1 - X1][z - Z1]) && (x == X2 || blocked[x + 1 - X1][z - Z1]);
                boolean narrowZ = (z == Z1 || blocked[x - X1][z - 1 - Z1]) && (z == Z2 || blocked[x - X1][z + 1 - Z1]);
                if (narrowX || narrowZ) continue;                              // a one-wide passage: keep it clear
                if (walkable(blocked, x - X1, z - Z1) != open - 1) continue;  // it would cut part of the alleys off
                blocked[x - X1][z - Z1] = true;
                open--;
                if (n < 6) t.set(x, y + 1, z, "slum_trash");
                else if (n < 14) t.set(x, y + 1, z, n < 10 ? "slum_rubble" : "slum_rubble2");
                else t.set(x, y + 1, z, "crate");
            }
        }
        // a dim lantern beside every door, hanging from a deadwood beam sticking out of the shack wall above head
        // height (djsaintg 2026-12-23: lanterns on the walls instead of on posts in the alleys; a fence arm looked odd)
        for (int[] d : doors) {
            int ox = d[0] - d[2], oz = d[1] - d[3];               // out of the door
            int ax = oz != 0 ? 1 : 0, az = ox != 0 ? 1 : 0;        // along the wall
            for (int side : new int[] {1, -1}) {
                int wx = d[2] + ax * side, wz = d[3] + az * side;   // the wall block beside the door
                int lx = wx + ox, lz = wz + oz;                     // in front of it, over the alley
                boolean wall = wx >= X1 && wx <= X2 && wz >= Z1 && wz <= Z2 && taken[wx - X1][wz - Z1];
                boolean overAlley = lx >= X1 && lx <= X2 && lz >= Z1 && lz <= Z2 && !taken[lx - X1][lz - Z1];
                if (!wall || !overAlley) continue;
                int top = y + Math.max(4, Math.min(d[4] + 1, 5));    // the arm at the eaves, never below head height + 1
                t.set(lx, top, lz, "slum_lantern_arm", oz != 0 ? TownPlan.BEAM_ALONG_Z : TownPlan.BEAM_ALONG_X);   // points out of the wall
                t.set(lx, top - 1, lz, "slum_lantern_hanging");
                break;
            }
        }
        // the residents, and the spot the guards send you to
        t.site("cap_slums", 11, y + 1, 40);
        t.site("slum_beggar", 10, y + 1, 47);
        t.site("slum_urchin", 17, y + 1, 52);
        t.site("slum_fence", 16, y + 1, 63);
    }

    /** One shack: a plank box on redwood corner posts with gaps, a sagging flat roof patched with hide, a door, a pot and a lantern inside. */
    static int[] shack(TownPlan t, java.util.Random r, int y, int x1, int z1, int x2, int z2, int h, char door) {
        t.fill(x1, y, z1, x2, y, z2, "slum_plank");
        int top = y + h;
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                boolean edge = x == x1 || x == x2 || z == z1 || z == z2;
                if (!edge) continue;
                boolean corner = (x == x1 || x == x2) && (z == z1 || z == z2);
                for (int yy = y + 1; yy <= top; yy++) {
                    if (corner) {
                        t.set(x, yy, z, "slum_post");
                        continue;
                    }
                    int n = r.nextInt(100);
                    // gaps in the walls (never at the bottom row: no holes to crawl through), mixed old boards
                    if (yy > y + 1 && n < 9) t.set(x, yy, z, AIR);
                    else t.set(x, yy, z, n < 55 ? "slum_plank" : n < 80 ? "slum_deco" : "slum_plank_half");
                }
            }
        }
        // the roof: flat deadwood with hide patches, some missing, one corner sagging a block lower
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                int n = r.nextInt(100);
                boolean sag = x == x2 && z == z2;
                int ry = sag ? top : top + 1;
                if (n < 4 && x != x1 && z != z1) continue;   // a hole
                t.set(x, ry, z, n < 30 ? "slum_hide" : "slum_roof");
            }
        }
        int mx = (x1 + x2) / 2, mz = (z1 + z2) / 2;
        int dx = switch (door) { case 'e' -> x2; case 'w' -> x1; default -> mx; };
        int dz = switch (door) { case 'n' -> z1; case 's' -> z2; default -> mz; };
        t.door(dx, y + 1, dz, switch (door) { case 'n' -> NORTH; case 'e' -> EAST; case 'w' -> WEST; default -> SOUTH; });
        // inside: a pot, a crate and one dim lantern
        t.set(x1 + 1, y + 1, z1 + 1, "slum_pot");
        t.set(x2 - 1, y + 1, z2 - 1, "crate");
        t.set(x1 + 1, y + 1, z2 - 1, "slum_lantern");
        int ox = door == 'e' ? 1 : door == 'w' ? -1 : 0, oz = door == 's' ? 1 : door == 'n' ? -1 : 0;
        return new int[] {dx + ox, dz + oz, dx, dz};   // the cell outside the door, and the door itself
    }

    // ---- the inn (djsaintg 2026-12-20) ------------------------------------------------------------------------

    /**
     * A room to rent at the capital inn: its id, tier ("copper" 5c a night, "silver" 1s, "gold" 1g), its door
     * (lower block; the door is two blocks tall) and the standing spot beside its bed, relative x/z. The plan
     * records sites "{id}_door" and "{id}_bed" for their absolute heights.
     */
    public record InnRoomSpec(String id, String tier, int doorX, int doorZ, int bedX, int bedZ) {}

    /** Every rentable room, in a fixed order (the plugin's InnRoom list follows it). */
    public static final java.util.List<InnRoomSpec> INN_ROOMS = java.util.List.of(
        new InnRoomSpec("inn_c1", "copper", 80, -21, 81, -24),
        new InnRoomSpec("inn_c2", "copper", 86, -21, 86, -24),
        new InnRoomSpec("inn_c3", "copper", 86, -18, 86, -15),
        new InnRoomSpec("inn_c4", "copper", 90, -18, 91, -15),
        new InnRoomSpec("inn_c5", "copper", 95, -18, 96, -15),
        new InnRoomSpec("inn_s1", "silver", 91, -21, 91, -24),
        new InnRoomSpec("inn_g1", "gold", 84, -20, 93, -23));

    /**
     * The Gilded Hearth (x 78..98, z -26..-13, door south onto the plaza). Floors at y (ground), y+5, y+10; roof
     * over y+15. Ground floor: kitchen and bar (north-west), tables, Rosalind's check-in counter (south-east).
     * Floor 2: a corridor (z -20..-19) with three rooms north and three south: five copper rooms the size of a
     * Fairford inn room (4x4) and one silver room (9x4), about 2/3 / 1/3 of the floor. Floor 3: a landing at the
     * stairs and the gold penthouse behind its own door. Stairs in the west bay: flight A (x 79..80) climbs south
     * from the ground floor to floor 2 (arriving at z -14), flight B (x 81..82) climbs north from there to floor 3
     * (arriving at z -19). Every room door is listed in {@link #INN_ROOMS} so only paying guests get through.
     */
    static void inn(TownPlan t, int y) {
        int x1 = 78, x2 = 98, z1 = -26, z2 = -13, f2 = y + 5, f3 = y + 10;
        building(t, x1, z1, x2, z2, y, 's', 15, true);
        // windows on the upper floors (not where an inner wall meets the outer wall)
        for (int wy : new int[] {y + 7, y + 12}) {
            for (int x = x1 + 2; x < x2 - 1; x += 3) {
                if (x == 83 || x == 88 || x == 93 || x == 84) continue;
                t.set(x, wy, z1, "cap_window", TownPlan.ALONG_X);
                t.set(x, wy, z2, "cap_window", TownPlan.ALONG_X);
            }
            for (int z = z1 + 2; z < z2 - 1; z += 3) {
                if (z == -21 || z == -18) continue;
                t.set(x2, wy, z, "cap_window", TownPlan.ALONG_Z);
            }
        }
        // ---- floors (with holes over the stairs) ----
        t.fill(x1 + 1, f2, z1 + 1, x2 - 1, f2, z2 - 1, "cap_floor");
        t.fill(79, f2, -17, 80, f2, -15, AIR);                    // headroom over flight A
        t.fill(x1 + 1, f3, z1 + 1, x2 - 1, f3, z2 - 1, "cap_floor");
        t.fill(81, f3, -18, 82, f3, -16, AIR);                    // headroom over flight B (two wide since 2026-12-20)
        // ---- stairs ----
        for (int k = 0; k < 4; k++) {                             // A: z -18 (y+1) .. -15 (y+4), climbing south
            int z = -18 + k, sy = y + 1 + k;
            t.fill(79, sy, z, 80, sy, z, "cap_stair", TownPlan.stairRot(0, 1));
            if (sy > y + 1) t.fill(79, y + 1, z, 80, sy - 1, z, "cap_wall");   // solid under the steps
        }
        for (int k = 0; k < 4; k++) {                             // B: z -15 (y+6) .. -18 (y+9), climbing north
            int z = -15 - k, sy = y + 6 + k;
            t.fill(81, sy, z, 82, sy, z, "cap_stair", TownPlan.stairRot(0, -1));   // djsaintg: 1 wide was too tight
            if (sy > y + 6) t.fill(81, y + 6, z, 82, sy - 1, z, "cap_wall");
        }
        t.fenceLine(79, -18, 80, -18, f2 + 1, "cap_rail");        // floor 2: don't walk off the ledge into flight A
        t.fill(83, f2 + 1, -18, 83, f3 - 1, -14, "cap_wall");     // floor 2: flight B's east side
        // floor 3: rails round flight B's opening, corners included (djsaintg 2026-12-20: missing corner railings)
        t.fenceLine(80, -18, 80, -15, f3 + 1, "cap_rail");
        t.fenceLine(83, -18, 83, -15, f3 + 1, "cap_rail");
        t.fenceLine(81, -15, 82, -15, f3 + 1, "cap_rail");
        // ---- ground floor ----
        int g = y + 1;
        t.put(80, g, -25, "stove", TownPlan.SOUTH);               // kitchen: x 79..80
        t.set(81, g, -25, "barrel");
        t.set(82, g, -25, "barrel");
        t.set(79, g, -23, "barrel");
        t.fill(79, g, -22, 82, g, -22, "counter");                // the bar
        t.set(80, g + 1, -22, "mug");
        t.set(82, g + 1, -22, "plate");
        for (int[] tb : new int[][] {{86, -24}, {91, -24}, {83, -17}, {88, -18}}) {   // south pair: 3 west, 2 south (djsaintg 2026-12-20)
            t.put(tb[0], g, tb[1], "table", TownPlan.SOUTH);
            t.set(tb[0], g, tb[1] - 1, "stool");
            t.set(tb[0] + 1, g, tb[1] - 1, "stool");
            t.set(tb[0], g, tb[1] + 2, "stool");
            t.set(tb[0] + 1, g, tb[1] + 2, "stool");
            t.set(tb[0], g + 1, tb[1], "plate");
        }
        t.set(96, g, -25, "barrel");
        t.set(97, g, -25, "barrel");
        t.set(97, g, -24, "barrel");
        // the check-in counter (south-east): an L facing the door, Rosalind behind it
        t.fill(93, g, -17, 97, g, -17, "counter");
        t.fill(93, g, -16, 93, g, -14, "counter");
        t.set(93, g + 1, -15, "inkwell");
        t.set(97, g, -14, "chest");
        t.put(97, g, -16, "wall_shelf", TownPlan.WEST);
        t.site("cap_inn", 95, g, -15);
        t.lights(79, -25, 82, -23, y + 4);                       // kitchen
        t.lights(84, -25, 97, -14, y + 4);                       // dining room + counter
        // ---- floor 2: corridor, three rooms north, three south ----
        int h = f2 + 1, hTop = f3 - 1;
        t.fill(79, h, -21, 97, hTop, -21, "cap_wall");          // north rooms' wall
        t.fill(83, h, -25, 83, hTop, -22, "cap_wall");
        t.fill(88, h, -25, 88, hTop, -22, "cap_wall");
        t.fill(84, h, -18, 97, hTop, -18, "cap_wall");          // south rooms' wall
        t.fill(88, h, -17, 88, hTop, -14, "cap_wall");
        t.fill(93, h, -17, 93, hTop, -14, "cap_wall");
        // copper rooms: bed against the far wall, a chest and a lantern
        innRoom(t, h, 80, -21, TownPlan.SOUTH, 79, -25, TownPlan.SOUTH, 82, -25, 82, -22);   // c1
        innRoom(t, h, 86, -21, TownPlan.SOUTH, 84, -25, TownPlan.SOUTH, 87, -25, 87, -22);   // c2
        innRoom(t, h, 86, -18, TownPlan.NORTH, 84, -16, TownPlan.SOUTH, 87, -14, 87, -16);   // c3
        innRoom(t, h, 90, -18, TownPlan.NORTH, 89, -16, TownPlan.SOUTH, 92, -14, 92, -16);   // c4
        innRoom(t, h, 95, -18, TownPlan.NORTH, 94, -16, TownPlan.SOUTH, 97, -14, 97, -16);   // c5
        // the silver room (x 89..97): a better bed, a table with two chairs, a bookcase, a chest
        t.door(91, h, -21, TownPlan.SOUTH);
        t.put(89, h, -25, "bed_silver", TownPlan.SOUTH);
        t.put(94, h, -25, "table", TownPlan.SOUTH);
        t.put(93, h, -24, "chair", TownPlan.EAST);
        t.put(96, h, -24, "chair", TownPlan.WEST);
        t.set(94, h + 1, -25, "books");
        t.put(92, h, -25, "bookshelf", TownPlan.SOUTH);
        t.set(97, h, -25, "chest");
        t.set(97, h, -22, "lamp");
        t.set(89, h, -22, "lamp");
        // every room lit on its own, after its walls
        t.lights(79, -25, 82, -22, hTop);
        t.lights(84, -25, 87, -22, hTop);
        t.lights(89, -25, 97, -22, hTop);
        t.lights(84, -17, 87, -14, hTop);
        t.lights(89, -17, 92, -14, hTop);
        t.lights(94, -17, 97, -14, hTop);
        t.lights(84, -20, 97, -19, hTop);                        // corridor (clear of flight B)
        t.set(79, h, -14, "lamp");                               // the stair bay (x 80 and z -14 stay clear: the way to flight B)
        // ---- floor 3: the landing and the gold penthouse ----
        int p = f3 + 1, pTop = y + 14;
        t.fill(84, p, -25, 84, pTop, -14, "cap_wall");          // the penthouse's west wall, its door into the landing
        t.door(84, p, -20, TownPlan.EAST);
        t.put(94, p, -25, "bed_gold", TownPlan.SOUTH);           // x 94..96, z -25..-22
        t.put(89, p, -25, "desk", TownPlan.SOUTH);               // x 89..90, z -25..-24
        t.put(89, p, -23, "chair", TownPlan.NORTH);
        t.set(90, p + 1, -25, "inkwell");
        t.set(89, p + 1, -24, "books");
        for (int bz = -25; bz <= -23; bz++) {
            for (int by = p; by <= p + 1; by++) t.put(85, by, bz, "bookshelf", TownPlan.EAST);
        }
        t.put(91, p, -17, "table", TownPlan.SOUTH);               // a dining table by the windows
        t.put(90, p, -17, "chair", TownPlan.EAST);
        t.put(93, p, -17, "chair", TownPlan.WEST);
        t.set(91, p + 1, -17, "plate");
        t.set(92, p + 1, -16, "mug");
        t.put(96, p, -15, "cap_bench", TownPlan.WEST);
        t.set(97, p, -22, "chest");
        t.set(97, p, -21, "chest");
        t.put(97, p + 1, -18, "painting", TownPlan.WEST);
        for (int[] c : new int[][] {{86, -14}, {97, -14}, {86, -21}, {97, -25}}) t.set(c[0], p, c[1], "cap_lamp");
        t.put(80, p, -25, "cap_bench", TownPlan.SOUTH);           // the landing: a bench and a lantern
        t.set(79, p, -21, "cap_lamp");
        // the rooms' doors and bed spots, for the plugin (absolute heights come from these sites)
        for (InnRoomSpec r : INN_ROOMS) {
            int fy = "gold".equals(r.tier()) ? p : h;
            t.site(r.id() + "_door", r.doorX(), fy, r.doorZ());
            t.site(r.id() + "_bed", r.bedX(), fy, r.bedZ());
        }
    }

    /** A copper room: its door, a bed (origin bx, bz), a chest and a standing lantern. */
    static void innRoom(TownPlan t, int h, int dx, int dz, int doorRot, int bx, int bz, int bedRot, int cx, int cz, int lx, int lz) {
        t.door(dx, h, dz, doorRot);
        t.put(bx, h, bz, "bed", bedRot);
        t.set(cx, h, cz, "chest");
        t.set(lx, h, lz, "lamp");
    }

    // ---- the artisans' guild (djsaintg 2026-12-20: every city but Fairford has one, benches free to use) -------

    /**
     * The Artisans' Guild (x 52..72, z 14..26, door north onto the plaza), two floors (y and y+6), each artisan at
     * their own working benches. Ground floor: the smithy (west: anvil, armourer's bench, furnace), the workshop
     * (east: workbench, furnace) and the weapons trainer in the middle. Upstairs: the kitchen (west), leather and
     * loom (front middle), alchemy and arcane benches (east), the farmer's bench (back east). Stairs along the back
     * wall (x 60..64, z 24..25) climb east to floor 2.
     */
    static void guild(TownPlan t, int y) {
        int x1 = 52, x2 = 72, z1 = 14, z2 = 26, up = y + 6;
        building(t, x1, z1, x2, z2, y, 'n', 11, true);
        for (int x = x1 + 2; x < x2 - 1; x += 3) {
            if (Math.abs(x - 62) > 1) t.set(x, y + 8, z1, "cap_window", TownPlan.ALONG_X);
            t.set(x, y + 8, z2, "cap_window", TownPlan.ALONG_X);
        }
        for (int z = z1 + 2; z < z2 - 1; z += 3) {
            t.set(x1, y + 8, z, "cap_window", TownPlan.ALONG_Z);
            t.set(x2, y + 8, z, "cap_window", TownPlan.ALONG_Z);
        }
        t.fill(x1 + 1, up, z1 + 1, x2 - 1, up, z2 - 1, "cap_floor");
        // stairs: x 60 (y+1) .. 64 (y+5), climbing east, arriving at x 65 on floor 2
        for (int k = 0; k < 5; k++) {
            int x = 60 + k, sy = y + 1 + k;
            t.fill(x, sy, 24, x, sy, 25, "cap_stair", TownPlan.stairRot(1, 0));
            if (sy > y + 1) t.fill(x, y + 1, 24, x, sy - 1, 25, "cap_wall");
            if (k >= 2) t.fill(x, up, 24, x, up, 25, AIR);          // headroom
        }
        t.fenceLine(61, 23, 64, 23, up + 1, "cap_rail");        // corner at x 61 included (djsaintg 2026-12-20)
        t.fenceLine(61, 24, 61, 25, up + 1, "cap_rail");
        int g = y + 1;
        // the smithy (west)
        t.put(54, g, 25, "anvil", TownPlan.NORTH);
        t.put(57, g, 25, "armor_bench", TownPlan.NORTH);
        t.put(53, g, 19, "furnace", TownPlan.EAST);
        t.site("cap_g_smith", 56, g, 22);
        // the workshop (east)
        t.put(70, g, 25, "workbench", TownPlan.NORTH);
        t.put(67, g, 25, "furnace", TownPlan.NORTH);
        t.site("cap_g_artisan", 69, g, 22);
        // the weapons trainer in the middle of the hall
        t.site("cap_trainer", 62, g, 20);
        t.lights(x1 + 1, z1 + 1, x2 - 1, 23, up - 1);
        // floor 2
        int f = up + 1;
        t.put(54, f, 25, "stove", TownPlan.NORTH);                // kitchen (west)
        t.set(57, f, 25, "campfire");
        t.put(54, f, 20, "table", TownPlan.SOUTH);
        t.set(54, f, 19, "stool");
        t.set(55, f, 19, "stool");
        t.site("cap_g_cook", 56, f, 22);
        t.put(60, f, 15, "tannery", TownPlan.SOUTH);              // leather and loom (front middle)
        t.put(64, f, 15, "loom", TownPlan.SOUTH);
        t.site("cap_g_tanner", 62, f, 17);
        t.put(68, f, 15, "alchemy", TownPlan.SOUTH);              // alchemy and arcane (east)
        t.put(71, f, 15, "arcane", TownPlan.SOUTH);
        t.site("cap_g_alchemist", 69, f, 17);
        t.put(70, f, 25, "farming", TownPlan.NORTH);              // the farmer's bench (back east)
        t.site("cap_g_farmer", 68, f, 23);
    }

    /** A marble hall with pillar corners, a carved band, windows, a door, lanterns, a blue tiled roof and its NPC. */
    static void hall(TownPlan t, int x1, int z1, int x2, int z2, int y, char door, int height, String site, int sx, int sz) {
        building(t, x1, z1, x2, z2, y, door, height, true);
        t.site(site, sx, y + 1, sz);
    }

    static void house(TownPlan t, int x1, int z1, int x2, int z2, int y, char door) {
        building(t, x1, z1, x2, z2, y, door, 5, false);
    }

    static void building(TownPlan t, int x1, int z1, int x2, int z2, int y, char doorSide, int height, boolean grand) {
        t.foundation(x1 - 1, z1 - 1, x2 + 1, z2 + 1, y - 1, "cap_foundation");
        t.fill(x1 - 1, y + 1, z1 - 1, x2 + 1, y + height + 9, z2 + 1, AIR);
        t.fill(x1, y, z1, x2, y, z2, grand ? "cap_plaza" : "cap_floor");
        int top = y + height;
        t.fill(x1, y + 1, z1, x2, top, z2, "cap_wall");
        t.fill(x1 + 1, y + 1, z1 + 1, x2 - 1, top, z2 - 1, AIR);
        for (int[] c : new int[][] {{x1, z1}, {x1, z2}, {x2, z1}, {x2, z2}}) {
            t.set(c[0], y + 1, c[1], "cap_pillar_base");
            t.fill(c[0], y + 2, c[1], c[0], top, c[1], "cap_pillar");
        }
        t.fill(x1, top, z1, x2, top, z1, "cap_trim");
        t.fill(x1, top, z2, x2, top, z2, "cap_trim");
        t.fill(x1, top, z1, x1, top, z2, "cap_trim");
        t.fill(x2, top, z1, x2, top, z2, "cap_trim");
        int mx = (x1 + x2) / 2, mz = (z1 + z2) / 2;
        for (int x = x1 + 2; x < x2 - 1; x += 3) {
            if (!(doorSide == 'n' && Math.abs(x - mx) <= 1)) t.set(x, y + 2, z1, "cap_window", TownPlan.ALONG_X);
            if (!(doorSide == 's' && Math.abs(x - mx) <= 1)) t.set(x, y + 2, z2, "cap_window", TownPlan.ALONG_X);
        }
        for (int z = z1 + 2; z < z2 - 1; z += 3) {
            if (!(doorSide == 'w' && Math.abs(z - mz) <= 1)) t.set(x1, y + 2, z, "cap_window", TownPlan.ALONG_Z);
            if (!(doorSide == 'e' && Math.abs(z - mz) <= 1)) t.set(x2, y + 2, z, "cap_window", TownPlan.ALONG_Z);
        }
        t.gable(x1, z1, x2, z2, top + 1, (x2 - x1) >= (z2 - z1), "cap_roof", "cap_wall");
        int dx = switch (doorSide) { case 'e' -> x2; case 'w' -> x1; default -> mx; };
        int dz = switch (doorSide) { case 'n' -> z1; case 's' -> z2; default -> mz; };
        t.door(dx, y + 1, dz, switch (doorSide) { case 'n' -> NORTH; case 'e' -> EAST; case 'w' -> WEST; default -> SOUTH; });
        // a doorstep path out to the street, and a banner beside a grand door
        int ox = doorSide == 'e' ? 1 : doorSide == 'w' ? -1 : 0, oz = doorSide == 's' ? 1 : doorSide == 'n' ? -1 : 0;
        t.fill(dx + ox, y, dz + oz, dx + ox * 2, y, dz + oz * 2, "cap_street");
        if (grand) {
            int bx = dx + (oz != 0 ? 2 : 0), bz = dz + (ox != 0 ? 2 : 0);
            t.set(bx + ox, y + 3, bz + oz, "cap_banner", switch (doorSide) { case 'n' -> NORTH; case 'e' -> EAST; case 'w' -> WEST; default -> SOUTH; });
        }
        t.lights(x1 + 1, z1 + 1, x2 - 1, z2 - 1, top);
    }

    /**
     * Inside the keep (djsaintg 2026-12-23: a ruler doesn't work from an empty hall). The keep is x 112..134, z -18..18,
     * door west at z 0, walls up to y+12. Ground floor (y+1..y+5): the Regent's Hall, Corvenhall's civic offices: a
     * royal carpet up the middle to the dais, the Regent's desk on it (chair, banners, a statue on each corner), four
     * clerks at desks along the sides with bookshelves behind them, benches and plants by the door. A stair in the
     * north-east corner climbs to floor 2 (floor at y+6): the Regent's apartment, grander than the inn's gold
     * penthouse, in rooms off a gallery: study, dining room for eight, sitting room, bedroom (royal four-poster,
     * wardrobe, chest), and a steward. Royal + Temple Light furniture (vanilla blocks by id).
     */
    static void regentHall(TownPlan t, int y) {
        int g = y + 1, up = y + 6, f = up + 1;
        // ---- ground floor ----
        // a blue runner with a gold border set into the floor from the door to the dais (djsaintg 2026-12-23: the
        // royal carpet's own pattern runs diagonally, a row of them looked crooked); flush, so nothing to trip on
        t.fill(113, y, -1, 129, y, 0, "runner");
        t.fill(113, y, -2, 129, y, -2, "runner_edge");
        t.fill(113, y, 1, 129, y, 1, "runner_edge");
        // the throne in the middle of the dais, the Regent in front of it between his two guards; nothing in front
        // of him (djsaintg 2026-12-23: a desk on the raised dais hid him). His desk is on a side platform (north).
        t.site("cap_regent", 132, y + 2, 0);
        // his own guard, in mithril, one each side of him (djsaintg 2026-12-23: more than the door guards)
        t.site("cap_regent_guard_n", 132, y + 2, -2);
        t.site("cap_regent_guard_s", 132, y + 2, 2);
        t.put(133, y + 2, 0, "royal_chair", TownPlan.WEST);                                       // the throne
        // the work station: the dais runs on north into a raised side platform, his desk against the east wall
        t.fill(130, y + 1, -8, 133, y + 1, -4, "cap_trim");
        t.put(132, y + 2, -7, "temple_table", TownPlan.SOUTH);                                    // x 132..133, z -7..-6
        t.put(131, y + 2, -6, "royal_chair", TownPlan.EAST);                                      // facing the desk
        t.set(132, y + 3, -7, "inkwell");
        t.set(133, y + 3, -7, "books");
        t.set(132, y + 3, -6, "scroll");
        t.set(130, y + 2, -8, "cap_lamp");
        // the wall behind the dais, laid out for the dais level (djsaintg 2026-12-23: its windows and banners sat a
        // block too low behind him): the building's window grid there is walled up, then banners either side of the
        // throne, a window each side of them and one over the work station, all a block higher than the hall's
        for (int z = -8; z <= 3; z++) t.set(134, y + 2, z, "cap_wall");
        t.set(133, y + 4, -1, "cap_banner", TownPlan.WEST);
        t.set(133, y + 4, 1, "cap_banner", TownPlan.WEST);
        t.set(134, y + 3, -3, "cap_window", TownPlan.ALONG_Z);
        t.set(134, y + 3, 3, "cap_window", TownPlan.ALONG_Z);
        t.set(134, y + 3, -6, "cap_window", TownPlan.ALONG_Z);
        t.put(130, y + 2, -3, "cap_statue", TownPlan.WEST);
        t.put(130, y + 2, 3, "cap_statue", TownPlan.WEST);
        // the clerks: desks facing the aisle, a chair for visitors in front, papers on top
        int[][] clerks = {{116, -12, -14, -10}, {121, -12, -14, -10}, {116, 11, 14, 10}, {121, 11, 14, 10}};
        for (int i = 0; i < clerks.length; i++) {
            int[] c = clerks[i];
            boolean north = c[1] < 0;
            t.put(c[0], g, c[1], "desk", TownPlan.SOUTH);                                         // x..x+1, z..z+1
            t.set(c[0], g + 1, c[1] + (north ? 0 : 1), "books");
            t.set(c[0] + 1, g + 1, c[1] + (north ? 0 : 1), i % 2 == 0 ? "inkwell" : "scroll");
            t.put(c[0], g, c[3], "chair", north ? TownPlan.NORTH : TownPlan.SOUTH);               // the visitor's chair
            t.site("cap_clerk_" + (i + 1), c[0] + 1, g, c[2]);
        }
        // bookshelves two high along the long walls (the north one stops short of the stair)
        for (int x = 114; x <= 122; x++) for (int by = g; by <= g + 1; by++) t.put(x, by, -17, "bookshelf", TownPlan.SOUTH);
        for (int x = 114; x <= 128; x++) for (int by = g; by <= g + 1; by++) t.put(x, by, 17, "bookshelf", TownPlan.NORTH);
        // benches for petitioners and plants by the door
        t.put(115, g, -5, "cap_bench", TownPlan.SOUTH);
        t.put(115, g, 5, "cap_bench", TownPlan.NORTH);
        t.set(113, g, -3, "royal_pot");
        t.set(113, g, 3, "royal_pot");
        // ---- the stair: x 124 (y+1) .. 128 (y+5) along the north wall, climbing east, arriving at x 129 on floor 2 ----
        t.fill(113, up, -17, 133, up, 17, "cap_floor");
        for (int k = 0; k < 5; k++) {
            int x = 124 + k, sy = y + 1 + k;
            t.fill(x, sy, -16, x, sy, -15, "cap_stair", TownPlan.stairRot(1, 0));
            if (sy > y + 1) t.fill(x, y + 1, -16, x, sy - 1, -15, "cap_wall");
            if (k >= 2) t.fill(x, up, -16, x, up, -15, AIR);                                      // headroom
        }
        t.fenceLine(125, -14, 128, -14, up + 1, "cap_rail");
        t.fenceLine(125, -16, 125, -15, up + 1, "cap_rail");
        t.lights(113, -13, 133, 17, up - 1);                                                     // under floor 2
        t.lights(113, -17, 122, -14, up - 1);
        // ---- floor 2: the Regent's apartment ----
        for (int x = 114; x <= 132; x += 3) {
            t.set(x, y + 8, -18, "cap_window", TownPlan.ALONG_X);
            t.set(x, y + 8, 18, "cap_window", TownPlan.ALONG_X);
        }
        for (int z = -16; z <= 16; z += 3) {
            if (Math.abs(z) > 1) t.set(112, y + 8, z, "cap_window", TownPlan.ALONG_Z);
            t.set(134, y + 8, z, "cap_window", TownPlan.ALONG_Z);
        }
        // rooms (djsaintg 2026-12-23: partition walls instead of one open floor): marble walls to the ceiling along
        // z -3 and z 3 leave a gallery (z -2..2) through the middle; a wall at x 123 splits each side into two rooms;
        // wide arches (2 wide, 3 high) open each room onto the gallery.
        int wallTop = y + 11;
        t.fill(113, f, -3, 133, wallTop, -3, "cap_wall");
        t.fill(113, f, 3, 133, wallTop, 3, "cap_wall");
        t.fill(123, f, -17, 123, wallTop, -4, "cap_wall");
        t.fill(123, f, 4, 123, wallTop, 17, "cap_wall");
        for (int ax : new int[] {117, 128}) {
            t.fill(ax, f, -3, ax + 1, f + 2, -3, AIR);
            t.fill(ax, f, 3, ax + 1, f + 2, 3, AIR);
        }
        // the study (north-east, where the stair arrives): desk, chair, a wall of books
        t.put(130, f, -10, "desk", TownPlan.SOUTH);                                               // x 130..131, z -10..-9
        t.put(130, f, -8, "royal_chair", TownPlan.NORTH);
        t.set(130, f + 1, -10, "scroll");
        t.set(131, f + 1, -10, "inkwell");
        for (int z = -13; z <= -5; z++) for (int by = f; by <= f + 1; by++) t.put(133, by, z, "bookshelf", TownPlan.WEST);
        t.set(124, f, -5, "cap_lamp");
        // the dining room (north-west): a long table for eight
        t.put(116, f, -11, "temple_table", TownPlan.SOUTH);                                       // x 116..117, z -11..-10
        t.put(118, f, -11, "temple_table", TownPlan.SOUTH);                                       // x 118..119
        for (int x = 116; x <= 119; x++) {
            t.put(x, f, -12, "royal_chair", TownPlan.SOUTH);
            t.put(x, f, -9, "royal_chair", TownPlan.NORTH);
            t.set(x, f + 1, x % 2 == 0 ? -11 : -10, "plate");
        }
        t.set(117, f + 1, -10, "mug");
        t.set(118, f + 1, -11, "mug");
        t.put(113, f + 1, -10, "painting", TownPlan.EAST);
        for (int[] c : new int[][] {{114, -16}, {122, -16}, {114, -4}}) t.set(c[0], f, c[1], "cap_lamp");
        // the sitting room (south-west): two couches facing a royal table
        t.put(118, f, 9, "royal_couch", TownPlan.SOUTH);                                          // x 117..118, z 9
        t.put(117, f, 10, "royal_table", TownPlan.SOUTH);                                         // x 117..118, z 10..11
        t.put(117, f, 12, "royal_couch", TownPlan.NORTH);                                         // x 117..118, z 12
        t.set(117, f + 1, 10, "mug");
        t.set(114, f, 16, "royal_pot");
        t.set(122, f, 16, "royal_pot");
        t.put(113, f, 13, "cap_statue", TownPlan.EAST);
        t.put(113, f + 1, 9, "painting", TownPlan.EAST);
        t.set(114, f, 4, "cap_lamp");
        // the bedroom (south-east): the royal four-poster with a clear block all round it, wardrobe, chest, lanterns
        t.put(127, f, 10, "bed_gold", TownPlan.SOUTH);                                            // x 127..129, z 10..13
        t.put(133, f, 6, "royal_wardrobe", TownPlan.WEST);                                        // z 5..6
        t.put(133, f, 16, "royal_chest", TownPlan.WEST);                                          // z 15..16
        t.set(132, f, 10, "cap_lamp");
        t.set(124, f, 16, "cap_lamp");
        t.set(124, f, 4, "cap_lamp");
        // the gallery through the middle: statues at the west end, paintings on the room walls, lanterns
        t.put(113, f, -2, "cap_statue", TownPlan.EAST);
        t.put(113, f, 2, "cap_statue", TownPlan.EAST);
        for (int x : new int[] {121, 125}) {
            t.put(x, f + 1, -2, "painting", TownPlan.SOUTH);
            t.put(x, f + 1, 2, "painting", TownPlan.NORTH);
        }
        t.set(133, f, -2, "cap_lamp");
        t.set(133, f, 2, "cap_lamp");
        t.site("cap_steward", 126, f, 0);
    }

    /** The keep at the east end: a great hall, a tall central tower, a paved court in front with guards. */
    static void keep(TownPlan t, int y) {
        t.fill(105, y, -12, 111, y, 12, "cap_plaza");
        int hallTop = y + 12;
        building(t, 112, -18, 134, 18, y, 'w', 12, true);
        // the central tower rising through the roof. It starts at the hall's ceiling: built up from the floor
        // (before 2026-12-20) its 9x9 walls stood in the middle of the great hall like a giant pillar in front of
        // the throne. A ceiling slab closes its base so the hall keeps its beams and lamps below it.
        int top = y + 26;
        t.fill(119, hallTop, -4, 127, top, 4, "cap_wall");
        t.fill(120, hallTop + 1, -3, 126, top - 1, 3, AIR);
        t.fill(119, top - 1, -4, 127, top - 1, 4, "cap_trim");
        for (int[] c : new int[][] {{119, -4}, {127, -4}, {119, 4}, {127, 4}}) t.fill(c[0], hallTop, c[1], c[0], top, c[1], "cap_pillar");
        t.gable(119, -4, 127, 4, top + 1, true, "cap_roof", "cap_wall");
        t.gable(119, -4, 127, 4, top + 1, false, "cap_roof", "cap_wall");
        // the throne dais at the back of the hall
        t.fill(130, y + 1, -3, 133, y + 1, 3, "cap_trim");
        regentHall(t, y);
        t.site("cap_keep_guard_n", 109, y + 1, -4);
        t.site("cap_keep_guard_s", 109, y + 1, 4);
        for (int z : new int[] {-10, 10}) lampPost(t, 106, z, y);
    }

    /** The chapel (north-east): a long, tall nave with a spire at its west end. */
    static void chapel(TownPlan t, int y) {
        building(t, 112, -62, 134, -44, y, 'w', 11, true);
        int top = y + 28;
        t.fill(106, y + 1, -56, 112, top, -50, "cap_wall");
        t.fill(107, y + 1, -55, 111, top - 1, -51, AIR);
        for (int[] c : new int[][] {{106, -56}, {112, -56}, {106, -50}, {112, -50}}) t.fill(c[0], y + 1, c[1], c[0], top, c[1], "cap_pillar");
        t.set(106, y + 1, -53, AIR);
        t.set(106, y + 2, -53, AIR);
        t.door(106, y + 1, -53, WEST);
        t.fill(105, y, -54, 105, y, -52, "cap_street");
        for (int h = y + 8; h < top - 2; h += 6) {
            t.set(106, h, -53, "cap_window", TownPlan.ALONG_Z);
            t.set(109, h, -56, "cap_window", TownPlan.ALONG_X);
            t.set(109, h, -50, "cap_window", TownPlan.ALONG_X);
        }
        t.gable(106, -56, 112, -50, top + 1, true, "cap_roof", "cap_wall");
        t.gable(106, -56, 112, -50, top + 1, false, "cap_roof", "cap_wall");
        t.door(112, y + 1, -53, WEST);                            // spire -> nave (the spire's wall covered the nave door)
        t.fill(130, y + 1, -55, 132, y + 1, -51, "cap_trim");    // the altar step
        t.site("cap_priest", 128, y + 1, -53);
    }
}
