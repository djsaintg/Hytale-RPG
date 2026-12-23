package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.component.HiddenFromAdventurePlayers;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.PersistentModel;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.SectionReader;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.util.TargetUtil;
import com.hypixel.hytale.server.npc.entities.NPCEntity;
import com.hypixel.hytale.server.spawning.SpawningPlugin;
import com.hypixel.hytale.server.spawning.suppression.component.SpawnSuppressionComponent;
import com.hypixel.hytale.server.core.asset.type.attitude.Attitude;
import com.hypixel.hytale.server.npc.role.support.WorldSupport;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.GameEngine;
import org.joml.Vector3d;

/**
 * Keeps safe zones (Fairford) free of wild creatures, two ways:
 * <ul>
 *   <li>a spawn suppressor at the town centre (the game's own mechanism, as vanilla camps use: our
 *       {@code Rpg_Town_Safe} asset), so nothing spawns inside;</li>
 *   <li>a sweep every couple of seconds that walks any wild NPC that wandered in back out past the edge.</li>
 * </ul>
 * Our own townsfolk and quest mobs are left alone.
 */
final class TownGuard {
    static final String SUPPRESSION = "Rpg_Town_Safe";
    /** How far from the town centre the sweep looks (the safe zone itself decides who gets moved). */
    private static final double RADIUS = 80;
    /**
     * Hostile creatures are also kept out of this ring around a safe zone (djsaintg 2026-12-20: a Skeleton Archer in a
     * tent just past Fairford's edge, by the lamp posts). Everything moved is dropped this far past the edge too, so
     * it doesn't wander straight back in (the old 6 blocks meant ~20 walk-outs a minute).
     */
    static final double BUFFER = 24;

    private TownGuard() {}

    static final String OUTPOST = "Rpg_Outpost_Safe";
    /** Along the travel roads (radius 24), placed every 40 blocks. */
    static final String ROAD = "Rpg_Road_Safe";

    /** Adds the invisible spawn suppressor at the town centre (on the world thread). */
    static void placeSuppressor(World world, int x, int y, int z) {
        placeSuppressor(world, x, y, z, SUPPRESSION);
    }

    /** An invisible spawn suppressor using the given suppression asset (on the world thread). */
    static void placeSuppressor(World world, int x, int y, int z, String suppression) {
        Store<EntityStore> store = world.getEntityStore().getStore();
        var model = SpawningPlugin.get().getSpawnMarkerModel();
        var holder = EntityStore.REGISTRY.newHolder();
        holder.addComponent(SpawnSuppressionComponent.getComponentType(), new SpawnSuppressionComponent(suppression));
        holder.addComponent(TransformComponent.getComponentType(), new TransformComponent(new Vector3d(x + 0.5, y + 1, z + 0.5), new Rotation3f(0f, 0f, 0f)));
        holder.ensureComponent(UUIDComponent.getComponentType());
        holder.ensureComponent(HiddenFromAdventurePlayers.getComponentType());
        holder.addComponent(ModelComponent.getComponentType(), new ModelComponent(model));
        holder.addComponent(PersistentModel.getComponentType(), new PersistentModel(model.toReference()));
        store.addEntity(holder, AddReason.SPAWN);
    }

    /** Walks wild NPCs out of every safe zone (on the world thread). Returns how many were moved. */
    static int sweep(World world, GameEngine engine, Spawner spawner, Anchor anchor) {
        int moved = 0;
        for (Content.Zone zone : engine.content().zones) {
            if (!zone.safe) continue;
            for (int[] a : zone.areas) {
                double cx = (a[0] + a[2]) / 2.0, cz = (a[1] + a[3]) / 2.0;
                double r = Math.hypot(a[2] - a[0], a[3] - a[1]) / 2 + 8;
                // roads carry their own height (5th value); the capital sits at its own height
                double oy = a.length > 4 ? a[4] : "capital".equals(zone.town) ? anchor.capitalY : anchor.y;
                moved += sweepAround(world, engine, spawner, cx, oy, cz, r + BUFFER);
            }
        }
        return moved;
    }

