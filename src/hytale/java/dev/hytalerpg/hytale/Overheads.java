package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.NonSerialized;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.nameplate.Nameplate;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.plugin.PluginBase;
import com.hypixel.hytale.server.core.plugin.PluginManager;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.joml.Vector3d;

/**
 * Things floating over our townsfolk (djsaintg 2026-12-20):
 * <ul>
 * <li><b>Quest markers</b> as their own big spinning picture ABOVE the nameplate (a gold "!" = quest to pick up,
 * "?" = something to hand in), instead of "[ ! ]" in front of the name. Drawn by ZiggfreedCommon's overhead
 * indicators (the library MMO Skill Tree ships; our looks are in Server/ZiggfreedCommon/OverheadIndicators/
 * HytaleRPG_Quest_*.json), shown per player. Reached by reflection so we still run without it: then the old
 * "[ ! ]" name prefix is used ({@link #markersAvailable()}).</li>
 * <li><b>A second nameplate line</b> under the name with the townsperson's title or shop ("Torches &amp; Kindling").
 * Nameplates can't show line breaks, so it's the nameplate of a tiny invisible entity (model HytaleRPG_Tag)
 * standing just under the townsperson's own plate. Townsfolk don't walk (BodyMotion Nothing), so tags are placed
 * once and re-checked about once a second. Tags are NonSerialized: never saved into chunks, so no stray copies.</li>
 * </ul>
 */
final class Overheads {
    static final String MARK_AVAILABLE = "HytaleRPG_Quest_Available";
    static final String MARK_TURN_IN = "HytaleRPG_Quest_Turn_In";
    private static final String TAG_MODEL = "HytaleRPG_Tag";

    /** How far below the townsperson's own nameplate the title line sits (blocks). Tunable: /rpgtune tagdrop. */
    static volatile double tagDrop = 0.12;   // 0.32 overlapped tall heads (Wexley's hat), djsaintg 2026-12-20

    private final HytaleLogger log;
    private Method show, hide, audienceOf;
    private boolean bound;

    /** npc id -> its tag entity. */
    private final Map<String, Ref<EntityStore>> tags = new ConcurrentHashMap<>();
    /** player uuid + "|" + npc id -> marker id shown to that player. */
    private final Map<String, String> shown = new ConcurrentHashMap<>();

    Overheads(HytaleLogger log) {
        this.log = log;
    }

    // ---- quest markers ----------------------------------------------------------------------------

    /** Finds ZiggfreedCommon's OverheadIndicators (once). */
    boolean markersAvailable() {
        if (bound) return show != null;
        bound = true;
        try {
            ClassLoader loader = null;
            for (PluginBase p : PluginManager.get().getPlugins()) {
                if (p.getClass().getName().startsWith("com.ziggfreed")) {
                    loader = p.getClass().getClassLoader();
                    break;
                }
            }
            if (loader == null) return false;
            Class<?> oi = Class.forName("com.ziggfreed.common.entity.overhead.OverheadIndicators", true, loader);
            Class<?> aud = Class.forName("com.ziggfreed.common.entity.overhead.IndicatorAudience", true, loader);
            Class<?> acc = Class.forName("com.hypixel.hytale.component.ComponentAccessor", true, loader);
            show = oi.getMethod("show", acc, Ref.class, String.class, aud);
            hide = oi.getMethod("hide", Ref.class, aud);
            audienceOf = aud.getMethod("of", UUID.class);
            log.atInfo().log("Quest markers: floating pictures via ZiggfreedCommon");
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().log("Quest markers: ZiggfreedCommon overheads not usable (%s); using [ ! ] on names", e);
            show = null;
            return false;
        }
    }

