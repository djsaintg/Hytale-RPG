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
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.GameEngine;
import dev.hytalerpg.core.PlayerState;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * A merchant's shop paid from the WoW-style wallet (djsaintg, 2026-12-17: money isn't items). Same window frame and
 * cards as the guild craftsmen. Buy cards: the item, its price; click = buy. Sell cards: the item they want (your
 * count shown), what they pay; click = sell, the money goes straight to the wallet.
 */
public final class RpgShopPage extends InteractiveCustomUIPage<RpgShopPage.Data> {
    private final Content.Shop shop;
    /** buy trades first, then sell trades (index into this list = the card). */
    private final List<Object[]> cards = new ArrayList<>();

    public RpgShopPage(@Nonnull PlayerRef playerRef, @Nonnull Content.Shop shop) {
        super(playerRef, CustomPageLifetime.CanDismissOrCloseThroughInteraction, Data.CODEC);
        this.shop = shop;
        for (Content.Trade t : shop.buy) cards.add(new Object[] {true, t});
        for (Content.Trade t : shop.sell) cards.add(new Object[] {false, t});
    }

    private PlayerState state() {
        return RpgPlugin.get().players().get(playerRef.getUuid());
    }

    @Override
    public void build(@Nonnull Ref<EntityStore> ref, @Nonnull UICommandBuilder ui, @Nonnull UIEventBuilder events, @Nonnull Store<EntityStore> store) {
        ui.append("Pages/BarterPage.ui");
        ui.set("#ShopTitle.Text", shop.title);
        long wallet = state().copper;
        ui.set("#RefreshTimer.Text", "Your purse: " + GameEngine.money((int) Math.min(Integer.MAX_VALUE, wallet)) + "   -   click a card to buy or sell");
        ui.clear("#TradeGrid");
        ItemContainer inv = inventory(store);
        for (int i = 0; i < cards.size(); i++) {
            boolean buy = (boolean) cards.get(i)[0];
            Content.Trade t = (Content.Trade) cards.get(i)[1];
            String sel = "#TradeGrid[" + i + "]";
            ui.append("#TradeGrid", CraftShopPage.ROW);
            for (int k = 1; k < 4; k++) ui.set(sel + " #In" + k + ".Visible", false);
            if (buy) {
                ui.set(sel + " #OutputSlot.ItemId", t.item);
                ui.set(sel + " #OutputQuantity.Text", t.qty > 1 ? String.valueOf(t.qty) : "");
                ui.set(sel + " #In0.Visible", false);
                ui.set(sel + " #InputNote.Text", "for sale");
                ui.set(sel + " #CoinPrice.Text", GameEngine.money(t.price));
                ui.set(sel + " #CoinPrice.Style.TextColor", wallet >= t.price ? "#e0b85a" : "#962f2f");
            } else {
                int have = inv == null ? 0 : inv.countItemStacks(s -> s != null && t.item.equals(s.getItemId()));
                ui.set(sel + " #OutputSlot.ItemId", coinIcon(t.price));
                ui.set(sel + " #OutputQuantity.Text", "");
                ui.set(sel + " #In0Slot.ItemId", t.item);
                ui.set(sel + " #In0Qty.Text", t.qty > 1 ? String.valueOf(t.qty) : "");
                ui.set(sel + " #In0Border.Background", have >= t.qty ? "#2a5a3a" : "#5a2a2a");
                ui.set(sel + " #InputNote.Text", "they buy (you have " + have + ")");
                ui.set(sel + " #CoinPrice.Text", "sell for " + GameEngine.money(t.price));
                ui.set(sel + " #CoinPrice.Style.TextColor", have >= t.qty ? "#e0b85a" : "#962f2f");
            }
            events.addEventBinding(CustomUIEventBindingType.Activating, sel + " #TradeButton", EventData.of(Data.INDEX, String.valueOf(i)), false);
        }
        int rest = cards.size() % 3;
        for (int s = 0; rest > 0 && s < 3 - rest; s++) ui.append("#TradeGrid", "Pages/BarterGridSpacer.ui");
    }

    /** The coin that best shows a price (gold / silver / copper icon). */
    static String coinIcon(long copper) {
        return copper >= 10000 ? GameEngine.GOLD : copper >= 100 ? GameEngine.SILVER : GameEngine.COPPER;
    }

    @Override
    public void handleDataEvent(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull Data data) {
        int i = data.index();
        if (i < 0 || i >= cards.size()) return;
        boolean buy = (boolean) cards.get(i)[0];
        Content.Trade t = (Content.Trade) cards.get(i)[1];
        Ref<EntityStore> player = playerRef.getReference();
        ItemContainer inv = inventory(store);
        if (player == null || inv == null) return;
        PlayerState p = state();
        if (buy) {
            if (!GameEngine.spend(p, t.price)) {
                playerRef.sendMessage(Message.raw("You can't afford that (" + GameEngine.money(t.price) + ").").color("#ff9b6a"));
                return;
            }
            ItemStack stack = new ItemStack(t.item, t.qty);
            ItemStack rest = inv.addItemStack(stack).getRemainder();
            if (rest != null && !rest.isEmpty()) ItemUtils.dropItem(player, rest, store);
            Player.notifyPickupItem(player, stack, null, store);
        } else {
            ItemStack want = new ItemStack(t.item, t.qty);
            if (!inv.canRemoveItemStacks(List.of(want))) {
                playerRef.sendMessage(Message.raw("You need " + t.qty + " to sell.").color("#ff9b6a"));
                return;
            }
            inv.removeItemStacks(List.of(want));
            p.copper += t.price;
            playerRef.sendMessage(Message.raw("+" + GameEngine.money(t.price)).color("#e0b85a"));
        }
        UICommandBuilder ui = new UICommandBuilder();
        UIEventBuilder events = new UIEventBuilder();
        build(ref, ui, events, store);
        sendUpdate(ui, events, true);
    }

    @Nullable
    private ItemContainer inventory(Store<EntityStore> store) {
        Ref<EntityStore> player = playerRef.getReference();
        if (player == null || store.getComponent(player, Player.getComponentType()) == null) return null;
        return InventoryComponent.getCombined(store, player, InventoryComponent.HOTBAR_FIRST);
    }

    public static final class Data {
        static final String INDEX = "RpgShopCard";
        public static final BuilderCodec<Data> CODEC = BuilderCodec.builder(Data.class, Data::new)
            .append(new KeyedCodec<>(INDEX, Codec.STRING), (d, s) -> d.raw = s, d -> d.raw).add()
            .build();
        private String raw;

        int index() {
            try {
                return raw == null ? -1 : Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                return -1;
            }
        }
    }
}
