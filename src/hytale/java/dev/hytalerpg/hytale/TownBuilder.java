package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.RotationTuple;
import com.hypixel.hytale.server.core.asset.type.fluid.Fluid;
import com.hypixel.hytale.server.core.asset.type.fluid.FluidTicker;
import com.hypixel.hytale.server.core.universe.world.accessor.SectionReader;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.connectedblocks.ConnectedBlocksUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.chunk.heightmap.HeightmapColumn;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.GetChunkFlags;
import com.hypixel.hytale.server.core.util.FillerBlockUtil;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.ContentLoader;
import dev.hytalerpg.core.LocalWood;
import dev.hytalerpg.core.TownPlan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.joml.Vector3i;

/**
 * Builds Fairford into the world: loads the chunk columns the town covers, reads terrain heights,
 * runs {@link TownPlan}, then writes the blocks section by section (same calls the game's own portal
 * code uses). Unknown palette blocks fall back to stone so a wrong id never leaves holes.
 * <p>
 * Done the way a player's placement is: each block gets its rotation index, fluids go into the
 * section's fluid layer (a palette id that names a fluid, e.g. {@code Water_Source}, like a bucket does),
 * and afterwards the game's connected-block rules run on fences and doors so they pick their
 * straight/corner/T shapes ({@code BlockPlaceUtils} does the same after every placement).
 */
public final class TownBuilder {
    private static final String FALLBACK = "Rock_Stone";
    /** How far above/below the spawn the ground is looked for. */
    private static final int SCAN = 64;
    /** Longest wait for one chunk column (and its sections) before building without it. */
    private static final int LOAD_TIMEOUT_S = 45;
    /** Areas (relative x1, z1, x2, z2) the plan touches: town, watchtower, camp. */
    private static final int[][] AREAS = {{-50, -40, 45, 48}, {66, -155, 90, -131}, {44, 107, 80, 143}};

    private final RpgPlugin plugin;
    private final World world;

    public TownBuilder(RpgPlugin plugin, World world) {
        this.plugin = plugin;
        this.world = world;
    }

    /**
     * Ground height per column of a chunk column, whether water stands on it, its tree blocks, and the trunk
     * id standing right on the ground there (a tree's foot, null if none: used to count the trees near town).
     */
    record Measure(int[] ground, boolean[] wet, long[] trunks, long[] leaves, String[] treeFoot) {
        int index(int wx, int wz) {
            return (wx & ChunkUtil.SIZE_MASK) * ChunkUtil.SIZE + (wz & ChunkUtil.SIZE_MASK);
        }
    }

    /** The town itself (no tower/camp): what has to be on dry land. */
    private static final int[] CORE = {-44, -35, 40, 43};
    /** A site is good enough with at most this share of wet columns and this much height spread (p10-p90). */
    private static final double MAX_WET = 0.03;
    private static final int MAX_SPREAD = 14;
    /** Fairford's safe zone (content zone "fairford"), and the ring 1-50 blocks outside it where trees are counted. */
    static final int[] SAFE = {-45, -40, 45, 45};
    static final int FOREST_RING = 50;
    private static final int[] FOREST = {SAFE[0] - FOREST_RING, SAFE[1] - FOREST_RING, SAFE[2] + FOREST_RING, SAFE[3] + FOREST_RING};

    /**
     * Loads and measures the given areas (relative to ax/az). Each chunk column is measured the moment its
     * sections are loaded: with no player nearby the game unloads them again soon after. Completes on the
     * world thread.
     */
    private CompletableFuture<Map<Long, Measure>> measureAreas(int ax, int ay, int az, int[][] areas) {
        ChunkStore chunks = world.getChunkStore();
        Map<Long, Measure> measured = new java.util.concurrent.ConcurrentHashMap<>();
        List<CompletableFuture<?>> measures = new ArrayList<>();
        java.util.concurrent.atomic.AtomicInteger failed = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicReference<Throwable> firstError = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (int[] a : areas) {
            for (int x = ax + a[0]; x <= ax + a[2] + ChunkUtil.SIZE; x += ChunkUtil.SIZE) {
                for (int z = az + a[1]; z <= az + a[3] + ChunkUtil.SIZE; z += ChunkUtil.SIZE) {
                    long key = ChunkUtil.indexChunkFromBlock(x, z);
                    if (!seen.add(key)) continue;
                    int bx = Math.floorDiv(x, ChunkUtil.SIZE) * ChunkUtil.SIZE, bz = Math.floorDiv(z, ChunkUtil.SIZE) * ChunkUtil.SIZE;
                    var col = chunks.getChunkReferenceAsync(key, GetChunkFlags.HIGH_PRIORITY);
                    List<CompletableFuture<?>> parts = new ArrayList<>();
                    parts.add(col);
                    // cubic worlds load 32-high sections one by one: load every section the ground could be in
                    for (int y = ay - SCAN; y <= ay + SCAN + ChunkUtil.SIZE; y += ChunkUtil.SIZE) {
                        parts.add(chunks.getChunkSectionReferenceAtBlockAsync(x, y, z, GetChunkFlags.HIGH_PRIORITY));
                    }
                    measures.add(CompletableFuture.allOf(parts.toArray(CompletableFuture[]::new))
                        // a load that never finishes must not freeze the whole build
                        .orTimeout(LOAD_TIMEOUT_S, java.util.concurrent.TimeUnit.SECONDS)
                        .thenRunAsync(() -> measured.put(key, measureColumn(chunks, col.getNow(null), bx, bz, ay)), world)
                        .exceptionally(e -> {
                            failed.incrementAndGet();
                            firstError.compareAndSet(null, e);
                            return null;
                        }));
                }
            }
        }
        CompletableFuture<Map<Long, Measure>> out = new CompletableFuture<>();
        CompletableFuture.allOf(measures.toArray(CompletableFuture[]::new)).whenComplete((v, err) -> world.execute(() -> {
            if (failed.get() > 0) {
                plugin.getLogger().atWarning().withCause(firstError.get()).log("Town build: %d of %d chunk columns failed to load", failed.get(), measures.size());
            }
            out.complete(measured);
        }));
        return out;
    }

