package dev.hytalerpg.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Turns the town layout into block placements. Pure logic: it asks a {@link Ground} for terrain
 * heights and returns {@link Block}s; the Hytale layer writes them into the world. Blocks are named
 * by palette keys ("wall", "roof"...) that the content's palette maps to real Hytale block ids.
 *
 * Coordinates are relative to the town anchor (x/z), with absolute Y.
 */
public final class TownPlan {
    /** Terrain height lookup: the Y of the top solid block at (x, z), relative x/z. */
    public interface Ground {
        int surface(int x, int z);
    }

    /**
     * One block placement. {@code rot} is Hytale's yaw rotation index (0-3). Checked against the game's own
     * prefabs: furniture faces {@link #SOUTH} (+Z) at 0, {@link #EAST} at 1, {@link #NORTH} at 2, {@link #WEST}
     * at 3; doors, windows and fences run along X at 0/2 and along Z at 1/3.
     */
    public record Block(int x, int y, int z, String key, int rot) {
        public Block(int x, int y, int z, String key) {
            this(x, y, z, key, 0);
        }
    }

    /** Rotation index that makes a piece of furniture face this way. */
    public static final int SOUTH = 0, EAST = 1, NORTH = 2, WEST = 3;
    /** Rotation for doors/windows/fences in a wall or line running along X (0) or along Z (1). */
    public static final int ALONG_X = 0, ALONG_Z = 1;
    /** Rotation for a beam lying on its side along X (5) or Z (4): yaw + pitch, as in the game's prefabs. */
    public static final int BEAM_ALONG_X = 5, BEAM_ALONG_Z = 4;
    /** Ceiling lanterns this far apart give a room roughly 60%+ light at night (Hytale light fades per block). */
    static final int LIGHT_SPACING = 5;
    /** Deepest a foundation goes to reach the terrain below (deeper gaps stay open rather than make pillars). */
    static final int MAX_FILL = 24;

    /**
     * Blocks a multi-block piece covers at rotation 0, as {dx1, dx2, dy1, dy2, dz1, dz2} from its origin
     * (from the hitbox assets of the default palette). The game turns them with the block.
     */
    static final Map<String, int[]> FOOTPRINT = Map.ofEntries(
        Map.entry("bed", new int[] {0, 1, 0, 1, 0, 2}),
        Map.entry("table", new int[] {0, 1, 0, 0, 0, 1}),
        Map.entry("workbench", new int[] {-1, 0, 0, 0, 0, 0}),
        Map.entry("furnace", new int[] {-1, 0, 0, 1, 0, 0}),
        Map.entry("anvil", new int[] {-1, 0, 0, 1, 0, 0}),
        Map.entry("door", new int[] {0, 0, 0, 1, 0, 0}),
        Map.entry("armor_bench", new int[] {-1, 0, 0, 1, 0, 0}),
        Map.entry("stove", new int[] {-1, 0, 0, 1, 0, 0}),
        Map.entry("desk", new int[] {0, 1, 0, 0, 0, 1}),
        Map.entry("cart", new int[] {0, 1, 0, 0, 0, 1}),
        Map.entry("loom", new int[] {-1, 0, 0, 1, 0, 0}),
        Map.entry("tannery", new int[] {-1, 0, 0, 1, 0, 0}),
        Map.entry("bed_silver", new int[] {0, 1, 0, 1, 0, 2}),     // Bed_Village
        Map.entry("bed_gold", new int[] {0, 2, 0, 2, 0, 3}),       // Bed_Royal (a four-poster)
        Map.entry("alchemy", new int[] {-1, 0, 0, 1, 0, 0}),       // Bench_Alchemy hitbox
        Map.entry("arcane", new int[] {-1, 0, 0, 1, 0, 0}),        // uses the Bench_Alchemy hitbox
        Map.entry("farming", new int[] {-1, 0, 0, 1, 0, 0}),
        // the Regent's keep (2026-12-23), from the game's hitboxes: Bench, Table, Wardrobe, Carpet_Large, Chest_Large,
        // Chair_Tall, Statue
        Map.entry("royal_couch", new int[] {-1, 0, 0, 0, 0, 0}),
        Map.entry("royal_table", new int[] {0, 1, 0, 0, 0, 1}),
        Map.entry("temple_table", new int[] {0, 1, 0, 0, 0, 1}),
        Map.entry("royal_wardrobe", new int[] {-1, 0, 0, 1, 0, 0}),
        Map.entry("royal_carpet", new int[] {0, 1, 0, 0, 0, 1}),
        Map.entry("royal_chest", new int[] {-1, 0, 0, 0, 0, 0}),
        Map.entry("royal_chair", new int[] {0, 0, 0, 1, 0, 0}),
        Map.entry("cap_bench", new int[] {-1, 0, 0, 0, 0, 0}),
        Map.entry("cap_statue", new int[] {0, 0, 0, 2, 0, 0}));

    /** Every cell a block covers (just its own for 1x1 pieces), turned like the game turns hitboxes. */
    public static List<int[]> footprint(Block b) {
        int[] f = FOOTPRINT.getOrDefault(b.key(), new int[6]);
        List<int[]> cells = new ArrayList<>();
        for (int dx = f[0]; dx <= f[1]; dx++) {
            for (int dy = f[2]; dy <= f[3]; dy++) {
                for (int dz = f[4]; dz <= f[5]; dz++) {
                    int x = dx, z = dz;
                    for (int r = 0; r < (b.rot() & 3); r++) {   // Rotation.Ninety.rotateY: (x, z) -> (z, -x)
                        int t = x;
                        x = z;
                        z = -t;
                    }
                    cells.add(new int[] {b.x() + x, b.y() + dy, b.z() + z});
                }
            }
        }
        return cells;
    }

    /** Where a building's floor ended up (so NPCs can be placed on it). */
    public record Site(String id, int x, int y, int z) {}

    public static final String AIR = "air";

    private final List<Block> blocks = new ArrayList<>();
    private final List<Site> sites = new ArrayList<>();
    private final Ground ground;
    private int plazaY;

    public TownPlan(Ground ground) {
        this.ground = ground;
    }

    public List<Block> blocks() {
        return blocks;
    }

    public List<Site> sites() {
        return sites;
    }

    public int plazaY() {
        return plazaY;
    }

    /**
     * The default town of Fairford, grown the way an old village would: every building stands on the
     * natural ground of its own patch (no big levelled area), then a small town square is flattened around
     * the well, then paths run from the square to each doorstep, following the land one step at a time.
     */
    public static TownPlan fairford(Ground ground) {
        return fairford(ground, java.util.Set.of());
    }

    /**
     * The eight market stalls: front-left corner (x, z), "along" (ux, uz), "outward" (vx, vz), cloth, merchant site
     * (null = empty stall), animal site, cart side. See {@link #marketStall}.
     */
    static final Object[][] STALLS = {
        {-6, -8, 1, 0, 0, -1, "awning_blue", "stall_general", "horse_general", 1},
        {3, -8, 1, 0, 0, -1, "awning_green", "stall_grocer", "horse_grocer", -1},
        {8, -6, 0, 1, 1, 0, "awning_purple", "trader", "camel_trader", -1},
        {8, 3, 0, 1, 1, 0, "awning_red", null, null, 1},
        {3, 8, 1, 0, 0, 1, "awning_yellow", "stall_smith", "horse_smith", -1},
        {-6, 8, 1, 0, 0, 1, "awning_orange", null, null, 1},
        {-8, 3, 0, 1, -1, 0, "awning_cyan", "stall_alchemist", "horse_alchemist", 1},
        {-8, -6, 0, 1, -1, 0, "awning_white", null, null, -1},
    };

