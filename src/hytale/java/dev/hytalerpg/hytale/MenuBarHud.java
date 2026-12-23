package dev.hytalerpg.hytale;

import com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import javax.annotation.Nonnull;

/**
 * A WoW-style micro menu (djsaintg, 2026-12-17), drawn as a small copy of the game's hotbar (djsaintg, 2026-12-18):
 * one slot per window at the bottom right, each with its window's icon and key letter. HUDs can't be clicked in
 * Hytale, so the keys open the windows (rebind them in Settings > Controls). Layout: {@code HytaleRPG/MenuBar.ui}.
 */
public final class MenuBarHud extends CustomUIHud {
    public static final String KEY = "HytaleRPG_MenuBar";
    public static final String DOCUMENT = "HytaleRPG/MenuBar.ui";

    /** {key, label, icon item} per slot, left to right. The .ui file has exactly this many slots. */
    static final String[][] BUTTONS = {
        {"C", "Character", "Armor_Iron_Chest"},
        {"N", "Talents", "Recipe_Book_Magic_Air"},
        {"P", "Class", "Weapon_Sword_Iron"},
        {"U", "Augments", "Rock_Gem_Ruby"},
        {"I", "Dungeons", "Weapon_Battleaxe_Copper"},
        {"L", "Quests", "Deco_Scroll"},
        {"B", "Bags", "Upgrade_Backpack_1"},
    };

    public MenuBarHud(@Nonnull PlayerRef playerRef) {
        super(playerRef, KEY);
    }

    @Override
    protected void build(@Nonnull UICommandBuilder commands) {
        commands.append(DOCUMENT);
        for (int i = 0; i < BUTTONS.length; i++) {
            commands.set("#RpgMenu" + i + "Icon.ItemId", BUTTONS[i][2]);
            commands.set("#RpgMenu" + i + "Key.Text", BUTTONS[i][0]);
        }
    }
}
