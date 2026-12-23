package dev.hytalerpg.hytale;

import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.protocol.GameMode;
import com.hypixel.hytale.protocol.InteractionState;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.protocol.WaitForDataFrom;
import com.hypixel.hytale.server.core.codec.ProtocolCodecs;
import com.hypixel.hytale.server.core.entity.InteractionContext;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.inventory.container.ItemStackItemContainer;
import com.hypixel.hytale.server.core.modules.interaction.interaction.CooldownHandler;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.SimpleInstantInteraction;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nonnull;

/**
 * The bow's reload step ("take one arrow"), quiver first: looks for a container item (our quiver) in the
 * utility slots, hotbar, storage and backpack and takes the arrow from inside it; with no arrow in a quiver
 * it does exactly what vanilla's ModifyInventory step does (hotbar, then storage, then backpack).
 * Registered as interaction type {@code RpgQuiverAmmo}; our asset pack points the vanilla
 * {@code Common_StatAmmoReload_ItemConsume} at it.
 */
public final class QuiverAmmoInteraction extends SimpleInstantInteraction {
    public static final String TYPE = "RpgQuiverAmmo";

    public static final BuilderCodec<QuiverAmmoInteraction> CODEC = BuilderCodec.builder(QuiverAmmoInteraction.class, QuiverAmmoInteraction::new, SimpleInstantInteraction.CODEC)
        .documentation("Removes an item (the arrow) from a quiver first, else from hotbar, storage and backpack.")
        .appendInherited(
            new KeyedCodec<>("RequiredGameMode", ProtocolCodecs.GAMEMODE),
            (interaction, s) -> interaction.requiredGameMode = s,
            interaction -> interaction.requiredGameMode,
            (interaction, parent) -> interaction.requiredGameMode = parent.requiredGameMode
        ).add()
        .appendInherited(
            new KeyedCodec<>("ItemToRemove", ItemStack.CODEC),
            (interaction, s) -> interaction.itemToRemove = s,
            interaction -> interaction.itemToRemove,
            (interaction, parent) -> interaction.itemToRemove = parent.itemToRemove
        ).add()
        .build();

    private GameMode requiredGameMode;
    private ItemStack itemToRemove;

    @Nonnull
    @Override
    public WaitForDataFrom getWaitForDataFrom() {
        return WaitForDataFrom.Server;
    }

    @Override
    protected void firstRun(@Nonnull InteractionType type, @Nonnull InteractionContext context, @Nonnull CooldownHandler cooldownHandler) {
        var ref = context.getOwningEntity();
        var buffer = context.getCommandBuffer();
        if (buffer == null) return;
        if (requiredGameMode != null) {
            Player player = buffer.getComponent(ref, Player.getComponentType());
            if (player == null || player.getGameMode() != requiredGameMode) return;
        }
        if (itemToRemove == null) return;
        // 1. a quiver (any item with its own container) in the utility slots, hotbar, storage or backpack
        for (ComponentType<EntityStore, ? extends InventoryComponent> section : sections()) {
            InventoryComponent comp = buffer.getComponent(ref, section);
            if (comp != null && takeFromContainerItems(comp.getInventory())) return;
        }
        // 2. vanilla: hotbar, storage, backpack
        var combined = InventoryComponent.getCombined(buffer, ref, InventoryComponent.HOTBAR_STORAGE_BACKPACK);
        if (!combined.removeItemStack(itemToRemove, true, true).succeeded()) {
            context.getState().state = InteractionState.Failed;
        }
    }

    /** Looked up when used: component types exist once the entity module is set up. */
    private static java.util.List<ComponentType<EntityStore, ? extends InventoryComponent>> sections() {
        return java.util.List.of(InventoryComponent.Utility.getComponentType(), InventoryComponent.Hotbar.getComponentType(),
            InventoryComponent.Storage.getComponentType(), InventoryComponent.Backpack.getComponentType());
    }

    private boolean takeFromContainerItems(ItemContainer container) {
        if (container == null) return false;
        for (short slot = 0; slot < container.getCapacity(); slot++) {
            ItemStack stack = container.getItemStack(slot);
            if (ItemStack.isEmpty(stack) || stack.getItem() == null) continue;
            if (stack.getItem().getItemStackContainerConfig().getCapacity() <= 0) continue;
            ItemStackItemContainer inside = ItemStackItemContainer.getContainer(container, slot);
            if (inside != null && inside.removeItemStack(itemToRemove, true, true).succeeded()) return true;
        }
        return false;
    }
}
