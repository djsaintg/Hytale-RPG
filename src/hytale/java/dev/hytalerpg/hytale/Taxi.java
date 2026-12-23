package dev.hytalerpg.hytale;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.protocol.AnimationSlot;
import com.hypixel.hytale.protocol.MovementControllerType;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.hypixel.hytale.server.core.entity.AnimationUtils;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.Invulnerable;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.Effect;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * The caravan taxi (djsaintg 2026-12-19, horse + carriage and smooth ride 2026-12-20): a wagon pulled by a horse
 * spawns at the stop, the player is seated in the wagon as a PASSENGER (they don't steer), the wagon drives along
 * the road at a trot, and on arrival the player is set down at the destination stop and the wagon and horse go away.
 * Riders can't be hurt. If they hop off, the ride ends where they are. If the cart can't be set up, the caller
 * falls back to the plain teleport ride.
 * <p>
 * Smooth ride (round 8): the road comes in as block-by-block points, so its raw direction flips between 0/45/90
 * degrees on every diagonal and snaps at every corner, and its height jumps a block at every step. The passenger's
 * camera follows the cart's yaw, so that "whipped" the view. Now the path is resampled every block and smoothed
 * (x/z and height), the heading looks a few blocks ahead, and the yaw turns at a capped rate.
 * <p>
 * Facts from the 0.8.2 sources: entity models have no server physics; a player gets a {@link MountedComponent} for
 * an entity with {@link MovementControllerType#Passenger} and the game's mount systems do the rest (the anchor node
 * may be null: then the seat is the entity's origin plus the offset); moving the cart's {@link TransformComponent}
 * carries the rider; a Teleport on the RIDER dismounts them (so we never teleport the rider mid-ride);
 * {@link Invulnerable} cancels all damage; {@link AnimationUtils#playAnimation} plays a model's animation set.
 * <p>
 * The look of the cart (seat offset, wagon rotation, horse lead) can only be judged in game, so it's tunable live
 * with {@code /rpgtune} (admins) and the values get baked in here afterwards.
 */
final class Taxi {
    /** Blocks per second: a horse's trot (was 13; slower = less terrain to load per second). */
    static volatile double speed = 9.0;
    /** Max camera/cart turn rate, degrees per second. */
    static volatile double turnRate = 70.0;
    /** The heading points at the road this many blocks ahead. */
    static volatile double lookAhead = 5.0;
    /** "wagon" (horse + carriage) or "minecart" (the round 7 look, as a fallback). */
    static volatile String look = "wagon";
    /** The rider's seat relative to the wagon's origin (x right, y up, z forward, in blocks). */
    static volatile float seatX = 0f, seatY = 1.9f, seatZ = 0f;   // 0.9 eyes level with the horse's rump; 1.4 the horse still filled the middle (video 2 2026-12-20)
    /** Added to the wagon model's yaw so its shafts point forward (degrees). */
    static volatile float wagonYaw = 90f;   // the model's shafts pointed sideways at 0 (video 2026-12-20)
    /** Where the wagon model sits relative to the path point (blocks, along the cart's own axes). */
    static volatile double wagonFwd = 0, wagonSide = 0;
    /** How far ahead of the wagon the horse walks (blocks along the road). */
    static volatile double horseLead = 5.0;   // 2.6 filled the whole view with horse, 4.0 still blocked the road ahead
    /** The horse's movement animation ("Walk" or "Run"). */
    static volatile String horseAnim = "Run";

    /** The cart rides this high above the road block (= on the road's top surface). */
    private static final double RIDE_Y = 1.0;
    private static final String WAGON_MODEL = "HytaleRPG_Wagon";

    private static final class Ride {
        final PlayerRef player;
        final Ref<EntityStore> cart;
        final Ref<EntityStore> horse;   // null for the minecart look (or if the horse didn't spawn)
        final boolean wagon;
        final double[][] path;          // smoothed, ~1 block apart
        final double[] cum;
        final Content.Place dest;
        final String destName;
        final boolean addedInvulnerable;
        final long started;
        double dist;
        float yaw, horseYaw;
        long lastAnim;

        Ride(PlayerRef player, Ref<EntityStore> cart, Ref<EntityStore> horse, boolean wagon, double[][] path, double[] cum,
             Content.Place dest, String destName, boolean addedInvulnerable, float yaw) {
            this.player = player;
            this.cart = cart;
            this.horse = horse;
            this.wagon = wagon;
            this.path = path;
            this.cum = cum;
            this.dest = dest;
            this.destName = destName;
            this.addedInvulnerable = addedInvulnerable;
            this.started = System.nanoTime();
            this.yaw = yaw;
            this.horseYaw = yaw;
        }
    }

    private final RpgPlugin plugin;
    private final Map<UUID, Ride> rides = new ConcurrentHashMap<>();

    Taxi(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    boolean riding(UUID player) {
        return rides.containsKey(player);
    }

    /** Starts a ride along {@code route} ({x, roadY, z} points). World thread. False if the cart couldn't be set up. */
    boolean start(PlayerRef playerRef, World world, List<int[]> route, Content.Place dest, String destName) {
        if (route.size() < 2 || rides.containsKey(playerRef.getUuid())) return false;
        Ref<EntityStore> pref = playerRef.getReference();
        if (pref == null || !pref.isValid()) return false;
        Store<EntityStore> store = pref.getStore();
        double[][] path = smoothPath(route);
        if (path.length < 2) return false;
        double[] cum = cumulative(path);
        float yaw0 = headingAt(path, cum, 0);
        boolean wagon = "wagon".equals(look);
        Ref<EntityStore> cart, horse = null;
        try {
            double[] p0 = cartPos(path, cum, 0, yaw0, wagon);
            cart = spawn(store, wagon ? WAGON_MODEL : "Minecart", p0, yaw0 + (wagon ? (float) Math.toRadians(wagonYaw) : 0f));
            if (cart == null && wagon) {   // our wagon model didn't load: the round 7 minecart still works
                plugin.getLogger().atWarning().log("Taxi: no %s model; using the minecart", WAGON_MODEL);
                wagon = false;
                cart = spawn(store, "Minecart", cartPos(path, cum, 0, yaw0, false), yaw0);
            }
            if (cart == null) {
                plugin.getLogger().atWarning().log("Taxi: no cart model; using the teleport ride");
                return false;
            }
            if (wagon) {
                double[] h = pointAt(path, cum, Math.min(horseLead, cum[cum.length - 1]));
                horse = spawn(store, "Horse", h, yaw0);   // no horse is fine: the wagon still rolls
                if (horse != null) playHorseAnim(horse, store);
            }
        } catch (RuntimeException e) {
            plugin.getLogger().atWarning().withCause(e).log("Taxi: could not spawn the cart; using the teleport ride");
            return false;
        }
        boolean addInv = store.getComponent(pref, Invulnerable.getComponentType()) == null;
        try {
            if (addInv) store.putComponent(pref, Invulnerable.getComponentType(), Invulnerable.INSTANCE);
            MountedComponent seat = wagon
                ? MountedComponent.forEntity(cart, 0, null, new Vector3f(seatX, seatY, seatZ), MovementControllerType.Passenger)
                : MountedComponent.forEntity(cart, 0, "Mount-Attachment", new Vector3f(), MovementControllerType.Passenger);
            store.putComponent(pref, MountedComponent.getComponentType(), seat);
        } catch (RuntimeException e) {
            plugin.getLogger().atWarning().withCause(e).log("Taxi: could not seat the player; using the teleport ride");
            if (addInv) store.tryRemoveComponent(pref, Invulnerable.getComponentType());
            store.removeEntity(cart, RemoveReason.REMOVE);
            if (horse != null && horse.isValid()) store.removeEntity(horse, RemoveReason.REMOVE);
            return false;
        }
        rides.put(playerRef.getUuid(), new Ride(playerRef, cart, horse, wagon, path, cum, dest, destName, addInv, yaw0));
        plugin.getLogger().atInfo().log("Taxi: %s rides %d blocks to %s (%s, %d path points)", playerRef.getUsername(),
            (int) cum[cum.length - 1], destName, wagon ? "wagon" : "minecart", path.length);
        return true;
    }

    /** Spawns a model-only entity (no physics, can't be punched apart). Null if the model isn't loaded. */
    private static Ref<EntityStore> spawn(Store<EntityStore> store, String modelId, double[] pos, float yaw) {
        ModelAsset asset = ModelAsset.getAssetMap().getAsset(modelId);
        if (asset == null) return null;
        Model model = Model.createUnitScaleModel(asset);
        var holder = EntityStore.REGISTRY.newHolder();
        holder.addComponent(TransformComponent.getComponentType(),
            new TransformComponent(new Vector3d(pos[0], pos[1], pos[2]), new Rotation3f(0f, yaw, 0f)));
        holder.ensureComponent(UUIDComponent.getComponentType());
        holder.addComponent(ModelComponent.getComponentType(), new ModelComponent(model));
        holder.addComponent(BoundingBox.getComponentType(), new BoundingBox(model.getBoundingBox()));
        // a network id is what lets the mount systems link the rider to the cart and the client animate it
        holder.addComponent(NetworkId.getComponentType(), new NetworkId(store.getExternalData().takeNextNetworkId()));
        // never saved into chunks: quitting mid-ride mustn't leave a cart or horse behind in the world
        holder.addComponent(EntityStore.REGISTRY.getNonSerializedComponentType(), com.hypixel.hytale.component.NonSerialized.get());
        Ref<EntityStore> ref = store.addEntity(holder, AddReason.SPAWN);
        return ref != null && ref.isValid() ? ref : null;
    }

    private static void playHorseAnim(Ref<EntityStore> horse, Store<EntityStore> store) {
        try {
            AnimationUtils.playAnimation(horse, AnimationSlot.Movement, horseAnim, true, store);
        } catch (RuntimeException ignored) {
            // a horse that glides is better than no ride
        }
    }

    /** Moves every cart a step (called often, on the world thread of each ride). */
    void tick(World world, double dt) {
        for (Ride r : rides.values()) {
            Ref<EntityStore> pref = r.player.getReference();
            if (pref == null || !pref.isValid() || pref.getStore().getExternalData().getWorld() != world) {
                if (pref == null || !pref.isValid()) finish(r, false);   // left the game mid-ride
                continue;
            }
            Store<EntityStore> store = pref.getStore();
            if (!r.cart.isValid()) {
                finish(r, false);
                continue;
            }
            // give the seat a moment to register before treating "not mounted" as hopping off
            long now = System.nanoTime();
            double age = (now - r.started) / 1e9;
            if (age > 1.5 && store.getComponent(pref, MountedComponent.getComponentType()) == null) {
                r.player.sendMessage(Message.raw("You hop off the cart.").color("#9aa3b2"));
                finish(r, false);
                continue;
            }
            double total = r.cum[r.cum.length - 1];
            // ease in over the first 2 s and out over the last 6 blocks
            double v = speed * Math.min(1.0, 0.25 + age / 2.0) * Math.min(1.0, 0.3 + (total - r.dist) / 6.0);
            r.dist += v * dt;
            if (r.dist >= total) {
                finish(r, true);
                continue;
            }
            // heading: towards the road a few blocks ahead, turning no faster than turnRate
            float want = headingAt(r.path, r.cum, r.dist);
            r.yaw = turnTowards(r.yaw, want, (float) Math.toRadians(turnRate * dt));
            boolean wagon = r.wagon;
            double[] p = cartPos(r.path, r.cum, r.dist, r.yaw, wagon);
            TransformComponent t = store.getComponent(r.cart, TransformComponent.getComponentType());
            if (t != null) {
                t.setPosition(new Vector3d(p[0], p[1], p[2]));
                t.setRotation(new Rotation3f(0f, r.yaw + (wagon ? (float) Math.toRadians(wagonYaw) : 0f), 0f));
            }
            if (r.horse != null && r.horse.isValid()) {
                double hd = Math.min(total, r.dist + horseLead);
                double[] h = pointAt(r.path, r.cum, hd);
                r.horseYaw = turnTowards(r.horseYaw, headingAt(r.path, r.cum, hd), (float) Math.toRadians(turnRate * 1.5 * dt));
                TransformComponent ht = store.getComponent(r.horse, TransformComponent.getComponentType());
                if (ht != null) {
                    ht.setPosition(new Vector3d(h[0], h[1], h[2]));
                    ht.setRotation(new Rotation3f(0f, r.horseYaw, 0f));
                }
                if (now - r.lastAnim > 2_000_000_000L) {   // re-send now and then so the trot never stops
                    playHorseAnim(r.horse, store);
                    r.lastAnim = now;
                }
            }
        }
    }

    /** Ends a ride: off the cart, set down at the stop (arrived) or left where they are, cart + horse removed. */
    private void finish(Ride r, boolean arrived) {
        if (rides.remove(r.player.getUuid()) == null) return;
        Ref<EntityStore> pref = r.player.getReference();
        if (pref != null && pref.isValid()) {
            Store<EntityStore> store = pref.getStore();
            store.tryRemoveComponent(pref, MountedComponent.getComponentType());
            if (r.addedInvulnerable) store.tryRemoveComponent(pref, Invulnerable.getComponentType());
            if (arrived) {
                plugin.run(r.player, List.of(new Effect.Teleport(r.dest),
                    new Effect.Title(r.destName, "The caravan rolls to a stop")));
            }
        }
        if (r.cart.isValid()) r.cart.getStore().removeEntity(r.cart, RemoveReason.REMOVE);
        if (r.horse != null && r.horse.isValid()) r.horse.getStore().removeEntity(r.horse, RemoveReason.REMOVE);
    }

    /** Ends every ride (server stopping). */
    void stopAll() {
        for (Ride r : rides.values()) finish(r, false);
    }

    // ---- path maths (pure, unit-testable) ----

    /**
     * Block-by-block road points -> a smooth path about 1 block apart: duplicates dropped, long gaps filled, x/z
     * averaged over +-4 points (rounds corners to a ~4-block curve, irons out diagonal stair-steps), and the height
     * taken as the max over +-1 point (so the cart never sinks into a step) then averaged over +-3 (steps become ramps).
     */
    static double[][] smoothPath(List<int[]> route) {
        List<double[]> raw = new ArrayList<>();
        for (int[] q : route) {
            double[] p = {q[0] + 0.5, q[1] + RIDE_Y, q[2] + 0.5};
            if (!raw.isEmpty()) {
                double[] last = raw.get(raw.size() - 1);
                double gap = Math.hypot(p[0] - last[0], p[2] - last[2]);
                if (gap < 0.01 && Math.abs(p[1] - last[1]) < 0.01) continue;
                for (int s = 1; s < (int) Math.ceil(gap); s++) {   // fill long straight gaps
                    double f = s / Math.ceil(gap);
                    raw.add(new double[] {last[0] + (p[0] - last[0]) * f, last[1] + (p[1] - last[1]) * f, last[2] + (p[2] - last[2]) * f});
                }
            }
            raw.add(p);
        }
        int n = raw.size();
        double[] ymax = new double[n];
        for (int i = 0; i < n; i++) {
            double m = raw.get(i)[1];
            for (int k = Math.max(0, i - 1); k <= Math.min(n - 1, i + 1); k++) m = Math.max(m, raw.get(k)[1]);
            ymax[i] = m;
        }
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) {
            int w = Math.min(4, Math.min(i, n - 1 - i));   // shrink the window at the ends so they stay put
            double sx = 0, sz = 0;
            for (int k = i - w; k <= i + w; k++) {
                sx += raw.get(k)[0];
                sz += raw.get(k)[2];
            }
            int wy = Math.min(3, Math.min(i, n - 1 - i));
            double sy = 0;
            for (int k = i - wy; k <= i + wy; k++) sy += ymax[k];
            out[i] = new double[] {sx / (2 * w + 1), sy / (2 * wy + 1), sz / (2 * w + 1)};
        }
        return out;
    }

    static double[] cumulative(double[][] path) {
        double[] cum = new double[path.length];
        for (int i = 1; i < path.length; i++) {
            cum[i] = cum[i - 1] + Math.hypot(Math.hypot(path[i][0] - path[i - 1][0], path[i][2] - path[i - 1][2]), path[i][1] - path[i - 1][1]);
        }
        return cum;
    }

    /** The point {@code d} blocks along the path (clamped to its ends). */
    static double[] pointAt(double[][] path, double[] cum, double d) {
        if (d <= 0) return path[0].clone();
        if (d >= cum[cum.length - 1]) return path[path.length - 1].clone();
        int lo = 0, hi = cum.length - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (cum[mid] <= d) lo = mid; else hi = mid;
        }
        double seg = cum[hi] - cum[lo], f = seg <= 0 ? 0 : (d - cum[lo]) / seg;
        double[] a = path[lo], b = path[hi];
        return new double[] {a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f};
    }

    /** Yaw (0 = towards -z) from the point at {@code d} towards the point {@link #lookAhead} blocks further on. */
    static float headingAt(double[][] path, double[] cum, double d) {
        double total = cum[cum.length - 1];
        double from = Math.min(d, Math.max(0, total - 1.0)), to = Math.min(total, from + Math.max(1.0, lookAhead));
        double[] a = pointAt(path, cum, from), b = pointAt(path, cum, to);
        return (float) Math.atan2(-(b[0] - a[0]), -(b[2] - a[2]));
    }

    /** Turns {@code cur} towards {@code want} by at most {@code maxStep} radians, the short way round. */
    static float turnTowards(float cur, float want, float maxStep) {
        double diff = want - cur;
        while (diff > Math.PI) diff -= 2 * Math.PI;
        while (diff < -Math.PI) diff += 2 * Math.PI;
        if (Math.abs(diff) <= maxStep) return want;
        return (float) (cur + Math.copySign(maxStep, diff));
    }

    /** Where the cart entity goes: the path point, nudged by the wagon's tunable forward/side offset. */
    private static double[] cartPos(double[][] path, double[] cum, double d, float yaw, boolean wagon) {
        double[] p = pointAt(path, cum, d);
        if (wagon && (wagonFwd != 0 || wagonSide != 0)) {
            double fx = -Math.sin(yaw), fz = -Math.cos(yaw);   // forward for yaw 0 = -z
            double rx = -fz, rz = fx;                           // right-hand side
            p[0] += fx * wagonFwd + rx * wagonSide;
            p[2] += fz * wagonFwd + rz * wagonSide;
        }
        return p;
    }

    /** {@code /rpgtune} cart values. */
    static String describe() {
        return String.format("look=%s speed=%.1f turn=%.0f ahead=%.1f seat=%.2f,%.2f,%.2f wagonyaw=%.0f wagonfwd=%.2f wagonside=%.2f horselead=%.2f horseanim=%s",
            look, speed, turnRate, lookAhead, seatX, seatY, seatZ, wagonYaw, wagonFwd, wagonSide, horseLead, horseAnim);
    }

    /** Applies one {@code /rpgtune <key> <value...>} cart setting. Returns an error, or null if it worked. */
    static String set(String key, String[] v) {
        try {
            switch (key) {
                case "look" -> look = v[0].equalsIgnoreCase("minecart") ? "minecart" : "wagon";
                case "speed" -> speed = Math.max(1, Math.min(40, Double.parseDouble(v[0])));
                case "turn" -> turnRate = Math.max(5, Double.parseDouble(v[0]));
                case "ahead" -> lookAhead = Math.max(1, Double.parseDouble(v[0]));
                case "seat" -> { seatX = Float.parseFloat(v[0]); seatY = Float.parseFloat(v[1]); seatZ = Float.parseFloat(v[2]); }
                case "wagonyaw" -> wagonYaw = Float.parseFloat(v[0]);
                case "wagonfwd" -> wagonFwd = Double.parseDouble(v[0]);
                case "wagonside" -> wagonSide = Double.parseDouble(v[0]);
                case "horselead" -> horseLead = Double.parseDouble(v[0]);
                case "horseanim" -> horseAnim = v[0];
                default -> { return "Unknown setting: " + key; }
            }
            return null;
        } catch (RuntimeException e) {
            return "Bad value for " + key;
        }
    }
}
