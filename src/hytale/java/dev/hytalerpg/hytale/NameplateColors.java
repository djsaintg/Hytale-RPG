package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.attitude.Attitude;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.nameplate.NameColor;
import com.hypixel.hytale.server.core.entity.nameplate.Nameplate;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.util.TargetUtil;
import com.hypixel.hytale.server.npc.entities.NPCEntity;
import com.hypixel.hytale.server.npc.role.support.WorldSupport;
import java.util.HashSet;
import java.util.Set;

/**
 * WoW-style nameplate colours, so you can tell at a glance who's who (and spot a small mob in the crops):
 * players blue, townsfolk white, townsfolk with a quest for you gold, neutral/passive creatures yellow,
 * hostile creatures and our quest targets red. Only entities that already have a nameplate are touched
 * (Endless Leveling gives mobs theirs); runs about once a second around each player.
 */
final class NameplateColors {
    private static final double RADIUS = 48;

    private NameplateColors() {}

    /** Recolours nameplates near the players in this world (on its thread). */
    static void apply(World world, Spawner spawner, dev.hytalerpg.core.GameEngine engine) {
        Store<EntityStore> store = world.getEntityStore().getStore();
        Set<Ref<EntityStore>> seen = new HashSet<>();
        for (PlayerRef pr : world.getPlayerRefs()) {
            Ref<EntityStore> me = pr.getReference();
            if (me == null || !me.isValid()) continue;
            TransformComponent t = store.getComponent(me, TransformComponent.getComponentType());
            if (t == null) continue;
            for (Ref<EntityStore> ref : new java.util.ArrayList<>(TargetUtil.getAllEntitiesInSphere(t.getPosition(), RADIUS, store))) {
                if (!ref.isValid() || !seen.add(ref)) continue;
                healthbar(store, ref, spawner, engine);
                if (gatewayBoss(store, ref)) continue;   // removed: beaten for good
                if (store.getComponent(ref, NPCEntity.getComponentType()) != null) {
                    EndlessLeveling el = RpgPlugin.get().endlessLeveling();
                    if (el != null && el.active()) el.nameOnly(ref);   // name + our health bar, no "[39/145]"
                }
                Nameplate plate = store.getComponent(ref, Nameplate.getComponentType());
                if (plate == null) continue;
                NameColor c = colourOf(store, ref, spawner);
                if (c == null) plate.setColor((com.hypixel.hytale.protocol.Color) null);
                else plate.setColor(c);
            }
        }
    }

    /** The Forgotten Temple Gateway's guardian, our tutorial boss (djsaintg 2026-12-20: the chieftain bound in stone). */
    static final String GATEWAY_BOSS_ROLE = "Golem_Crystal_Earth";
    static final String GATEWAY_BOSS_NAME = "The Trork Chieftain";

    /** Renames the earth golem guarding the gateway (only there: golems elsewhere keep their own name). */
    /** True if the golem was removed (the gateway quest already beat it: the game's spawn point brought it back). */
    private static boolean gatewayBoss(Store<EntityStore> store, Ref<EntityStore> ref) {
        Anchor a = RpgPlugin.get().anchor();
        if (a == null || !a.gatewaySet) return false;
        var npc = store.getComponent(ref, com.hypixel.hytale.server.npc.components.NPCComponent.getComponentType());
        if (npc == null || !GATEWAY_BOSS_ROLE.equals(npc.getRoleName())) return false;
        TransformComponent t = store.getComponent(ref, TransformComponent.getComponentType());
        if (t == null || Math.hypot(t.getPosition().x() - a.gatewayX, t.getPosition().z() - a.gatewayZ) > 120) return false;
        if (a.events.contains(RpgPlugin.GATEWAY_BOSS_DEFEATED)) {
            store.removeEntity(ref, com.hypixel.hytale.component.RemoveReason.REMOVE);
            return true;
        }
        // Endless Leveling builds mob nameplates from the DisplayNameComponent (and rewrites them every second, which
        // made a plain Nameplate flicker back to "Earthen Golem"), so the new name goes there; the Nameplate is for
        // worlds without EL.
        var dn = store.getComponent(ref, com.hypixel.hytale.server.core.modules.entity.component.DisplayNameComponent.getComponentType());
        if (dn == null || dn.getDisplayName() == null || !GATEWAY_BOSS_NAME.equals(dn.getDisplayName().getRawText())) {
            store.putComponent(ref, com.hypixel.hytale.server.core.modules.entity.component.DisplayNameComponent.getComponentType(),
                new com.hypixel.hytale.server.core.modules.entity.component.DisplayNameComponent(
                    com.hypixel.hytale.server.core.Message.raw(GATEWAY_BOSS_NAME)));
        }
        EndlessLeveling el = RpgPlugin.get().endlessLeveling();
        if (el != null && el.active()) return false;
        Nameplate plate = store.getComponent(ref, Nameplate.getComponentType());
        if (plate != null && String.valueOf(plate.getText()).contains(GATEWAY_BOSS_NAME)) return false;
        store.putComponent(ref, Nameplate.getComponentType(), new Nameplate(GATEWAY_BOSS_NAME));
        return false;
    }

