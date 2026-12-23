package dev.hytalerpg.hytale;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.nameplate.Nameplate;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.modules.entitystats.modifier.Modifier;
import com.hypixel.hytale.server.core.modules.entitystats.modifier.StaticModifier;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import dev.hytalerpg.core.Content;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.universe.world.storage.GetChunkFlags;
import java.util.Set;
import org.joml.Vector3d;

/**
 * Spawns townsfolk and quest mob groups, and remembers which entity is which (entity UUID -> NPC id
 * or mob tag). The registry is saved so it survives restarts (NPC entities are saved with the world).
 */
public final class Spawner {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** Documented vanilla hostile role, used when a content role doesn't exist. */
    static final String FALLBACK_MOB = "Goblin_Scrapper";

    /** entity UUID -> npc id */
    private final Map<UUID, String> npcs = new ConcurrentHashMap<>();
    /** entity UUID -> "groupId|tag|level" */
    private final Map<UUID, String> mobs = new ConcurrentHashMap<>();
    private final Path file;
    private final HytaleLogger log;
    private final Random random = new Random();
    /** Groups waiting for their chunk to load (so the once-a-second tick doesn't spawn them twice). */
    private final Set<String> pending = ConcurrentHashMap.newKeySet();

    /** Entities can only be added to loaded chunks: load (and keep ticking) the chunk at x/z, then run on the world thread. */
    private static void whenLoaded(World world, double x, double z, Runnable then) {
        long key = ChunkUtil.indexChunkFromBlock((int) Math.floor(x), (int) Math.floor(z));
        world.getChunkStore().getChunkReferenceAsync(key, GetChunkFlags.SET_TICKING)
            .whenComplete((ref, err) -> world.execute(then));
    }

    record Saved(Map<UUID, String> npcs, Map<UUID, String> mobs) {}