    /**
     * Picks where Fairford goes, starting at the spawn: the first spot nearby whose town area is dry land
     * and not too steep (a village isn't founded in a lake). Tries rings of 8 directions out to 320 blocks;
     * if nothing is good enough, the least wet spot wins. Calls back on the world thread.
     */
    public void findSite(int ax, int ay, int az, Consumer<int[]> done) {
        // beside the spawn temple when the world generator can tell us where it is (route C, djsaintg 2026-12-17)
        SpawnTemple temple = SpawnTemple.find(world);
        if (temple != null) {
            List<int[]> near = new ArrayList<>();
            for (int[] c : temple.candidates(ay)) {
                boolean clear = true;
                for (int[] a : AREAS) {
                    if (temple.overlaps(c[0] + a[0], c[2] + a[1], c[0] + a[2], c[2] + a[3], 10)) clear = false;
                }
                if (clear) near.add(c);
            }
            plugin.getLogger().atInfo().log("Spawn temple at x %d..%d z %d..%d (door side %.2f %.2f): %d town sites outside it to try",
                temple.lowX(), temple.highX(), temple.lowZ(), temple.highZ(), temple.dirX(), temple.dirZ(), near.size());
            if (!near.isEmpty()) {
                plugin.anchor().nearTemple = true;
                tryCandidate(near, CORE, 0, null, Double.MAX_VALUE, done);
                return;
            }
        }
        List<int[]> candidates = new ArrayList<>();
        candidates.add(new int[] {ax, ay, az});
        for (int r = 64; r <= 320; r += 64) {
            for (int d = 0; d < 8; d++) {
                double ang = Math.toRadians(d * 45);
                candidates.add(new int[] {ax + (int) Math.round(r * Math.cos(ang)), ay, az + (int) Math.round(r * Math.sin(ang))});
            }
        }
        tryCandidate(candidates, CORE, 0, null, Double.MAX_VALUE, done);
    }

    /**
     * Where the capital goes: about {@code dist} blocks east of Fairford (the story's "road east"), the first spot
     * on dry, not-too-steep land among a fan of candidates, else the least bad one. Calls back on the world thread.
     */
    public void findCapitalSite(int fx, int fy, int fz, int dist, Consumer<int[]> done) {
        List<int[]> candidates = new ArrayList<>();
        for (int r : new int[] {dist, dist + 120, dist - 120, dist + 240}) {
            for (int deg : new int[] {0, -15, 15, -30, 30}) {
                double a = Math.toRadians(deg);
                candidates.add(new int[] {fx + (int) Math.round(r * Math.cos(a)), fy, fz + (int) Math.round(r * Math.sin(a))});
            }
        }
        tryCandidate(candidates, TownPlan.CAPITAL_CORE, 0, null, Double.MAX_VALUE, done);
    }

    private void tryCandidate(List<int[]> candidates, int[] core, int i, int[] best, double bestScore, Consumer<int[]> done) {
        if (i >= candidates.size()) {
            plugin.getLogger().atWarning().log("Town site: no fully dry spot within 320 blocks; using the best one at %d %d %d", best[0], best[1], best[2]);
            done.accept(best);
            return;
        }
        int[] c = candidates.get(i);
        measureAreas(c[0], c[1], c[2], new int[][] {core}).thenAccept(m -> {
            int wet = 0, n = 0;
            List<Integer> hs = new ArrayList<>();
            for (int rx = core[0]; rx <= core[2]; rx += 4) {
                for (int rz = core[1]; rz <= core[3]; rz += 4) {
                    int wx = c[0] + rx, wz = c[2] + rz;
                    Measure ms = m.get(ChunkUtil.indexChunkFromBlock(wx, wz));
                    n++;
                    if (ms == null) {
                        wet++;   // unknown counts against the spot
                        continue;
                    }
                    int k = ms.index(wx, wz);
                    if (ms.wet()[k] || ms.ground()[k] == Integer.MIN_VALUE) wet++;
                    else hs.add(ms.ground()[k]);
                }
            }
            java.util.Collections.sort(hs);
            int spread = hs.size() < 10 ? 999 : hs.get(hs.size() * 9 / 10) - hs.get(hs.size() / 10);
            double wetShare = (double) wet / n;
            boolean good = wetShare <= MAX_WET && spread <= MAX_SPREAD;
            plugin.getLogger().atInfo().log("Town site %d/%d at %d %d: %.0f%% wet, spread %d%s",
                i + 1, candidates.size(), c[0], c[2], wetShare * 100, spread, good ? " -> chosen" : "");
            if (good) {
                // the ground height here, so the next measure looks in the right band (the capital can be far
                // above or below Fairford)
                if (!hs.isEmpty()) c[1] = hs.get(hs.size() / 2) + 1;
                done.accept(c);
                return;
            }
            if (!hs.isEmpty()) c[1] = hs.get(hs.size() / 2) + 1;
            double score = wetShare * 100 + spread;
            if (best == null || score < bestScore) tryCandidate(candidates, core, i + 1, c, score, done);
            else tryCandidate(candidates, core, i + 1, best, bestScore, done);
        });
    }

    public void build(int ax, int ay, int az, Consumer<List<TownPlan.Site>> done) {
        plugin.getLogger().atInfo().log("Town build: loading the area around %d %d %d", ax, ay, az);
        int[][] areas = java.util.Arrays.copyOf(AREAS, AREAS.length + 1);
        areas[AREAS.length] = FOREST;   // the woods round town too, for the log quest (LocalWood)
        measureAreas(ax, ay, az, areas).thenAccept(measured -> {
            plugin.anchor().localWood = pickWood(measured, ax, az);
            Map<String, Integer> cache = plugin.anchor().ground;
            int[] unknown = {0};
            TownPlan plan = TownPlan.fairford((rx, rz) -> cache.computeIfAbsent(rx + "," + rz, k -> {
                int wx = ax + rx, wz = az + rz;
                Measure m = measured.get(ChunkUtil.indexChunkFromBlock(wx, wz));
                int g = m == null ? Integer.MIN_VALUE : m.ground()[m.index(wx, wz)];
                if (g == Integer.MIN_VALUE) unknown[0]++;
                return g == Integer.MIN_VALUE ? ay - 1 : g;
            }), plugin.departedSites());
            if (unknown[0] > 0) {
                plugin.getLogger().atWarning().log("Town build: no ground found in %d of %d columns (used the spawn height)", unknown[0], cache.size());
            }
            List<TownPlan.Block> trees = treeRemovals(plan.blocks(), measured, ax, az);
            if (!trees.isEmpty()) plugin.getLogger().atInfo().log("Town build: clearing %d blocks of trees the town touches", trees.size());
            List<TownPlan.Block> all = new ArrayList<>(trees.size() + plan.blocks().size());
            all.addAll(trees);   // first, so the town's own blocks win where they overlap
            all.addAll(plan.blocks());
            write(all, ax, az, () -> done.accept(plan.sites()));
        });
    }

