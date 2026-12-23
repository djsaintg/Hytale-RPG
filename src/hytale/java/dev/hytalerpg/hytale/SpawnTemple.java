package dev.hytalerpg.hytale;

import com.hypixel.hytale.builtin.worldgen.chunk.ChunkGenerator;
import com.hypixel.hytale.builtin.worldgen.container.UniquePrefabContainer;
import com.hypixel.hytale.server.core.universe.world.World;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import org.joml.Vector3d;

/**
 * The world's spawn structure (the "spawn temple", vanilla prefab Spawn.Room.*, see docs/worldgen-research.md), read
 * straight from the world generator: its footprint (including child prefabs) and the spawn point. Fairford is
 * founded just outside it (route C, djsaintg 2026-12-17). Null when the world isn't made by the standard generator.
 */
record SpawnTemple(int lowX, int lowZ, int highX, int highZ, int y, double spawnX, double spawnZ, double dirX, double dirZ,
                   int posX, int posZ, double spawnY) {

    /** Reads the spawn entry from the generator (any thread; the generator caches its unique prefabs). */
    @Nullable
    static SpawnTemple find(World world) {
        try {
            if (!(world.getChunkStore().getGenerator() instanceof ChunkGenerator gen)) return null;
            int seed = (int) world.getWorldConfig().getSeed();
            UniquePrefabContainer.UniquePrefabEntry[] entries = gen.getUniquePrefabs(seed);
            if (entries == null) return null;
            for (UniquePrefabContainer.UniquePrefabEntry e : entries) {
                if (!e.isSpawnLocation()) continue;
                var pos = e.getPosition();
                Vector3d spawn = new Vector3d(e.getSpawnOffset());
                e.getRotation().rotate(spawn);
                double sx = spawn.x + pos.x + 0.5, sz = spawn.z + pos.z + 0.5;
                // the door: the room prefab's -Z side, turned with the entry (docs/worldgen-research.md); the player
                // spawns inside facing it. (Guessing it from the spawn point pointed the town out of the back wall.)
                Vector3d door = new Vector3d(0, 0, -1);
                e.getRotation().rotate(door);
                double len = Math.hypot(door.x, door.z);
                return new SpawnTemple(e.getLowBoundX(), e.getLowBoundZ(), e.getHighBoundX(), e.getHighBoundZ(), pos.y,
                    sx, sz, door.x / len, door.z / len, pos.x, pos.z, spawn.y + pos.y);
            }
        } catch (RuntimeException | LinkageError ex) {
            RpgPlugin.get().getLogger().atWarning().withCause(ex).log("Could not read the spawn structure from the world generator");
        }
        return null;
    }

    /**
     * The Forgotten Temple Gateway (2026-12-20, the tutorial boss): vanilla unique prefab in zone Zone1_Temple,
     * 250-400 blocks from spawn ({@code Monuments.Unique.Temple.Portal.*}, docs/worldgen-research.md). Returns its
     * footprint centre {x, y, z}, or null. Logs every unique prefab's name once so a wrong match can be spotted.
     */
    private static volatile boolean loggedPrefabs;

    @Nullable
    static int[] findGateway(World world) {
        try {
            if (!(world.getChunkStore().getGenerator() instanceof ChunkGenerator gen)) return null;
            UniquePrefabContainer.UniquePrefabEntry[] entries = gen.getUniquePrefabs((int) world.getWorldConfig().getSeed());
            if (entries == null) return null;
            int[] best = null;
            for (UniquePrefabContainer.UniquePrefabEntry e : entries) {
                String name = String.valueOf(e.getName());
                if (!loggedPrefabs) RpgPlugin.get().getLogger().atInfo().log("Unique prefab: %s at %s", name, e.getPosition());
                if (e.isSpawnLocation() || !name.toLowerCase().contains("temple")) continue;
                best = new int[] {(e.getLowBoundX() + e.getHighBoundX()) / 2, e.getPosition().y, (e.getLowBoundZ() + e.getHighBoundZ()) / 2};
            }
            loggedPrefabs = true;
            return best;
        } catch (RuntimeException | LinkageError ex) {
            RpgPlugin.get().getLogger().atWarning().withCause(ex).log("Could not find the Forgotten Temple Gateway");
            return null;
        }
    }

    /** Does the box (world x1..x2, z1..z2) come within {@code gap} blocks of the temple's footprint? */
    boolean overlaps(int x1, int z1, int x2, int z2, int gap) {
        return x2 >= lowX - gap && x1 <= highX + gap && z2 >= lowZ - gap && z1 <= highZ + gap;
    }

    /** Town centres to try: out from the door first, then turning round the temple, 70..200 blocks away. */
    List<int[]> candidates(int y) {
        List<int[]> out = new ArrayList<>();
        int[] turns = {0, 45, -45, 90, -90, 135, -135, 180};
        for (int d = 70; d <= 200; d += 26) {
            for (int t : turns) {
                double a = Math.toRadians(t);
                double ux = dirX * Math.cos(a) - dirZ * Math.sin(a), uz = dirX * Math.sin(a) + dirZ * Math.cos(a);
                out.add(new int[] {(int) Math.round(posX + ux * d), y, (int) Math.round(posZ + uz * d)});
            }
        }
        // within each ring, sites with the temple to the town's west (the caravan stop's side) first: shortest walk
        // to Wexley
        java.util.List<int[]> sorted = new ArrayList<>();
        for (int i = 0; i < out.size(); i += 8) {
            java.util.List<int[]> ring = new ArrayList<>(out.subList(i, Math.min(out.size(), i + 8)));
            ring.sort(java.util.Comparator.comparingInt((int[] c) -> c[0] - 45 > posX ? 0 : 1));
            sorted.addAll(ring);
        }
        return sorted;
    }

    /** Where a path out of the temple starts: just outside the doors (the room's origin is at its door side). */
    int[] doorstep() {
        return new int[] {(int) Math.round(posX + dirX * 4), (int) Math.round(posZ + dirZ * 4)};
    }

    /** The temple's floor (the block the player spawns standing on): the doorway's real ground height. */
    int floorY() {
        return (int) Math.floor(spawnY) - 1;
    }

    /**
     * Near the doors the ground finder (which looks down from the sky) stops on the temple's porch roof
     * (djsaintg 2026-12-18: the bridge started 9 blocks above the door, "banks 124/114" with the floor at 115). Within
     * {@value #PORCH} blocks of the doorstep, anything more than 2 above the floor is roof: use the floor instead.
     */
    int porchGround(int x, int z, int measured) {
        int[] d = doorstep();
        if (measured == Integer.MIN_VALUE || Math.hypot(x - d[0], z - d[1]) > PORCH) return measured;
        return measured > floorY() + 2 ? floorY() : measured;
    }

    static final int PORCH = 8;

    /** Behind the doors (inside the room or round its back): the path never goes there. */
    boolean behindDoor(int x, int z) {
        return (x - posX) * dirX + (z - posZ) * dirZ < 2 && overlaps(x, z, x, z, 0);
    }

    /** The generator's untouched terrain height at x, z (no trees, no player edits). */
    static int groundAt(World world, int x, int z) {
        if (!(world.getChunkStore().getGenerator() instanceof ChunkGenerator gen)) return Integer.MIN_VALUE;
        return gen.getHeight((int) world.getWorldConfig().getSeed(), x, z);
    }
}
