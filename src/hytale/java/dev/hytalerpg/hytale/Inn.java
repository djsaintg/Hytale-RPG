package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.event.events.ecs.UseBlockEvent;
import com.hypixel.hytale.server.core.modules.time.WorldTimeResource;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.Effect;
import dev.hytalerpg.core.GameEngine;
import dev.hytalerpg.core.PlayerState;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nonnull;
import org.joml.Vector3i;

/**
 * The capital inn (djsaintg 2026-12-20; Fairford's inn stays free). Rooms cost 5 copper (Fairford-sized), 1 silver
 * (double) or 1 gold (the penthouse) a night. Paying gives you that tier until the next sunrise, and your respawn
 * point becomes the room's bed. Room doors only open for guests of that tier (a 10-minute grace after a stay ends,
 * so nobody is locked in at check-out time). When the stay runs out at sunrise, a pop-up offers: extend your stay,
 * upgrade (the room types you don't have), or check out; the respawn point goes back to where it was.
 * The rooms themselves (tier, door blocks, bed spot) come from the capital plan via {@link RpgPlugin#innRooms()}.
 */
final class Inn {
    private static final long GRACE_MS = 10 * 60 * 1000L;

    private final RpgPlugin plugin;
    /** door block -> its room (rebuilt every 30 s: the capital can be rebuilt). */
    private volatile Map<Vector3i, InnRoom> doors = Map.of();
    private volatile long doorsBuilt;
    /** player -> (tier, until ms) they may still open after their stay ended. */
    private final Map<UUID, Object[]> grace = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastRefusal = new ConcurrentHashMap<>();