    /** Shows {@code marker} ('!' / '?' / null = none) over this townsperson for one player. World thread. */
    void marker(Store<EntityStore> store, Ref<EntityStore> npc, String npcId, UUID player, Character marker) {
        if (!markersAvailable()) return;
        String key = player + "|" + npcId;
        String want = marker == null ? null : marker == '!' ? MARK_AVAILABLE : MARK_TURN_IN;
        String had = shown.get(key);
        if (java.util.Objects.equals(want, had)) return;
        try {
            Object audience = audienceOf.invoke(null, player);
            if (want == null) {
                hide.invoke(null, npc, audience);
                shown.remove(key);
            } else {
                show.invoke(null, store, npc, want, audience);
                shown.put(key, want);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            log.atWarning().withCause(e).log("Quest marker for %s failed", npcId);
        }
    }

    /** The townsperson was replaced/respawned: forget what we showed so it's sent again. */
    void forget(String npcId) {
        shown.keySet().removeIf(k -> k.endsWith("|" + npcId));
        Ref<EntityStore> t = tags.remove(npcId);
        if (t != null && t.isValid()) t.getStore().removeEntity(t, RemoveReason.REMOVE);
    }

    // ---- title line under the name -----------------------------------------------------------------

    /**
     * Keeps the title tag under this townsperson (spawns it, moves it if they moved, removes it if there's no
     * title). World thread; called about once a second for townsfolk near a player.
     */
    void title(Store<EntityStore> store, Ref<EntityStore> npc, String npcId, String title) {
        Ref<EntityStore> tag = tags.get(npcId);
        if (title == null || title.isEmpty()) {
            if (tag != null) forget(npcId);
            return;
        }
        TransformComponent nt = store.getComponent(npc, TransformComponent.getComponentType());
        if (nt == null) return;
        double top = 1.8;   // the townsperson's height (top of their box), where their own plate sits
        BoundingBox bb = store.getComponent(npc, BoundingBox.getComponentType());
        if (bb != null && bb.getBoundingBox() != null) top = bb.getBoundingBox().max.y;
        Vector3d at = new Vector3d(nt.getPosition().x(), nt.getPosition().y() + top - 0.1 - tagDrop, nt.getPosition().z());
        String text = "<" + title + ">";
        if (tag != null && tag.isValid()) {
            TransformComponent tt = store.getComponent(tag, TransformComponent.getComponentType());
            if (tt != null && tt.getPosition().distanceSquared(at) > 0.01) tt.setPosition(at);
            Nameplate p = store.getComponent(tag, Nameplate.getComponentType());
            if (p == null || !text.equals(String.valueOf(p.getText()))) store.putComponent(tag, Nameplate.getComponentType(), new Nameplate(text));
            return;
        }
        ModelAsset asset = ModelAsset.getAssetMap().getAsset(TAG_MODEL);
        if (asset == null) return;
        try {
            Model model = Model.createUnitScaleModel(asset);
            var holder = EntityStore.REGISTRY.newHolder();
            holder.addComponent(TransformComponent.getComponentType(), new TransformComponent(at, new Rotation3f(0f, 0f, 0f)));
            holder.ensureComponent(UUIDComponent.getComponentType());
            holder.addComponent(ModelComponent.getComponentType(), new ModelComponent(model));
            holder.addComponent(BoundingBox.getComponentType(), new BoundingBox(model.getBoundingBox()));
            holder.addComponent(NetworkId.getComponentType(), new NetworkId(store.getExternalData().takeNextNetworkId()));
            holder.addComponent(Nameplate.getComponentType(), new Nameplate(text));
            holder.addComponent(EntityStore.REGISTRY.getNonSerializedComponentType(), NonSerialized.get());
            Ref<EntityStore> ref = store.addEntity(holder, AddReason.SPAWN);
            if (ref != null && ref.isValid()) tags.put(npcId, ref);
        } catch (RuntimeException e) {
            log.atWarning().withCause(e).log("Title tag for %s failed", npcId);
        }
    }

    /** Is this entity one of our title tags? (so nameplate colouring leaves it alone) */
    boolean isTag(Ref<EntityStore> ref) {
        return tags.containsValue(ref);
    }

    /** Removes every tag (server stopping / town rebuilt). */
    void clearTags() {
        for (String id : new java.util.ArrayList<>(tags.keySet())) forget(id);
        shown.clear();
    }
}
