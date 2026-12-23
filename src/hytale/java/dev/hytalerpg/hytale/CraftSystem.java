package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.server.core.event.events.ecs.CraftRecipeEvent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nonnull;

/**
 * "Craft X" quest objectives (2026-12-20, the tutorial's crafting quests): the game fires {@link CraftRecipeEvent.Post}
 * on the player when a pocket or bench recipe finishes. Smelting / cooking (processing benches) doesn't come through
 * here, so those steps are "have the item" (collect) objectives instead.
 */
final class CraftSystem extends EntityEventSystem<EntityStore, CraftRecipeEvent.Post> {
    private final RpgPlugin plugin;

    CraftSystem(RpgPlugin plugin) {
        super(CraftRecipeEvent.Post.class);
        this.plugin = plugin;
    }

    @Nonnull
    @Override
    public Query<EntityStore> getQuery() {
        return PlayerRef.getComponentType();
    }

    @Override
    public void handle(int index, @Nonnull ArchetypeChunk<EntityStore> chunk, @Nonnull Store<EntityStore> store,
                       @Nonnull CommandBuffer<EntityStore> buffer, @Nonnull CraftRecipeEvent.Post event) {
        PlayerRef playerRef = chunk.getComponent(index, PlayerRef.getComponentType());
        var out = event.getCraftedRecipe().getPrimaryOutput();
        if (playerRef == null || out == null || out.getItemId() == null) return;
        plugin.onCraft(playerRef, out.getItemId(), Math.max(1, out.getQuantity()) * Math.max(1, event.getQuantity()));
    }
}