    private static int sweepAround(World world, GameEngine engine, Spawner spawner, double ox, double oy, double oz, double radius) {
        Store<EntityStore> store = world.getEntityStore().getStore();
        int moved = 0;
        for (Ref<EntityStore> ref : new java.util.ArrayList<>(TargetUtil.getAllEntitiesInSphere(new Vector3d(ox, oy, oz), Math.max(radius, RADIUS / 4), store))) {
            if (!ref.isValid() || store.getComponent(ref, NPCEntity.getComponentType()) == null) continue;
            UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
            if (id == null || spawner.isOurs(id.getUuid())) continue;
            TransformComponent t = store.getComponent(ref, TransformComponent.getComponentType());
            if (t == null) continue;
            Vector3d p = t.getPosition();
            boolean inside = safe(engine, p.x(), p.z());
            if (!inside && !(hostile(ref, store) && nearSafe(engine, p.x(), p.z()))) continue;
            // straight out from the zone's centre until past the safe area, plus a few blocks
            double dx = p.x() - ox, dz = p.z() - oz, len = Math.hypot(dx, dz);
            if (len < 1e-3) {
                dx = 1;
                dz = 0;
                len = 1;
            }
            dx /= len;
            dz /= len;
            double r = len;
            while (r < len + 200 && safe(engine, ox + dx * r, oz + dz * r)) r += 2;
            r += BUFFER + 6;
            int nx = (int) Math.floor(ox + dx * r), nz = (int) Math.floor(oz + dz * r);
            int ny = EffectRunner.standingY(new SectionReader(world.getChunkStore()), nx, (int) Math.floor(p.y()), nz);
            store.putComponent(ref, Teleport.getComponentType(),
                Teleport.createExact(new Vector3d(nx + 0.5, ny, nz + 0.5), t.getRotation()));
            moved++;
        }
        return moved;
    }

    /**
     * The reverse of a safe zone (djsaintg, 2026-12-17: the Trork raiders wandered off and killed each other): quest
     * mobs are kept near their camp. One that strays past its group's leash (group "leash", or its spread + 6) is
     * walked back to a random spot inside the spread. On the world thread; returns how many were brought back.
     */
    static int leash(World world, GameEngine engine, Spawner spawner) {
        Store<EntityStore> store = world.getEntityStore().getStore();
        java.util.Random random = new java.util.Random();
        int moved = 0;
        // townsfolk with a leash (the caravan animals in the paddock)
        for (var e : spawner.townsfolk().entrySet()) {
            Content.Npc n = engine.content().npcs.get(e.getValue());
            Content.Place home = n == null || n.leash <= 0 ? null : engine.content().places.get(n.place);
            Ref<EntityStore> ref = home == null ? null : store.getExternalData().getRefFromUUID(e.getKey());
            if (ref == null || !ref.isValid()) continue;
            TransformComponent t = store.getComponent(ref, TransformComponent.getComponentType());
            if (t == null) continue;
            Vector3d p = t.getPosition();
            if (Math.hypot(p.x() - (home.x + 0.5), p.z() - (home.z + 0.5)) <= n.leash) continue;
            store.putComponent(ref, Teleport.getComponentType(),
                Teleport.createExact(new Vector3d(home.x + 0.5, home.y, home.z + 0.5), t.getRotation()));
            moved++;
        }
        for (var e : spawner.questMobGroups().entrySet()) {
            Ref<EntityStore> ref = store.getExternalData().getRefFromUUID(e.getKey());
            if (ref == null || !ref.isValid()) continue;
            Content.MobGroup g = engine.content().mobGroups.get(e.getValue());
            Content.Place home = g == null ? null : engine.content().places.get(g.place);
            if (home == null) continue;
            TransformComponent t = store.getComponent(ref, TransformComponent.getComponentType());
            if (t == null) continue;
            Vector3d p = t.getPosition();
            double limit = g.leash > 0 ? g.leash : g.spread + 6;
            if (Math.hypot(p.x() - (home.x + 0.5), p.z() - (home.z + 0.5)) <= limit) continue;
            int nx = (int) Math.floor(home.x + (random.nextDouble() * 2 - 1) * Math.max(1, g.spread));
            int nz = (int) Math.floor(home.z + (random.nextDouble() * 2 - 1) * Math.max(1, g.spread));
            int ny = EffectRunner.standingY(new SectionReader(world.getChunkStore()), nx, (int) Math.floor(home.y), nz);
            store.putComponent(ref, Teleport.getComponentType(), Teleport.createExact(new Vector3d(nx + 0.5, ny, nz + 0.5), t.getRotation()));
            moved++;
        }
        return moved;
    }

    /** Within BUFFER blocks of a safe zone (samples a ring at half and full distance). */
    private static boolean nearSafe(GameEngine engine, double x, double z) {
        for (double d : new double[] {BUFFER / 2, BUFFER}) {
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                if (safe(engine, x + Math.cos(a) * d, z + Math.sin(a) * d)) return true;
            }
        }
        return false;
    }

    /** The creature's default attitude to players is hostile (as NameplateColors reads it). */
    private static boolean hostile(Ref<EntityStore> ref, Store<EntityStore> store) {
        try {
            return WorldSupport.get(ref, store).getDefaultPlayerAttitude() == Attitude.HOSTILE;
        } catch (RuntimeException | AssertionError e) {
            return false;
        }
    }

    private static boolean safe(GameEngine engine, double x, double z) {
        Content.Zone zone = engine.zoneAt(x, z, null);
        return zone != null && zone.safe;
    }
}