    private static final String HEALTHBAR = "Healthbar";

    /**
     * Health bars (djsaintg, 2026-12-17): creatures outside safe zones (towns) carry the game's Healthbar UI component,
     * creatures inside one and our townsfolk don't. (When the client draws a bar it carries is the client's choice.)
     */
    private static void healthbar(Store<EntityStore> store, Ref<EntityStore> ref, Spawner spawner, dev.hytalerpg.core.GameEngine engine) {
        if (engine == null || store.getComponent(ref, NPCEntity.getComponentType()) == null) return;
        var list = store.getComponent(ref, com.hypixel.hytale.server.core.modules.entityui.UIComponentList.getComponentType());
        var map = com.hypixel.hytale.server.core.modules.entityui.asset.EntityUIComponent.getAssetMap();
        int bar = map.getIndex(HEALTHBAR);
        if (bar < 0) return;
        UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
        TransformComponent t = store.getComponent(ref, TransformComponent.getComponentType());
        boolean show;
        if (id != null && spawner.isTownsfolk(id.getUuid())) show = false;
        else if (t == null) return;
        else {
            var zone = engine.zoneAt(t.getPosition().x(), t.getPosition().z(), null);
            show = zone == null || !zone.safe;
        }
        boolean has = false;
        if (list != null) for (int i : list.getComponentIds()) if (i == bar) has = true;
        if (list != null && has == show) return;
        java.util.List<String> names = new java.util.ArrayList<>();
        for (String key : map.getAssetMap().keySet()) {
            if (show || !HEALTHBAR.equals(key)) names.add(key);
        }
        store.putComponent(ref, com.hypixel.hytale.server.core.modules.entityui.UIComponentList.getComponentType(),
            new com.hypixel.hytale.server.core.modules.entityui.UIComponentList(names.toArray(String[]::new)));
    }

    /** null = the client's default (white). */
    private static NameColor colourOf(Store<EntityStore> store, Ref<EntityStore> ref, Spawner spawner) {
        if (store.getComponent(ref, Player.getComponentType()) != null) return NameColor.Sky;
        UUIDComponent id = store.getComponent(ref, UUIDComponent.getComponentType());
        if (id != null) {
            if (spawner.isTownsfolk(id.getUuid())) return spawner.hasMarker(id.getUuid()) ? NameColor.LegendaryGold : null;
            if (spawner.isQuestMob(id.getUuid())) return NameColor.Red;
        }
        if (store.getComponent(ref, NPCEntity.getComponentType()) == null) return null;
        Attitude a;
        try {
            a = WorldSupport.get(ref, store).getDefaultPlayerAttitude();
        } catch (RuntimeException | AssertionError e) {
            return null;
        }
        if (a == null) return null;
        return switch (a) {
            case HOSTILE -> NameColor.Red;
            case NEUTRAL, IGNORE -> NameColor.Sunlit;
            case FRIENDLY, REVERED -> null;
        };
    }
}
