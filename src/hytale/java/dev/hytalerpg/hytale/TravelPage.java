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
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.GameEngine;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nonnull;

/**
 * The travel window (djsaintg 2026-12-19, WoW flight-master style), placed by the stops' real positions (west left,
 * north up); clicking a stop starts the ride. Children are placed on #Map like the vanilla Memories page places its
 * markers (an Anchor on each appended child).
 *
 * 2026-12-23 (djsaintg): it's a small copy of the WORLD MAP. The background is the map tiles this player has
 * actually explored (MapMemory, the same tiles the world map shows); unexplored land stays blank. Every Travel
 * Master's stop gets a pin, but stops you haven't unlocked (talked to their Travel Master) are greyed out and can't be
 * picked. The roads between unlocked stops are drawn on top (dark rim, light centre) and each stop's name sits above
 * its pin, so the road stays visible.
 */
public final class TravelPage extends InteractiveCustomUIPage<TravelPage.Data> {
    static final String LAYOUT = "HytaleRPG/Travel.ui", STOP = "HytaleRPG/TravelStop.ui", DOT_UI = "HytaleRPG/TravelRoadDot.ui",
        PIN_UI = "HytaleRPG/TravelPin.ui", PIN_LOCKED_UI = "HytaleRPG/TravelPinLocked.ui", CELL_UI = "HytaleRPG/TravelMapCell.ui";
    /** The map area inside its border (Travel.ui: 608x368 minus padding 4), one stop (TravelStop.ui), a road dot, a pin. */
    static final int MAP_W = 600, MAP_H = 360, BTN_W = 160, STOP_H = 52, DOT = 9, PIN = 14, MARGIN = 12;
    /** One sample of world-map colour, in window pixels (a row of the same colour is one wide patch). */
    static final int CELL = 12;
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
        List<String> all = e == null ? List.of() : new ArrayList<>(e.content().travel.keySet());
        List<String> unlocked = e == null ? List.of() : e.unlockedStops(RpgPlugin.get().players().get(playerRef.getUuid()));
        Content.TravelStop at = e == null ? null : e.content().travel.get(here);
        ui.set("#Heading.Text", "Caravan Routes");
        ui.set("#Hint.Text", unlocked.size() <= 1 ? "No other stops yet: find a Travel Master on the road and talk to them."
            : "You are at " + (at == null ? "a caravan stop" : at.name) + ". Pick where to ride.");
        // the roads between the stops you've unlocked (the real road, ring roads and all)
        List<List<int[]>> roads = new ArrayList<>();
        for (int a = 0; a < unlocked.size(); a++) {
            for (int b = a + 1; b < unlocked.size(); b++) {
                List<int[]> r = RpgPlugin.get().route(unlocked.get(a), unlocked.get(b));
                if (r.size() >= 2) roads.add(r);
            }
        }
        // bounds over every stop + those roads (so the map doesn't jump as stops unlock), one scale for both axes
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (String id : all) {
            Content.Place p = place(e, id);
            if (p == null) continue;
            minX = Math.min(minX, p.x); maxX = Math.max(maxX, p.x); minZ = Math.min(minZ, p.z); maxZ = Math.max(maxZ, p.z);
        }
        for (List<int[]> r : roads) for (int[] q : r) {
            minX = Math.min(minX, q[0]); maxX = Math.max(maxX, q[0]); minZ = Math.min(minZ, q[2]); maxZ = Math.max(maxZ, q[2]);
        }
        // usable area for the pins: the name block (above the pin) and half a button either side must fit
        int x0 = MARGIN + BTN_W / 2, x1 = MAP_W - MARGIN - BTN_W / 2, y0 = MARGIN + STOP_H + PIN / 2 + 2, y1 = MAP_H - MARGIN - PIN / 2;
        double scale = Math.min((x1 - x0) / Math.max(1, maxX - minX), (y1 - y0) / Math.max(1, maxZ - minZ));
        double offX = (x0 + x1) / 2.0 - (minX + maxX) / 2.0 * scale, offZ = (y0 + y1) / 2.0 - (minZ + maxZ) / 2.0 * scale;
        boolean onePlace = all.size() <= 1;
        ui.clear("#Map");
        int i = 0;
        World world = store.getExternalData().getWorld();
        MapMemory memory = RpgPlugin.get().mapMemory();
        if (world != null && memory != null && !onePlace) i = paintExplored(ui, memory, world, scale, offX, offZ, i);
        for (List<int[]> r : roads) {
            int step = Math.max(1, r.size() / MAX_DOTS);
            for (int k = 0; k < r.size(); k += step) {
                place(ui, "#Map[" + i++ + "]", DOT_UI, (int) Math.round(offX + r.get(k)[0] * scale) - DOT / 2,
                    (int) Math.round(offZ + r.get(k)[2] * scale) - DOT / 2, DOT, DOT);
            }
        }
        for (String id : all) {
            Content.Place p = place(e, id);
            if (p == null) continue;
            boolean open = unlocked.contains(id), isHere = id.equals(here);
            // a pin on the stop itself, the name block just above it (appended after the dots, so they draw on top)
            int cx = onePlace ? MAP_W / 2 : (int) Math.round(offX + p.x * scale);
            int cy = onePlace ? MAP_H / 2 : (int) Math.round(offZ + p.z * scale);
            place(ui, "#Map[" + i++ + "]", open ? PIN_UI : PIN_LOCKED_UI, cx - PIN / 2, cy - PIN / 2, PIN, PIN);
            String sel = "#Map[" + i + "]";
            place(ui, sel, STOP, cx - BTN_W / 2, cy - PIN / 2 - 2 - STOP_H, BTN_W, STOP_H);
            ui.set(sel + " #Stop.Text", e.content().travel.get(id).name);
            ui.set(sel + " #HereBox.Visible", isHere || !open);
            ui.set(sel + " #HereTag.Text", isHere ? "you are here" : open ? "" : "not unlocked yet");
            if (!open) ui.set(sel + " #Stop.Disabled", true);
            if (open && !isHere) events.addEventBinding(CustomUIEventBindingType.Activating, sel + " #Stop", EventData.of(Data.ACTION, id), false);
            i++;
        }
        events.addEventBinding(CustomUIEventBindingType.Activating, "#Close", EventData.of(Data.ACTION, "close"), false);
    }

    /**
     * Paints what this player has explored of the world map behind everything: one {@link #CELL}-pixel sample per
     * patch, a row of the same colour merged into one wide patch; unexplored samples stay the blank map background.
     * Returns the next #Map child index.
     */
    private int paintExplored(UICommandBuilder ui, MapMemory memory, World world, double scale, double offX, double offZ, int i) {
        int cols = MAP_W / CELL, rows = MAP_H / CELL;
        for (int row = 0; row < rows; row++) {
            int runColour = -1, runStart = 0;
            for (int col = 0; col <= cols; col++) {
                int colour = -1;
                if (col < cols) {
                    int wx = (int) Math.floor((col * CELL + CELL / 2.0 - offX) / scale);
                    int wz = (int) Math.floor((row * CELL + CELL / 2.0 - offZ) / scale);
                    colour = memory.colourAt(playerRef.getUuid(), world, wx, wz);
                }
                if (colour != runColour) {
                    if (runColour != -1) {
                        String sel = "#Map[" + i++ + "]";
                        place(ui, sel, CELL_UI, runStart * CELL, row * CELL, (col - runStart) * CELL, CELL);
                        ui.set(sel + ".Background", String.format("#%06x", runColour));
                    }
                    runColour = colour;
                    runStart = col;
                }
            }
        }
        return i;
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
        if (data.action == null || data.action.equals("close")) return;
        // only stops this player has unlocked (locked pins have no click, but never trust the client)
        GameEngine e = RpgPlugin.get().engine();
        if (e == null || !e.unlockedStops(RpgPlugin.get().players().get(playerRef.getUuid())).contains(data.action)) return;
        RpgPlugin.get().travel(playerRef, here, data.action);
    }

    public static final class Data {
        static final String ACTION = "Action";
        public static final BuilderCodec<Data> CODEC = BuilderCodec.builder(Data.class, Data::new)
            .append(new KeyedCodec<>(ACTION, Codec.STRING), (d, s) -> d.action = s, d -> d.action).add()
            .build();
        private String action;
    }
}
