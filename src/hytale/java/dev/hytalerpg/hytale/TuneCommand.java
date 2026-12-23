package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractPlayerCommand;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Arrays;
import javax.annotation.Nonnull;

/**
 * {@code /rpgtune [key value...]}: live-tunes things that can only be judged in game (admins), so they can be lined
 * up in one play session. No args = show the values. Cart keys (next ride): look wagon|minecart, speed, turn, ahead,
 * seat x y z, wagonyaw, wagonfwd, wagonside, horselead, horseanim. Nameplate key: tagdrop (how far the title line
 * sits under the name, applies within a second).
 */
final class TuneCommand extends AbstractPlayerCommand {
    TuneCommand() {
        super("rpgtune", "Tune the caravan cart and title lines (admins): /rpgtune [key value]");
        setAllowsExtraArguments(true);
    }

    @Override
    protected void execute(@Nonnull CommandContext context, @Nonnull Store<EntityStore> store, @Nonnull Ref<EntityStore> ref,
                           @Nonnull PlayerRef playerRef, @Nonnull World world) {
        if (!RpgCommand.isAdmin(playerRef)) {
            playerRef.sendMessage(msg("That command is for the world owner or server admins."));
            return;
        }
        String[] parts = context.getInputString().trim().split("\\s+");
        // parts[0] is the command itself
        if (parts.length >= 3) {
            String key = parts[1].toLowerCase();
            String[] vals = Arrays.copyOfRange(parts, 2, parts.length);
            String err;
            if (key.equals("tagdrop")) {
                try {
                    Overheads.tagDrop = Double.parseDouble(vals[0]);
                    err = null;
                } catch (NumberFormatException ex) {
                    err = "Bad value for tagdrop";
                }
            } else {
                err = Taxi.set(key, vals);
            }
            if (err != null) playerRef.sendMessage(msg(err));
        } else if (parts.length == 2) {
            playerRef.sendMessage(msg("Needs a value: /rpgtune " + parts[1] + " <value>"));
        }
        playerRef.sendMessage(msg("Cart (next ride): " + Taxi.describe()));
        playerRef.sendMessage(msg(String.format("Title line: tagdrop=%.2f", Overheads.tagDrop)));
    }

    private static Message msg(String text) {
        return Message.raw("[RPG] " + text).color("#e0b85a");
    }
}
