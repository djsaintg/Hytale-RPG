package dev.hytalerpg.hytale;

import com.hypixel.hytale.math.vector.Transform;
import com.hypixel.hytale.protocol.packets.worldmap.ContextMenuItem;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.worldmap.WorldMapManager;
import com.hypixel.hytale.server.core.universe.world.worldmap.markers.MapMarkerBuilder;
import com.hypixel.hytale.server.core.universe.world.worldmap.markers.MarkersCollector;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.GameEngine;
import java.util.List;
import javax.annotation.Nonnull;

/**
 * Travel Master stops on the REAL world map (djsaintg 2026-12-23: the game's map has click-and-drag and wheel zoom,
 * a mod window doesn't). Only shown while the player is at a Travel Master (a route session, opened from Caravan
 * Routes' "Open world map"); unlocked stops get the red wagon-wheel pin with a right-click "Ride to ..." item,
 * locked ones a grey pin and no ride. Shown at any distance.
 *
 * The right-click item's command must have NO leading slash ("rpgride <stop>"): tested 2026-12-23, "/rpgride" did
 * nothing. Nothing vanilla uses ContextMenuItem yet.
 */
final class TravelMarkerProvider implements WorldMapManager.MarkerProvider {
    static final String KEY = "hytalerpgTravel";

    private final RpgPlugin plugin;

    TravelMarkerProvider(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void update(@Nonnull World world, @Nonnull Player player, @Nonnull MarkersCollector collector) {
        GameEngine e = plugin.engine();
        // map thread: no component reads here (see QuestMarkerProvider); the session is plain data
        @SuppressWarnings("removal")
        PlayerRef pr = player.getPlayerRef();
        if (e == null || pr == null) return;
        RpgPlugin.RouteSession session = plugin.routeSession(pr.getUuid());
        if (session == null) return;
        List<String> unlocked = e.unlockedStops(plugin.players().get(pr.getUuid()));
        Content c = e.content();
        for (var entry : c.travel.entrySet()) {
            String id = entry.getKey();
            Content.Place p = c.places.get(entry.getValue().place);
            if (p == null) continue;
            String name = entry.getValue().name;
            boolean open = unlocked.contains(id), here = id.equals(session.here());
            MapMarkerBuilder b = new MapMarkerBuilder("HytaleRPG-travel-" + id + "-" + pr.getUuid(),
                open ? "Rpg_Travel_Stop.png" : "Rpg_Travel_Locked.png", new Transform(p.x + 0.5, p.y + 0.5, p.z + 0.5))
                .withCustomName(here ? name + " (you are here)" : open ? "Caravan: " + name : name + " (talk to its Travel Master)");
            if (open && !here) {
                b.withContextMenuItem(new ContextMenuItem("Ride to " + name, "rpgride " + id));   // no leading slash
            }
            collector.addIgnoreViewDistance(b.build());
        }
    }
}
