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
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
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
 * Master's stop gets a pin, but stops you haven't unlocked are greyed out and can't be picked. The roads between
 * unlocked stops are drawn on top, each stop's name sits above its pin, and a blue square marks you.
 * A mod window gets no drag or mouse-wheel events, so the view is moved with buttons (zoom - / +, pan < ^ v >);
 * each click redraws the window at the new view without closing it.
 */
public final class TravelPage extends InteractiveCustomUIPage<TravelPage.Data> {
    static final String LAYOUT = "HytaleRPG/Travel.ui", STOP = "HytaleRPG/TravelStop.ui", DOT_UI = "HytaleRPG/TravelRoadDot.ui",
        PIN_UI = "HytaleRPG/TravelPin.ui", PIN_LOCKED_UI = "HytaleRPG/TravelPinLocked.ui", CELL_UI = "HytaleRPG/TravelMapCell.ui",
        YOU_UI = "HytaleRPG/TravelYou.ui";
    /** The map area inside its border (Travel.ui: 608x368 minus padding 4), one stop (TravelStop.ui), a road dot, a pin. */
    static final int MAP_W = 600, MAP_H = 360, BTN_W = 160, STOP_H = 52, DOT = 9, PIN = 14, YOU = 12, MARGIN = 12;
    /** One sample of world-map colour, in window pixels (a row of the same colour is one wide patch). */
    static final int CELL = 8;
    /** Most road dots drawn for one road, and the zoom range (powers of two around "everything fits"). */
    static final int MAX_DOTS = 90, ZOOM_MIN = -2, ZOOM_MAX = 4;
    /** Pan step: this share of the window. */
    static final double PAN = 0.4;

    private final String here;
    /** The view, kept while the window is open: world point at the centre and zoom step (0 = all stops fit). */
    private double centreX = Double.NaN, centreZ = Double.NaN, fitScale = 1;
    private int zoom;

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
        if (Double.isNaN(centreX)) fitView(e, all, roads);
        double scale = fitScale * Math.pow(2, zoom);
        double offX = MAP_W / 2.0 - centreX * scale, offZ = MAP_H / 2.0 - centreZ * scale;