    /** One row of {@link #STALLS}; a merchant whose site is in {@code departed} has moved on: an empty stall, no cart. */
    void stallFrom(Object[] m, int y, java.util.Set<String> departed) {
        String merchant = (String) m[7];
        boolean gone = merchant != null && departed.contains(merchant);
        marketStall((int) m[0], (int) m[1], (int) m[2], (int) m[3], (int) m[4], (int) m[5], y, (String) m[6],
            gone ? null : merchant, gone ? null : (String) m[8], (int) m[9], gone);
    }

    /**
     * After the caravans leave (world event "caravans_depart"): just the stalls of the merchants who moved on,
     * laid out again as empty stalls with their carts gone. Written over the finished town.
     */
    public static TownPlan quietMarket(int plazaY, java.util.Set<String> departed) {
        TownPlan t = new TownPlan((x, z) -> plazaY);
        t.plazaY = plazaY;
        for (Object[] m : STALLS) {
            if (m[7] != null && departed.contains((String) m[7])) t.stallFrom(m, t.plazaY, departed);
        }
        return t;
    }

    /** Fairford, with the stalls of the merchants in {@code departed} (their sites) left empty. */
    public static TownPlan fairford(Ground ground, java.util.Set<String> departed) {
        TownPlan t = new TownPlan(ground);
        // the square's level is measured first (it's built later), so every building stays within reach of
        // it along its path, one step per block; on steep land a building digs into the hill instead
        t.plazaY = t.median(-12, -12, 12, 12);
        int sq = t.plazaY;
        // ---- 1. buildings, each at its own ground level ----
        // the inn: two storeys on an L-shaped plan with a covered porch (south-west), see inn()
        int iy = reach(t.median(-10, -37, 10, -19), sq, 7);
        t.inn(iy);
        // guild hall (east), door to the west
        int gy = reach(t.median(19, -9, 37, 12), sq, 4);   // road x 16..19 (square widened 2026-12-18)
        t.house(20, -8, 36, 11, gy, 'w', 6, "guild_wall", "guild_frame", "guild_roof", "floor");
        t.guildInterior(gy);
        // barracks & armory (south) with its fenced training grounds and archery range
        int py = reach(t.median(-7, 16, 21, 46), sq, 4);
        t.barracks(py);
        // farm (south-west): field with a fence, a water channel and a gate on the north side
        int fy = reach(t.median(-28, 21, -8, 42), sq, 9);
        t.pad(-28, 21, -8, 42, fy, "soil", 8);
        t.fill(-26, fy + 1, 23, -10, fy + 1, 40, "crop");
        t.fill(-26, fy + 1, 31, -10, fy + 1, 31, AIR);
        t.fill(-26, fy, 31, -10, fy, 31, "water");
        t.ring(-27, 22, -9, 41, fy + 1, "fence");
        t.set(-12, fy + 1, 22, AIR);
        t.site("farm", -8, fy + 1, 26);
        t.site("field", -18, fy + 1, 31);
        // caravan stop (arrival): a cart, crates and a signpost west of the square
        int dy = reach(t.median(-44, -5, -36, 5), sq, 20);  // road x -16..-35
        t.pad(-44, -5, -36, 5, dy, "path", 6);
        t.fill(-42, dy + 1, -1, -39, dy + 1, 1, "floor");
        t.put(-43, dy + 1, -1, "crate", EAST);
        t.put(-43, dy + 1, 1, "crate", EAST);
        // signpost: a wooden post with a lantern on top (vanilla builds put lanterns on beams, never fences)
        t.fill(-38, dy + 1, 4, -38, dy + 2, 4, "wood_post");
        t.set(-38, dy + 3, 4, "lamp");
        t.site("dock", -34, dy + 1, 0);
        t.put(-41, dy + 1, -4, "barrel", SOUTH);   // the caravan trader's goods
        t.put(-39, dy + 1, -4, "crate", SOUTH);
        t.site("arrival", -38, dy + 1, 0);
        // the caravans' paddock (north-west of the square): the unhitched horses and the camel graze here
        int ky = reach(t.median(-33, -31, -15, -15), sq, 20);
        t.paddock(ky);

        // ---- 2. the town square: the only levelled ground, with the well in the middle ----
        int y = sq;
        // 3 blocks wider east and west (djsaintg 2026-12-18) so the corner stalls clear the side stalls
        t.pad(-15, -12, 15, 12, y, "plaza_edge", 10);
        t.fill(-10, y, -10, 10, y, 10, "plaza");
        t.fill(-8, y, -8, 8, y, 8, "plaza_centre");
        t.fill(-2, y, -2, 2, y + 1, 2, "plaza_edge");
        t.fill(-1, y + 1, -1, 1, y + 1, 1, "water");
        for (int[] c : new int[][] {{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) {
            t.set(c[0], y + 2, c[1], "lamp_post");
            t.set(c[0], y + 3, c[1], "lamp");
        }
        // (the square's campfire was removed to free up space for the market, djsaintg 2026-12-18)
        t.site("guide", -4, y + 1, 6);   // (was -5,9: inside the south-west stall once it moved in, 2026-12-20)
        // easter egg: Hollin's little one, playing by the family's cart with a plushie (dialogue "kid_hello")
        // (2026-12-20: Hollin's stall moved in to x 3..6, its cart at x 5..6, z -11..-12.) djsaintg: the kid plays on
        // the grass on the cart's far side, so a little grass patch (level with the square) east of the cart
        t.fill(7, y, -12, 8, y, -11, "grass");
        t.site("kid", 8, y + 1, -12);
        t.set(7, y + 1, -11, "plush", EAST);     // MMO Skill Tree's Adventurer's Guide stands here (MmoGuide), by the fire
        t.site("plaza", 0, y + 1, 0);
        // the market (djsaintg, 2026-12-17): eight caravan stalls round the square, two per side, facing its
        // middle and clear of the road mouths. Five have their merchant, cart and (unhitched) horse; three wait
        // for the next caravan. Args: front-left corner, "along" and "outward" directions, cloth, merchant site
        // (null = empty stall), animal site, and which way the cart + animal sit (+1 / -1 along the front).
        // Layout fix (djsaintg, 2026-12-18): the north/south stalls sat at x 8..11 with the east/west stalls in
        // front of them, so four stalls faced the others' sides. East/west stalls stay at x 8..10 / -8..-10 (room
        // round the well); the north/south ones moved out to the corners (x 11..14 / -14..-11) on a square
        // widened to x -15..15, so every stall looks over open plaza.
        // 2026-12-20 (djsaintg): that put them outside the square proper, so they moved IN instead, to x 3..6 /
        // -6..-3: each one's front corner is now 1 block from the side stall's front corner (a walk-through gap at
        // x +-7), and the north/south road mouths (x -2..2) stay open.
        for (Object[] m : STALLS) t.stallFrom(m, y, departed);

        // ---- 3. paths from the square's edge to each doorstep / gate, over the land ----
        t.road(-6, -13, -2, -19, y, iy);    // north to the inn's porch (south-west corner)
        t.road(16, -2, 19, 2, y, gy);       // east to the guild door (x 20)
        t.road(-2, 13, 2, 15, y, py);       // south to the barracks door (z 16)
        t.road(-16, -2, -35, 2, y, dy);     // west to the caravan stop (x -36)
        t.road(-25, -3, -23, -15, y, ky);   // north off the west road to the paddock gate (-24, -16)
        t.road(-14, 13, -10, 21, y, fy);    // south-west to the farm gate (-12, 22)

        // ---- outlying: watchtower (north-east hill) and bandit camp (south-east) ----
        t.tower(78, -143);
        t.camp(62, 125);
        return t;
    }

    /** The capital (see {@link CapitalPlan}): the areas it touches and the part that should be dry land. */
    public static final int[][] CAPITAL_AREAS = CapitalPlan.AREAS;
    public static final int[] CAPITAL_CORE = CapitalPlan.CORE;

    /** The capital city (step 1 was only its gate; the name stays for the callers). */
    public static TownPlan capitalGate(Ground ground) {
        return CapitalPlan.capital(ground);
    }

    // ---- shapes -----------------------------------------------------------------------------------

    void set(int x, int y, int z, String key) {
        blocks.add(new Block(x, y, z, key));
    }

    void set(int x, int y, int z, String key, int rot) {
        blocks.add(new Block(x, y, z, key, rot));
    }

    /** A turned piece of furniture: clears the rest of its footprint first, so nothing is left inside it. */
    void put(int x, int y, int z, String key, int rot) {
        Block b = new Block(x, y, z, key, rot);
        for (int[] c : footprint(b)) {
            if (c[0] != x || c[1] != y || c[2] != z) set(c[0], c[1], c[2], AIR);
        }
        blocks.add(b);
    }

    void fill(int x1, int y1, int z1, int x2, int y2, int z2, String key, int rot) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                    set(x, y, z, key, rot);
                }
            }
        }
    }

    void fill(int x1, int y1, int z1, int x2, int y2, int z2, String key) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                    set(x, y, z, key);
                }
            }
        }
    }

    /** A fence-style ring: runs along X get {@link #ALONG_X}, runs along Z {@link #ALONG_Z} (the game fixes corners). */
    /**
     * Rotation for a straight stair block that climbs towards (dx, dz). A vanilla stair at rotation 0 climbs
     * north (its high half is on the -z side, see the Stairs hitbox); quarter turns go (x, z) -> (z, -x) as for
     * every block, so N 0, W 1, S 2, E 3.
     */
    public static int stairRot(int dx, int dz) {
        if (dz < 0) return 0;
        if (dx < 0) return 1;
        if (dz > 0) return 2;
        return 3;
    }

    /** A straight fence (or gate) line, turned to run the way the line runs (x or z). */
    void fenceLine(int x1, int z1, int x2, int z2, int y, String key) {
        fill(x1, y, z1, x2, y, z2, key, x1 == x2 && z1 != z2 ? ALONG_Z : ALONG_X);
    }

    void ring(int x1, int z1, int x2, int z2, int y, String key) {
        fill(x1, y, z1, x2, y, z1, key, ALONG_X);
        fill(x1, y, z2, x2, y, z2, key, ALONG_X);
        fill(x1, y, z1, x1, y, z2, key, ALONG_Z);
        fill(x2, y, z1, x2, y, z2, key, ALONG_Z);
    }

    /** Flatten: ground from the real terrain up to y, surface block at y, air for {@code clear} blocks above. */
    void pad(int x1, int z1, int x2, int z2, int y, String top, int clear) {
        foundation(x1, z1, x2, z2, y - 1, "ground");
        fill(x1, y, z1, x2, y, z2, top);
        fill(x1, y + 1, z1, x2, y + clear, z2, AIR);
    }

    /**
     * A path from (x1, z1) to (x2, z2): the first coordinate pair is the end at the square, the second the
     * doorstep. It runs along its longer side; each step along it follows the terrain but rises or falls at
     * most one block, starting at {@code fromY} and arriving at {@code toY} (the floor it leads to).
     */
    void road(int x1, int z1, int x2, int z2, int fromY, int toY) {
        boolean alongX = Math.abs(x2 - x1) >= Math.abs(z2 - z1);
        int a1 = alongX ? x1 : z1, a2 = alongX ? x2 : z2;
        int b1 = Math.min(alongX ? z1 : x1, alongX ? z2 : x2), b2 = Math.max(alongX ? z1 : x1, alongX ? z2 : x2);
        int n = Math.abs(a2 - a1) + 1, dir = a2 >= a1 ? 1 : -1, mid = (b1 + b2) / 2;
        int[] h = pathHeights(n, fromY, toY, i -> {
            int a = a1 + i * dir;
            return alongX ? ground.surface(a, mid) : ground.surface(mid, a);
        });
        int fx = alongX ? dir : 0, fz = alongX ? 0 : dir;   // walking direction from the square
        for (int i = 0; i < n; i++) {
            int a = a1 + i * dir;
            // a step: real stairs instead of a full block (rising: on this cell, climbing forward; falling: on
            // this cell when the next one is lower, climbing back towards where we came from)
            boolean up = i > 0 && h[i] > h[i - 1], down = i + 1 < n && h[i + 1] < h[i];
            for (int b = b1; b <= b2; b++) {
                int x = alongX ? a : b, z = alongX ? b : a;
                foundation(x, z, x, z, h[i] - 1, "ground");
                if (up) set(x, h[i], z, "path_stair", stairRot(fx, fz));
                else if (down) set(x, h[i], z, "path_stair", stairRot(-fx, -fz));
                else set(x, h[i], z, "path");
                fill(x, h[i] + 1, z, x, h[i] + 3, z, AIR);
            }
        }
    }

    /** Flat blocks kept at each end of a path: a landing at the foot of the steps and one at the door. */
    static final int LANDING = 2;

    /**
     * A building level as close to {@code want} as a path of {@code length} blocks from {@code from} allows,
     * keeping a landing at both ends (so the steps never butt straight into a doorway).
     */
    static int reach(int want, int from, int length) {
        int rise = Math.max(0, length - 1 - 2 * LANDING);
        return Math.max(from - rise, Math.min(from + rise, want));
    }

    /**
     * Heights along a path: as close to the terrain as possible, steps of at most 1, fixed ends. Where the
     * ends are too far apart in height for the length, it climbs steadily instead.
     */
    public static int[] pathHeights(int n, int fromY, int toY, java.util.function.IntUnaryOperator terrain) {
        // landings: flat at both ends where the length allows it, steps only in between
        int land = Math.min(LANDING, Math.max(0, (n - 1 - Math.abs(toY - fromY)) / 2));
        if (land > 0 && n - 2 * land >= 2) {
            int[] inner = steps(n - 2 * land, fromY, toY, i -> terrain.applyAsInt(i + land));
            int[] h = new int[n];
            for (int i = 0; i < n; i++) {
                h[i] = i < land ? fromY : i >= n - land ? toY : inner[i - land];
            }
            return h;
        }
        if (n <= 2 * LANDING + 1) {
            // too short for landings and steps: an even ramp (flat when both ends are level)
            int[] h = new int[n];
            for (int i = 0; i < n; i++) h[i] = n == 1 ? toY : fromY + Math.round((toY - fromY) * (float) i / (n - 1));
            return h;
        }
        return steps(n, fromY, toY, terrain);
    }

    private static int[] steps(int n, int fromY, int toY, java.util.function.IntUnaryOperator terrain) {
        int[] h = new int[n];
        if (n == 1) {
            h[0] = toY;
            return h;
        }
        if (Math.abs(toY - fromY) > n - 1) {
            for (int i = 0; i < n; i++) h[i] = fromY + Math.round((toY - fromY) * (float) i / (n - 1));
            return h;
        }
        h[0] = fromY;
        for (int i = 1; i < n; i++) {
            // the band of heights from which both ends are still reachable one step at a time
            int lo = Math.max(fromY - i, toY - (n - 1 - i)), hi = Math.min(fromY + i, toY + (n - 1 - i));
            lo = Math.max(lo, h[i - 1] - 1);
            hi = Math.min(hi, h[i - 1] + 1);
            h[i] = Math.max(lo, Math.min(hi, terrain.applyAsInt(i)));
        }
        return h;
    }

    /**
     * Solid from the terrain under each column up to {@code topY} (always at least 3 deep), so nothing floats
     * where the ground dips below the building level.
     */
    void foundation(int x1, int z1, int x2, int z2, int topY, String key) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                int bottom = Math.max(topY - MAX_FILL, Math.min(topY - 2, ground.surface(x, z) + 1));
                for (int y = bottom; y <= topY; y++) set(x, y, z, key);
            }
        }
    }

    void site(String id, int x, int y, int z) {
        sites.add(new Site(id, x, y, z));
    }

    /** A door in a wall running along X or Z ({@link #ALONG_X}/{@link #ALONG_Z}, or a facing). */
    void door(int x, int y, int z, int rot) {
        // clear the doorway first: Hytale fills in a two-block door's upper half itself
        set(x, y + 1, z, AIR);
        set(x, y, z, "door", rot);
    }

    /**
     * A 3x3 market stall centred on (cx, cz): beam posts at the corners, a cloth awning, a counter on the side
     * facing {@code front} (SOUTH or NORTH), goods at the back, a lantern under the awning; the merchant
     * stands in the middle ({@code siteId}).
     */
    void stall(int cx, int cz, int y, int front, String awning, String siteId) {
        int fz = front == SOUTH ? cz + 1 : cz - 1, bz = front == SOUTH ? cz - 1 : cz + 1;
        fill(cx - 1, y + 1, cz - 1, cx + 1, y + 4, cz + 1, AIR);
        for (int[] c : new int[][] {{cx - 1, cz - 1}, {cx + 1, cz - 1}, {cx - 1, cz + 1}, {cx + 1, cz + 1}}) {
            fill(c[0], y + 1, c[1], c[0], y + 3, c[1], "wood_post");
        }
        fill(cx - 2, y + 4, cz - 2, cx + 2, y + 4, cz + 2, awning);
        set(cx, y + 1, fz, "counter");
        put(cx, y + 1, bz, "crate", front);
        set(cx, y + 3, cz, "ceiling_lamp");
        site(siteId, cx, y + 1, cz);
    }

    /**
     * One market stall, a "]" seen from above (length 4 along the front, 3 deep): posts at the front corners
     * and behind each side, a counter between the front posts and one block back on each side, the four posts
     * holding a cloth roof. (u along the front from (ox, oz) in direction (ux, uz); v outward (vx, vz), away from
     * the square's middle.) A caravan stall also gets the merchant inside, their cart parked behind (v 3..4)
     * (its animal is out in the paddock).
     */
    void marketStall(int ox, int oz, int ux, int uz, int vx, int vz, int y, String cloth,
                     String merchantSite, String animalSite, int side) {
        marketStall(ox, oz, ux, uz, vx, vz, y, cloth, merchantSite, animalSite, side, false);
    }

    /** {@code clearBehind}: the caravan has left, so the cart's spot behind the stall is cleared too. */
    void marketStall(int ox, int oz, int ux, int uz, int vx, int vz, int y, String cloth,
                     String merchantSite, String animalSite, int side, boolean clearBehind) {
        final int len = 4, f = y + 1;
        java.util.function.BiFunction<Integer, Integer, int[]> at = (u, v) -> new int[] {ox + u * ux + v * vx, oz + u * uz + v * vz};
        // facing the square's middle, as a furniture rotation
        int front = vz == -1 ? SOUTH : vz == 1 ? NORTH : vx == -1 ? EAST : WEST;
        for (int u = 0; u < len; u++) {
            for (int v = 0; v <= 2; v++) {
                int[] c = at.apply(u, v);
                fill(c[0], f, c[1], c[0], f + 3, c[1], AIR);
                set(c[0], f + 3, c[1], cloth);
            }
        }
        for (int[] uv : new int[][] {{0, 0}, {len - 1, 0}, {0, 2}, {len - 1, 2}}) {
            int[] c = at.apply(uv[0], uv[1]);
            fill(c[0], f, c[1], c[0], f + 2, c[1], "wood_post");
        }
        for (int u = 1; u < len - 1; u++) {
            int[] c = at.apply(u, 0);
            set(c[0], f, c[1], "counter");
        }
        for (int u : new int[] {0, len - 1}) {
            int[] c = at.apply(u, 1);
            set(c[0], f, c[1], "counter");
        }
        int[] lamp = at.apply(2, 1);
        set(lamp[0], f + 2, lamp[1], "ceiling_lamp");
        if (clearBehind) {
            for (int u = 0; u < len; u++) {
                for (int v = 3; v <= 4; v++) {
                    int[] c = at.apply(u, v);
                    fill(c[0], f, c[1], c[0], f + 1, c[1], AIR);
                }
            }
        }
        if (merchantSite == null) {
            // between caravans: goods stacked inside, waiting
            int[] a = at.apply(1, 1), b = at.apply(2, 2), c = at.apply(1, 2);
            put(a[0], f, a[1], "crate", front);
            set(b[0], f, b[1], "barrel");
            put(c[0], f, c[1], "crate", front);
            return;
        }
        int[] goods = at.apply(2, 2);
        put(goods[0], f, goods[1], "crate", front);
        int[] stand = at.apply(1, 1);
        site(merchantSite, stand[0], f, stand[1]);
        // behind the stall: the cart, then the animal beside it facing away, then its hitching post
        int c0 = side > 0 ? 0 : 2;                       // cart at u c0..c0+1
        // the cart covers u c0..c0+1, v 3..4: pick the origin whose turned 2x2 footprint lands exactly there
        java.util.Set<String> want = new java.util.HashSet<>();
        for (int du = 0; du <= 1; du++) for (int dv = 3; dv <= 4; dv++) {
            int[] c = at.apply(c0 + du, dv);
            want.add(c[0] + "," + c[1]);
        }
        for (String w : want) {
            String[] xz = w.split(",");
            Block probe = new Block(Integer.parseInt(xz[0]), f, Integer.parseInt(xz[1]), "cart", front);
            java.util.Set<String> got = new java.util.HashSet<>();
            for (int[] c : footprint(probe)) got.add(c[0] + "," + c[2]);
            if (got.equals(want)) {
                put(probe.x(), f, probe.z(), "cart", front);
                break;
            }
        }
        // (the caravan's animal grazes in the paddock north-west of the square, see paddock())
    }

    /**
     * Makes the town plan the single source of truth for where places are: every content place that the plan
     * also builds (a site with the same id) takes the site's x/z. (Heights come from the real build later, see
     * Anchor.) Returns the ids that were moved, so a mismatch shows up in the log instead of an NPC in a well.
     */
    public static List<String> syncPlaces(Content content) {
        List<String> moved = new ArrayList<>();
        for (Site s : fairford((x, z) -> 64).sites()) {
            Content.Place p = content.places.get(s.id());
            if (p == null) continue;
            if (p.x != s.x() + p.nudgeX || p.z != s.z() + p.nudgeZ) moved.add(s.id() + " " + (int) p.x + "," + (int) p.z + " -> " + s.x() + "," + s.z());
            p.x = s.x() + p.nudgeX;
            p.z = s.z() + p.nudgeZ;
        }
        // the capital's places follow its own plan (relative to the capital's anchor)
        for (Site s : capitalGate((x, z) -> 64).sites()) {
            Content.Place p = content.places.get(s.id());
            if (p == null || !"capital".equals(p.town)) continue;
            if (p.x != s.x() + p.nudgeX || p.z != s.z() + p.nudgeZ) moved.add(s.id() + " " + (int) p.x + "," + (int) p.z + " -> " + s.x() + "," + s.z());
            p.x = s.x() + p.nudgeX;
            p.z = s.z() + p.nudgeZ;
        }
        return moved;
    }

    /**
     * The caravans' paddock (djsaintg, 2026-12-17): a fenced field x -32..-16, z -30..-16 with a gate on the south
     * side (a path from the west road), a row of horse stalls under a lean-to roof along the north fence (hay in
     * each), a water trough along the east fence, hay bales by the gate. The animals wander inside (their role
     * wanders in a small circle; the fence keeps them in).
     */
    void paddock(int y) {
        int f = y + 1;
        pad(-32, -30, -16, -16, y, "ground", 6);
        ring(-32, -30, -16, -16, f, "fence");
        set(-24, f, -16, "gate", ALONG_X);
        // horse stalls: lean-to along the north fence, partitions every 3 blocks, hay at the back of each
        fill(-31, f, -30, -20, f + 2, -30, "frame");            // back wall
        for (int x = -31; x <= -20; x += 3) {
            fill(x, f, -27, x, f + 2, -27, "wood_post");       // front posts
            if (x > -31) fenceLine(x, -29, x, -28, f, "fence");  // partitions
        }
        fill(-20, f, -27, -20, f + 2, -27, "wood_post");
        fill(-31, f + 3, -30, -20, f + 3, -27, "roof");
        for (int x = -30; x <= -21; x += 3) set(x, f, -29, "hay");
        // water trough along the east fence
        fill(-19, f, -25, -17, f, -19, "counter");
        fill(-18, f, -24, -18, f, -20, AIR);
        fill(-18, f, -24, -18, f, -20, "water");
        // hay bales by the gate
        set(-27, f, -17, "hay");
        set(-26, f, -17, "hay");
        set(-27, f + 1, -17, "hay");
        // where each caravan's animal starts (they wander from there)
        site("horse_general", -29, f, -22);
        site("horse_grocer", -26, f, -19);
        site("camel_trader", -23, f, -23);
        site("horse_smith", -21, f, -20);
        site("horse_alchemist", -29, f, -25);
    }

    /** Box house with a stone base, framed corners, windows away from the door and a stepped roof. */
    void house(int x1, int z1, int x2, int z2, int y, char doorSide, int height,
               String wall, String frame, String roof, String floor) {
        house(x1, z1, x2, z2, y, doorSide, height, wall, frame, roof, floor, true);
    }

    /**
     * The guild hall's inside (djsaintg's sketch, 2026-12-17). Door in the west wall; walking in you face east.
     * A one-block counter runs in a U: along the left (north) side from the front wall, across the back and
     * down the right (south) side, closing off a kitchen. Visitors stay in the middle; staff work behind it:
     * front-left the crafting corner (workbench, furnace, desk + chair, wall shelf, decorations), back-left the
     * blacksmith's corner (armorer's workbench on the left wall, anvil on the back wall), the guildmaster in the
     * middle of the back with bookshelves behind her, and the kitchen back-right (chef's stove, prep counter,
     * oven). Interior: x 21..35, z -7..7.
     */
    void guildInterior(int gy) {
        int y = gy + 1;
        // the counter (staff side outside the U, visitors inside)
        fill(21, y, -2, 32, y, -2, "counter");
        fill(32, y, -2, 32, y, 6, "counter");
        fill(27, y, 6, 32, y, 6, "counter");
        fill(27, y, 7, 27, y, 10, "counter");          // kitchen | tailoring corner
        fill(21, y, 7, 26, y, 7, "counter");            // the tailoring & tanning corner (front-right)
        // crafting corner (front-left)
        put(21, y, -7, "workbench", EAST);              // against the front wall, covers z -7..-6
        put(23, y, -7, "furnace", SOUTH);               // beside it on the left wall, covers x 22..23
        set(22, y + 2, -7, "painting", SOUTH);          // above the furnace
        put(24, y, -7, "desk", SOUTH);                  // 2x2: x 24..25, z -7..-6
        set(24, y + 1, -7, "inkwell", SOUTH);
        set(25, y + 1, -7, "scroll", SOUTH);
        set(25, y + 1, -6, "books");
        put(24, y, -5, "chair", NORTH);                 // at the desk
        set(24, y + 2, -7, "wall_shelf", SOUTH);
        set(25, y + 2, -7, "wall_shelf", SOUTH);
        set(24, y + 3, -7, "books");
        set(25, y + 3, -7, "potion", SOUTH);
        site("guild_crafter", 22, y, -3);
        // blacksmith's corner (back-left)
        put(35, y, -7, "armor_bench", SOUTH);           // left wall, covers x 34..35
        put(35, y, -5, "anvil", WEST);                  // back wall, covers z -6..-5
        set(33, y, -7, "barrel");
        site("guild_smith", 31, y, -3);
        // the guildmaster, centre back, with bookshelves behind
        for (int bz = -3; bz <= 3; bz++) {
            for (int by = y; by <= y + 2; by++) put(35, by, bz, "bookshelf", WEST);
        }
        site("guild", 33, y, 0);
        // kitchen (back-right)
        put(35, y, 9, "stove", WEST);                   // back wall, covers z 8..9
        set(35, y, 10, "barrel");
        set(33, y, 10, "counter");                      // prep counter on the right wall
        set(34, y, 10, "counter");
        set(33, y + 1, 10, "plate");
        set(34, y + 1, 10, "mug");
        put(28, y, 10, "furnace", NORTH);               // the oven, covers x 28..29
        set(30, y, 10, "bucket");
        site("guild_cook", 31, y, 7);
        // tailoring & tanning (front-right): the loom by the tailor, the tannery by the tanner
        put(21, y, 10, "loom", NORTH);                  // covers x 21..22
        put(25, y, 10, "tannery", NORTH);               // covers x 25..26
        set(23, y, 10, "crate");
        site("guild_tailor", 22, y, 8);
        site("guild_tanner", 25, y, 8);
    }

    /**
     * Barracks & armory (djsaintg's sketch, 2026-12-17), turned so its door faces the square (north). Building
     * x -6..8, z 16..30: a U counter with Captain Greaves behind the back (south) arm, the armour and shield
     * sellers behind the east arm, swords, daggers and bows behind the west arm; a side door in the east wall
     * leads into the fenced training grounds (x 9..20, z 17..30, the dummies); south of both, the archery range
     * (x -6..20, z 31..45): archers stand east of a shooting counter (x 17) and shoot west at targets on hay.
     * A gap in the fence (x 18..20) joins the training grounds to the archers' lane.
     */
    void barracks(int y) {
        pad(-7, 15, 21, 46, y, "yard", 8);
        house(-6, 16, 8, 30, y, 'n', 5, "post_wall", "frame", "roof", "floor");
        int f = y + 1;
        // the counter
        fill(-3, f, 17, -3, f, 26, "counter");       // west arm, to the front wall
        fill(-3, f, 26, 5, f, 26, "counter");        // back arm
        fill(5, f, 18, 5, f, 26, "counter");         // east arm
        fill(6, f, 18, 7, f, 18, "counter");         // closes the east lane off from the side door
        door(8, f, 17, EAST);                        // side door to the training grounds
        site("post", 1, f, 28);
        site("armory_armor", 6, f, 25);
        site("armory_leather", 6, f, 23);
        site("armory_cloth", 6, f, 21);
        site("armory_shields", 6, f, 19);
        site("armory_swords", -4, f, 25);
        site("armory_daggers", -4, f, 22);
        site("armory_bows", -4, f, 19);
        set(7, f, 29, "barrel");
        set(-5, f, 29, "barrel");
        put(-1, f, 29, "chest", NORTH);
        put(3, f, 29, "chest", NORTH);
        // fences round the grounds and the range (the building's walls close the rest)
        fenceLine(9, 16, 21, 16, f, "fence");
        fenceLine(21, 16, 21, 46, f, "fence");
        fenceLine(-7, 46, 21, 46, f, "fence");
        fenceLine(-7, 30, -7, 46, f, "fence");
        fenceLine(9, 31, 17, 31, f, "fence");          // grounds | range, open at x 18..20 into the archers' lane
        site("yard", 15, f, 23);
        // archery range: shooting counter, targets on hay bales at the far (west) end
        fill(17, f, 32, 17, f, 45, "counter");
        for (int tz = 33; tz <= 44; tz += 3) {
            set(-5, f, tz, "hay");
            set(-5, f + 1, tz, "target", EAST);
        }
        site("archery", 19, f, 38);
    }

    /**
     * The Riverside Inn (djsaintg's sketch, 2026-12-17): two floors on an L-shaped plan (x -9..9, z -36..-20 minus
     * the south-west notch), with a covered porch in the notch whose door leads into the common room. Floor 1:
     * the innkeeper behind a counter in the north-west corner, three tables, stairs up the east wall rising
     * southwards to a landing. Floor 2: two rooms west and three east of a hallway, and a study at the top of
     * the stairs (bookcase, desk, chair).
     */
    void inn(int y) {
        int x1 = -9, x2 = 9, z1 = -36, z2 = -20, up = y + 6;   // floor 2's floor level
        foundation(x1 - 1, z1 - 1, x2 + 1, z2 + 1, y - 1, "foundation");
        fill(x1 - 1, y + 1, z1 - 1, x2 + 1, y + 20, z2 + 1, AIR);
        fill(x1, y, z1, x2, y, z2, "floor");                     // incl. the porch floor
        // shell: both storeys, then the notch (porch) cut out of it
        fill(x1, y + 1, z1, x2, y + 11, z2, "wall");
        fill(x1 + 1, y + 1, z1 + 1, x2 - 1, y + 11, z2 - 1, AIR);
        fill(x1, y + 1, -26, -2, y + 11, z2, AIR);               // the notch
        fill(x1, y + 1, -27, -1, y + 11, -27, "wall");           // notch's north wall
        fill(-1, y + 1, -27, -1, y + 11, z2, "wall");            // notch's east wall
        for (int[] c : new int[][] {{x1, z1}, {x2, z1}, {x2, z2}, {-1, z2}, {x1, -27}}) {
            fill(c[0], y + 1, c[1], c[0], y + 11, c[1], "frame");
        }
        fill(x1 + 1, up, z1 + 1, x2 - 1, up, -28, "floor");      // floor 2: north band
        fill(0, up, -27, x2 - 1, up, z2 - 1, "floor");           // floor 2: south-east wing
        // windows on both floors
        for (int wy : new int[] {y + 2, y + 8}) {
            for (int x = x1 + 2; x < x2 - 1; x += 3) set(x, wy, z1, "window", ALONG_X);
            for (int z = z1 + 2; z < z2 - 1; z += 3) set(x2, wy, z, "window", ALONG_Z);
            for (int z = z1 + 2; z < -28; z += 3) set(x1, wy, z, "window", ALONG_Z);
            set(4, wy, z2, "window", ALONG_X);
        }
        // roofs: the north band (ridge along x) and the south-east wing (ridge along z)
        gable(x1, z1, x2, -27, y + 12, true, "roof", "wall");
        gable(-1, -27, x2, z2, y + 12, false, "roof", "wall");
        // covered porch with a balcony on top (djsaintg, 2026-12-17): posts at its open corners carry a plank floor at
        // the upper storey's level, railed on its two open sides, reached by a door from the study upstairs
        fill(x1, y + 1, z2, x1, y + 5, z2, "wood_post");
        fill(-5, y + 1, z2, -5, y + 5, z2, "wood_post");
        fill(x1, up, -26, -2, up, z2, "floor");
        fenceLine(x1, -26, x1, z2, up + 1, "fence");
        fenceLine(x1, z2, -2, z2, up + 1, "fence");
        set(-6, y + 5, -23, "ceiling_lamp");
        door(-5, y + 1, -27, SOUTH);
        // two tables with parasols on the balcony (djsaintg 2026-12-20; no umbrella block in the game, so a beam pole
        // with a wool canopy): balcony floor is x -8..-2, z -26..-21 at floor 2's level, the study door at its NE corner
        int b = up + 1;
        put(-8, b, -25, "table", SOUTH);                 // x -8..-7, z -25..-24
        set(-8, b, -23, "stool");
        set(-7, b, -23, "stool");
        fill(-6, b, -26, -6, b + 2, -26, "wood_post");
        fill(-8, b + 3, -26, -6, b + 3, -23, "awning_green");
        put(-4, b, -22, "table", SOUTH);                 // x -4..-3, z -22..-21
        set(-2, b, -22, "stool");
        set(-2, b, -21, "stool");
        fill(-5, b, -23, -5, b + 2, -23, "wood_post");
        fill(-5, b + 3, -23, -2, b + 3, -21, "awning_red");
        // ---- floor 1: counter (NW corner), tables, stairs ----
        int f = y + 1;
        fill(x1 + 1, f, -33, -2, f, -33, "counter");
        fill(-2, f, -35, -2, f, -34, "counter");
        set(-8, f, -35, "barrel");
        set(-8, f, -34, "barrel");
        set(-3, f, -35, "barrel");
        site("inn", -5, f, -34);
        for (int[] tb : new int[][] {{1, -33}, {5, -33}, {1, -26}}) {
            put(tb[0], f, tb[1], "table", SOUTH);
            set(tb[0], f, tb[1] - 1, "stool");
            set(tb[0] + 1, f, tb[1] - 1, "stool");
            set(tb[0], f, tb[1] + 2, "stool");
            set(tb[0] + 1, f, tb[1] + 2, "stool");
        }
        // stairs along the east wall (x 7..8), rising south: one step per block from z -27 to the landing
        // six rises: step k at y+k (z -27..-22); the last one is floor 2's landing (z -22..-21, x 5..8)
        for (int k = 1; k <= 6; k++) {
            int z = -28 + k;
            // wooden stairs climbing south; the last one is the landing's floor
            if (k < 6) fill(7, y + k, z, 8, y + k, z, "inn_stair", stairRot(0, 1));
            else fill(7, y + k, z, 8, y + k, z, "floor");
            if (k < 6) fill(7, y + k + 1, z, 8, up, z, AIR);      // headroom: the hole in floor 2's floor
        }
        lights(x1 + 1, -33, x2 - 1, -28, y + 5);         // one row 2 blocks nearer the porch door (z -31)
        lights(0, -26, 6, z2 - 1, y + 5);
        // ---- floor 2 ----
        int g = up + 1;
        // landing at the top of the stairs (z -22..-21, x 5..8), railing along the stairwell
        fenceLine(6, -26, 6, -23, g, "fence");
        // west rooms (x -8..-3), doors in their east wall (x -2) onto the hallway (x -1..3)
        fill(-2, g, z1 + 1, -2, y + 11, -28, "wall");
        fill(x1 + 1, g, -31, -3, y + 11, -31, "wall");
        door(-2, g, -33, EAST);
        door(-2, g, -29, EAST);
        put(-8, g, -35, "bed", SOUTH);
        set(-4, g, -35, "chest");
        set(-4, g, -32, "lamp");
        put(-8, g, -30, "bed", SOUTH);
        set(-4, g, -30, "chest");
        set(-4, g, -28, "lamp");
        // east rooms (x 5..8): two (three were too small), doors in their west wall (x 4)
        fill(4, g, z1 + 1, 4, y + 11, -27, "wall");
        fill(5, g, -31, x2 - 1, y + 11, -31, "wall");
        fill(5, g, -27, x2 - 1, y + 11, -27, "wall");
        door(4, g, -33, WEST);
        // heads toward the hallway (djsaintg 2026-12-20): WEST, origin at the far end, same blocks x 6..8, z -35..-34
        put(8, g, -35, "bed", WEST);
        set(5, g, -35, "chest");
        door(4, g, -29, WEST);
        put(8, g, -30, "bed", WEST);                     // x 6..8, z -30..-29
        set(5, g, -30, "chest");
        site("inn_bed", -4, g, -34);
        // study at the top of the stairs (south-east wing, west side); the balcony door is in its north-west
        // corner beside the bookcases, so they, the desk and the chair each sit one block over
        door(-1, g, -26, WEST);
        for (int bz = -24; bz <= -22; bz++) {
            for (int by = g; by <= g + 2; by++) put(0, by, bz, "bookshelf", EAST);
        }
        put(1, g, -22, "desk", SOUTH);                   // 2x2: x 1..2, z -22..-21
        set(1, g + 1, -21, "books");
        set(2, g + 1, -22, "inkwell");
        put(3, g, -21, "chair", WEST);
        // every room lit on its own (after its walls, so no lantern ends up inside a wall)
        lights(x1 + 1, z1 + 1, -3, -32, y + 11);         // west room 1
        lights(x1 + 1, -30, -3, -28, y + 11);            // west room 2
        lights(5, z1 + 1, x2 - 1, -32, y + 11);          // east room 1
        lights(5, -30, x2 - 1, -28, y + 11);             // east room 2
        lights(-1, z1 + 1, 3, -28, y + 11);              // hallway
        lights(0, -26, x2 - 1, z2 - 1, y + 11);          // study + landing
    }

    /** A stepped roof over x1..x2, z1..z2 starting at y: ridge along x ({@code alongX}) or along z. */
    /**
     * A pitched roof of real roof tiles (djsaintg 2026-12-19: use the game's roof tiles, not stepped blocks). Palette
     * keys: {@code <roof>_tile} for the slopes (turned like stairs, climbing towards the ridge; the game's "Roof"
     * connection rules shape corners and toppers in the build's connect pass) and {@code <roof>_tile_cap} for a flat
     * ridge row when the width is odd. Each layer is one block in and one up; the ends are closed with gableWall.
     */
    void gable(int x1, int z1, int x2, int z2, int y, boolean alongX, String roof, String gableWall) {
        String tile = roof + "_tile", cap = roof + "_tile_cap";
        int a1 = alongX ? z1 : x1, a2 = alongX ? z2 : x2;
        int depth = (a2 - a1) / 2 + 1;
        int upA = alongX ? stairRot(0, 1) : stairRot(1, 0), upB = alongX ? stairRot(0, -1) : stairRot(-1, 0);
        for (int i = 0; i <= depth; i++) {
            int pa = a1 - 1 + i, pb = a2 + 1 - i;
            if (pa > pb) break;
            int yy = y + i;
            if (alongX) {
                if (pa == pb) {
                    fill(x1 - 1, yy, pa, x2 + 1, yy, pa, cap);
                } else {
                    fill(x1 - 1, yy, pa, x2 + 1, yy, pa, tile, upA);
                    fill(x1 - 1, yy, pb, x2 + 1, yy, pb, tile, upB);
                }
                if (pb - pa > 1) {
                    fill(x1, yy, pa + 1, x1, yy, pb - 1, gableWall);
                    fill(x2, yy, pa + 1, x2, yy, pb - 1, gableWall);
                }
            } else {
                if (pa == pb) {
                    fill(pa, yy, z1 - 1, pa, yy, z2 + 1, cap);
                } else {
                    fill(pa, yy, z1 - 1, pa, yy, z2 + 1, tile, upA);
                    fill(pb, yy, z1 - 1, pb, yy, z2 + 1, tile, upB);
                }
                if (pb - pa > 1) {
                    fill(pa + 1, yy, z1, pb - 1, yy, z1, gableWall);
                    fill(pa + 1, yy, z2, pb - 1, yy, z2, gableWall);
                }
            }
        }
    }

    /** {@code light}: hang lanterns over the whole interior (off when the caller lights its own rooms). */
    void house(int x1, int z1, int x2, int z2, int y, char doorSide, int height,
               String wall, String frame, String roof, String floor, boolean light) {
        foundation(x1 - 1, z1 - 1, x2 + 1, z2 + 1, y - 1, "foundation");
        fill(x1 - 1, y + 1, z1 - 1, x2 + 1, y + height + 9, z2 + 1, AIR);
        fill(x1, y, z1, x2, y, z2, floor);
        int top = y + height;
        fill(x1, y + 1, z1, x2, top, z2, wall);
        fill(x1 + 1, y + 1, z1 + 1, x2 - 1, top, z2 - 1, AIR);
        for (int[] c : new int[][] {{x1, z1}, {x1, z2}, {x2, z1}, {x2, z2}}) {
            fill(c[0], y + 1, c[1], c[0], top, c[1], frame);
        }
        int mx = (x1 + x2) / 2, mz = (z1 + z2) / 2;
        for (int x = x1 + 2; x < x2 - 1; x += 3) {
            if (!(doorSide == 'n' && Math.abs(x - mx) <= 1)) set(x, y + 2, z1, "window", ALONG_X);
            if (!(doorSide == 's' && Math.abs(x - mx) <= 1)) set(x, y + 2, z2, "window", ALONG_X);
        }
        for (int z = z1 + 2; z < z2 - 1; z += 3) {
            if (!(doorSide == 'w' && Math.abs(z - mz) <= 1)) set(x1, y + 2, z, "window", ALONG_Z);
            if (!(doorSide == 'e' && Math.abs(z - mz) <= 1)) set(x2, y + 2, z, "window", ALONG_Z);
        }
        // tiled roof, ridge along the longer side
        boolean ridgeAlongX = (x2 - x1) >= (z2 - z1);
        gable(x1, z1, x2, z2, top + 1, ridgeAlongX, roof, wall);
        int dx = switch (doorSide) { case 'e' -> x2; case 'w' -> x1; default -> mx; };
        int dz = switch (doorSide) { case 'n' -> z1; case 's' -> z2; default -> mz; };
        // the door faces out of its wall
        door(dx, y + 1, dz, switch (doorSide) { case 'n' -> NORTH; case 'e' -> EAST; case 'w' -> WEST; default -> SOUTH; });
        if (light) lights(x1 + 1, z1 + 1, x2 - 1, z2 - 1, top);
    }

    /**
     * Lights a room (interior x1..x2, z1..z2): tie beams across it at ceiling height every few blocks, with
     * ceiling lanterns hanging under them, about {@link #LIGHT_SPACING} apart. One light doesn't reach far in
     * Hytale, so a room needs several.
     */
    void lights(int x1, int z1, int x2, int z2, int ceilY) {
        for (int z : spread(z1, z2)) {
            fill(x1, ceilY, z, x2, ceilY, z, "beam", BEAM_ALONG_X);
            for (int x : spread(x1, x2)) set(x, ceilY - 1, z, "ceiling_lamp");
        }
    }

    /** Positions about LIGHT_SPACING apart, 2 in from each end (or the middle of a short run). */
    static List<Integer> spread(int a, int b) {
        List<Integer> out = new ArrayList<>();
        for (int v = a + 2; v <= b - 1; v += LIGHT_SPACING) out.add(v);
        if (out.isEmpty()) out.add((a + b) / 2);
        // don't leave the far end dark: one more near it when the last light stops well short of the wall
        else if (b - out.get(out.size() - 1) > 3) out.add(b - 2);
        return out;
    }

    /**
     * The old watchtower (djsaintg, 2026-12-17): ground floor with a table and two chairs in one corner and an oven
     * in another, a ladder up the north-west corner to a middle-floor bedroom, then on to the lookout, whose
     * parapet is a castle wall of alternating tall and short bricks (merlons and gaps) with a torch on each
     * corner. A safe zone of its own (content zone "watchtower" + a small spawn suppressor).
     */
    void tower(int tx, int tz) {
        int wy = max(tx - 3, tz - 3, tx + 3, tz + 3);
        int mid = wy + 7, top = wy + 14;
        pad(tx - 6, tz - 6, tx + 6, tz + 6, wy, "yard", 24);
        fill(tx - 3, wy - 3, tz - 3, tx + 3, top - 1, tz + 3, "tower_wall");
        fill(tx - 2, wy + 1, tz - 2, tx + 2, top - 1, tz + 2, AIR);
        door(tx, wy + 1, tz + 3, SOUTH);
        // ladder on the inside of the west wall (north-west corner), facing into the tower, all the way up
        fill(tx - 2, wy + 1, tz - 2, tx - 2, top, tz - 2, "ladder", EAST);
        // ground floor: table + two chairs (north-east corner), the oven (south-east corner)
        put(tx + 1, wy + 1, tz - 2, "table", SOUTH);                // 2x2: x tx+1..tx+2, z tz-2..tz-1
        put(tx, wy + 1, tz - 1, "chair", EAST);
        put(tx + 1, wy + 1, tz, "chair", NORTH);
        put(tx + 2, wy + 1, tz + 2, "furnace", WEST);               // covers z tz+1..tz+2
        set(tx - 1, wy + 1, tz + 2, "barrel");
        lights(tx - 2, tz - 2, tx + 2, tz + 2, mid - 1);
        // middle floor: the bedroom (hole for the ladder)
        fill(tx - 2, mid, tz - 2, tx + 2, mid, tz + 2, "floor");
        set(tx - 2, mid, tz - 2, "ladder", EAST);
        put(tx + 1, mid + 1, tz - 2, "bed", SOUTH);                 // 2x3: x tx+1..tx+2, z tz-2..tz
        set(tx - 1, mid + 1, tz + 2, "chest");
        set(tx + 2, mid + 1, tz + 2, "lamp");
        lights(tx - 2, tz - 2, tx + 2, tz + 2, top - 1);
        // lookout: overhanging floor, castle parapet (tall merlon, short gap, alternating), a torch on each corner
        fill(tx - 4, top, tz - 4, tx + 4, top, tz + 4, "floor");
        set(tx - 2, top, tz - 2, "ladder", EAST);
        for (int x = tx - 4; x <= tx + 4; x++) {
            for (int z = tz - 4; z <= tz + 4; z++) {
                boolean edge = x == tx - 4 || x == tx + 4 || z == tz - 4 || z == tz + 4;
                if (!edge) continue;
                set(x, top + 1, z, "tower_wall");
                if (((x - tx + 4) + (z - tz + 4)) % 2 == 0) set(x, top + 2, z, "tower_wall");   // corners are merlons
            }
        }
        for (int[] c : new int[][] {{tx - 4, tz - 4}, {tx + 4, tz - 4}, {tx - 4, tz + 4}, {tx + 4, tz + 4}}) {
            set(c[0], top + 3, c[1], "torch");
        }
        set(tx + 2, wy + 1, tz + 5, "campfire");
        site("tower", tx, wy + 1, tz);
        site("tower_npc", tx, wy + 1, tz + 6);
    }

    void camp(int cx, int cz) {
        int cy = median(cx - 14, cz - 14, cx + 14, cz + 14);
        pad(cx - 14, cz - 14, cx + 14, cz + 14, cy, "yard", 10);
        for (int ang = 0; ang < 360; ang += 12) {
            if (ang > 150 && ang < 200) continue;   // the way in
            int x = cx + (int) Math.round(13 * Math.cos(Math.toRadians(ang)));
            int z = cz + (int) Math.round(13 * Math.sin(Math.toRadians(ang)));
            fill(x, cy + 1, z, x, cy + 3 + (ang % 24 == 0 ? 1 : 0), z, "palisade");
        }
        for (int[] tent : new int[][] {{-6, -5}, {6, -6}, {-5, 6}, {6, 5}}) {
            int tx = cx + tent[0], tz = cz + tent[1];
            fill(tx - 2, cy + 1, tz - 2, tx + 2, cy + 1, tz + 2, "tent");
            fill(tx - 1, cy + 2, tz - 1, tx + 1, cy + 2, tz + 1, "tent");
            set(tx, cy + 3, tz, "tent");
            fill(tx - 1, cy + 1, tz - 1, tx + 1, cy + 1, tz + 1, AIR);
            fill(tx, cy + 1, tz - 2, tx, cy + 2, tz - 2, AIR);
        }
        set(cx, cy + 1, cz, "campfire");
        put(cx + 2, cy + 1, cz + 1, "barrel", WEST);
        put(cx - 2, cy + 1, cz - 1, "chest", EAST);
        // three loot chests (content "chestLoot" names their drop lists): by the fire, and at the back of two tents
        site("loot_trork_1", cx - 2, cy + 1, cz - 1);
        put(cx + 6, cy + 1, cz - 5, "chest", NORTH);
        site("loot_trork_2", cx + 6, cy + 1, cz - 5);
        put(cx - 5, cy + 1, cz + 7, "chest", NORTH);
        site("loot_trork_3", cx - 5, cy + 1, cz + 7);
        site("camp", cx, cy + 1, cz);
    }

    // ---- terrain helpers ------------------------------------------------------------------------------

    int median(int x1, int z1, int x2, int z2) {
        int[] h = sample(x1, z1, x2, z2);
        Arrays.sort(h);
        return h[h.length / 2];
    }

    int max(int x1, int z1, int x2, int z2) {
        return Arrays.stream(sample(x1, z1, x2, z2)).max().orElse(64);
    }

    private int[] sample(int x1, int z1, int x2, int z2) {
        List<Integer> hs = new ArrayList<>();
        for (int x = x1; x <= x2; x += Math.max(1, (x2 - x1) / 6)) {
            for (int z = z1; z <= z2; z += Math.max(1, (z2 - z1) / 6)) {
                hs.add(ground.surface(x, z));
            }
        }
        return hs.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Palette keys used by this plan that the palette doesn't define (so a content author can fix them). */
    public List<String> missingKeys(Map<String, String> palette) {
        return blocks.stream().map(Block::key).filter(k -> !k.equals(AIR) && !palette.containsKey(k)).distinct().sorted().toList();
    }
}
