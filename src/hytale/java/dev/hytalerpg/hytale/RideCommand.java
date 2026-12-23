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
import javax.annotation.Nonnull;

/**
 * {@code /rpgride <stop>}: what the world map's right-click "Ride to ..." item on a Travel Master pin runs
 * (TravelMarkerProvider). Only while you're at a Travel Master (a route session) and only to stops you've unlocked.
 */
final class RideCommand extends AbstractPlayerCommand {
    RideCommand() {
        super("rpgride", "Ride a caravan to a stop (from the world map at a Travel Master)");
        setAllowsExtraArguments(true);
        setPermissionGroups("hytale:Adventurer");
    }

    @Override
    protected void execute(@Nonnull CommandContext context, @Nonnull Store<EntityStore> store, @Nonnull Ref<EntityStore> ref,
                           @Nonnull PlayerRef playerRef, @Nonnull World world) {
        RpgPlugin plugin = RpgPlugin.get();
        String[] parts = context.getInputString().trim().split("\\s+");
        GameEngine e = plugin.engine();
        if (e == null || parts.length < 2) {
            playerRef.sendMessage(msg("Pick a stop on the world map at a Travel Master."));
            return;
        }
        String to = parts[1];
        RpgPlugin.RouteSession session = plugin.routeSession(playerRef.getUuid());
        if (session == null) {
            playerRef.sendMessage(msg("Caravans leave from a Travel Master: talk to one first."));
            return;
        }
        if (!e.unlockedStops(plugin.players().get(playerRef.getUuid())).contains(to)) {
            playerRef.sendMessage(msg("You haven't unlocked that stop yet: talk to its Travel Master."));
            return;
        }
        if (to.equals(session.here())) {
            playerRef.sendMessage(msg("You're already here."));
            return;
        }
        plugin.endRouteSession(playerRef.getUuid());
        plugin.travel(playerRef, session.here(), to);
    }

    private static Message msg(String text) {
        return Message.raw("[RPG] " + text).color("#e0b85a");
    }
}
