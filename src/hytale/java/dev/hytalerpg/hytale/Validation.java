package dev.hytalerpg.hytale;

import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.asset.common.CommonAssetRegistry;
import com.hypixel.hytale.server.npc.NPCPlugin;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.GameEngine;
import dev.hytalerpg.core.ContentLoader;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Checks the content against the real game on start: item ids, block ids in the town palette, NPC
 * roles, and our UI files. Anything missing is listed in the log and by {@code /rpg check}, so a
 * wrong id is a one-line fix in the content file instead of a silent failure.
 */
public final class Validation {
    private Validation() {}

    /** Palette entries may name a fluid (e.g. Water_Source), which the town builder puts in the fluid layer. */
    public static boolean fluidExists(String id) {
        try {
            var m = com.hypixel.hytale.server.core.asset.type.fluid.Fluid.getAssetMap();
            int i = m.getIndex(id);
            return i > 0 && m.getAsset(i) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Whether our gear overrides of vanilla assets took effect (logged at start; see the quiver). */
    public static String gearStatus() {
        StringBuilder sb = new StringBuilder();
        try {
            sb.append("quiver slots");
            for (String q : new String[] {"Rpg_Quiver_Crude", "Rpg_Quiver_Copper", "Utility_Leather_Quiver", "Rpg_Quiver_Thorium",
                    "Rpg_Quiver_Cobalt", "Rpg_Quiver_Adamantite", "Rpg_Quiver_Mithril"}) {
                var quiver = com.hypixel.hytale.server.core.asset.type.item.config.Item.getAssetMap().getAsset(q);
                sb.append(' ').append(quiver == null ? "missing:" + q : String.valueOf(quiver.getItemStackContainerConfig().getCapacity()));
            }
            for (String belt : new String[] {Toolbelt.ITEM, Toolbelt.BALDRIC}) {
                var item = com.hypixel.hytale.server.core.asset.type.item.config.Item.getAssetMap().getAsset(belt);
                sb.append(", ").append(belt).append(" slots=").append(item == null ? "missing" : item.getItemStackContainerConfig().getCapacity());
            }
        } catch (RuntimeException e) {
            sb.append("quiver check failed: ").append(e);
        }
        try {
            var reload = com.hypixel.hytale.server.core.modules.interaction.interaction.config.Interaction.getAssetMap()
                .getAsset("Common_StatAmmoReload_ItemConsume");
            sb.append(", bow reload=").append(reload == null ? "missing" : reload.getClass().getSimpleName());
        } catch (RuntimeException e) {
            sb.append(", reload check failed: ").append(e);
        }
        return sb.toString();
    }

    public static boolean itemExists(String id) {
        try {
            return Item.getAssetMap().getAsset(id) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static boolean blockExists(String id) {
        try {
            return BlockType.getAssetMap().getAssetMap().containsKey(id);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static boolean roleExists(String role) {
        try {
            return NPCPlugin.get().hasRoleName(role);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static List<String> problems(RpgPlugin plugin) {
        List<String> out = new ArrayList<>();
        Content c;
        try {
            c = ContentLoader.loadOrExport(plugin.getDataDirectory(), RpgPlugin.CONTENT);
        } catch (Exception e) {
            out.add("content file: " + e.getMessage());
            return out;
        }
        out.addAll(ContentLoader.validate(c));
        Set<String> items = new LinkedHashSet<>();
        for (Content.PlayerClass k : c.classes.values()) items.addAll(k.kit);
        for (Content.Quest q : c.quests) {
            items.addAll(q.reward.items);
            for (Content.Objective o : q.objectives) {
                if (o.type.equals("collect") || o.type.equals("craft")) items.addAll(java.util.List.of(o.target.split("\\|")));
            }
        }
        for (String spec : items) {
            String id = spec.contains(" x") ? spec.substring(0, spec.lastIndexOf(" x")).trim() : spec.trim();
            if (!itemExists(id)) out.add("unknown item: " + id);
        }
        for (var e : c.palette.entrySet()) {
            if (!blockExists(e.getValue()) && !fluidExists(e.getValue())) out.add("unknown block in palette '" + e.getKey() + "': " + e.getValue());
        }
        for (var sh : c.shops.entrySet()) {
            for (Content.Trade t : sh.getValue().buy) if (!itemExists(t.item)) out.add("shop " + sh.getKey() + " sells unknown item " + t.item);
            for (Content.Trade t : sh.getValue().sell) if (!itemExists(t.item)) out.add("shop " + sh.getKey() + " buys unknown item " + t.item);
        }
        for (String coin : List.of(GameEngine.COPPER, GameEngine.SILVER, GameEngine.GOLD)) {
            if (!itemExists(coin)) out.add("coin item missing (asset pack not enabled?): " + coin);
        }
        for (var d : c.dialogues.entrySet()) {
            for (Content.Choice ch : d.getValue().choices) {
                for (String a : ch.actions) {
                    if (!a.startsWith("shop:")) continue;
                    String shop = a.substring(5);
                    if (c.shops.containsKey(shop)) continue;   // a wallet shop (content "shops"), checked below
                    try {
                        if (com.hypixel.hytale.builtin.adventure.shop.barter.BarterShopAsset.getAssetMap().getAsset(shop) == null) {
                            out.add("unknown barter shop in dialogue " + d.getKey() + ": " + shop);
                        }
                    } catch (RuntimeException | LinkageError e) {
                        out.add("couldn't check barter shop " + shop + ": " + e);
                    }
                }
            }
        }
        Set<String> roles = new LinkedHashSet<>();
        for (Content.Npc n : c.npcs.values()) roles.add(n.model == null || n.model.isEmpty() ? "Rpg_Townsfolk" : n.model);
        for (Content.MobGroup g : c.mobGroups.values()) roles.add(g.role);
        for (String r : roles) if (!roleExists(r)) out.add("unknown NPC role: " + r);
        for (String ui : List.of("UI/Custom/" + DialoguePage.LAYOUT, "UI/Custom/" + TalentPage.LAYOUT, "UI/Custom/" + TrackerHud.ARROW_DOCUMENT,
                "UI/Custom/" + MenuBarHud.DOCUMENT)) {
            if (!CommonAssetRegistry.hasCommonAsset(ui)) out.add("UI file missing (asset pack not enabled?): " + ui);
        }
        return out;
    }

    public static void logStartupChecks(RpgPlugin plugin) {
        List<String> problems = problems(plugin);
        if (problems.isEmpty()) {
            plugin.getLogger().atInfo().log("Hytale RPG: content checks passed");
        } else {
            for (String p : problems) plugin.getLogger().atWarning().log("Hytale RPG check: %s", p);
        }
    }
}
