package dev.hytalerpg.hytale;

import com.hypixel.hytale.builtin.crafting.CraftingPlugin;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.BenchType;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.asset.type.item.config.CraftingRecipe;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.entity.ItemUtils;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.MaterialQuantity;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.GameEngine;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * A guild craftsman's shop: everything the shop's benches can make, read live from the game's recipes.
 * One card per item. Click = pay with the ingredients, where "any log / any stone / any fish" accepts any
 * matching item (the game's own {@link MaterialQuantity} rules, as in crafting). If the material you paid with
 * has its own recipe at the same bench making a different item (e.g. birch log -> birch planks), you get that
 * item. Right-click = pay the coin price instead. Uses the game's barter window frame (Pages/BarterPage.ui) and
 * our own card (HytaleRPG/CraftTradeRow.ui, which shows up to 4 ingredients).
 */
public final class CraftShopPage extends InteractiveCustomUIPage<CraftShopPage.Data> {
    static final String ROW = "HytaleRPG/CraftTradeRow.ui";
    static final String COPPER = "Rpg_Coin_Copper", SILVER = "Rpg_Coin_Silver", GOLD = "Rpg_Coin_Gold";
    private static final int MAX_INPUTS = 4;
    /** "any log" -> an item to show for it (built once). */
    private static final Map<String, String> RESOURCE_ICON = new ConcurrentHashMap<>();

    private final Content.CraftShop shop;
    private final Content content;
    private List<Listing> listings;

    /** One card: a recipe, plus the per-material recipes it stands in for (material item id -> that recipe). */
    record Listing(CraftingRecipe recipe, Map<String, CraftingRecipe> variants, int price) {}

    public CraftShopPage(@Nonnull PlayerRef playerRef, @Nonnull Content.CraftShop shop, @Nonnull Content content) {
        super(playerRef, CustomPageLifetime.CanDismissOrCloseThroughInteraction, Data.CODEC);
        this.shop = shop;
        this.content = content;
    }

    // ---- listings ---------------------------------------------------------------------------------------

    private List<Listing> listings() {
        if (listings != null) return listings;
        Map<String, CraftingRecipe> byOutput = new LinkedHashMap<>();
        List<CraftingRecipe> all = new ArrayList<>();
        for (String spec : shop.benches) {
            String[] p = spec.split(":");
            String bench = p[0];
            int tier = p.length > 1 ? Integer.parseInt(p[1].trim()) : 1;
            List<CraftingRecipe> found = new ArrayList<>();
            for (BenchType type : BenchType.VALUES) found.addAll(CraftingPlugin.getBenchRecipes(type, bench));   // furnace = Processing
            for (CraftingRecipe r : found) {
                if (r.isRestrictedByBenchTierLevel(bench, tier) || r.isKnowledgeRequired()) continue;
                MaterialQuantity out = r.getPrimaryOutput();
                if (out == null || out.getItemId() == null || r.getInput() == null || r.getInput().length == 0) continue;
                if (!shop.include.isEmpty() && shop.include.stream().noneMatch(out.getItemId()::startsWith)) continue;
                if (byOutput.putIfAbsent(out.getItemId(), r) == null) all.add(r);
            }
        }
        // a recipe that is just another recipe with "any X" swapped for one exact X is shown as that one card
        Map<CraftingRecipe, Map<String, CraftingRecipe>> variants = new LinkedHashMap<>();
        List<CraftingRecipe> shown = new ArrayList<>();
        for (CraftingRecipe r : all) {
            boolean folded = false;
            for (CraftingRecipe general : all) {
                String material = general == r ? null : variantMaterial(general, r);
                if (material != null) {
                    variants.computeIfAbsent(general, k -> new HashMap<>()).put(material, r);
                    folded = true;
                    break;
                }
            }
            if (!folded) shown.add(r);
        }
        shown.sort(Comparator.comparingInt((CraftingRecipe r) -> itemLevel(r.getPrimaryOutput().getItemId()))
            .thenComparing(r -> r.getPrimaryOutput().getItemId()));
        List<Listing> out = new ArrayList<>();
        for (CraftingRecipe r : shown) out.add(new Listing(r, variants.getOrDefault(r, Map.of()), price(r)));
        listings = out;
        return out;
    }

    /**
     * If {@code specific} equals {@code general} except that one "any X" input is one exact item of type X
     * (same quantity), returns that item id; else null.
     */
    @Nullable
    static String variantMaterial(CraftingRecipe general, CraftingRecipe specific) {
        MaterialQuantity[] g = general.getInput(), s = specific.getInput();
        if (g == null || s == null || g.length != s.length) return null;
        String material = null;
        for (int i = 0; i < g.length; i++) {
            if (same(g[i], s[i])) continue;
            if (material != null || g[i].getResourceTypeId() == null || s[i].getItemId() == null
                    || g[i].getQuantity() != s[i].getQuantity() || !hasResourceType(s[i].getItemId(), g[i].getResourceTypeId())) {
                return null;
            }
            material = s[i].getItemId();
        }
        return material;
    }

    private static boolean same(MaterialQuantity a, MaterialQuantity b) {
        return a.getQuantity() == b.getQuantity() && java.util.Objects.equals(a.getItemId(), b.getItemId())
            && java.util.Objects.equals(a.getResourceTypeId(), b.getResourceTypeId());
    }

    private static boolean hasResourceType(String itemId, String type) {
        Item item = Item.getAssetMap().getAsset(itemId);
        if (item == null || item.getResourceTypes() == null) return false;
        return Arrays.stream(item.getResourceTypes()).anyMatch(t -> type.equals(t.id));
    }

    private static int itemLevel(String itemId) {
        Item item = Item.getAssetMap().getAsset(itemId);
        return item == null ? 0 : item.getItemLevel();
    }

    /** Coin price in copper: ingredient values x markup, at least 1. */
    private int price(CraftingRecipe r) {
        double sum = 0;
        for (MaterialQuantity m : r.getInput()) {
            String key = m.getItemId() != null ? m.getItemId() : m.getResourceTypeId() != null ? "*" + m.getResourceTypeId() : "";
            sum += (double) content.materialValues.getOrDefault(key, content.defaultMaterialValue) * m.getQuantity();
        }
        return Math.max(1, (int) Math.ceil(sum * shop.markup));
    }

    /** An item to show for an input: the item itself, or for "any log" a typical log. */
    @Nullable
    static String iconOf(MaterialQuantity m) {
        if (m.getItemId() != null) return m.getItemId();
        String type = m.getResourceTypeId();
        if (type == null) return null;
        return RESOURCE_ICON.computeIfAbsent(type, t -> {
            String best = null;
            for (var e : Item.getAssetMap().getAssetMap().entrySet()) {
                Item item = e.getValue();
                if (item.getResourceTypes() == null || Arrays.stream(item.getResourceTypes()).noneMatch(x -> t.equals(x.id))) continue;
                String id = e.getKey();
                // prefer the everyday ones (oak, plain stone), then the shortest id
                int score = (id.contains("Oak") || id.contains("_Stone") ? 0 : 1000) + id.length();
                int bestScore = best == null ? Integer.MAX_VALUE
                    : (best.contains("Oak") || best.contains("_Stone") ? 0 : 1000) + best.length();
                if (score < bestScore) best = id;
            }
            return best == null ? "" : best;
        });
    }

    // ---- UI ---------------------------------------------------------------------------------------------

    @Override
    public void build(@Nonnull Ref<EntityStore> ref, @Nonnull UICommandBuilder ui, @Nonnull UIEventBuilder events, @Nonnull Store<EntityStore> store) {
        ui.append("Pages/BarterPage.ui");
        ui.set("#ShopTitle.Text", shop.title);
        ui.set("#RefreshTimer.Text", "Purse: " + GameEngine.money((int) Math.min(Integer.MAX_VALUE, RpgPlugin.get().players().get(playerRef.getUuid()).copper))
            + "   -   Click: pay with the ingredients   -   Right-click: pay in coin");
        ui.clear("#TradeGrid");
        ItemContainer inv = inventory(store);
        long coins = RpgPlugin.get().players().get(playerRef.getUuid()).copper;   // the wallet
        List<Listing> list = listings();
        for (int i = 0; i < list.size(); i++) {
            Listing l = list.get(i);
            String sel = "#TradeGrid[" + i + "]";
            ui.append("#TradeGrid", ROW);
            MaterialQuantity out = l.recipe().getPrimaryOutput();
            ui.set(sel + " #OutputSlot.ItemId", out.getItemId());
            ui.set(sel + " #OutputQuantity.Text", out.getQuantity() > 1 ? String.valueOf(out.getQuantity()) : "");
            MaterialQuantity[] in = l.recipe().getInput();
            boolean anyType = false;
            for (int k = 0; k < MAX_INPUTS; k++) {
                String slot = sel + " #In" + k;
                boolean used = k < in.length;
                ui.set(slot + ".Visible", used);
                if (!used) continue;
                MaterialQuantity m = in[k];
                String icon = iconOf(m);
                if (icon != null && !icon.isEmpty()) ui.set(slot + "Slot.ItemId", icon);
                ui.set(slot + "Qty.Text", m.getQuantity() > 1 ? String.valueOf(m.getQuantity()) : "");
                boolean have = inv != null && inv.countRemovableMaterial(m) >= m.getQuantity();
                ui.set(slot + "Border.Background", have ? "#2a5a3a" : "#5a2a2a");
                anyType |= m.getItemId() == null;
            }
            String note = in.length > MAX_INPUTS ? "+" + (in.length - MAX_INPUTS) + " more ingredient(s)" : anyType ? "any kind of the marked material" : "";
            ui.set(sel + " #InputNote.Text", note);
            ui.set(sel + " #CoinPrice.Text", "or " + coinText(l.price()) + " (right-click)");
            ui.set(sel + " #CoinPrice.Style.TextColor", coins >= l.price() ? "#e0b85a" : "#962f2f");
            events.addEventBinding(CustomUIEventBindingType.Activating, sel + " #TradeButton",
                EventData.of(Data.INDEX, String.valueOf(i)).append(Data.PAY, "items"), false);
            events.addEventBinding(CustomUIEventBindingType.RightClicking, sel + " #TradeButton",
                EventData.of(Data.INDEX, String.valueOf(i)).append(Data.PAY, "coins"), false);
        }
        int rest = list.size() % 3;
        for (int s = 0; rest > 0 && s < 3 - rest; s++) ui.append("#TradeGrid", "Pages/BarterGridSpacer.ui");
    }

    @Override
    public void handleDataEvent(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull Data data) {
        List<Listing> list = listings();
        int i = data.index();
        if (i < 0 || i >= list.size()) return;
        Listing l = list.get(i);
        Ref<EntityStore> player = playerRef.getReference();
        ItemContainer inv = inventory(store);
        if (player == null || inv == null) return;
        MaterialQuantity out = l.recipe().getPrimaryOutput();
        ItemStack result;
        if ("coins".equals(data.pay)) {
            if (!GameEngine.spend(RpgPlugin.get().players().get(playerRef.getUuid()), l.price())) {
                playerRef.sendMessage(com.hypixel.hytale.server.core.Message.raw("Not enough coin: " + coinText(l.price()) + ".").color("#ff9b6a"));
                return;
            }
            result = new ItemStack(out.getItemId(), out.getQuantity());
        } else {
            List<MaterialQuantity> need = List.of(l.recipe().getInput());
            if (!inv.canRemoveMaterials(need)) {
                playerRef.sendMessage(com.hypixel.hytale.server.core.Message.raw("You're missing some of the ingredients.").color("#ff9b6a"));
                return;
            }
            var tx = inv.removeMaterials(need, true, true, true);
            if (!tx.succeeded()) return;
            // the material actually paid decides the variant (e.g. birch log -> birch planks)
            CraftingRecipe made = l.recipe();
            for (var t : tx.getList()) {
                for (var slot : t.getList()) {
                    ItemStack paid = slot.getOutput();
                    if (paid != null && !paid.isEmpty() && l.variants().containsKey(paid.getItemId())) made = l.variants().get(paid.getItemId());
                }
            }
            MaterialQuantity o = made.getPrimaryOutput();
            result = new ItemStack(o.getItemId(), o.getQuantity());
        }
        var add = inv.addItemStack(result);
        ItemStack rest = add.getRemainder();
        if (rest != null && !rest.isEmpty()) ItemUtils.dropItem(player, rest, store);
        Player.notifyPickupItem(player, result, null, store);
        RpgPlugin.get().onCraft(playerRef, result.getItemId(), result.getQuantity());   // counts for "craft X" quests
        // redraw (have/afford colours changed)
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

    // ---- coins --------------------------------------------------------------------------------------------

    static long coinTotal(ItemContainer inv) {
        return count(inv, COPPER) + 100L * count(inv, SILVER) + 10_000L * count(inv, GOLD);
    }

    private static int count(ItemContainer inv, String id) {
        return inv.countItemStacks(s -> s != null && id.equals(s.getItemId()));
    }

    /** Takes all coins and gives the change back (largest coins first). False if there isn't enough. */
    static boolean payCoins(ItemContainer inv, int copper) {
        long total = coinTotal(inv);
        if (total < copper) return false;
        List<ItemStack> take = new ArrayList<>();
        for (String id : new String[] {COPPER, SILVER, GOLD}) {
            int n = count(inv, id);
            if (n > 0) take.add(new ItemStack(id, n));
        }
        if (!take.isEmpty() && !inv.removeItemStacks(take).succeeded()) return false;
        long change = total - copper;
        long g = change / 10_000, s = (change % 10_000) / 100, c = change % 100;
        if (g > 0) inv.addItemStack(new ItemStack(GOLD, (int) g));
        if (s > 0) inv.addItemStack(new ItemStack(SILVER, (int) s));
        if (c > 0) inv.addItemStack(new ItemStack(COPPER, (int) c));
        return true;
    }

    static String coinText(long copper) {
        long g = copper / 10_000, s = (copper % 10_000) / 100, c = copper % 100;
        StringBuilder b = new StringBuilder();
        if (g > 0) b.append(g).append("g ");
        if (s > 0) b.append(s).append("s ");
        if (c > 0 || b.length() == 0) b.append(c).append("c");
        return b.toString().trim();
    }

    /** Client -> server: which card, and how to pay. Keys avoid the names the game reserves (SlotIndex...). */
    public static final class Data {
        static final String INDEX = "RpgCard", PAY = "RpgPay";
        public static final BuilderCodec<Data> CODEC = BuilderCodec.builder(Data.class, Data::new)
            .append(new KeyedCodec<>(INDEX, Codec.STRING), (d, s) -> d.raw = s, d -> d.raw).add()
            .append(new KeyedCodec<>(PAY, Codec.STRING), (d, s) -> d.pay = s, d -> d.pay).add()
            .build();
        private String raw;
        private String pay;

        int index() {
            try {
                return raw == null ? -1 : Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                return -1;
            }
        }
    }
}
