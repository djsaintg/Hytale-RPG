package dev.hytalerpg.hytale;

import com.hypixel.hytale.builtin.adventure.worldevents.WorldEventManager;
import com.hypixel.hytale.builtin.adventure.worldevents.context.LocationContext;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import org.joml.Vector3i;

/**
 * Where the Goblin Breaches are (2026-12-20, for the Chapter 1 quest's tracker). Breaches are the game's own world
 * events (Server/WorldEvent/Event/Goblin/Goblin_Breach_{First,Prelude,Perpetual}_Event); every active one is in
 * the world's {@link WorldEventManager} resource with its spot as a {@link LocationContext}. Hunt_Breach (hunts) and
 * the prelude "bootstrap" (no spot of its own) are left out.
 */
final class Breaches {
    private Breaches() {}

    /** Every active breach's location in this world. World thread. */
    static List<Vector3i> all(Store<EntityStore> store) {
        List<Vector3i> out = new ArrayList<>();
        WorldEventManager m;
        try {
            m = store.getResource(WorldEventManager.getResourceType());
        } catch (RuntimeException | LinkageError e) {
            return out;
        }
        if (m == null) return out;
        m.forEach(out, (ev, list) -> {
            String a = ev.asset;
            if (a == null || !a.startsWith("Goblin_Breach") || a.contains("Bootstrap") || ev.context == null) return;
            ev.context.forEach(LocationContext.class, list, null, (loc, l, unused) -> {
                if (loc != null && loc.location() != null) l.add(new Vector3i(loc.location()));
            });
        });
        return out;
    }

    /** The active breach nearest (x, z), or null if there's none. */
    @Nullable
    static Vector3i nearest(Store<EntityStore> store, double x, double z) {
        Vector3i best = null;
        double bd = Double.MAX_VALUE;
        for (Vector3i v : all(store)) {
            double d = Math.hypot(v.x - x, v.z - z);
            if (d < bd) {
                bd = d;
                best = v;
            }
        }
        return best;
    }
}
