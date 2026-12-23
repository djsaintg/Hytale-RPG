package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathSystems;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nonnull;

/** When a non-player entity dies to a player: XP for the kill, and quest credit if it was a quest mob. */
public final class KillSystem extends DeathSystems.OnDeathSystem {
    private final RpgPlugin plugin;
    private final Query<EntityStore> query = Query.and(EntityStatMap.getComponentType(), Query.not(Player.getComponentType()));

    public KillSystem(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    @Nonnull
    @Override
    public Query<EntityStore> getQuery() {
        return query;
    }

    private static String roleTag(CommandBuffer<EntityStore> buffer, Ref<EntityStore> ref) {
        var npc = buffer.getComponent(ref, com.hypixel.hytale.server.npc.components.NPCComponent.getComponentType());
        return npc == null || npc.getRoleName() == null ? null : "role:" + npc.getRoleName();
    }

    @Override
    public void onComponentAdded(@Nonnull Ref<EntityStore> ref, @Nonnull DeathComponent death, @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> buffer) {
        // Any death of one of our quest mobs clears it from the registry (so the group can respawn),
        // even if a fall, lava or another mob killed it. Only player kills give XP and quest credit.
        UUIDComponent id = buffer.getComponent(ref, UUIDComponent.getComponentType());
        String[] mob = id == null ? null : plugin.spawner().takeMob(id.getUuid());
        Damage info = death.getDeathInfo();
        if (info == null || !(info.getSource() instanceof Damage.EntitySource source)) return;
        Ref<EntityStore> killer = source.getRef();
        if (killer == null || !killer.isValid()) return;
        PlayerRef playerRef = buffer.getComponent(killer, PlayerRef.getComponentType());
        if (playerRef == null) return;
        float maxHp = 10f;
        EntityStatMap stats = buffer.getComponent(ref, EntityStatMap.getComponentType());
        if (stats != null && stats.get(DefaultEntityStatTypes.getHealth()) != null) {
            maxHp = stats.get(DefaultEntityStatTypes.getHealth()).getMax();
        }
        // not one of ours: credit the game's own mob by its role, e.g. "role:Golem_Crystal_Earth" (the gateway boss)
        String tag = mob != null ? mob[1] : roleTag(buffer, ref);
        int level = mob == null ? 1 : Integer.parseInt(mob[2]);
        plugin.onKill(playerRef, tag, level, maxHp);
    }
}
