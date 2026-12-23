package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.protocol.MouseButtonState;
import com.hypixel.hytale.protocol.MouseButtonType;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.asset.type.item.config.ItemTool;
import com.hypixel.hytale.server.core.asset.type.item.config.ItemToolSpec;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.event.events.player.PlayerMouseButtonEvent;
import com.hypixel.hytale.server.core.inventory.Inventory;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.inventory.container.ItemStackItemContainer;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.SectionReader;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.joml.Vector3i;

/**
 * Belts that free up inventory space (RuneScape-style), both worn or carried like the quiver:
 * <ul>
 *   <li><b>Toolbelt</b>: swing at a block with an empty hand (or a worse tool) and the best belt tool for that
 *       block moves into your hand;</li>
 *   <li><b>Baldric</b>: attack a creature with an empty hand and the first sheathed weapon is drawn.</li>
 * </ul>
 * Select another hotbar slot and a lent item goes back where it came from. The first swing fetches the item,
 * the next ones use it (the game decides a swing's item before plugins hear about it).
 */
final class Toolbelt {
    static final String ITEM = "Rpg_Toolbelt";
    static final String BALDRIC = "Rpg_Baldric";

    /** An item lent from a belt to a hotbar slot, to be put back when the player moves on. */
    private record Loan(short hotbarSlot, String itemId, String beltId) {}

    private final RpgPlugin plugin;
    private final Map<UUID, Loan> loans = new ConcurrentHashMap<>();

    Toolbelt(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    /** Left click on a block: fetch a better tool from the belt if there is one (world thread). */
    void onMouse(PlayerMouseButtonEvent event) {
        try {
            var mb = event.getMouseButton();
            if (mb == null || mb.mouseButtonType != MouseButtonType.Left || mb.state != MouseButtonState.Pressed) return;
            Player player = event.getPlayer();
            Inventory inv = player.getInventory();
            if (inv == null) return;
            ItemContainer hotbar = inv.getHotbar();
            short slot = inv.getActiveHotbarSlot();
            if (hotbar == null || slot < 0) return;
            ItemStack held = hotbar.getItemStack(slot);
            // attacking a creature with an empty hand: draw the first weapon from a baldric
            Ref<EntityStore> foe = event.getTargetEntityRef();
            if (foe != null && foe.isValid() && ItemStack.isEmpty(held)) {
                for (ItemStackItemContainer sheath : belts(inv, BALDRIC)) {
                    for (short t = 0; t < sheath.getCapacity(); t++) {
                        ItemStack weapon = sheath.getItemStack(t);
                        if (ItemStack.isEmpty(weapon)) continue;
                        sheath.setItemStackForSlot(t, null, false);
                        hotbar.setItemStackForSlot(slot, weapon, false);
                        loans.put(player.getUuid(), new Loan(slot, weapon.getItemId(), BALDRIC));
                        return;
                    }
                }
                return;
            }
            Vector3i target = event.getTargetBlock();
            if (target == null) return;
            Item heldItem = ItemStack.isEmpty(held) ? null : held.getItem();
            if (heldItem != null && heldItem.getTool() == null) return;   // weapons, food, blocks: leave them be
            World world = player.getWorld();
            if (world == null) return;
            int blockId = new SectionReader(world.getChunkStore()).getBlock(target.x, target.y, target.z);
            BlockType block = BlockType.getAssetMap().getAsset(blockId);
            if (block == null) return;
            float have = power(heldItem, block);
            // the best tool in any toolbelt the player carries
            ItemStackItemContainer bestBelt = null;
            short bestSlot = -1;
            float best = have;
            for (ItemStackItemContainer belt : belts(inv, ITEM)) {
                for (short t = 0; t < belt.getCapacity(); t++) {
                    ItemStack tool = belt.getItemStack(t);
                    if (ItemStack.isEmpty(tool)) continue;
                    float p = power(tool.getItem(), block);
                    if (p > best) {
                        best = p;
                        bestBelt = belt;
                        bestSlot = t;
                    }
                }
            }
            if (bestBelt == null) return;
            ItemStack tool = bestBelt.getItemStack(bestSlot);
            // swap: the belt tool into the hand, whatever tool was in the hand onto the belt
            bestBelt.setItemStackForSlot(bestSlot, ItemStack.isEmpty(held) ? null : held, false);
            hotbar.setItemStackForSlot(slot, tool, false);
            if (ItemStack.isEmpty(held)) {
                loans.put(player.getUuid(), new Loan(slot, tool.getItemId(), ITEM));
            }
        } catch (RuntimeException e) {
            plugin.getLogger().atWarning().withCause(e).log("Toolbelt swap failed");
        }
    }

    /** Puts lent tools back on the belt once the player selects another hotbar slot (world thread, every second). */
    void tick(Player player) {
        Loan loan = loans.get(player.getUuid());
        if (loan == null) return;
        Inventory inv = player.getInventory();
        if (inv == null || inv.getActiveHotbarSlot() == loan.hotbarSlot()) return;
        loans.remove(player.getUuid());
        ItemContainer hotbar = inv.getHotbar();
        ItemStack tool = hotbar == null ? null : hotbar.getItemStack(loan.hotbarSlot());
        if (ItemStack.isEmpty(tool) || !Objects.equals(tool.getItemId(), loan.itemId())) return;   // moved or dropped it
        for (ItemStackItemContainer belt : belts(inv, loan.beltId())) {
            for (short t = 0; t < belt.getCapacity(); t++) {
                if (ItemStack.isEmpty(belt.getItemStack(t))) {
                    belt.setItemStackForSlot(t, tool, false);
                    hotbar.setItemStackForSlot(loan.hotbarSlot(), null, false);
                    return;
                }
            }
        }
    }

    /** The insides of every belt of this kind the player carries (utility slots first). */
    private static java.util.List<ItemStackItemContainer> belts(Inventory inv, String beltId) {
        java.util.List<ItemStackItemContainer> out = new java.util.ArrayList<>();
        for (ItemContainer section : new ItemContainer[] {inv.getUtility(), inv.getHotbar(), inv.getStorage(), inv.getBackpack()}) {
            if (section == null) continue;
            for (short s = 0; s < section.getCapacity(); s++) {
                ItemStack beltStack = section.getItemStack(s);
                if (ItemStack.isEmpty(beltStack) || !beltId.equals(beltStack.getItemId())) continue;
                ItemStackItemContainer belt = ItemStackItemContainer.getContainer(section, s);
                if (belt != null) out.add(belt);
            }
        }
        return out;
    }

    void forget(UUID player) {
        loans.remove(player);
    }

    /** How hard this item hits this block, the way the game decides it (0 = can't gather it). */
    static float power(Item item, BlockType block) {
        var gathering = block.getGathering();
        var breaking = gathering == null ? null : gathering.getBreaking();
        String gatherType = breaking == null ? null : breaking.getGatherType();
        if (gatherType == null) return 0;
        if (item != null && (item.getWeapon() != null || item.getBuilderTool() != null)) return 0;
        ItemTool tool = item == null ? null : item.getTool();
        if (tool != null) {
            ItemToolSpec[] specs = tool.getSpecs();
            if (specs != null) {
                for (ItemToolSpec spec : specs) {
                    if (Objects.equals(spec.getGatherType(), gatherType)) {
                        return spec.getQuality() < breaking.getQuality() ? 0 : spec.getPower();
                    }
                }
            }
            return 0;
        }
        ItemToolSpec hand = ItemToolSpec.getAssetMap().getAsset(gatherType);
        return hand == null || hand.getQuality() < breaking.getQuality() ? 0 : hand.getPower();
    }
}
