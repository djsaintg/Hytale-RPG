package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractPlayerCommand;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.GameEngine;
import dev.hytalerpg.core.PlayerState;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nonnull;

/**
 * {@code /rpgredo <quest id...>} (admins, testing): reopens quests on an existing save. A content update marks new
 * quests done when a later one is already done (so old saves aren't sent back); this undoes that for the named ones.
 * Shortcuts: "crafting" = the five crafting quests, "tutorial10" = crafting + gateway + general (round 10).
 */
final class RedoCommand extends AbstractPlayerCommand {
    private static final List<String> CRAFTING = List.of("craft_workbench", "craft_torches", "copper_ore", "copper_gear", "hot_meal");

    RedoCommand() {
        super("rpgredo", "Reopen quests for testing (admins): /rpgredo <quest id | crafting | tutorial10>");
        setAllowsExtraArguments(true);
    }

    @Override
    protected void execute(@Nonnull CommandContext context, @Nonnull Store<EntityStore> store, @Nonnull Ref<EntityStore> ref,
                           @Nonnull PlayerRef playerRef, @Nonnull World world) {
        if (!RpgCommand.isAdmin(playerRef)) {
            playerRef.sendMessage(msg("That command is for the world owner or server admins."));
            return;
        }
        RpgPlugin plugin = RpgPlugin.get();
        GameEngine e = plugin.engine();
        String[] parts = context.getInputString().trim().split("\\s+");
        if (e == null || parts.length < 2) {
            playerRef.sendMessage(msg("Usage: /rpgredo <quest id> (or: crafting, tutorial10)"));
            return;
        }
        List<String> ids = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            switch (parts[i].toLowerCase()) {
                case "crafting" -> ids.addAll(CRAFTING);
                case "tutorial10" -> {
                    ids.addAll(CRAFTING);
                    ids.add("gateway");
                    ids.add("general");
                }
                default -> ids.add(parts[i]);
            }
        }
        PlayerState s = plugin.players().get(playerRef.getUuid());
        List<String> done = new ArrayList<>(), unknown = new ArrayList<>();
        for (String id : ids) (e.redo(s, id) ? done : unknown).add(id);
        plugin.run(playerRef, List.of(new dev.hytalerpg.core.Effect.RefreshTracker()));
        if (!done.isEmpty()) playerRef.sendMessage(msg("Reopened: " + String.join(", ", done) + ". Talk to their givers."));
        if (!unknown.isEmpty()) playerRef.sendMessage(msg("No such quest: " + String.join(", ", unknown)));
    }

    private static Message msg(String text) {
        return Message.raw("[RPG] " + text).color("#e0b85a");
    }
}
