package dev.hytalerpg.hytale;

import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.protocol.packets.worldmap.MapChunk;
import com.hypixel.hytale.protocol.packets.worldmap.MapImage;
import com.hypixel.hytale.protocol.packets.worldmap.UpdateWorldMap;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.WorldMapTracker;
import com.hypixel.hytale.server.core.universe.world.worldmap.WorldMapManager;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Explored-map memory (djsaintg 2026-12-23: "the world map only shows the area around the player, not everywhere
 * I've explored"). Hytale 0.8's map tracker only keeps tiles inside the player's view radius and sends "no image"
 * for everything it leaves behind; its image cache is memory-only.
 *
 * So we keep our own copy of every map tile the game drew around the player (only what they actually saw counts as
 * explored), per player and world, saved gzip'd to {@code <data>/explored/<world>/<uuid>.bin}. Once the game drops a
 * tile, we send our copy back: the game only clears tiles it loaded itself, so ours stay on the map. Re-showing a
 * tile never loads or generates a chunk. Tiles refresh whenever the player is near them again (a town being built).
 */
final class MapMemory {
    /**
     * The world map's radius around the player, in chunks (8 = 256 blocks), set as the player's map view-radius
     * override: the game's default follows the view distance and showed far more than you'd explored
     * (djsaintg 2026-12-23). Also how far around the player tiles count as explored.
     */
    static final int MAP_RADIUS = 8, EXPLORE_RADIUS = MAP_RADIUS;
    /** Saved file format. 2 = 2026-12-23 evening (8-chunk radius); older files are ignored. */
    static final int FORMAT = 2;
    /** Tiles re-sent per player per tick, and per packet. */
    static final int BUDGET = 128, PER_PACKET = 32;
    /** Save changed memories every this many ticks (1 s each). */
    static final int SAVE_EVERY = 30;

    private record Key(UUID player, String world) { }

    /** One player's explored tiles in one world. Guarded by its own monitor (world thread vs the saver). */
    private static final class Memory {
        final Long2ObjectOpenHashMap<MapImage> tiles = new Long2ObjectOpenHashMap<>();
        /** Tiles we've put back on the client, outside the game's own radius. */
        final LongOpenHashSet shown = new LongOpenHashSet();
        /** Decoded pixels for the travel window, and which tile image they were decoded from. */
        final Long2ObjectOpenHashMap<int[]> decoded = new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<MapImage> decodedFrom = new Long2ObjectOpenHashMap<>();
        int lastX = Integer.MIN_VALUE, lastZ = Integer.MIN_VALUE;
        boolean dirty;
    }

    private final Path dir;
    private final HytaleLogger log;
    private final Map<Key, Memory> memories = new ConcurrentHashMap<>();
    /** The world each player was in last tick: changing worlds wipes the client's map, so ours goes again. */
    private final Map<UUID, String> lastWorld = new ConcurrentHashMap<>();
    private int ticks;

    MapMemory(Path dataDir, HytaleLogger log) {
        this.dir = dataDir.resolve("explored");
        this.log = log;
    }

    /** One player, on the world thread, once a second. */
    void update(World world, PlayerRef pr, double x, double z) {
        WorldMapTracker tracker = pr.getWorldMapTracker();
        if (tracker == null) return;
        Integer override = tracker.getViewRadiusOverride();
        if (override == null || override != MAP_RADIUS) {
            tracker.setViewRadiusOverride(MAP_RADIUS);   // this wipes the client's map (WorldMapTracker.clear)...
            forgetShown(pr.getUuid());                    // ...so every explored tile goes back
        }
        String before = lastWorld.put(pr.getUuid(), world.getName());
        if (before != null && !before.equals(world.getName())) forgetShown(pr.getUuid());
        Memory m = memories.computeIfAbsent(new Key(pr.getUuid(), world.getName()), this::load);
        WorldMapManager map = world.getWorldMapManager();
        int radius = Math.max(1, tracker.getEffectiveViewRadius(world));
        int pcx = ChunkUtil.chunkCoordinate(x), pcz = ChunkUtil.chunkCoordinate(z);
        List<MapChunk> batch = new ArrayList<>();
        synchronized (m) {
            // 1. copy the tiles the game has drawn around the player (new ones, and redrawn ones)
            int r = Math.min(radius, EXPLORE_RADIUS);
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dz * dz > r * r) continue;
                    MapImage img = map.getImageIfInMemory(pcx + dx, pcz + dz);
                    if (img == null) continue;
                    long c = ChunkUtil.indexChunk(pcx + dx, pcz + dz);
                    if (m.tiles.put(c, img) != img) m.dirty = true;
                }
            }
            // 2. inside the game's radius the game shows (and later drops) the tiles itself: forget ours there
            if (pcx != m.lastX || pcz != m.lastZ) {
                m.shown.removeIf(c -> WorldMapTracker.shouldBeVisible(radius, pcx, pcz, ChunkUtil.xOfChunkIndex(c), ChunkUtil.zOfChunkIndex(c)));
                m.lastX = pcx;
                m.lastZ = pcz;
            }
            // 3. put explored tiles outside the radius back, a few per tick
            int budget = BUDGET;
            for (Long2ObjectOpenHashMap.Entry<MapImage> en : m.tiles.long2ObjectEntrySet()) {
                if (budget <= 0) break;
                long c = en.getLongKey();
                int cx = ChunkUtil.xOfChunkIndex(c), cz = ChunkUtil.zOfChunkIndex(c);
                if (m.shown.contains(c) || WorldMapTracker.shouldBeVisible(radius, pcx, pcz, cx, cz)) continue;
                m.shown.add(c);
                batch.add(new MapChunk(cx, cz, en.getValue()));
                budget--;
            }
        }
        for (int i = 0; i < batch.size(); i += PER_PACKET) {
            List<MapChunk> part = batch.subList(i, Math.min(batch.size(), i + PER_PACKET));
            pr.getPacketHandler().write(new UpdateWorldMap(part.toArray(MapChunk[]::new), null, null));
        }
    }

    /**
     * The world-map colour (0xRRGGBB) this player has seen at a block position, or -1 where they haven't explored
     * (or the map is blank there). Used by the travel window so it shows exactly what the world map shows.
     */
    int colourAt(UUID player, World world, int x, int z) {
        Memory m = memories.computeIfAbsent(new Key(player, world.getName()), this::load);
        int cx = ChunkUtil.chunkCoordinate(x), cz = ChunkUtil.chunkCoordinate(z);
        long c = ChunkUtil.indexChunk(cx, cz);
        int[] px;
        synchronized (m) {
            MapImage img = m.tiles.get(c);
            if (img == null) return -1;
            px = m.decoded.get(c);
            if (px == null || m.decodedFrom.get(c) != img) {
                px = decode(img);
                m.decoded.put(c, px);
                m.decodedFrom.put(c, img);
            }
        }
        if (px.length < 2) return -1;
        int w = px[0], h = (px.length - 1) / Math.max(1, w);
        int lx = Math.floorMod(x, ChunkUtil.SIZE) * w / ChunkUtil.SIZE, lz = Math.floorMod(z, ChunkUtil.SIZE) * h / ChunkUtil.SIZE;
        int rgba = px[1 + lz * w + lx];
        return (rgba & 0xFF) < 128 ? -1 : rgba >>> 8;          // RRGGBBAA; transparent = nothing drawn there
    }

    /** Palette-packed tile -> {width, RGBA pixels...} (same packing as the server's ImageBuilder / BitFieldArr). */
    private static int[] decode(MapImage img) {
        if (img.palette == null || img.palette.length == 0 || img.width <= 0 || img.height <= 0) return new int[0];
        int n = img.width * img.height;
        int[] out = new int[n + 1];
        out[0] = img.width;
        if (img.bitsPerIndex <= 0 || img.packedIndices == null) {
            java.util.Arrays.fill(out, 1, n + 1, img.palette[0]);
            return out;
        }
        com.hypixel.hytale.server.core.universe.world.chunk.palette.BitFieldArr bits =
            new com.hypixel.hytale.server.core.universe.world.chunk.palette.BitFieldArr(img.bitsPerIndex, n);
        bits.set(img.packedIndices);
        for (int i = 0; i < n; i++) {
            int idx = bits.get(i);
            out[i + 1] = idx < img.palette.length ? img.palette[idx] : 0;
        }
        return out;
    }

    /** The player's client map was wiped (rejoin, world change): everything we sent has to go again. */
    void forgetShown(UUID player) {
        for (Map.Entry<Key, Memory> e : memories.entrySet()) {
            if (!e.getKey().player().equals(player)) continue;
            synchronized (e.getValue()) {
                e.getValue().shown.clear();
                e.getValue().lastX = e.getValue().lastZ = Integer.MIN_VALUE;
            }
        }
    }

    /** Once a second after all players: saves changed memories every {@link #SAVE_EVERY} ticks. */
    void tickDone() {
        if (++ticks % SAVE_EVERY == 0) saveAll();
    }

    void saveAll() {
        for (Map.Entry<Key, Memory> e : memories.entrySet()) {
            long[] keys;
            MapImage[] imgs;
            Memory m = e.getValue();
            synchronized (m) {
                if (!m.dirty) continue;
                keys = m.tiles.keySet().toLongArray();
                imgs = new MapImage[keys.length];
                for (int i = 0; i < keys.length; i++) imgs[i] = m.tiles.get(keys[i]);
                m.dirty = false;
            }
            try {
                save(e.getKey(), keys, imgs);
            } catch (IOException ex) {
                synchronized (m) { m.dirty = true; }
                log.atWarning().withCause(ex).log("Couldn't save explored map for %s", e.getKey().player());
            }
        }
    }

    private Path file(Key k) {
        return dir.resolve(k.world().replaceAll("[^A-Za-z0-9_.-]", "_")).resolve(k.player() + ".bin");
    }

    private Memory load(Key k) {
        Memory m = new Memory();
        Path f = file(k);
        if (!Files.exists(f)) return m;
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(f)))) {
            if (in.readInt() != FORMAT) return m;   // format version (v1 used a 16-chunk radius: start fresh)
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                long c = in.readLong();
                int w = in.readInt(), h = in.readInt();
                byte bits = in.readByte();
                int[] palette = new int[in.readInt()];
                for (int p = 0; p < palette.length; p++) palette[p] = in.readInt();
                byte[] packed = new byte[in.readInt()];
                in.readFully(packed);
                m.tiles.put(c, new MapImage(w, h, palette, bits, packed));
            }
        } catch (IOException | RuntimeException ex) {
            log.atWarning().withCause(ex).log("Couldn't read explored map %s (starting fresh)", f);
        }
        return m;
    }

    private void save(Key k, long[] keys, MapImage[] imgs) throws IOException {
        Path f = file(k), tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.createDirectories(f.getParent());
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp)))) {
            out.writeInt(FORMAT);
            out.writeInt(keys.length);
            for (int i = 0; i < keys.length; i++) {
                MapImage img = imgs[i];
                int[] palette = img.palette == null ? new int[0] : img.palette;
                byte[] packed = img.packedIndices == null ? new byte[0] : img.packedIndices;
                out.writeLong(keys[i]);
                out.writeInt(img.width);
                out.writeInt(img.height);
                out.writeByte(img.bitsPerIndex);
                out.writeInt(palette.length);
                for (int p : palette) out.writeInt(p);
                out.writeInt(packed.length);
                out.write(packed);
            }
        }
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
