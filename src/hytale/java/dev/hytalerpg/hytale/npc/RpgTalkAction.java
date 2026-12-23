package dev.hytalerpg.hytale.npc;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.corecomponents.ActionBase;
import com.hypixel.hytale.server.npc.instructions.ExecutionSupport;
import com.hypixel.hytale.server.npc.sensorinfo.InfoProvider;
import dev.hytalerpg.hytale.RpgPlugin;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Runs when a player presses F on one of our townsfolk. Modelled on ActionOpenBarterShop. */
public class RpgTalkAction extends ActionBase {
    public RpgTalkAction(@Nonnull BuilderRpgTalkAction builder) {
        super(builder);
    }

    @Override
    public boolean canExecute(@Nonnull Ref<EntityStore> ref, @Nonnull ExecutionSupport support, @Nullable InfoProvider sensorInfo, double dt, @Nonnull Store<EntityStore> store) {
        return super.canExecute(ref, support, sensorInfo, dt, store) && support.getStateSupport().getInteractionIterationTarget() != null;
    }

    @Override
    public boolean execute(@Nonnull Ref<EntityStore> ref, @Nonnull ExecutionSupport support, @Nullable InfoProvider sensorInfo, double dt, @Nonnull Store<EntityStore> store) {
        super.execute(ref, support, sensorInfo, dt, store);
        Ref<EntityStore> playerEntity = support.getStateSupport().getInteractionIterationTarget();
        if (playerEntity == null) return false;
        PlayerRef playerRef = store.getComponent(playerEntity, PlayerRef.getComponentType());
        UUIDComponent npcId = store.getComponent(ref, UUIDComponent.getComponentType());
        if (playerRef == null || npcId == null) return false;
        RpgPlugin plugin = RpgPlugin.get();
        String id = plugin.spawner().npcIdOf(npcId.getUuid());
        if (id == null && plugin.engine() != null) {
            // a townsperson that was saved with the chunk before we learned its UUID (spawned far from players)
            id = plugin.spawner().adoptOnTalk(store, ref, plugin.engine().content());
        }
        if (id == null) return false;
        plugin.onTalk(playerRef, id);
        return true;
    }
}
