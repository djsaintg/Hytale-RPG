package dev.hytalerpg.hytale;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.protocol.packets.interface_.Page;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.ui.Anchor;
import com.hypixel.hytale.server.core.ui.Value;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.GameEngine;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nonnull;

/**
 * The travel window (djsaintg 2026-12-19, WoW flight-master style): a little map with a button for every stop this
 * player has discovered, placed by the stops' real positions (west left, north up). Clicking one starts the ride.
 * Stops are placed from code the way the vanilla Memories page places its markers (Anchor on each appended child).
 * The road between known stops is drawn as dots along the real road (2026-12-20), and the map keeps its proportions.
 */
public final class TravelPage extends InteractiveCustomUIPage<TravelPage.Data> {
    static final String LAYOUT = "HytaleRPG/Travel.ui", STOP = "HytaleRPG/TravelStop.ui", DOT_UI = "HytaleRPG/TravelRoadDot.ui";
    /** The map area inside its border (Travel.ui: 608x368 minus padding 4), one stop (TravelStop.ui) and a road dot. */
    static final int MAP_W = 600, MAP_H = 360, BTN_W = 200, BTN_H = 34, STOP_H = 52, DOT = 6, MARGIN = 16;
    /** At most this many dots for a road (one every few blocks of the real road). */
    static final int MAX_DOTS = 70;

    private final String here;

    public TravelPage(@Nonnull PlayerRef playerRef, String here) {
        super(playerRef, CustomPageLifetime.CanDismiss, Data.CODEC);
        this.here = here;
    }

    @Override
    public void build(@Nonnull Ref<EntityStore> ref, @Nonnull UICommandBuilder ui, @Nonnull UIEventBuilder events, @Nonnull Store<EntityStore> store) {
        ui.append(LAYOUT);
        GameEngine e = RpgPlugin.get().engine();
        List<String> stops = e == null ? List.of() : e.unlockedStops(RpgPlugin.get().players().get(playerRef.getUuid()));
        Content.TravelStop at = e == null ? null : e.content().travel.get(here);
        ui.set("#Heading.Text", "Caravan Routes");
        ui.set("#Hint.Text", stops.size() <= 1 ? "No other stops yet: find a Travel Master on the road and talk to them."
            : "You are at " + (at == null ? "a caravan stop" : at.name) + ". Pick where to ride.");
        // the roads between the stops you know (the real road, ring roads and all; 2026-12-20: the map was empty)
        List<List<int[]>> roads = new ArrayList<>();
        for (int a = 0; a < stops.size(); a++) {
            for (int b = a + 1; b < stops.size(); b++) {
                List<int[]> r = RpgPlugin.get().route(stops.get(a), stops.get(b));
                if (r.size() >= 2) roads.add(r);
            }
        }
        // bounds over stops + roads, then one scale for both axes so the roads keep their shape (west left, north up)
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (String id : stops) {
            Content.Place p = place(e, id);
            if (p == null) continue;
            minX = Math.min(minX, p.x); maxX = Math.max(maxX, p.x); minZ = Math.min(minZ, p.z); maxZ = Math.max(maxZ, p.z);
        }
        for (List<int[]> r : roads) for (int[] q : r) {
            minX = Math.min(minX, q[0]); maxX = Math.max(maxX, q[0]); minZ = Math.min(minZ, q[2]); maxZ = Math.max(maxZ, q[2]);
        }
        // usable area for the stops' centres: a whole button must fit either side
        int x0 = MARGIN + BTN_W / 2, x1 = MAP_W - MARGIN - BTN_W / 2, y0 = MARGIN + BTN_H / 2, y1 = MAP_H - MARGIN - STOP_H + BTN_H / 2;
        double scale = Math.min((x1 - x0) / Math.max(1, maxX - minX), (y1 - y0) / Math.max(1, maxZ - minZ));
        double offX = (x0 + x1) / 2.0 - (minX + maxX) / 2.0 * scale, offZ = (y0 + y1) / 2.0 - (minZ + maxZ) / 2.0 * scale;
        ui.clear("#Map");
        int i = 0;
        for (List<int[]> r : roads) {
            int step = Math.max(1, r.size() / MAX_DOTS);
            for (int k = 0; k < r.size(); k += step) {
                place(ui, "#Map[" + i++ + "]", DOT_UI, (int) Math.round(offX + r.get(k)[0] * scale) - DOT / 2,
                    (int) Math.round(offZ + r.get(k)[2] * scale) - DOT / 2, DOT, DOT);
            }
        }
        for (String id : stops) {
            Content.Place p = place(e, id);
            if (p == null) continue;
            // the button's centre sits on the stop (stops are appended after the dots, so they draw on top)
            int cx = stops.size() == 1 ? MAP_W / 2 : (int) Math.round(offX + p.x * scale);
            int cy = stops.size() == 1 ? MAP_H / 2 : (int) Math.round(offZ + p.z * scale);
            String sel = "#Map[" + i + "]";
            place(ui, sel, STOP, cx - BTN_W / 2, cy - BTN_H / 2, BTN_W, STOP_H);
            String name = e.content().travel.get(id).name;
            boolean isHere = id.equals(here);
            ui.set(sel + " #Stop.Text", name);
            ui.set(sel + " #HereTag.Text", isHere ? "you are here" : "");
            if (!isHere) events.addEventBinding(CustomUIEventBindingType.Activating, sel + " #Stop", EventData.of(Data.ACTION, id), false);
            i++;
        }
        events.addEventBinding(CustomUIEventBindingType.Activating, "#Close", EventData.of(Data.ACTION, "close"), false);
    }

    /** Appends one child to #Map at a pixel position (like the vanilla Memories page places its markers). */
    private static void place(UICommandBuilder ui, String sel, String file, int left, int top, int w, int h) {
        ui.append("#Map", file);
        Anchor a = new Anchor();
        a.setLeft(Value.of(left));
        a.setTop(Value.of(top));
        a.setWidth(Value.of(w));
        a.setHeight(Value.of(h));
        ui.setObject(sel + ".Anchor", a);
    }

    private static Content.Place place(GameEngine e, String stopId) {
        Content.TravelStop s = e == null ? null : e.content().travel.get(stopId);
        return s == null ? null : e.content().places.get(s.place);
    }

    @Override
    public void handleDataEvent(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull Data data) {
        Player player = store.getComponent(ref, Player.getComponentType());
        if (player == null) return;
        player.getPageManager().setPage(ref, store, Page.None);
        if (data.action != null && !data.action.equals("close")) RpgPlugin.get().travel(playerRef, here, data.action);
    }

    public static final class Data {
        static final String ACTION = "Action";
        public static final BuilderCodec<Data> CODEC = BuilderCodec.builder(Data.class, Data::new)
            .append(new KeyedCodec<>(ACTION, Codec.STRING), (d, s) -> d.action = s, d -> d.action).add()
            .build();
        private String action;
    }
}
