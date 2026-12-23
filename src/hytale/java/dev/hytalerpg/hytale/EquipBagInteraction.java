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
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.GameEngine;
import dev.hytalerpg.core.PlayerState;

/**
 * Right-click a bag: it goes into the first free bag slot (WoW style) and the backpack grows by its size.
 * Registered as interaction type {@code RpgEquipBag}; our bag items (and the vanilla Backpack Upgrades, which our
 * pack turns into 9-slot bags) use it as their Secondary interaction.
 */
public final class EquipBagInteraction extends SimpleInstantInteraction {
    public static final String TYPE = "RpgEquipBag";

    public static final BuilderCodec<EquipBagInteraction> CODEC = BuilderCodec.builder(EquipBagInteraction.class, EquipBagInteraction::new, SimpleInstantInteraction.CODEC)
        .documentation("Wears the held bag in the player's first free bag slot (Hytale RPG).")
        .build();

    @Nonnull
    @Override
    public WaitForDataFrom getWaitForDataFrom() {
        return WaitForDataFrom.Server;
    }

    @Override
    protected void firstRun(@Nonnull InteractionType type, @Nonnull InteractionContext context, @Nonnull CooldownHandler cooldownHandler) {
        var ref = context.getOwningEntity();
        var buffer = context.getCommandBuffer();
        RpgPlugin plugin = RpgPlugin.get();
        GameEngine e = plugin.engine();
        if (buffer == null || e == null) return;
        PlayerRef pr = buffer.getComponent(ref, PlayerRef.getComponentType());
        ItemStack held = context.getHeldItem();
        ItemContainer from = context.getHeldItemContainer();
        if (pr == null || ItemStack.isEmpty(held) || from == null) return;
        Content c = e.content();
        int size = Bags.size(c, held.getItemId());
        if (size <= 0) return;
        PlayerState p = plugin.players().get(pr.getUuid());
        Bags.normalise(p);
        int free = p.bags.indexOf("");
        if (free < 0) {
            pr.sendMessage(Message.raw("All four bag slots are full. Take a bag off in the Bags window (B) first.").color("#ff9b6a"));
            context.getState().state = InteractionState.Failed;
            return;
        }
        from.removeItemStackFromSlot(context.getHeldItemSlot(), 1);
        p.bags.set(free, held.getItemId());
        Bags.sync(c, p, buffer, ref);
        pr.sendMessage(Message.raw("Bag equipped: +" + size + " backpack slots (" + Bags.capacity(c, p) + " in all).").color("#6fcf73"));
    }
}
