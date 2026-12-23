package dev.hytalerpg.hytale;

import com.hypixel.hytale.math.vector.Transform;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.worldmap.WorldMapManager;
import com.hypixel.hytale.server.core.universe.world.worldmap.markers.MapMarkerBuilder;
import com.hypixel.hytale.server.core.universe.world.worldmap.markers.MarkersCollector;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.GameEngine;
import dev.hytalerpg.core.PlayerState;
import dev.hytalerpg.core.Tracker;
import java.util.Map;
import javax.annotation.Nonnull;

/**
 * Quest markers on the world map and compass (same mechanism as Objective Tracker's waypoint): a gold "!"
 * over every townsperson with a quest to pick up, a gold "?" where one can be handed in, and a gold
 * diamond at the focused quest's target. The map polls this itself and drops markers no longer reported.
 */
final class QuestMarkerProvider implements WorldMapManager.MarkerProvider {
    static final String KEY = "hytalerpgQuests";

    private final RpgPlugin plugin;

    QuestMarkerProvider(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void update(@Nonnull World world, @Nonnull Player player, @Nonnull MarkersCollector collector) {
        GameEngine e = plugin.engine();
        // The world map ticks on its own thread ("WorldMap - <world>"), where reading components from the
        // entity store throws "Assert not in thread". The Player keeps its PlayerRef as a plain field.
        @SuppressWarnings("removal")
        PlayerRef pr = player.getPlayerRef();
        if (e == null || pr == null) return;
        PlayerState s = plugin.players().get(pr.getUuid());
        Content c = e.content();
        java.util.Set<String> marked = new java.util.HashSet<>();
        for (Map.Entry<String, Character> m : e.npcMarkers(s).entrySet()) {
            Content.Npc npc = c.npcs.get(m.getKey());
            Content.Place p = npc == null ? null : c.places.get(npc.place);
            if (p == null) continue;
            boolean turnIn = m.getValue() == '?';
            collector.addIgnoreViewDistance(new MapMarkerBuilder("HytaleRPG-npc-" + m.getKey(),
                turnIn ? "Rpg_Quest_Turnin.png" : "Rpg_Quest_Available.png", new Transform(p.x + 0.5, p.y + 0.5, p.z + 0.5))
                .withCustomName((turnIn ? "Hand in: " : "Quest: ") + npc.name).build());
            marked.add(Math.round(p.x) + "," + Math.round(p.z));
        }
        // a guard's directions (2026-12-20): a "?" pin on the map and compass until you get there
        double[] dir = plugin.directionsOf(pr.getUuid());
        if (dir != null) {
            collector.addIgnoreViewDistance(new MapMarkerBuilder("HytaleRPG-dir-" + pr.getUuid(), "Rpg_Quest_Turnin.png",
                new Transform(dir[0] + 0.5, dir[1] + 0.5, dir[2] + 0.5)).withCustomName(plugin.directionsLabel(pr.getUuid())).build());
        }
        TrackerHud hud = plugin.effects().hudOf(pr.getUuid());
        Tracker t = hud == null ? null : hud.shown();
        Tracker.Entry f = t == null ? null : t.focused();
        if (f != null && f.target() != null && !marked.contains(Math.round(f.target()[0]) + "," + Math.round(f.target()[2]))) {
            collector.addIgnoreViewDistance(new MapMarkerBuilder("HytaleRPG-focus-" + pr.getUuid(), "Rpg_Quest_Target.png",
                new Transform(f.target()[0] + 0.5, f.target()[1] + 0.5, f.target()[2] + 0.5)).withCustomName(f.title()).build());
        }
    }
}
