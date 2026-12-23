package dev.hytalerpg.hytale;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.entity.ItemUtils;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.GameEngine;
import dev.hytalerpg.core.PlayerState;
import javax.annotation.Nonnull;

/** The Bags window (B): the 4 bag slots and the purse, WoW style. Click a worn bag to take it off. */
public final class BagsPage extends InteractiveCustomUIPage<BagsPage.Data> {
    public BagsPage(@Nonnull PlayerRef playerRef) {
        super(playerRef, CustomPageLifetime.CanDismissOrCloseThroughInteraction, Data.CODEC);
    }

    @Override
    public void build(@Nonnull Ref<EntityStore> ref, @Nonnull UICommandBuilder ui, @Nonnull UIEventBuilder events, @Nonnull Store<EntityStore> store) {
        Content c = RpgPlugin.get().engine().content();
        PlayerState p = RpgPlugin.get().players().get(playerRef.getUuid());
        Bags.normalise(p);
        ui.append("Pages/BarterPage.ui");
        ui.set("#ShopTitle.Text", "Bags");
        ui.set("#RefreshTimer.Text", "Backpack: " + Bags.capacity(c, p) + " slots (" + Bags.used(store, ref) + " used)   -   Purse: "
            + GameEngine.money((int) Math.min(Integer.MAX_VALUE, p.copper)) + "   -   right-click a bag to wear it");
        ui.clear("#TradeGrid");
        for (int i = 0; i < Bags.SLOTS; i++) {
            String sel = "#TradeGrid[" + i + "]";
            ui.append("#TradeGrid", CraftShopPage.ROW);
            for (int k = 0; k < 4; k++) ui.set(sel + " #In" + k + ".Visible", false);
            String bag = p.bags.get(i);
            if (bag.isEmpty()) {
                ui.set(sel + " #InputNote.Text", "bag slot " + (i + 1));
                ui.set(sel + " #CoinPrice.Text", "empty");
                ui.set(sel + " #CoinPrice.Style.TextColor", "#7a8a9a");
            } else {
                ui.set(sel + " #OutputSlot.ItemId", bag);
                ui.set(sel + " #InputNote.Text", "bag slot " + (i + 1) + "  -  click to take off");
                ui.set(sel + " #CoinPrice.Text", "+" + Bags.size(c, bag) + " slots");
                ui.set(sel + " #CoinPrice.Style.TextColor", "#e0b85a");
                events.addEventBinding(CustomUIEventBindingType.Activating, sel + " #TradeButton", EventData.of(Data.SLOT, String.valueOf(i)), false);
            }
        }
        ui.append("#TradeGrid", "Pages/BarterGridSpacer.ui");
        ui.append("#TradeGrid", "Pages/BarterGridSpacer.ui");
    }

    @Override
    public void handleDataEvent(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull Data data) {
        Content c = RpgPlugin.get().engine().content();
        PlayerState p = RpgPlugin.get().players().get(playerRef.getUuid());
        int i = data.slot();
        if (i < 0 || i >= Bags.SLOTS || p.bags.get(i).isEmpty()) return;
        String bag = p.bags.get(i);
        int after = Bags.capacity(c, p) - Bags.size(c, bag);
        if (Bags.used(store, ref) > after) {
            playerRef.sendMessage(Message.raw("Empty " + (Bags.used(store, ref) - after) + " more backpack slot(s) first.").color("#ff9b6a"));
            return;
        }
        Ref<EntityStore> player = playerRef.getReference();
        if (player == null) return;
        p.bags.set(i, "");
        var spill = Bags.sync(c, p, store, player);
        var main = InventoryComponent.getCombined(store, player, InventoryComponent.HOTBAR_FIRST);
        spill.add(new ItemStack(bag, 1));
        for (ItemStack it : spill) {
            ItemStack rest = main.addItemStack(it).getRemainder();
            if (rest != null && !rest.isEmpty()) ItemUtils.dropItem(player, rest, store);
        }
        UICommandBuilder ui = new UICommandBuilder();
        UIEventBuilder events = new UIEventBuilder();
        build(ref, ui, events, store);
        sendUpdate(ui, events, true);
    }

    public static final class Data {
        static final String SLOT = "RpgBagSlot";
        public static final BuilderCodec<Data> CODEC = BuilderCodec.builder(Data.class, Data::new)
            .append(new KeyedCodec<>(SLOT, Codec.STRING), (d, s) -> d.raw = s, d -> d.raw).add()
            .build();
        private String raw;

        int slot() {
            try {
                return raw == null ? -1 : Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                return -1;
            }
        }
    }
}