        ui.clear("#Map");
        int i = 0;
        World world = store.getExternalData().getWorld();
        MapMemory memory = RpgPlugin.get().mapMemory();
        if (world != null && memory != null) i = paintExplored(ui, memory, world, scale, offX, offZ, i);
        for (List<int[]> r : roads) {
            int step = Math.max(1, (int) Math.round(r.size() / (MAX_DOTS * Math.max(1.0, Math.pow(2, zoom)))));
            for (int k = 0; k < r.size(); k += step) {
                int x = (int) Math.round(offX + r.get(k)[0] * scale) - DOT / 2, y = (int) Math.round(offZ + r.get(k)[2] * scale) - DOT / 2;
                if (inside(x, y, DOT, DOT)) place(ui, "#Map[" + i++ + "]", DOT_UI, x, y, DOT, DOT);
            }
        }
        TransformComponent me = store.getComponent(ref, TransformComponent.getComponentType());
        if (me != null) {
            int x = (int) Math.round(offX + me.getPosition().x() * scale) - YOU / 2, y = (int) Math.round(offZ + me.getPosition().z() * scale) - YOU / 2;
            if (inside(x, y, YOU, YOU)) place(ui, "#Map[" + i++ + "]", YOU_UI, x, y, YOU, YOU);
        }
        for (String id : all) {
            Content.Place p = place(e, id);
            if (p == null) continue;
            int cx = (int) Math.round(offX + p.x * scale), cy = (int) Math.round(offZ + p.z * scale);
            if (!inside(cx - PIN / 2, cy - PIN / 2, PIN, PIN)) continue;        // off this view: pan to it
            boolean open = unlocked.contains(id), isHere = id.equals(here);
            place(ui, "#Map[" + i++ + "]", open ? PIN_UI : PIN_LOCKED_UI, cx - PIN / 2, cy - PIN / 2, PIN, PIN);
            // the name block sits above the pin (below it near the top edge), kept inside the map
            int bx = Math.max(0, Math.min(MAP_W - BTN_W, cx - BTN_W / 2));
            int by = cy - PIN / 2 - 2 - STOP_H;
            if (by < 0) by = cy + PIN / 2 + 2;
            String sel = "#Map[" + i + "]";
            place(ui, sel, STOP, bx, Math.min(by, MAP_H - STOP_H), BTN_W, STOP_H);
            ui.set(sel + " #Stop.Text", e.content().travel.get(id).name);
            ui.set(sel + " #HereBox.Visible", isHere || !open);
            ui.set(sel + " #HereTag.Text", isHere ? "you are here" : open ? "" : "not unlocked yet");
            if (!open) ui.set(sel + " #Stop.Disabled", true);
            if (open && !isHere) events.addEventBinding(CustomUIEventBindingType.Activating, sel + " #Stop", EventData.of(Data.ACTION, id), false);
            i++;
        }
        ui.set("#ZoomIn.Disabled", zoom >= ZOOM_MAX);
        ui.set("#ZoomOut.Disabled", zoom <= ZOOM_MIN);
        for (String[] b : new String[][] {{"#ZoomIn", "zoom:in"}, {"#ZoomOut", "zoom:out"}, {"#PanW", "pan:w"}, {"#PanN", "pan:n"},
                                          {"#PanS", "pan:s"}, {"#PanE", "pan:e"}}) {
            events.addEventBinding(CustomUIEventBindingType.Activating, b[0], EventData.of(Data.ACTION, b[1]), false);
        }
        events.addEventBinding(CustomUIEventBindingType.Activating, "#OpenMap", EventData.of(Data.ACTION, "worldmap"), false);
        events.addEventBinding(CustomUIEventBindingType.Activating, "#Close", EventData.of(Data.ACTION, "close"), false);
    }

    /** First open: centre on everything (all stops + known roads) at the scale where it all fits. */
    private void fitView(GameEngine e, List<String> all, List<List<int[]>> roads) {
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (String id : all) {
            Content.Place p = place(e, id);
            if (p == null) continue;
            minX = Math.min(minX, p.x); maxX = Math.max(maxX, p.x); minZ = Math.min(minZ, p.z); maxZ = Math.max(maxZ, p.z);
        }
        for (List<int[]> r : roads) for (int[] q : r) {
            minX = Math.min(minX, q[0]); maxX = Math.max(maxX, q[0]); minZ = Math.min(minZ, q[2]); maxZ = Math.max(maxZ, q[2]);
        }
        if (minX > maxX) { minX = maxX = 0; minZ = maxZ = 0; }
        // room for half a button either side and a name block above the top pin
        double w = MAP_W - 2.0 * MARGIN - BTN_W, h = MAP_H - 2.0 * MARGIN - STOP_H - PIN;
        fitScale = Math.min(w / Math.max(64, maxX - minX), h / Math.max(64, maxZ - minZ));
        centreX = (minX + maxX) / 2.0;
        centreZ = (minZ + maxZ) / 2.0 - (STOP_H / 2.0) / fitScale;          // nudge down: names sit above pins
        zoom = 0;
    }

    private static boolean inside(int x, int y, int w, int h) {
        return x >= 0 && y >= 0 && x + w <= MAP_W && y + h <= MAP_H;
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
        if (player == null || data.action == null) return;
        // map controls: change the view and redraw, the window stays open
        if (data.action.startsWith("zoom:") || data.action.startsWith("pan:")) {
            double scale = fitScale * Math.pow(2, zoom);
            switch (data.action) {
                case "zoom:in" -> zoom = Math.min(ZOOM_MAX, zoom + 1);
                case "zoom:out" -> zoom = Math.max(ZOOM_MIN, zoom - 1);
                case "pan:w" -> centreX -= PAN * MAP_W / scale;
                case "pan:e" -> centreX += PAN * MAP_W / scale;
                case "pan:n" -> centreZ -= PAN * MAP_H / scale;
                case "pan:s" -> centreZ += PAN * MAP_H / scale;
                default -> { }
            }
            rebuild();
            return;
        }
        if (data.action.equals("worldmap")) {               // the real map with the stops pinned (TravelMarkerProvider)
            RpgPlugin.get().openRouteMap(ref, store, playerRef, here);
            return;
        }
        player.getPageManager().setPage(ref, store, Page.None);
        if (data.action.equals("close")) return;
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
