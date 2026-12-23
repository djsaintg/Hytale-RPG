package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.PlayerState;
import java.util.ArrayList;
import java.util.List;

/**
 * WoW-style bags (djsaintg, 2026-12-17): 4 bag slots per player (PlayerState.bags); the vanilla backpack section is
 * sized to the sum of the worn bags (InventoryComponent.Backpack.resize). Right-click a bag item to wear it
 * ({@link EquipBagInteraction}); the Bags window takes one off (only when that many backpack slots are free).
 */
final class Bags {
    static final int SLOTS = 4;

    private Bags() {}

    static int size(Content c, String bag) {
        return bag == null || bag.isEmpty() ? 0 : c.bags.getOrDefault(bag, 0);
    }

    static int capacity(Content c, PlayerState p) {
        int n = 0;
        for (String b : p.bags) n += size(c, b);
        return n;
    }

    static void normalise(PlayerState p) {
        while (p.bags.size() < SLOTS) p.bags.add("");
    }

    /**
     * Players from before bags: whatever backpack the vanilla upgrades gave them becomes worn 9-slot packs
     * (Upgrade_Backpack_1.. are bags of 9), so nobody loses space. Once per player.
     */
    static void migrate(Content c, PlayerState p, ComponentAccessor<EntityStore> store, Ref<EntityStore> ref) {
        normalise(p);
        if (p.bagsMigrated) return;
        p.bagsMigrated = true;
        InventoryComponent.Backpack bp = store.getComponent(ref, InventoryComponent.Backpack.getComponentType());
        int had = bp == null || bp.getInventory() == null ? 0 : bp.getInventory().getCapacity();
        String[] legacy = {"Upgrade_Backpack_1", "Upgrade_Backpack_2", "Upgrade_Backpack_3", "Upgrade_Backpack_4"};
        for (int i = 0; i < SLOTS && had > 0; i++) {
            if (!p.bags.get(i).isEmpty()) continue;
            p.bags.set(i, legacy[Math.min(i, legacy.length - 1)]);
            had -= size(c, legacy[Math.min(i, legacy.length - 1)]);
        }
    }

    /** Makes the backpack exactly as big as the worn bags (items that no longer fit go to the main inventory). */
    static List<ItemStack> sync(Content c, PlayerState p, ComponentAccessor<EntityStore> store, Ref<EntityStore> ref) {
        List<ItemStack> spill = new ArrayList<>();
        InventoryComponent.Backpack bp = store.getComponent(ref, InventoryComponent.Backpack.getComponentType());
        if (bp == null) return spill;
        int want = capacity(c, p);
        int have = bp.getInventory() == null ? 0 : bp.getInventory().getCapacity();
        if (want == have) return spill;
        if (want < have && bp.getInventory() != null) compact(bp.getInventory());
        bp.resize((short) want, spill);
        return spill;
    }

    /** How many slots of the backpack hold something. */
    static int used(ComponentAccessor<EntityStore> store, Ref<EntityStore> ref) {
        InventoryComponent.Backpack bp = store.getComponent(ref, InventoryComponent.Backpack.getComponentType());
        ItemContainer inv = bp == null ? null : bp.getInventory();
        if (inv == null) return 0;
        int n = 0;
        for (short s = 0; s < inv.getCapacity(); s++) if (!ItemStack.isEmpty(inv.getItemStack(s))) n++;
        return n;
    }

    /** Moves items to the lowest slots, so shrinking keeps them. */
    private static void compact(ItemContainer inv) {
        List<ItemStack> items = new ArrayList<>();
        for (short s = 0; s < inv.getCapacity(); s++) {
            ItemStack it = inv.getItemStack(s);
            if (!ItemStack.isEmpty(it)) {
                items.add(it);
                inv.removeItemStackFromSlot(s);
            }
        }
        short slot = 0;
        for (ItemStack it : items) inv.addItemStackToSlot(slot++, it);
    }
}