    /**
     * Builds a plan other than Fairford (the capital): measures {@code areas}, lays out the plan on the real
     * ground (cached in {@code cache}, "x,z" relative), clears the trees it touches and writes it. Calls back
     * with the plan's sites on the world thread.
     */
    public void buildPlan(int ax, int ay, int az, int[][] areas, Map<String, Integer> cache,
                          java.util.function.Function<TownPlan.Ground, TownPlan> planner, Consumer<List<TownPlan.Site>> done) {
        plugin.getLogger().atInfo().log("Build: loading the area around %d %d %d", ax, ay, az);
        measureAreas(ax, ay, az, areas).thenAccept(measured -> {
            TownPlan plan = planner.apply((rx, rz) -> cache.computeIfAbsent(rx + "," + rz, k -> {
                int wx = ax + rx, wz = az + rz;
                Measure m = measured.get(ChunkUtil.indexChunkFromBlock(wx, wz));
                int g = m == null ? Integer.MIN_VALUE : m.ground()[m.index(wx, wz)];
                return g == Integer.MIN_VALUE ? ay - 1 : g;
            }));
            List<TownPlan.Block> trees = treeRemovals(plan.blocks(), measured, ax, az);
            List<TownPlan.Block> all = new ArrayList<>(trees.size() + plan.blocks().size());
            all.addAll(trees);
            all.addAll(plan.blocks());
            write(all, ax, az, () -> done.accept(plan.sites()));
        });
    }

    /** Writes a ready-made plan (no measuring), e.g. the quiet market over the finished town. */
    public void writePlan(TownPlan plan, int ax, int az, Runnable done) {
        write(plan.blocks(), ax, az, done);
    }

    /** Ground and "water on top" for each of a chunk column's 32x32 columns (MIN_VALUE where none was found). */
    private static Measure measureColumn(ChunkStore chunks, Ref<ChunkStore> col, int bx, int bz, int ay) {
        HeightmapColumn h = col != null && col.isValid() ? chunks.getStore().getComponent(col, HeightmapColumn.getComponentType()) : null;
        SectionReader reader = new SectionReader(chunks);
        int[] out = new int[ChunkUtil.SIZE * ChunkUtil.SIZE];
        boolean[] wet = new boolean[out.length];
        java.util.List<Long> trunks = new ArrayList<>(), leaves = new ArrayList<>();
        String[] foot = new String[out.length];
        var assets = BlockType.getAssetMap();
        for (int lx = 0; lx < ChunkUtil.SIZE; lx++) {
            for (int lz = 0; lz < ChunkUtil.SIZE; lz++) {
                int top = h == null ? HeightmapColumn.NO_HEIGHT : h.getHeight(lx, lz);
                // the heightmap is only a hint: start there if it knows, else at the top of the loaded band
                int from = top == HeightmapColumn.NO_HEIGHT || top > ay + SCAN ? ay + SCAN : top;
                int g = naturalGround(reader, bx + lx, from, ay - SCAN, bz + lz);
                if (g == Integer.MIN_VALUE && top != HeightmapColumn.NO_HEIGHT) g = top;
                int i = lx * ChunkUtil.SIZE + lz;
                out[i] = g;
                wet[i] = g != Integer.MIN_VALUE && reader.getFluidId(bx + lx, g + 1, bz + lz) != Fluid.EMPTY_ID;
                // note every trunk and leaf above the ground, so the builder can take out whole trees
                if (g != Integer.MIN_VALUE) {
                    int high = Math.min(ay + SCAN, Math.max(from, g + TREE_HEIGHT));
                    for (int y = high; y > g; y--) {
                        int id = reader.getBlock(bx + lx, y, bz + lz);
                        if (id == BlockType.EMPTY_ID) continue;
                        BlockType t = assets.getAsset(id);
                        String name = t == null ? "" : t.getId();
                        if (isTrunk(name)) {
                            trunks.add(pack(bx + lx, y, bz + lz));
                            if (y == g + 1 && name.endsWith("_Trunk")) foot[i] = name;
                        }
                        else if (name.startsWith("Plant_Leaves")) leaves.add(pack(bx + lx, y, bz + lz));
                    }
                }
            }
        }
        return new Measure(out, wet, trunks.stream().mapToLong(Long::longValue).toArray(), leaves.stream().mapToLong(Long::longValue).toArray(), foot);
    }

    /**
     * Which wood grows near town: tree feet per trunk id in the ring 1-{@value #FOREST_RING} blocks outside the
     * safe zone (relative to ax/az), the most common ordinary kind wins ({@link LocalWood#pick}). Logged.
     */
    String pickWood(Map<Long, Measure> measured, int ax, int az) {
        Map<String, Integer> count = new java.util.TreeMap<>();
        for (int rx = FOREST[0]; rx <= FOREST[2]; rx++) {
            for (int rz = FOREST[1]; rz <= FOREST[3]; rz++) {
                if (rx >= SAFE[0] && rx <= SAFE[2] && rz >= SAFE[1] && rz <= SAFE[3]) continue;
                int wx = ax + rx, wz = az + rz;
                Measure m = measured.get(ChunkUtil.indexChunkFromBlock(wx, wz));
                String f = m == null ? null : m.treeFoot()[m.index(wx, wz)];
                if (f != null) count.merge(f, 1, Integer::sum);
            }
        }
        String wood = LocalWood.pick(count);
        plugin.getLogger().atInfo().log("Woods round town: %s -> the log quest asks for %s", count.isEmpty() ? "no trees" : count, wood);
        return wood;
    }

    /** For towns built before the wood scan: measures just the woods round town and calls back on the world thread. */
    public void scanWood(int ax, int ay, int az, Consumer<String> done) {
        measureAreas(ax, ay, az, new int[][] {FOREST}).thenAccept(m -> done.accept(pickWood(m, ax, az)));
    }

    /** How far above the ground trees are looked for. */
    private static final int TREE_HEIGHT = 40;
    /** Leaves up to this many steps from a removed trunk go with it (stops before the next tree's canopy). */
    private static final int CANOPY = 6;

    static boolean isTrunk(String name) {
        return name.startsWith("Wood_") && (name.contains("_Trunk") || name.contains("_Branch") || name.contains("_Roots"));
    }

    static long pack(int x, int y, int z) {
        return (((long) (x + (1 << 25))) << 38) | (((long) (z + (1 << 25))) << 12) | ((y + 2048) & 0xFFF);
    }

    static int[] unpack(long p) {
        return new int[] {(int) (p >>> 38) - (1 << 25), (int) (p & 0xFFF) - 2048, (int) ((p >>> 12) & 0x3FFFFFF) - (1 << 25)};
    }