    Inn(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    /** Game time now, as epoch seconds of the game clock (null if the world has no clock). */
    static Long gameNow(World world) {
        try {
            WorldTimeResource t = world.getEntityStore().getStore().getResource(WorldTimeResource.getResourceType());
            return t == null ? null : t.getGameDateTime().toEpochSecond(WorldTimeResource.ZONE_OFFSET);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The next sunrise after now (game clock, epoch seconds). */
    static Long nextSunrise(World world) {
        try {
            WorldTimeResource t = world.getEntityStore().getStore().getResource(WorldTimeResource.getResourceType());
            if (t == null) return null;
            LocalDateTime now = t.getGameDateTime();
            LocalDateTime sr = now.toLocalDate().atStartOfDay().plusSeconds(WorldTimeResource.SUNRISE_SECONDS);
            if (!now.isBefore(sr)) sr = sr.plusDays(1);
            return sr.toEpochSecond(WorldTimeResource.ZONE_OFFSET);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The paid-for room: pick the tier's first room, set the stay and the respawn point. World thread. */
    void rent(PlayerRef playerRef, World world, String tier) {
        PlayerState s = plugin.players().get(playerRef.getUuid());
        GameEngine e = plugin.engine();
        InnRoom room = null;
        for (InnRoom r : plugin.innRooms()) {
            if (r.tier().equals(tier)) {
                room = r;
                break;
            }
        }
        Long until = nextSunrise(world);
        if (room == null || until == null || e == null) {
            s.copper += Math.max(0, GameEngine.roomPrice(tier));   // refund: no such room (capital not rebuilt yet?)
            playerRef.sendMessage(Message.raw("Rosalind: Sorry love, that floor isn't ready yet. Here's your coin back.").color("#ff9b6a"));
            return;
        }
        if (s.rentalTier == null || s.rentalTier.isEmpty()) s.spawnBeforeRent = s.spawnPlace == null ? "" : s.spawnPlace;
        s.rentalTier = tier;
        s.lastRentalTier = tier;
        s.rentalRoom = room.id();
        s.rentalUntil = until;
        grace.remove(playerRef.getUuid());
        Content.Place bed = new Content.Place();
        bed.x = room.bedX();
        bed.y = room.bedY();
        bed.z = room.bedZ();
        plugin.run(playerRef, List.of(new Effect.SetSpawn(bed),
            new Effect.Message("Your " + label(tier) + " is yours until morning, and your respawn point is its bed. Its door will open for you.", "#6fcf73")));
    }

    /** Check-out: the stay ends now, the respawn point goes back. */
    void checkOut(PlayerRef playerRef) {
        PlayerState s = plugin.players().get(playerRef.getUuid());
        if (s.rentalTier == null || s.rentalTier.isEmpty()) {
            playerRef.sendMessage(Message.raw("You don't have a room right now.").color("#9aa3b2"));
            return;
        }
        end(playerRef, s);
        playerRef.sendMessage(Message.raw("You've checked out. Come back any time.").color("#9aa3b2"));
    }

    private void end(PlayerRef playerRef, PlayerState s) {
        grace.put(playerRef.getUuid(), new Object[] {s.rentalTier, System.currentTimeMillis() + GRACE_MS});
        s.rentalTier = "";
        s.rentalRoom = "";
        s.rentalUntil = 0;
        GameEngine e = plugin.engine();
        if (e == null) return;
        String back = s.spawnBeforeRent == null || s.spawnBeforeRent.isEmpty() ? "capital_yard_stop" : s.spawnBeforeRent;
        Content.Place p = e.content().places.get(back);
        s.spawnPlace = e.content().places.containsKey(back) ? back : s.spawnPlace;
        if (p != null) plugin.run(playerRef, List.of(new Effect.SetSpawn(p)));
    }

    /** Once a second per player in the main world: a stay that ran past sunrise ends with the morning pop-up. */
    void tick(PlayerRef playerRef, World world, PlayerState s) {
        if (s.rentalTier == null || s.rentalTier.isEmpty()) return;
        Long now = gameNow(world);
        if (now == null || now < s.rentalUntil) return;
        end(playerRef, s);
        GameEngine e = plugin.engine();
        if (e != null) plugin.run(playerRef, e.dialogue("inn_morning"));
    }

    // ---- door locks --------------------------------------------------------------------------------

    private Map<Vector3i, InnRoom> doors() {
        long now = System.currentTimeMillis();
        if (now - doorsBuilt > 30_000) {
            Map<Vector3i, InnRoom> m = new HashMap<>();
            for (InnRoom r : plugin.innRooms()) for (Vector3i d : r.doors()) m.put(new Vector3i(d), r);
            doors = m;
            doorsBuilt = now;
        }
        return doors;
    }

    /** May this player open this room's door? */
    boolean mayOpen(UUID player, InnRoom room) {
        PlayerState s = plugin.players().get(player);
        if (room.tier().equals(s.rentalTier)) return true;
        Object[] g = grace.get(player);
        return g != null && room.tier().equals(g[0]) && System.currentTimeMillis() < (long) g[1];
    }

    static String label(String tier) {
        return switch (tier) {
            case "gold" -> "penthouse";
            case "silver" -> "large room";
            default -> "room";
        };
    }

    /** Stops players opening inn room doors they haven't paid for. */
    final class DoorLock extends EntityEventSystem<EntityStore, UseBlockEvent.Pre> {
        DoorLock() {
            super(UseBlockEvent.Pre.class);
        }

        @Nonnull
        @Override
        public Query<EntityStore> getQuery() {
            return PlayerRef.getComponentType();
        }

        @Override
        public void handle(int index, @Nonnull ArchetypeChunk<EntityStore> chunk, @Nonnull Store<EntityStore> store,
                           @Nonnull CommandBuffer<EntityStore> buffer, @Nonnull UseBlockEvent.Pre event) {
            Vector3i at = event.getTargetBlock();
            if (at == null) return;
            InnRoom room = doors().get(at);
            if (room == null) return;
            PlayerRef playerRef = chunk.getComponent(index, PlayerRef.getComponentType());
            if (playerRef == null || mayOpen(playerRef.getUuid(), room)) return;
            event.setCancelled(true);
            long now = System.currentTimeMillis();
            Long last = lastRefusal.put(playerRef.getUuid(), now);
            if (last == null || now - last > 3000) {
                playerRef.sendMessage(Message.raw("Locked. This " + label(room.tier()) + " is for paying guests: see Rosalind at the counter ("
                    + GameEngine.money(GameEngine.roomPrice(room.tier())) + " a night).").color("#ff9b6a"));
            }
        }
    }

    /** For tests/admin: every room door position. */
    List<Vector3i> doorBlocks() {
        return new ArrayList<>(doors().keySet());
    }
}
