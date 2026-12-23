package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Scales damage dealt by players with their level/race/class/talent multiplier (filter stage, before it's applied). */
public final class DamageBoostSystem extends DamageEventSystem {
    private final RpgPlugin plugin;

    public DamageBoostSystem(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    @Nonnull
    @Override
    public Query<EntityStore> getQuery() {
        return EntityStatMap.getComponentType();
    }

    @Nullable
    @Override
    public SystemGroup<EntityStore> getGroup() {
        return DamageModule.get().getFilterDamageGroup();
    }

    @Override
    public void handle(int index, @Nonnull ArchetypeChunk<EntityStore> chunk, @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> buffer, @Nonnull Damage damage) {
        if (!(damage.getSource() instanceof Damage.EntitySource source)) return;
        Ref<EntityStore> attacker = source.getRef();
        if (attacker == null || !attacker.isValid()) return;
        // quest mobs don't hurt each other (the Trork raiders were wiping each other out before the player came)
        var spawner = plugin.spawner();
        var attackerId = buffer.getComponent(attacker, com.hypixel.hytale.server.core.entity.UUIDComponent.getComponentType());
        var targetId = buffer.getComponent(chunk.getReferenceTo(index), com.hypixel.hytale.server.core.entity.UUIDComponent.getComponentType());
        if (spawner != null && attackerId != null && targetId != null
                && spawner.isQuestMob(attackerId.getUuid()) && spawner.isQuestMob(targetId.getUuid())) {
            damage.setAmount(0f);
            return;
        }
        PlayerRef playerRef = buffer.getComponent(attacker, PlayerRef.getComponentType());
        if (playerRef == null) return;
        float m = plugin.effects().damageMultiplier(playerRef.getUuid());
        // magic (djsaintg 2026-12-17: a mage ran dry before one rat died): spell projectiles hit harder
        if (source instanceof Damage.ProjectileSource && plugin.engine() != null && holdsMagicWeapon(buffer, attacker)) {
            m *= (float) plugin.engine().content().magicDamageMultiplier;
        }
        if (m != 1f) damage.setAmount(damage.getAmount() * m);
    }

    /** A staff, wand or spellbook in hand (by its Family tag, or its id when the tag sits on a parent). */
    private static boolean holdsMagicWeapon(CommandBuffer<EntityStore> buffer, Ref<EntityStore> attacker) {
        var player = buffer.getComponent(attacker, com.hypixel.hytale.server.core.entity.entities.Player.getComponentType());
        var inv = player == null ? null : player.getInventory();
        var held = inv == null ? null : inv.getItemInHand();
        if (held == null || held.isEmpty()) return false;
        String id = held.getItemId();
        if (id.startsWith("Weapon_Staff") || id.startsWith("Weapon_Wand") || id.startsWith("Weapon_Spellbook")) return true;
        var item = held.getItem();
        String[] family = item == null || item.getData() == null ? null : item.getData().getRawTags().get("Family");
        if (family == null) return false;
        for (String f : family) if (f.equals("Staff") || f.equals("Wand") || f.equals("Spellbook")) return true;
        return false;
    }
}