    /**
     * Whole trees the town touches: any tree with a trunk or leaf where the plan puts a block (or clears the
     * air) goes completely, trunk, branches and its own canopy, so no floating leaves or half trunks are left.
     * Returned as air blocks (relative x/z) to write before the plan.
     */
    static List<TownPlan.Block> treeRemovals(List<TownPlan.Block> planBlocks, Map<Long, Measure> measured, int ax, int az) {
        java.util.Set<Long> trunks = new java.util.HashSet<>(), leaves = new java.util.HashSet<>();
        for (Measure m : measured.values()) {
            for (long p : m.trunks()) trunks.add(p);
            for (long p : m.leaves()) leaves.add(p);
        }
        java.util.ArrayDeque<Long> trunkQueue = new java.util.ArrayDeque<>();
        java.util.Set<Long> treeTrunks = new java.util.HashSet<>();
        java.util.Set<Long> orphanLeaves = new java.util.HashSet<>();
        for (TownPlan.Block b : planBlocks) {
            int x = ax + b.x(), y = b.y(), z = az + b.z();
            long p = pack(x, y, z);
            if (trunks.contains(p)) {
                if (treeTrunks.add(p)) trunkQueue.add(p);
            } else if (leaves.contains(p)) {
                // a leaf in the way: find the trunk it hangs from (nearby, at or below it)
                long trunk = nearestTrunk(trunks, x, y, z);
                if (trunk != Long.MIN_VALUE) {
                    if (treeTrunks.add(trunk)) trunkQueue.add(trunk);
                } else {
                    orphanLeaves.add(p);
                }
            }
        }
        // the whole trunk with its branches and roots
        while (!trunkQueue.isEmpty()) {
            int[] c = unpack(trunkQueue.poll());
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                long n = pack(c[0] + dx, c[1] + dy, c[2] + dz);
                if (trunks.contains(n) && treeTrunks.add(n)) trunkQueue.add(n);
            }
        }
        // its canopy: leaves connected to the trunk, at most CANOPY steps out
        Map<Long, Integer> canopy = new HashMap<>();
        java.util.ArrayDeque<Long> leafQueue = new java.util.ArrayDeque<>();
        for (long t : treeTrunks) {
            canopy.put(t, 0);
            leafQueue.add(t);
        }
        for (long o : orphanLeaves) {
            canopy.put(o, CANOPY - 3);   // a loose bit of canopy: take it and its close neighbours
            leafQueue.add(o);
        }
        while (!leafQueue.isEmpty()) {
            long p = leafQueue.poll();
            int d = canopy.get(p);
            if (d >= CANOPY) continue;
            int[] c = unpack(p);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                long n = pack(c[0] + dx, c[1] + dy, c[2] + dz);
                if (leaves.contains(n) && !canopy.containsKey(n)) {
                    canopy.put(n, d + 1);
                    leafQueue.add(n);
                }
            }
        }
        List<TownPlan.Block> out = new ArrayList<>(canopy.size());
        for (long p : canopy.keySet()) {
            int[] c = unpack(p);
            out.add(new TownPlan.Block(c[0] - ax, c[1], c[2] - az, TownPlan.AIR));
        }
        return out;
    }

    private static long nearestTrunk(java.util.Set<Long> trunks, int x, int y, int z) {
        long best = Long.MIN_VALUE;
        int bestD = Integer.MAX_VALUE;
        for (int dy = 0; dy <= 8; dy++) {
            for (int dx = -5; dx <= 5; dx++) {
                for (int dz = -5; dz <= 5; dz++) {
                    long p = pack(x + dx, y - dy, z + dz);
                    if (!trunks.contains(p)) continue;
                    int d = dx * dx + dz * dz + dy * dy;
                    if (d < bestD) {
                        bestD = d;
                        best = p;
                    }
                }
            }
        }
        return best;
    }

    /**
     * The heightmap's top is the highest opaque block, which is often a tree. Walk down past trunks,
     * leaves and plants to the real soil/rock, so the town isn't levelled at canopy height.
     */
    private static int naturalGround(SectionReader reader, int x, int top, int bottom, int z) {
        var assets = BlockType.getAssetMap();
        for (int y = top; y >= bottom; y--) {
            if (!reader.hasStorageInMemory(x, y, z)) continue;
            int id = reader.getBlock(x, y, z);
            if (id == BlockType.EMPTY_ID) continue;
            BlockType t = assets.getAsset(id);
            String name = t == null ? "" : t.getId();
            if (name.startsWith("Wood_") || name.startsWith("Plant_") || name.startsWith("Deco_")) continue;
            if (t != null && !FluidTicker.isFullySolid(t)) continue;
            return y;
        }
        return Integer.MIN_VALUE;
    }

    /**
     * Fence rotation for a fence running in direction (dx, dz): {@link TownPlan#ALONG_X} when it runs mostly along X.
     * Bridge edges used the across-the-path vector instead and every bridge fence came out turned 90 deg (2026-12-20).
     */
    static int fenceAlong(int dx, int dz) {
        return Math.abs(dx) >= Math.abs(dz) ? TownPlan.ALONG_X : TownPlan.ALONG_Z;
    }

    /**
     * Existing worlds (2026-12-20): turns every softwood fence within {@code r} blocks (and 8 up/down) of the given
     * point to run along its fence neighbours, then runs the connected-block rules again. Fixes the bridge fences laid
     * 90 deg off before the {@link #fenceAlong} fix without rebuilding the temple path or the roads. Fences that were
     * right stay right (a fence line's neighbours already point along it). World thread; reports how many it touched.
     */
    public void reorientFences(int cx, int cy, int cz, int r, java.util.function.IntConsumer done) {
        SectionReader reader = new SectionReader(world.getChunkStore());
        var assets = BlockType.getAssetMap();
        java.util.Set<Long> fences = new java.util.HashSet<>();
        List<int[]> found = new ArrayList<>();
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                for (int y = cy - 8; y <= cy + 8; y++) {
                    if (!reader.hasStorageInMemory(x, y, z)) continue;
                    BlockType t = assets.getAsset(reader.getBlock(x, y, z));
                    // the palette fence and its connected shapes (corner/end states share the name)
                    if (t == null || !t.getId().contains("Wood_Softwood_Fence")) continue;
                    fences.add(posKey(x, y, z));
                    found.add(new int[] {x, y, z});
                }
            }
        }
        List<TownPlan.Block> blocks = new ArrayList<>();
        for (int[] f : found) {
            int nx = (fences.contains(posKey(f[0] - 1, f[1], f[2])) ? 1 : 0) + (fences.contains(posKey(f[0] + 1, f[1], f[2])) ? 1 : 0);
            int nz = (fences.contains(posKey(f[0], f[1], f[2] - 1)) ? 1 : 0) + (fences.contains(posKey(f[0], f[1], f[2] + 1)) ? 1 : 0);
            blocks.add(new TownPlan.Block(f[0], f[1], f[2], "fence", fenceAlong(nx, nz)));   // ties/corners: the game fixes them
        }
        if (blocks.isEmpty()) {
            done.accept(0);
            return;
        }
        write(blocks, 0, 0, () -> done.accept(blocks.size()));
    }

    private static long posKey(int x, int y, int z) {
        return (((long) x & 0x3ffffff) << 38) | (((long) y & 0xfff) << 26) | ((long) z & 0x3ffffff);
    }

    /** Blocks the game reshapes from their neighbours (fence corners, double doors). */
    private static boolean isConnected(BlockType t) {
        return t != null && t.getConnectedBlockRuleSet() != null;
    }

    /** Decorations become air (no stone "beds"), windows use the wall, farmland uses the ground block. */
    private static final java.util.Set<String> DECOR = java.util.Set.of(
        "lamp", "crate", "barrel", "table", "bed", "chest", "bookshelf", "anvil", "workbench", "furnace",
        "campfire", "door", "ladder", "crop", "water", "ceiling_lamp");

    private static String fallbackFor(String key, Content content) {
        if (DECOR.contains(key)) return "Empty";
        if (key.equals("window")) return content.palette.getOrDefault("wall", FALLBACK);
        if (key.equals("soil") || key.equals("yard") || key.equals("path")) return content.palette.getOrDefault("ground", FALLBACK);
        return FALLBACK;
    }

    /**
     * A 3-wide dirt path from the spawn temple's doorstep to the caravan stop (the town's west side), going round
     * the north or south side of the town when the temple isn't to its west. Laid on the measured ground (trees
     * skipped); water is left alone.
     */
    public void templePath(SpawnTemple t, int ax, int ay, int az, Runnable done) {
        int[] start = t.doorstep();
        int boxW = ax - 52, boxE = ax + 52, boxN = az - 47, boxS = az + 55;  // the town's outline (AREAS[0] + margin)
        List<int[]> way = new ArrayList<>();
        way.add(start);
        int side = Math.abs(start[1] - boxN) <= Math.abs(start[1] - boxS) ? boxN : boxS;
        boolean beside = start[1] > boxN && start[1] < boxS;
        // always in past Wexley's caravan stop on the west side, so quest #1 is the first thing you meet
        // (djsaintg 2026-12-17: the path led round to the far side); round the north or south of the town if needed
        if (start[0] > boxW) {
            if (beside) way.add(new int[] {start[0], side});
            way.add(new int[] {boxW, side});
        }
        way.add(new int[] {ax - 45, az});
        // the centre line, in order (each point remembers which way the path runs there)
        List<int[]> line = new ArrayList<>();   // {x, z, dirX, dirZ}
        for (int i = 0; i + 1 < way.size(); i++) {
            int[] a = way.get(i), b = way.get(i + 1);
            int steps = Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1]));
            int ddx = Math.abs(b[0] - a[0]) >= Math.abs(b[1] - a[1]) ? Integer.signum(b[0] - a[0]) : 0;
            int ddz = ddx == 0 ? Integer.signum(b[1] - a[1]) : 0;
            for (int k = 0; k <= steps; k++) {
                int x = a[0] + (int) Math.round((b[0] - a[0]) * (double) k / Math.max(1, steps));
                int z = a[1] + (int) Math.round((b[1] - a[1]) * (double) k / Math.max(1, steps));
                if (!line.isEmpty() && line.get(line.size() - 1)[0] == x && line.get(line.size() - 1)[1] == z) continue;
                if (t.behindDoor(x, z)) continue;
                line.add(new int[] {x, z, ddx, ddz});
            }
        }
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (int[] c : line) {
            minX = Math.min(minX, c[0] - 3); maxX = Math.max(maxX, c[0] + 3); minZ = Math.min(minZ, c[1] - 3); maxZ = Math.max(maxZ, c[1] + 3);
        }
        int[][] box = {{minX - ax, minZ - az, maxX - ax, maxZ - az}};
        plugin.getLogger().atInfo().log("Temple path: %d steps from %d %d (temple floor %d)", line.size(), start[0], start[1], t.floorY());
        measureAreas(ax, ay, az, box).thenAccept(m -> {
            int n = line.size();
            int[] ground = new int[n];
            boolean[] wet = new boolean[n];
            for (int i = 0; i < n; i++) {
                Measure ms = m.get(ChunkUtil.indexChunkFromBlock(line.get(i)[0], line.get(i)[1]));
                int k = ms == null ? -1 : ms.index(line.get(i)[0], line.get(i)[1]);
                ground[i] = ms == null ? Integer.MIN_VALUE : t.porchGround(line.get(i)[0], line.get(i)[1], ms.ground()[k]);
                wet[i] = ms != null && ms.wet()[k];
            }
            // bridges: every stretch of water along the centre line, bank to bank, as a gentle arch
            int[] deck = new int[n];
            java.util.Arrays.fill(deck, Integer.MIN_VALUE);
            int bridges = 0;
            for (int i = 0; i < n; i++) {
                if (!wet[i]) continue;
                int j0 = i;
                while (i + 1 < n && wet[i + 1]) i++;
                int j1 = i;
                int from = j0 - 1 >= 0 && ground[j0 - 1] != Integer.MIN_VALUE ? j0 - 1 : j0;
                int to = j1 + 1 < n && ground[j1 + 1] != Integer.MIN_VALUE ? j1 + 1 : j1;
                int g0 = ground[from], g1 = ground[to];
                int span = to - from;
                double arch = Math.min(4, Math.max(1, span / Math.PI));   // never steeper than a step per block
                // the arch as wished for, then walkable: at most one block per step, ends on the banks (the same
                // rule as the town's paths; a big height difference between the banks just becomes a steady slope)
                final int f0 = from;
                final double fArch = arch;
                int[] h = TownPlan.pathHeights(span + 1, g0 + 1, g1 + 1, k -> {
                    double tt = span == 0 ? 0 : (double) k / span;
                    return (int) Math.round(g0 + (g1 - g0) * tt + fArch * Math.sin(Math.PI * tt)) + 1;
                });
                for (int k = from; k <= to; k++) deck[k] = h[k - f0];
                bridges++;
                StringBuilder prof = new StringBuilder();
                for (int k = from; k <= to; k++) prof.append(deck[k]).append(k < to ? "," : "");
                plugin.getLogger().atInfo().log("Bridge %d: %d blocks long at %d %d -> %d %d, banks %d/%d, arch %.1f, deck heights %s",
                    bridges, span + 1, line.get(from)[0], line.get(from)[1], line.get(to)[0], line.get(to)[1], g0, g1, arch, prof);
            }
            List<TownPlan.Block> blocks = new ArrayList<>();
            java.util.Set<Long> done2 = new java.util.HashSet<>();
            for (int i = 0; i < n; i++) {
                int[] c = line.get(i);
                int px = -c[3], pz = c[2];   // across the path
                if (deck[i] != Integer.MIN_VALUE) {
                    int d = deck[i];
                    // the arch rises and falls on stairs (like the town's paths): climbing forward where it rises,
                    // back where it falls
                    int prev = i > 0 ? (deck[i - 1] != Integer.MIN_VALUE ? deck[i - 1] : ground[i - 1] + 1) : d;
                    int next = i + 1 < n ? (deck[i + 1] != Integer.MIN_VALUE ? deck[i + 1] : ground[i + 1] + 1) : d;
                    String piece = "bridge_deck";
                    int rot = 0;
                    if (d > prev) {
                        piece = "bridge_stair";
                        rot = TownPlan.stairRot(c[2], c[3]);
                    } else if (next < d) {
                        piece = "bridge_stair";
                        rot = TownPlan.stairRot(-c[2], -c[3]);
                    }
                    for (int w = -2; w <= 2; w++) {
                        int x = c[0] + px * w, z = c[1] + pz * w;
                        blocks.add(new TownPlan.Block(x - ax, d, z - az, Math.abs(w) == 2 ? "bridge_deck" : piece, Math.abs(w) == 2 ? 0 : rot));
                        for (int h = 1; h <= 3; h++) blocks.add(new TownPlan.Block(x - ax, d + h, z - az, TownPlan.AIR, 0));
                        if (Math.abs(w) == 2) {
                            // the fence runs ALONG the path (c[2], c[3]), not across it (px, pz): was 90 deg off (2026-12-20)
                            blocks.add(new TownPlan.Block(x - ax, d + 1, z - az, "fence", fenceAlong(c[2], c[3])));
                            // posts down to the bed every 4 blocks along each edge
                            if (i % 4 == 0) {
                                Measure ms = m.get(ChunkUtil.indexChunkFromBlock(x, z));
                                int bed = ms == null ? d - 6 : t.porchGround(x, z, ms.ground()[ms.index(x, z)]);
                                for (int y = Math.max(bed + 1, d - 12); y < d; y++) blocks.add(new TownPlan.Block(x - ax, y, z - az, "wood_post", 0));
                            }
                        }
                    }
                    continue;
                }
                // ordinary path, 3 wide, on the ground (water at the edges is left alone)
                for (int ox = -1; ox <= 1; ox++) {
                    for (int oz = -1; oz <= 1; oz++) {
                        int x = c[0] + ox, z = c[1] + oz;
                        if (!done2.add(((long) x << 32) | (z & 0xffffffffL)) || t.behindDoor(x, z)) continue;
                        Measure ms = m.get(ChunkUtil.indexChunkFromBlock(x, z));
                        if (ms == null) continue;
                        int k = ms.index(x, z);
                        int g = t.porchGround(x, z, ms.ground()[k]);
                        if (g == Integer.MIN_VALUE || ms.wet()[k]) continue;
                        blocks.add(new TownPlan.Block(x - ax, g, z - az, "path", 0));
                        blocks.add(new TownPlan.Block(x - ax, g + 1, z - az, TownPlan.AIR, 0));
                        blocks.add(new TownPlan.Block(x - ax, g + 2, z - az, TownPlan.AIR, 0));
                    }
                }
            }
            if (bridges > 0) plugin.getLogger().atInfo().log("Temple path: %d bridge(s) over water", bridges);
            write(blocks, ax, az, done);
        });
    }

    /** Half the travel road's width (5 wide: room for a cart). */
    static final int ROAD_HALF = 2;
    /** Points per measuring batch along a long road (each batch loads its own strip of chunks). */
    private static final int ROAD_BATCH = 64;

    /**
     * A travel road (djsaintg 2026-12-19) through absolute waypoints {x, z}: 5 wide, its height changing at most one
     * block per step (cuts through rises, solid fill under dips, stairs where it climbs), bridges over water, a lamp
     * post every 16 blocks on alternating sides, trees in the way removed, the spawn temple left alone.
     * {@code fromY}/{@code toY} pin the road's height at its ends (to meet another road), null = the ground there;
     * {@code yHint} is roughly where the ground is (for loading). Calls back on the world thread with the centre line
     * as {x, roadY, z} per block (the taxi drives along it).
     */
    public void layRoad(List<int[]> waypoints, int yHint, Integer fromY, Integer toY, boolean lamps, Consumer<List<int[]>> done) {
        List<int[]> line = new ArrayList<>();   // {x, z, dirX, dirZ}
        for (int i = 0; i + 1 < waypoints.size(); i++) {
            int[] a = waypoints.get(i), b = waypoints.get(i + 1);
            int steps = Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1]));
            int ddx = Math.abs(b[0] - a[0]) >= Math.abs(b[1] - a[1]) ? Integer.signum(b[0] - a[0]) : 0;
            int ddz = ddx == 0 ? Integer.signum(b[1] - a[1]) : 0;
            for (int k = 0; k <= steps; k++) {
                int x = a[0] + (int) Math.round((b[0] - a[0]) * (double) k / Math.max(1, steps));
                int z = a[1] + (int) Math.round((b[1] - a[1]) * (double) k / Math.max(1, steps));
                if (!line.isEmpty() && line.get(line.size() - 1)[0] == x && line.get(line.size() - 1)[1] == z) continue;
                line.add(new int[] {x, z, ddx, ddz});
            }
        }
        Map<Long, Measure> measured = new java.util.concurrent.ConcurrentHashMap<>();
        measureRoad(line, 0, yHint, measured, () -> buildRoad(line, measured, yHint, fromY, toY, lamps, done));
    }

    private void measureRoad(List<int[]> line, int from, int yHint, Map<Long, Measure> into, Runnable then) {
        if (from >= line.size()) {
            then.run();
            return;
        }
        int to = Math.min(line.size(), from + ROAD_BATCH);
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (int i = from; i < to; i++) {
            int[] c = line.get(i);
            minX = Math.min(minX, c[0] - 6); maxX = Math.max(maxX, c[0] + 6); minZ = Math.min(minZ, c[1] - 6); maxZ = Math.max(maxZ, c[1] + 6);
        }
        measureAreas(0, yHint, 0, new int[][] {{minX, minZ, maxX, maxZ}}).thenAccept(m -> {
            into.putAll(m);
            measureRoad(line, to, yHint, into, then);
        });
    }

    private int groundAt(Map<Long, Measure> m, int x, int z) {
        Measure ms = m.get(ChunkUtil.indexChunkFromBlock(x, z));
        return ms == null ? Integer.MIN_VALUE : ms.ground()[ms.index(x, z)];
    }

    private boolean wetAt(Map<Long, Measure> m, int x, int z) {
        Measure ms = m.get(ChunkUtil.indexChunkFromBlock(x, z));
        return ms != null && ms.wet()[ms.index(x, z)];
    }

    private void buildRoad(List<int[]> line, Map<Long, Measure> m, int yHint, Integer fromY, Integer toY, boolean lamps, Consumer<List<int[]>> done) {
        int n = line.size();
        if (n == 0) {
            done.accept(new ArrayList<>());
            return;
        }
        int[] ground = new int[n];
        boolean[] wet = new boolean[n];
        int last = yHint - 1;
        for (int i = 0; i < n; i++) {
            int g = groundAt(m, line.get(i)[0], line.get(i)[1]);
            ground[i] = g == Integer.MIN_VALUE ? last : g;
            last = ground[i];
            wet[i] = wetAt(m, line.get(i)[0], line.get(i)[1]);
        }
        // over water the wished-for height is a deck a little above the higher bank of that stretch
        int[] wish = new int[n];
        for (int i = 0; i < n; i++) {
            if (!wet[i]) {
                wish[i] = ground[i];
                continue;
            }
            int j0 = i;
            while (i + 1 < n && wet[i + 1]) i++;
            int bankA = j0 > 0 ? ground[j0 - 1] : ground[j0], bankB = i + 1 < n ? ground[i + 1] : ground[i];
            for (int k = j0; k <= i; k++) wish[k] = Math.max(bankA, bankB) + 1;
        }
        int start = fromY != null ? fromY : ground[0], end = toY != null ? toY : ground[n - 1];
        int[] h = TownPlan.pathHeights(n, start, end, k -> wish[k]);
        SpawnTemple temple = SpawnTemple.find(world);
        List<TownPlan.Block> blocks = new ArrayList<>();
        java.util.Set<Long> laid = new java.util.HashSet<>();
        List<int[]> centre = new ArrayList<>(n);
        int lampSide = 1;
        for (int i = 0; i < n; i++) {
            int[] c = line.get(i);
            int px = -c[3], pz = c[2];   // across the road
            centre.add(new int[] {c[0], h[i], c[1]});
            boolean up = i > 0 && h[i] > h[i - 1], down = i + 1 < n && h[i + 1] < h[i];
            for (int w = -ROAD_HALF - 1; w <= ROAD_HALF + 1; w++) {
                int x = c[0] + px * w, z = c[1] + pz * w;
                if (temple != null && temple.overlaps(x, z, x, z, 2)) continue;
                boolean edge = Math.abs(w) == ROAD_HALF + 1;
                int g = groundAt(m, x, z);
                if (g == Integer.MIN_VALUE) g = ground[i];
                if (wet[i]) {
                    // bridge: deck, a fence along each edge, posts down to the bed every 4 blocks
                    if (edge) {
                        blocks.add(new TownPlan.Block(x, h[i], z, "bridge_deck", 0));
                        blocks.add(new TownPlan.Block(x, h[i] + 1, z, "fence", fenceAlong(c[2], c[3])));   // along the road
                        if (i % 4 == 0) for (int y = Math.max(g + 1, h[i] - 12); y < h[i]; y++) blocks.add(new TownPlan.Block(x, y, z, "wood_post", 0));
                    } else {
                        blocks.add(new TownPlan.Block(x, h[i], z, "bridge_deck", 0));
                        for (int y = h[i] + 1; y <= h[i] + 3; y++) blocks.add(new TownPlan.Block(x, y, z, TownPlan.AIR, 0));
                    }
                    continue;
                }
                if (edge) continue;   // dry road: just the 5 road cells
                if (!laid.add(((long) x << 32) | (z & 0xffffffffL))) continue;
                // fill under a dip (at most 24 deep), the road surface, then open air (deeper where it cuts a rise)
                for (int y = Math.max(h[i] - 24, Math.min(h[i] - 1, g + 1)); y < h[i]; y++) blocks.add(new TownPlan.Block(x, y, z, "foundation", 0));
                String top = up ? "road_stair" : down ? "road_stair" : "road";
                int rot = up ? TownPlan.stairRot(c[2], c[3]) : down ? TownPlan.stairRot(-c[2], -c[3]) : 0;
                blocks.add(new TownPlan.Block(x, h[i], z, top, rot));
                int clear = Math.min(h[i] + 20, Math.max(h[i] + 4, g + 3));
                for (int y = h[i] + 1; y <= clear; y++) blocks.add(new TownPlan.Block(x, y, z, TownPlan.AIR, 0));
            }
            // a lamp post beside the road every 16 blocks, alternating sides (not on bridges)
            if (lamps && i % 16 == 8 && !wet[i]) {
                int x = c[0] + px * (ROAD_HALF + 1) * lampSide, z = c[1] + pz * (ROAD_HALF + 1) * lampSide;
                lampSide = -lampSide;
                if (temple == null || !temple.overlaps(x, z, x, z, 2)) {
                    int g = groundAt(m, x, z);
                    if (g == Integer.MIN_VALUE) g = ground[i];
                    for (int y = Math.max(h[i] - 24, Math.min(h[i], g + 1)); y <= h[i]; y++) blocks.add(new TownPlan.Block(x, y, z, "foundation", 0));
                    blocks.add(new TownPlan.Block(x, h[i] + 1, z, "lamp_post", 0));
                    blocks.add(new TownPlan.Block(x, h[i] + 2, z, "lamp_post", 0));
                    blocks.add(new TownPlan.Block(x, h[i] + 3, z, "lamp", 0));
                    for (int y = h[i] + 4; y <= h[i] + 5; y++) blocks.add(new TownPlan.Block(x, y, z, TownPlan.AIR, 0));
                }
            }
        }
        List<TownPlan.Block> trees = treeRemovals(blocks, m, 0, 0);
        List<TownPlan.Block> all = new ArrayList<>(trees.size() + blocks.size());
        all.addAll(trees);
        all.addAll(blocks);
        plugin.getLogger().atInfo().log("Road: %d blocks long, %d blocks to write (%d tree blocks cleared)", n, all.size(), trees.size());
        write(all, 0, 0, () -> done.accept(centre));
    }

    private void write(List<TownPlan.Block> planBlocks, int ax, int az, Runnable done) {
        Content content;
        try {
            content = ContentLoader.loadOrExport(plugin.getDataDirectory(), RpgPlugin.CONTENT);
            // a world's exported copy may predate newer palette keys (e.g. lamp_post): use the bundled ones
            Content bundled = ContentLoader.fromResource("/content/" + RpgPlugin.CONTENT + ".json");
            bundled.palette.forEach(content.palette::putIfAbsent);
        } catch (Exception e) {
            plugin.getLogger().atSevere().withCause(e).log("Town build: no content");
            return;
        }
        Map<String, BlockType> types = new HashMap<>();
        Map<String, Integer> ids = new HashMap<>();
        Map<String, Fluid> fluids = new HashMap<>();
        var assets = BlockType.getAssetMap();
        var fluidAssets = Fluid.getAssetMap();
        for (TownPlan.Block b : planBlocks) {
            String key = b.key();
            if (types.containsKey(key)) continue;
            String id = key.equals(TownPlan.AIR) ? "Empty" : content.palette.getOrDefault(key, FALLBACK);
            if (id.equals("Fluid_Water")) id = "Water_Source";   // the bucket item, not the fluid (old palettes)
            int fluidIndex = key.equals(TownPlan.AIR) ? -1 : fluidAssets.getIndex(id);
            Fluid fluid = fluidIndex > 0 ? fluidAssets.getAsset(fluidIndex) : null;
            if (fluid != null) {
                // a fluid sits in an empty block, in the section's fluid layer
                fluids.put(key, fluid);
                types.put(key, assets.getAsset(BlockType.EMPTY_ID));
                ids.put(key, BlockType.EMPTY_ID);
                continue;
            }
            int index = key.equals(TownPlan.AIR) ? BlockType.EMPTY_ID : assets.getIndex(id);
            if (index < 0 || assets.getAsset(index) == null) {
                String fb = fallbackFor(key, content);
                plugin.getLogger().atWarning().log("Town build: block %s ('%s') not found, using %s", id, key, fb);
                index = fb.equals("Empty") ? BlockType.EMPTY_ID : assets.getIndex(fb);
                if (index < 0 || assets.getAsset(index) == null) index = assets.getIndex(FALLBACK);
            }
            types.put(key, assets.getAsset(index));
            ids.put(key, index);
        }
        ChunkStore chunks = world.getChunkStore();
        int[] written = {0, 0};
        int[] connected = {0};
        // final block per cell, so the connected pass only touches fences/doors that survived later writes
        Map<String, TownPlan.Block> last = new HashMap<>();
        for (TownPlan.Block b : planBlocks) last.put(b.x() + "," + b.y() + "," + b.z(), b);
        java.util.Set<Long> fluidChunks = new java.util.HashSet<>();
        // Multi-block furniture (beds, wardrobes, tall chairs) goes in a second pass, after every section's ordinary
        // blocks (2026-12-23): sections are written in no fixed order, so a piece straddling a section line could have
        // its upper part cleared by the next section's air written afterwards, and the game drops a broken piece (the
        // Regent's bed, wardrobe and chairs at y 127..129 vanished; the floor sat on a 32-block line). Only pieces
        // that are the last word on their cell are held back, so the plan's own overwrites still win.
        List<TownPlan.Block> early = new ArrayList<>(), late = new ArrayList<>();
        for (TownPlan.Block b : planBlocks) {
            boolean multi = TownPlan.footprint(b).size() > 1;
            (multi && last.get(b.x() + "," + b.y() + "," + b.z()) == b ? late : early).add(b);
        }
        writeSections(chunks, early, ids, types, fluids, ax, az, written, connected, fluidChunks, last)
            .thenCompose(v -> writeSections(chunks, late, ids, types, fluids, ax, az, written, connected, fluidChunks, last))
            .whenComplete((v, err) -> world.execute(() -> {
            if (err != null) plugin.getLogger().atWarning().withCause(err).log("Town build had errors");
            for (long c : fluidChunks) world.getNotificationHandler().updateChunk(c);
            plugin.getLogger().atInfo().log("Town build: %d blocks written, %d fluid cells, %d fences/doors connected",
                written[0], written[1], connected[0]);
            done.run();
        }));
    }

    /** Writes blocks section by section (32^3, order kept within a section); completes when all are written. */
    private CompletableFuture<Void> writeSections(ChunkStore chunks, List<TownPlan.Block> list, Map<String, Integer> ids,
                                                  Map<String, BlockType> types, Map<String, Fluid> fluids, int ax, int az,
                                                  int[] written, int[] connected, java.util.Set<Long> fluidChunks,
                                                  Map<String, TownPlan.Block> last) {
        Map<Long, List<TownPlan.Block>> bySection = new HashMap<>();
        List<long[]> order = new ArrayList<>();
        for (TownPlan.Block b : list) {
            int wx = ax + b.x(), wz = az + b.z();
            long key = (((long) (wx >> ChunkUtil.BITS)) << 42) ^ (((long) (b.y() >> ChunkUtil.BITS)) << 21) ^ (wz >> ChunkUtil.BITS);
            bySection.computeIfAbsent(key, k -> {
                order.add(new long[] {k, wx, b.y(), wz});
                return new ArrayList<>();
            }).add(b);
        }
        List<CompletableFuture<Void>> writes = new ArrayList<>();
        for (long[] s : order) {
            List<TownPlan.Block> blocks = bySection.get(s[0]);
            CompletableFuture<Void> f = chunks.getChunkSectionReferenceAtBlockAsync((int) s[1], (int) s[2], (int) s[3], GetChunkFlags.NONE)
                .thenAcceptAsync(section -> {
                    if (section == null || !section.isValid()) return;
                    Store<ChunkStore> store = chunks.getStore();
                    for (TownPlan.Block b : blocks) {
                        int x = ax + b.x(), z = az + b.z();
                        int id = ids.get(b.key());
                        BlockType type = types.get(b.key());
                        BlockOperations.setBlock(chunks, section, x, b.y(), z, id, type, b.rot() & 63, FillerBlockUtil.NO_FILLER, 0);
                        written[0]++;
                        Fluid fluid = fluids.get(b.key());
                        if (fluid != null) {
                            store.ensureAndGetComponent(section, FluidSection.getComponentType())
                                .setFluid(x, b.y(), z, fluid, (byte) fluid.getMaxFluidLevel());
                            fluidChunks.add(ChunkUtil.indexChunkFromBlock(x, z));
                            written[1]++;
                        } else {
                            // our blocks (and our open air inside buildings/paths) push out any water that was there
                            FluidSection fs = store.getComponent(section, FluidSection.getComponentType());
                            if (fs != null) fs.setFluid(x, b.y(), z, Fluid.EMPTY_ID, (byte) 0);
                        }
                    }
                    // while the section is surely loaded: let fences/doors that ended up here pick their shape
                    List<TownPlan.Block> finals = new ArrayList<>();
                    for (TownPlan.Block b : blocks) if (last.get(b.x() + "," + b.y() + "," + b.z()) == b) finals.add(b);
                    connected[0] += connect(chunks, finals, types, ids, ax, az);
                }, world);
            writes.add(f);
        }
        return CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new));
    }

    /** Runs the game's connected-block rules on every fence/door, like a player placement does. */
    private int connect(ChunkStore chunks, java.util.Collection<TownPlan.Block> blocks, Map<String, BlockType> types,
                        Map<String, Integer> ids, int ax, int az) {
        Store<ChunkStore> store = chunks.getStore();
        Vector3i none = new Vector3i(0, 0, 0);
        int n = 0;
        for (TownPlan.Block b : blocks) {
            if (!isConnected(types.get(b.key()))) continue;
            int x = ax + b.x(), z = az + b.z();
            Ref<ChunkStore> section = chunks.getChunkSectionReferenceAtBlock(x, b.y(), z);
            if (section == null || !section.isValid()) continue;
            BlockSection bs = store.getComponent(section, BlockSection.getComponentType());
            if (bs == null) continue;
            try {
                ConnectedBlocksUtil.setConnectedBlockAndNotifyNeighbors(chunks, ids.get(b.key()),
                    RotationTuple.get(b.rot() & 63), none, new Vector3i(x, b.y(), z), section, bs);
                n++;
            } catch (RuntimeException e) {
                plugin.getLogger().atWarning().withCause(e).log("Town build: could not connect %s at %d %d %d", b.key(), x, b.y(), z);
            }
        }
        return n;
    }
}
