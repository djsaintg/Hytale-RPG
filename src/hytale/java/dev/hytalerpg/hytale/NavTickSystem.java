package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.system.tick.TickingSystem;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.math.vector.Transform;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Tracker;
import javax.annotation.Nonnull;
import org.joml.Vector3d;

/**
 * Turns the focused quest's navigation arrow once per world tick, in step with the world (same approach
 * as Objective Tracker's ArrowTickSystem): reads each player's position and head rotation and only sends
 * a packet when the arrow or the distance text changes.
 */
public final class NavTickSystem extends TickingSystem<EntityStore> {
    /** Within this many blocks the target counts as reached and the arrow hides. */
    private static final int ARRIVED = 4;

    private final RpgPlugin plugin;
    private boolean failed;

    public NavTickSystem(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void tick(float dt, int systemIndex, @Nonnull Store<EntityStore> store) {
        try {
            World world = store.getExternalData().getWorld();
            for (PlayerRef pr : world.getPlayerRefs()) {
                TrackerHud hud = plugin.effects().hudOf(pr.getUuid());
                if (hud == null) continue;
                Tracker t = hud.shown();
                Tracker.Entry f = t == null ? null : t.focused();
                double[] target = f == null ? null : f.target();
                Transform transform = pr.getTransform();
                Rotation3f head = pr.getHeadRotation();
                if (target == null || transform == null || head == null) {
                    // a quest tracking the nearest Goblin Breach while none is open: say so (djsaintg 2026-12-20, the
                    // tracker just went blank). The game opens them from day 3, every 3-5 min, in the wilds near you.
                    hud.showNav(-1, f != null && tracksBreach(f.id()) ? "No breach open yet: they tear open in the wilds near you" : "");
                    continue;
                }
                Vector3d p = transform.getPosition();
                double dx = target[0] + 0.5 - p.x, dz = target[2] + 0.5 - p.z, dy = target[1] - p.y;
                long dist = Math.round(Math.sqrt(dx * dx + dz * dz + dy * dy));
                if (dist <= ARRIVED) {
                    hud.showNav(-1, "You're there");
                    continue;
                }
                hud.showNav(direction(dx, dz, head.yaw(), TrackerHud.ARROW_DIRECTIONS), dist + " m" + heightHint(dy, dist));
            }
        } catch (RuntimeException e) {
            // never let a HUD problem break the world tick
            if (!failed) {
                failed = true;
                plugin.getLogger().atWarning().withCause(e).log("Quest arrow update failed (further errors suppressed)");
            }
        }
    }

    private static String heightHint(double dy, long dist) {
        if (dy > 6 && dy > dist / 3.0) return "  (above you)";
        if (dy < -6 && -dy > dist / 3.0) return "  (below you)";
        return "";
    }

    /**
     * Which of {@code sectors} slices (dx, dz) falls in relative to where the player faces: 0 = straight ahead,
     * clockwise. Same convention as Transform.getDirection: yaw 0 faces -Z (copied from Objective Tracker).
     */
    static int direction(double dx, double dz, float yaw, int sectors) {
        double facingX = -Math.sin(yaw), facingZ = -Math.cos(yaw);
        double forward = dx * facingX + dz * facingZ;
        double right = dx * -facingZ + dz * facingX;
        double degrees = Math.toDegrees(Math.atan2(right, forward));
        return (int) Math.floorMod(Math.round(degrees / (360.0 / sectors)), (long) sectors);
    }

    private boolean tracksBreach(String questId) {
        var e = plugin.engine();
        if (e == null) return false;
        for (var q : e.content().quests) if (q.id.equals(questId)) return RpgPlugin.BREACH_PLACE.equals(q.track);
        return false;
    }
}