    public Spawner(Path dataDir, HytaleLogger log) {
        this.file = dataDir.resolve("entities.json");
        this.log = log;
        if (Files.exists(file)) {
            try {
                Saved s = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), new TypeToken<Saved>() {}.getType());
                if (s != null && s.npcs() != null) npcs.putAll(s.npcs());
                if (s != null && s.mobs() != null) mobs.putAll(s.mobs());
            } catch (IOException | RuntimeException e) {
                log.atWarning().withCause(e).log("Could not read entities.json");
            }
        }
    }

    public void save() {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(new Saved(npcs, mobs)), StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.atWarning().withCause(e).log("Could not save entities.json");
        }
    }

    /** Last nameplate text per NPC, so we only touch entities when the marker changes. */
    private final Map<String, String> shownPlates = new ConcurrentHashMap<>();
    /** Marker each townsperson shows right now ('!' / '?'), for the gold nameplate colour. */
    private final Map<String, Character> currentMarkers = new ConcurrentHashMap<>();
    /** Floating quest markers + the title line under names (set by the plugin; null in tests). */
    private volatile Overheads overheads;

    void setOverheads(Overheads o) {
        this.overheads = o;
    }

    /**
     * Quest markers ("!" quest to pick up, "?" something to hand in / talk about) and the title line under each
     * townsperson's name, for this player. With ZiggfreedCommon the markers float above the nameplate as big
     * pictures (djsaintg 2026-12-20); without it they go in front of the name as before. World thread.
     */
    public void updateMarkers(World world, Content content, Map<String, Character> markers, UUID player) {
        Store<EntityStore> store = world.getEntityStore().getStore();
        Overheads o = overheads;
        boolean floating = o != null && o.markersAvailable();
        for (var e : npcs.entrySet()) {
            String npcId = e.getValue();
            Content.Npc n = content.npcs.get(npcId);
            if (n == null) continue;
            Character m = markers.get(npcId);
            if (m == null) currentMarkers.remove(npcId); else currentMarkers.put(npcId, m);
            Ref<EntityStore> ref = store.getExternalData().getRefFromUUID(e.getKey());
            if (ref == null || !ref.isValid()) continue;
            String base = plate(n);
            String text = m == null || floating ? base : "[ " + m + " ]  " + base;
            if (!text.equals(shownPlates.get(npcId))) {
                name(store, ref, text);
                shownPlates.put(npcId, text);
            }
            if (o != null) {
                if (floating) o.marker(store, ref, npcId, player, m);
                o.title(store, ref, npcId, n.title);
            }
        }
    }

    /** For the self-test: how many of our NPCs / mobs are alive in the world right now. */
    public String describe(World world) {
        Store<EntityStore> store = world.getEntityStore().getStore();
        int npcAlive = 0, mobAlive = 0;
        for (UUID id : npcs.keySet()) {
            Ref<EntityStore> r = store.getExternalData().getRefFromUUID(id);
            if (r != null && r.isValid()) npcAlive++;
        }
        for (UUID id : mobs.keySet()) {
            Ref<EntityStore> r = store.getExternalData().getRefFromUUID(id);
            if (r != null && r.isValid()) mobAlive++;
        }
        return "townsfolk " + npcAlive + "/" + npcs.size() + " alive, quest mobs " + mobAlive + "/" + mobs.size() + " alive: " + mobs.values();
    }

    public String npcIdOf(UUID entity) {
        return npcs.get(entity);
    }

    /** Quest tag of a mob, or null if it isn't one of ours. Forgets it (it died). */
    public String[] takeMob(UUID entity) {
        String v = mobs.remove(entity);
        if (v == null) return null;
        save();
        return v.split("\\|", -1);
    }

    /** One of our townsfolk. */
    public boolean isTownsfolk(UUID id) {
        return npcs.containsKey(id);
    }

    /** One of our quest mobs. */
    public boolean isQuestMob(UUID id) {
        return mobs.containsKey(id);
    }

    /** A townsperson currently showing a quest marker ("[ ! ]" / "[ ? ]") on their nameplate. */
    public boolean hasMarker(UUID id) {
        String npc = npcs.get(id);
        return npc != null && currentMarkers.containsKey(npc);
    }

    /** Townsperson entity -> npc id (a copy). */
    public Map<UUID, String> townsfolk() {
        return new java.util.HashMap<>(npcs);
    }

    /** Quest mob entity -> its group id (for the leash). */
    public Map<UUID, String> questMobGroups() {
        Map<UUID, String> out = new java.util.HashMap<>();
        for (var e : mobs.entrySet()) out.put(e.getKey(), e.getValue().split("\\|", -1)[0]);
        return out;
    }

    /** Townsfolk and quest mobs we spawned (the town guard leaves them alone). */
    public boolean isOurs(UUID id) {
        return npcs.containsKey(id) || mobs.containsKey(id);
    }

    /** How many of this group are registered as alive (dead ones are dropped by the kill system). */
    public int aliveCount(String groupId) {
        int n = 0;
        for (String v : mobs.values()) if (v.startsWith(groupId + "|")) n++;
        return n;
    }

    /** Spawns {@code missing} more of a camp group (ambient refill), even though some are still alive. */
    public void topUp(World world, Content content, String groupId, Content.MobGroup g, int missing) {
        if (missing <= 0 || !pending.add(groupId)) return;
        Content.Place p = content.places.get(g.place);
        if (p == null) {
            pending.remove(groupId);
            return;
        }
        Content.MobGroup part = g.withCount(missing);
        whenLoaded(world, p.x, p.z, () -> {
            try {
                spawnGroupNow(world, groupId, part, p);
            } finally {
                pending.remove(groupId);
            }
        });
    }

    public boolean groupAlive(String groupId) {
        if (pending.contains(groupId)) return true;
        for (String v : mobs.values()) {
            if (v.startsWith(groupId + "|")) return true;
        }
        return false;
    }

    /** Despawns old townsfolk we know about and spawns them fresh at their places. World thread. */
    public void respawnTownsfolk(World world, Content content) {
        world.execute(() -> {
            Store<EntityStore> store = world.getEntityStore().getStore();
            removeAll(store, npcs);
            shownPlates.clear();
            Overheads o = overheads;
            if (o != null) o.clearTags();
            for (var e : content.npcs.entrySet()) {
                Content.Npc n = e.getValue();
                Content.Place p = content.places.get(n.place);
                if (p == null || !here(n, p)) continue;
                String role0 = n.model == null || n.model.isEmpty() ? "Rpg_Townsfolk" : n.model;
                if (!Validation.roleExists(role0)) {
                    log.atWarning().log("NPC role %s not loaded; using Rpg_Townsfolk_Fallback (see /rpg check)", role0);
                    role0 = "Rpg_Townsfolk_Fallback";
                }
                String role = role0;
                String npcId = e.getKey();
                whenLoaded(world, p.x, p.z, () -> {
                    Ref<EntityStore> ref = spawn(store, role, p.x + 0.5, p.y, p.z + 0.5, p.yaw);
                    if (ref == null) {
                        log.atWarning().log("Could not spawn NPC %s (role %s)", npcId, role);
                        return;
                    }
                    name(store, ref, plate(n));
                    UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
                    if (id != null) npcs.put(id.getUuid(), npcId);
                    save();
                });
            }
            save();
        });
    }

    /** In the world now: present after the world events so far, and its town exists (the capital is built later). */
    private static boolean here(Content.Npc n, Content.Place p) {
        if (!n.present(events())) return false;
        return !"capital".equals(p.town) || events().contains(RpgPlugin.CAPITAL_BUILT);
    }

    /** World events so far (who is in the world depends on them, see {@link Content.Npc#present}). */
    private static java.util.Set<String> events() {
        RpgPlugin pl = RpgPlugin.get();
        return pl == null || pl.anchor() == null ? java.util.Set.of() : pl.anchor().events;
    }

    /**
     * Removes townsfolk whose NPC was deleted from the content (2026-12-23: the test Travel Master). One in a chunk
     * that isn't loaded stays on the list and goes the next time it's loaded (a player walks near), so it can't be
     * left behind as a stray. World thread; cheap (a map lookup per tracked NPC). Returns how many went.
     */
    public int removeDeleted(World world, Content content) {
        Store<EntityStore> store = world.getEntityStore().getStore();
        int n = 0;
        boolean changed = false;
        for (var it = npcs.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (content.npcs.containsKey(e.getValue())) continue;
            Ref<EntityStore> ref = store.getExternalData().getRefFromUUID(e.getKey());
            if (ref == null || !ref.isValid()) continue;         // not loaded: try again later
            store.removeEntity(ref, com.hypixel.hytale.component.RemoveReason.REMOVE);
            shownPlates.remove(e.getValue());
            if (overheads != null) overheads.forget(e.getValue());
            it.remove();
            changed = true;
            n++;
        }
        if (changed) save();
        return n;
    }

    /**
     * Removes the townsfolk who are no longer in the world (e.g. the caravan merchants after "caravans_depart"),
     * plus any stranded, unregistered copy standing at their places. World thread. Returns how many went.
     */
    public int removeAbsent(World world, Content content) {
        Store<EntityStore> store = world.getEntityStore().getStore();
        int n = 0;
        for (var it = npcs.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Content.Npc npc = content.npcs.get(e.getValue());
            if (npc != null && npc.present(events())) continue;
            Ref<EntityStore> ref = store.getExternalData().getRefFromUUID(e.getKey());
            if (ref != null && ref.isValid()) {
                store.removeEntity(ref, com.hypixel.hytale.component.RemoveReason.REMOVE);
                n++;
            }
            shownPlates.remove(e.getValue());
            if (overheads != null) overheads.forget(e.getValue());   // its marker + title tag go too
            it.remove();
        }
        // copies saved in chunks we didn't know about (see ensureNearby): adopt, then remove them
        for (var e : content.npcs.entrySet()) {
            if (e.getValue().present(events())) continue;
            Content.Place p = content.places.get(e.getValue().place);
            if (p != null && adopt(store, e.getKey(), e.getValue(), p)) {
                for (var it = npcs.entrySet().iterator(); it.hasNext(); ) {
                    var u = it.next();
                    if (!u.getValue().equals(e.getKey())) continue;
                    Ref<EntityStore> ref = store.getExternalData().getRefFromUUID(u.getKey());
                    if (ref != null && ref.isValid()) {
                        store.removeEntity(ref, com.hypixel.hytale.component.RemoveReason.REMOVE);
                        n++;
                    }
                    it.remove();
                }
            }
        }
        save();
        return n;
    }

    /** Removes every registered townsperson whose place belongs to {@code town} (they respawn at the new places). */
    public int removeTown(World world, Content content, String town) {
        Store<EntityStore> store = world.getEntityStore().getStore();
        int n = 0;
        for (var it = npcs.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Content.Npc npc = content.npcs.get(e.getValue());
            Content.Place p = npc == null ? null : content.places.get(npc.place);
            if (p == null || !town.equals(p.town)) continue;
            Ref<EntityStore> ref = store.getExternalData().getRefFromUUID(e.getKey());
            if (ref != null && ref.isValid()) {
                store.removeEntity(ref, com.hypixel.hytale.component.RemoveReason.REMOVE);
                n++;
            }
            shownPlates.remove(e.getValue());
            if (overheads != null) overheads.forget(e.getValue());   // its marker + title tag go too
            it.remove();
        }
        save();
        return n;
    }

    /** Spawns a quest mob group around its place. World thread. */
    public void spawnGroup(World world, Content content, String groupId, Content.MobGroup g) {
        if (groupAlive(groupId) || !pending.add(groupId)) return;
        Content.Place p = content.places.get(g.place);
        if (p == null) {
            pending.remove(groupId);
            return;
        }
        whenLoaded(world, p.x, p.z, () -> {
            try {
                spawnGroupNow(world, groupId, g, p);
            } finally {
                pending.remove(groupId);
            }
        });
    }

    private void spawnGroupNow(World world, String groupId, Content.MobGroup g, Content.Place p) {
        Store<EntityStore> store = world.getEntityStore().getStore();
        String role = g.role;
        if (!Validation.roleExists(role)) {
            log.atWarning().log("Mob role %s not found; spawning %s as %s instead (see /rpg check)", role, groupId, FALLBACK_MOB);
            role = FALLBACK_MOB;
        }
        for (int i = 0; i < g.count; i++) {
            double ox = g.count == 1 ? 0 : (random.nextDouble() * 2 - 1) * g.spread;
            double oz = g.count == 1 ? 0 : (random.nextDouble() * 2 - 1) * g.spread;
            if (i < g.points.size()) {   // fixed spots, e.g. dummies at set distances down the archery range
                ox = g.points.get(i)[0];
                oz = g.points.get(i)[1];
            }
            Ref<EntityStore> ref = spawn(store, role, p.x + 0.5 + ox, p.y + 1, p.z + 0.5 + oz, random.nextFloat() * 360f);
            if (ref == null) {
                log.atWarning().log("Could not spawn %s (role %s)", groupId, role);
                return;
            }
            name(store, ref, g.name + (g.level > 0 ? "  [Lv " + g.level + "]" : ""));
            EndlessLeveling el = RpgPlugin.get().endlessLeveling();
            if (el != null && el.active() && g.level > 0) el.pinMobLevel(ref, g.level);
            if (g.health > 0) {
                EntityStatMap stats = store.getComponent(ref, EntityStatMap.getComponentType());
                if (stats != null) {
                    int hp = DefaultEntityStatTypes.getHealth();
                    float base = stats.get(hp) == null ? 0f : stats.get(hp).getMax();
                    stats.putModifier(hp, "hytalerpg_group", new StaticModifier(Modifier.ModifierTarget.MAX,
                        StaticModifier.CalculationType.ADDITIVE, (float) Math.max(0, g.health - base)));
                    stats.maximizeStatValue(hp);
                }
            }
            UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
            if (id != null) mobs.put(id.getUuid(), groupId + "|" + g.tag + "|" + g.level);
        }
        save();
    }

    private Ref<EntityStore> spawn(Store<EntityStore> store, String role, double x, double y, double z, float yaw) {
        try {
            var result = NPCPlugin.get().spawnNPC(store, role, null, new Vector3d(x, y, z), new Rotation3f(0f, (float) Math.toRadians(yaw), 0f));
            return result == null ? null : result.first();
        } catch (RuntimeException e) {
            log.atWarning().withCause(e).log("spawnNPC failed for role %s", role);
            return null;
        }
    }

    private static void name(Store<EntityStore> store, Ref<EntityStore> ref, String text) {
        store.putComponent(ref, Nameplate.getComponentType(), new Nameplate(text));
        // Endless Leveling builds mob nameplates from the display name: without this our quest mobs (General Gorrak)
        // would show their role's generic name
        store.putComponent(ref, com.hypixel.hytale.server.core.modules.entity.component.DisplayNameComponent.getComponentType(),
            new com.hypixel.hytale.server.core.modules.entity.component.DisplayNameComponent(com.hypixel.hytale.server.core.Message.raw(text)));
    }

    private void removeAll(Store<EntityStore> store, Map<UUID, String> map) {
        for (UUID id : map.keySet()) {
            Ref<EntityStore> ref = store.getExternalData().getRefFromUUID(id);
            if (ref != null && ref.isValid()) {
                store.removeEntity(ref, com.hypixel.hytale.component.RemoveReason.REMOVE);
            }
        }
        map.clear();
    }

    /** npc id -> how many ticks in a row it was missing near a player (spawn only after a few, chunks load late). */
    private final Map<String, Integer> missing = new ConcurrentHashMap<>();
    /** How close a player must be before a missing townsperson is spawned (well inside view distance). */
    private static final double NEAR = 48;
    /** How far from its place a stranded copy of a townsperson can stand and still be adopted. */
    private static final double ADOPT_RADIUS = 10;

    /** Is this townsperson alive in the live entity store (under a UUID we know)? */
    /** The role an NPC should have (its model), or the fallback if that role isn't loaded. */
    private static String roleOf(Content.Npc n) {
        String role = n.model == null || n.model.isEmpty() ? "Rpg_Townsfolk" : n.model;
        return Validation.roleExists(role) ? role : "Rpg_Townsfolk_Fallback";
    }

    /**
     * The content gave this townsperson a different look (e.g. 2026-12-20: plain shirtless Klops -> dressed Klops):
     * removes the old entity so it respawns with the new role. True if one was removed.
     */
    private boolean replaceIfWrongRole(Store<EntityStore> store, String npcId, Content.Npc n) {
        String want = roleOf(n);
        if ("Rpg_Townsfolk_Fallback".equals(want)) return false;   // don't churn when the role is missing
        boolean removed = false;
        for (var e : new java.util.ArrayList<>(npcs.entrySet())) {
            if (!e.getValue().equals(npcId)) continue;
            Ref<EntityStore> r = store.getExternalData().getRefFromUUID(e.getKey());
            if (r == null || !r.isValid()) continue;
            var npc = store.getComponent(r, com.hypixel.hytale.server.npc.components.NPCComponent.getComponentType());
            if (npc == null || want.equals(npc.getRoleName())) continue;
            store.removeEntity(r, com.hypixel.hytale.component.RemoveReason.REMOVE);
            npcs.remove(e.getKey());
            shownPlates.remove(npcId);
            Overheads o = overheads;
            if (o != null) o.forget(npcId);
            log.atInfo().log("Townsperson %s: role %s -> %s, respawning", npcId, npc.getRoleName(), want);
            removed = true;
        }
        return removed;
    }

    private boolean alive(Store<EntityStore> store, String npcId) {
        for (var e : npcs.entrySet()) {
            if (!e.getValue().equals(npcId)) continue;
            Ref<EntityStore> r = store.getExternalData().getRefFromUUID(e.getKey());
            if (r != null && r.isValid()) return true;
        }
        return false;
    }

    /**
     * Once a second, per world, on the world thread: every townsperson that should exist near a player but
     * doesn't is fixed. Entities spawned while no player is near (the watchtower is ~150 blocks out) go
     * straight to chunk storage and come back without us knowing their UUID ("Unable to handle non-spawned
     * entity"), so first a stranded copy at the place is adopted; only if there's none, a fresh one is spawned.
     */
    public void ensureNearby(World world, Content content, java.util.List<Vector3d> players) {
        Store<EntityStore> store = world.getEntityStore().getStore();
        boolean changed = false;
        for (var e : content.npcs.entrySet()) {
            String npcId = e.getKey();
            Content.Place p = content.places.get(e.getValue().place);
            if (p == null || !here(e.getValue(), p)) continue;
            boolean near = false;
            for (Vector3d v : players) {
                if (Math.hypot(v.x() - p.x, v.z() - p.z) <= NEAR) {
                    near = true;
                    break;
                }
            }
            if (near && replaceIfWrongRole(store, npcId, e.getValue())) changed = true;   // falls through: respawns below
            if (!near || alive(store, npcId)) {
                missing.remove(npcId);
                continue;
            }
            if (adopt(store, npcId, e.getValue(), p)) {
                missing.remove(npcId);
                changed = true;
                continue;
            }
            // give the place's chunk a few seconds to load its saved entities before spawning a new one
            if (missing.merge(npcId, 1, Integer::sum) < 4) continue;
            missing.remove(npcId);
            String role = e.getValue().model == null || e.getValue().model.isEmpty() ? "Rpg_Townsfolk" : e.getValue().model;
            if (!Validation.roleExists(role)) role = "Rpg_Townsfolk_Fallback";
            Ref<EntityStore> ref = spawn(store, role, p.x + 0.5, p.y, p.z + 0.5, p.yaw);
            UUIDComponent id = ref == null || !ref.isValid() ? null : store.getComponent(ref, UUIDComponent.getComponentType());
            if (id == null) {
                log.atWarning().log("Could not spawn NPC %s near a player (role %s)", npcId, role);
                continue;
            }
            name(store, ref, plate(e.getValue()));
            npcs.put(id.getUuid(), npcId);
            shownPlates.remove(npcId);
            log.atInfo().log("Townsperson %s spawned (wasn't in the world yet)", npcId);
            changed = true;
        }
        if (changed) save();
    }

    /**
     * Takes over an unregistered townsperson standing at this NPC's place (same role or same name):
     * registers its UUID, removes any further stranded copies. True if one was adopted.
     */
    private boolean adopt(Store<EntityStore> store, String npcId, Content.Npc n, Content.Place p) {
        String role = n.model == null || n.model.isEmpty() ? "Rpg_Townsfolk" : n.model;
        Ref<EntityStore> keep = null;
        java.util.List<Ref<EntityStore>> extra = new java.util.ArrayList<>();
        for (Ref<EntityStore> ref : new java.util.ArrayList<>(com.hypixel.hytale.server.core.util.TargetUtil
                .getAllEntitiesInSphere(new Vector3d(p.x + 0.5, p.y, p.z + 0.5), ADOPT_RADIUS, store))) {
            if (!ref.isValid()) continue;
            var npc = store.getComponent(ref, com.hypixel.hytale.server.npc.components.NPCComponent.getComponentType());
            UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
            if (npc == null || id == null || isOurs(id.getUuid())) continue;
            Nameplate plate = store.getComponent(ref, Nameplate.getComponentType());
            String text = plate == null ? "" : String.valueOf(plate.getText());
            boolean sameName = text.contains(n.name);
            boolean sameRole = role.equals(npc.getRoleName()) || "Rpg_Townsfolk_Fallback".equals(npc.getRoleName());
            if (!sameName && !(sameRole && text.isEmpty())) continue;
            if (!role.equals(npc.getRoleName()) && Validation.roleExists(role)) {   // old look: replace it
                extra.add(ref);
                continue;
            }
            if (keep == null) keep = ref;
            else extra.add(ref);
        }
        if (keep == null) return false;
        UUIDComponent id = store.getComponent(keep, UUIDComponent.getComponentType());
        npcs.put(id.getUuid(), npcId);
        name(store, keep, plate(n));
        shownPlates.remove(npcId);
        for (Ref<EntityStore> r : extra) store.removeEntity(r, com.hypixel.hytale.component.RemoveReason.REMOVE);
        log.atInfo().log("Townsperson %s found in the world and re-linked%s", npcId,
            extra.isEmpty() ? "" : " (" + extra.size() + " duplicate(s) removed)");
        return true;
    }

    /** F on a townsperson we don't know (stranded copy): adopt it if it stands at an NPC's place. */
    public String adoptOnTalk(Store<EntityStore> store, Ref<EntityStore> ref, Content content) {
        var t = store.getComponent(ref, com.hypixel.hytale.server.core.modules.entity.component.TransformComponent.getComponentType());
        if (t == null) return null;
        Vector3d at = t.getPosition();
        String best = null;
        double bestD = ADOPT_RADIUS;
        for (var e : content.npcs.entrySet()) {
            Content.Place p = content.places.get(e.getValue().place);
            if (p == null || !here(e.getValue(), p) || alive(store, e.getKey())) continue;
            double d = Math.hypot(at.x() - (p.x + 0.5), at.z() - (p.z + 0.5));
            if (d <= bestD) {
                bestD = d;
                best = e.getKey();
            }
        }
        if (best == null) return null;
        UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
        if (id == null) return null;
        npcs.put(id.getUuid(), best);
        name(store, ref, plate(content.npcs.get(best)));
        shownPlates.remove(best);
        save();
        log.atInfo().log("Townsperson %s re-linked when talked to", best);
        return best;
    }

    /** The nameplate: just the name. The title/shop shows on its own line underneath ({@link Overheads#title}). */
    static String plate(Content.Npc n) {
        return n.name;
    }
}
