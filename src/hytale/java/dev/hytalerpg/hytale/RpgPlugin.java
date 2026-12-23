package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.event.events.player.PlayerDisconnectEvent;
import com.hypixel.hytale.server.core.event.events.player.PlayerReadyEvent;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.npc.NPCPlugin;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.ContentLoader;
import dev.hytalerpg.core.Effect;
import dev.hytalerpg.core.GameEngine;
import dev.hytalerpg.core.PlayerState;
import dev.hytalerpg.core.PlayerStore;
import dev.hytalerpg.hytale.npc.BuilderRpgTalkAction;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.annotation.Nonnull;
import org.joml.Vector3d;

/**
 * Hytale RPG plugin. The rules live in {@link GameEngine} (plain Java, unit-tested); this class wires
 * it to Hytale: player join/leave, NPC talk (F key), kills, a once-a-second tick for zones/leash/
 * quest mobs, the town build, and carrying out the engine's {@link Effect}s.
 */
public final class RpgPlugin extends JavaPlugin {
    public static final String CONTENT = "brightvale";
    private static RpgPlugin instance;
    static {
        // before Endless Leveling installs its spotlight (it reads this once): no "Fall of Orbis: /join server" banner
        System.setProperty("endless.spotlight.enabled", "false");
    }

    private PlayerStore players;
    private Anchor anchor;
    private volatile GameEngine engine;
    private Spawner spawner;
    private MapMemory mapMemory;
    private EffectRunner effects;
    private EndlessLeveling el;
    /** last seen EL skill points per player (to notice "spent a point" for the tutorial) */
    private final Map<UUID, Integer> elPoints = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerRef> online = new ConcurrentHashMap<>();
    private ScheduledFuture<?> ticker;
    private ScheduledFuture<?> autosave;
    private ScheduledFuture<?> taxiTicker;
    private volatile long lastTaxiTick;

    public RpgPlugin(@Nonnull JavaPluginInit init) {
        super(init);
        instance = this;
    }

    public static RpgPlugin get() {
        return instance;
    }

    @Override
    protected void setup() {
        players = new PlayerStore(getDataDirectory());
        anchor = Anchor.load(getDataDirectory());
        spawner = new Spawner(getDataDirectory(), getLogger());
        mapMemory = new MapMemory(getDataDirectory(), getLogger());
        overheads = new Overheads(getLogger());
        spawner.setOverheads(overheads);
        effects = new EffectRunner(this);
        el = new EndlessLeveling(getLogger());
        // F-key on our townsfolk runs this NPC action (see Server/NPC/Roles/Rpg_Townsfolk.json)
        NPCPlugin.get().registerCoreComponentType("RpgTalk", BuilderRpgTalkAction::new);
        // the bow's reload step, quiver first (our asset pack points the vanilla reload at it)
        getCodecRegistry(com.hypixel.hytale.server.core.modules.interaction.interaction.config.Interaction.CODEC)
            .register(QuiverAmmoInteraction.TYPE, QuiverAmmoInteraction.class, QuiverAmmoInteraction.CODEC);
        getCodecRegistry(com.hypixel.hytale.server.core.modules.interaction.interaction.config.Interaction.CODEC)
            .register(EquipBagInteraction.TYPE, EquipBagInteraction.class, EquipBagInteraction.CODEC);
        MmoGuide.register(this, getLogger());   // MMO Skill Tree's guide on our square (if it's installed)
        getCommandRegistry().registerCommand(new RpgCommand(this));
        getCommandRegistry().registerCommand(new TuneCommand());
        emptyElKits();
        getCommandRegistry().registerCommand(new RedoCommand());
        getCommandRegistry().registerCommand(new RideCommand());
        getEventRegistry().registerGlobal(PlayerReadyEvent.class, this::onPlayerReady);
        getEventRegistry().registerGlobal(PlayerDisconnectEvent.class, this::onPlayerDisconnect);
        getEventRegistry().registerGlobal(com.hypixel.hytale.server.core.event.events.player.PlayerMouseButtonEvent.class, toolbelt::onMouse);
        // hotkeys (our Server/InputActions assets; players rebind them in Settings > Controls)
        // WoW-style windows (djsaintg 2026-12-17): each key opens one window; with Endless Leveling they're its own
        // pages, opened through its page commands (/lvl profile, attributes, classes, augments, dungeons)
        window("HytaleRPG_Character", "profile", "character");
        window("HytaleRPG_Talents", "attributes", "talents");
        window("HytaleRPG_Class", "classes", "identity");
        window("HytaleRPG_Augments", "augments", null);
        window("HytaleRPG_Dungeons", "dungeons", null);
        registerInputAction(com.hypixel.hytale.server.core.event.events.player.PlayerInputActionEvent.Started.class,
            "HytaleRPG_QuestLog", ev -> RpgCommand.printQuests(this, ev.getPlayerRefComponent()));
        registerInputAction(com.hypixel.hytale.server.core.event.events.player.PlayerInputActionEvent.Started.class,
            "HytaleRPG_Bags", ev -> {
                Ref<EntityStore> r = ev.getPlayerRef();
                if (r != null && r.isValid() && engine != null) {
                    ev.getPlayer().getPageManager().openCustomPage(r, r.getStore(), new BagsPage(ev.getPlayerRefComponent()));
                }
            });
        getEntityStoreRegistry().registerSystem(new KillSystem(this));
        getEntityStoreRegistry().registerSystem(new CraftSystem(this));
        getEntityStoreRegistry().registerSystem(inn.new DoorLock());
        getEntityStoreRegistry().registerSystem(new DamageBoostSystem(this));
        getEntityStoreRegistry().registerSystem(new NavTickSystem(this));
        if (anchor.isSet()) {
            loadEngine();
        }
    }

    @Override
    protected void start() {
        // Other plugins are set up by now: hand leveling to Endless Leveling if it's installed.
        el.detect();
        el.useNativeInventory(getDataDirectory().getParent().resolve("Airijko_EndlessLevelingCore/server-overrides.json"));
        el.reloadRoster(getDataDirectory().getParent().resolve("Airijko_EndlessLevelingCore/data/onboarding"));   // emptied kits apply this boot too
        el.quietExtras(String.valueOf(getIdentifier()));   // no Fall of Orbis banner, no EL daily quests (djsaintg 2026-12-20)
        MmoSkills.register(getLogger());
        MmoQuests.bind(getLogger());       // MMO Skill Tree's quests in our quest window, its tracker off   // combat skill level-ups refill health + mana (MMO Skill Tree)
        GameEngine e0 = engine;
        if (e0 != null) {
            e0.setExternalLeveling(el.active());
            registerZoneLevels(e0);
        }
        ticker = getTaskRegistry().scheduleWithFixedDelay(this::tick, 1, 1, TimeUnit.SECONDS);
        // the caravan taxi moves its carts 20 times a second
        taxiTicker = getTaskRegistry().scheduleWithFixedDelay(() -> {
            long now = System.nanoTime();
            double dt = lastTaxiTick == 0 ? 0.05 : Math.min(0.25, (now - lastTaxiTick) / 1e9);
            lastTaxiTick = now;
            World w = defaultWorld();
            if (w != null) w.execute(() -> {
                try {
                    taxi.tick(w, dt);
                } catch (RuntimeException ex) {
                    getLogger().atWarning().withCause(ex).log("Taxi tick failed");
                }
            });
        }, 50, 50, TimeUnit.MILLISECONDS);
        autosave = getTaskRegistry().scheduleWithFixedDelay(players::saveAll, 60, 60, TimeUnit.SECONDS);
        Validation.logStartupChecks(this);
        getLogger().atInfo().log("Gear: %s", Validation.gearStatus());
        if (System.getProperty("hytalerpg.selftest") != null) {
            getTaskRegistry().schedule(this::selfTest, 8, TimeUnit.SECONDS);
        }
    }

    /**
     * Headless check (start the server with -Dhytalerpg.selftest): builds Fairford at 0,0, spawns the
     * townsfolk and every quest mob group, then logs what exists. Never runs in normal play.
     */
    private void selfTest() {
        World world = defaultWorld();
        if (world == null || world.getChunkStore().getLoader() == null) {
            // a fresh universe can take minutes to boot: try again until the world can load chunks
            getLogger().atInfo().log("SELFTEST: world not ready yet, retrying in 5 s");
            getTaskRegistry().schedule(this::selfTest, 5, TimeUnit.SECONDS);
            return;
        }
        getLogger().atInfo().log("SELFTEST: building Fairford in world %s", world.getName());
        int[] at = {0, 100, 0};
        String pos = System.getProperty("hytalerpg.selftest.pos");   // e.g. "176,119,-20"
        if (pos != null) {
            String[] p = pos.split(",");
            for (int i = 0; i < 3; i++) at[i] = Integer.parseInt(p[i].trim());
        }
        Consumer<int[]> go = site -> buildTownAt(world, site[0], site[1], site[2], () -> world.execute(() -> {
            GameEngine e = engine;
            if (e == null) {
                getLogger().atSevere().log("SELFTEST: no engine");
                return;
            }
            for (var g : e.content().mobGroups.entrySet()) {
                spawner.spawnGroup(world, e.content(), g.getKey(), g.getValue());
            }
            getTaskRegistry().schedule(() -> world.execute(() -> {
                getLogger().atInfo().log("SELFTEST: anchor %d %d %d, sites %s", anchor.x, anchor.y, anchor.z, anchor.siteY);
                getLogger().atInfo().log("SELFTEST: %s", spawner.describe(world));
                // then the capital (found + built as in play) and the caravans' departure
                new TownBuilder(this, world).findCapitalSite(anchor.x, anchor.y, anchor.z, CAPITAL_DISTANCE,
                    c -> buildCapitalAt(world, c[0], c[1], c[2], () -> {
                        anchor.events.add(CARAVANS_DEPART);
                        anchor.marketQuiet = false;
                        anchor.save();
                        afterDeparture(world);
                        waitForRoads(world, 0, () -> world.execute(() -> {
                            getLogger().atInfo().log("SELFTEST: roads %s, route fairford->capital %d points, back %d, road zones %d",
                                anchor.roads.keySet(), route("fairford", "capital").size(), route("capital", "fairford").size(), anchor.roadZones.size());
                            getLogger().atInfo().log("SELFTEST: capital at %d %d %d, sites %s, departed %s, market quiet %s",
                                anchor.capitalX, anchor.capitalY, anchor.capitalZ, anchor.capitalSiteY, departedSites(), anchor.marketQuiet);
                            GameEngine e2 = engine;
                            if (e2 != null) {
                                Content.Place g = e2.content().places.get("capital_gate");
                                getLogger().atInfo().log("SELFTEST: capital_gate place %s, zones %s", g == null ? "missing" : (int) g.x + " " + (int) g.y + " " + (int) g.z,
                                    e2.content().zones.stream().map(z -> z.id + java.util.Arrays.toString(z.areas.get(0))).toList());
                            }
                            getLogger().atInfo().log("SELFTEST: after departure %s", spawner.describe(world));
                            getLogger().atInfo().log("SELFTEST DONE");
                        }));
                    }));
            }), 15, TimeUnit.SECONDS);
        }));
        // same path as a first join: look for a dry spot starting at the given position
        new TownBuilder(this, world).findSite(at[0], at[1], at[2], go);
    }

    /** Self-test helper: runs {@code then} once the roads are built (or after ~10 minutes). */
    private void waitForRoads(World world, int tries, Runnable then) {
        if (anchor.events.contains(ROADS_BUILT) || tries > 120) {
            then.run();
            return;
        }
        getTaskRegistry().schedule(() -> waitForRoads(world, tries + 1, then), 5, TimeUnit.SECONDS);
    }

    @Override
    protected void shutdown() {
        if (ticker != null) ticker.cancel(false);
        if (taxiTicker != null) taxiTicker.cancel(false);
        taxi.stopAll();
        if (overheads != null) overheads.clearTags();
        if (autosave != null) autosave.cancel(false);
        if (players != null) players.saveAll();
        if (spawner != null) spawner.save();
        if (mapMemory != null) mapMemory.saveAll();
    }

    // ---- content / engine -------------------------------------------------------------------------

    /** Whether this content's "ground" places have had their height set from the world. */
    private volatile boolean groundSnapped;

    /** Puts "ground": true places (out in the wilds) on the world generator's ground there; once per content load. */
    private synchronized void snapGroundPlaces(Content content, World world) {
        if (groundSnapped || content == null || world == null) return;
        for (var pe : content.places.entrySet()) {
            if (!pe.getValue().ground) continue;
            int gy = SpawnTemple.groundAt(world, (int) Math.floor(pe.getValue().x), (int) Math.floor(pe.getValue().z));
            if (gy == Integer.MIN_VALUE) continue;
            pe.getValue().y = gy + 1;
            getLogger().atInfo().log("Place %s stands on the ground at %.0f %.0f %.0f", pe.getKey(), pe.getValue().x, pe.getValue().y, pe.getValue().z);
        }
        groundSnapped = true;
    }

    /** (Re)loads the content file and anchors it at the town position. */
    public synchronized void loadEngine() {
        try {
            Content content = ContentLoader.loadOrExport(getDataDirectory(), CONTENT, msg -> getLogger().atInfo().log("%s", msg));
            for (String problem : ContentLoader.validate(content)) {
                getLogger().atWarning().log("Content problem: %s", problem);
            }
            for (String m : dev.hytalerpg.core.TownPlan.syncPlaces(content)) {
                getLogger().atInfo().log("Place follows the town plan: %s", m);
            }
            ContentLoader.anchor(content, anchor.x, anchor.y, anchor.z);
            groundSnapped = false;
            snapGroundPlaces(content, defaultWorld());   // no world yet at server start: done again on the first join
            if (!anchor.gatewaySet) {
                World gw = defaultWorld();
                int[] g = gw == null ? null : SpawnTemple.findGateway(gw);
                if (g != null) {
                    anchor.gatewayX = g[0];
                    anchor.gatewayY = g[1];
                    anchor.gatewayZ = g[2];
                    anchor.gatewaySet = true;
                    anchor.save();
                    getLogger().atInfo().log("Forgotten Temple Gateway at %d %d %d", g[0], g[1], g[2]);
                }
            }
            if (anchor.gatewaySet) ContentLoader.anchor(content, "gateway", anchor.gatewayX, anchor.gatewayY, anchor.gatewayZ);
            else getLogger().atInfo().log("Forgotten Temple Gateway not found yet (the world may not be up); retrying once it is");
            anchor.applySiteHeights(content);
            if (anchor.capitalSet) {
                ContentLoader.anchor(content, "capital", anchor.capitalX, anchor.capitalY, anchor.capitalZ);
                anchor.applyCapitalSiteHeights(content);
            } else {
                // not founded yet: its zone would sit at the world's origin
                content.zones.removeIf(z -> "capital".equals(z.town));
            }
            if (!anchor.roadZones.isEmpty()) {
                // the travel roads are a safe zone like Fairford (absolute boxes with their height)
                Content.Zone road = new Content.Zone();
                road.id = "east_road";
                road.name = "The East Road";
                road.minLevel = 1;
                road.maxLevel = 8;
                road.safe = true;
                for (int[] a : anchor.roadZones) road.areas.add(a.clone());
                content.zones.add(road);
            }
            int swapped = dev.hytalerpg.core.LocalWood.apply(content, anchor.localWood);
            if (swapped > 0) getLogger().atInfo().log("Log quest uses the local wood %s (%d text/quest changes)", anchor.localWood, swapped);
            GameEngine fresh = new GameEngine(content);
            fresh.setExternalLeveling(el != null && el.active());
            fresh.setWalkIn(anchor.nearTemple);
            engine = fresh;
            registerZoneLevels(fresh);
        } catch (IOException | RuntimeException e) {
            getLogger().atSevere().withCause(e).log("Could not load RPG content");
        }
    }

    /** Explored world-map memory (the world map keeps what you've seen; the travel window draws from it). */
    MapMemory mapMemory() {
        return mapMemory;
    }

    public GameEngine engine() {
        return engine;
    }

    public PlayerStore players() {
        return players;
    }

    /**
     * The capital inn's rentable rooms in absolute coordinates (empty until the capital with the new inn is built).
     * x/z = capital anchor + {@link dev.hytalerpg.core.CapitalPlan#INN_ROOMS}; heights from the build's sites
     * "{id}_door" / "{id}_bed" (absolute floor heights, as for every capital site).
     */
    public List<InnRoom> innRooms() {
        Anchor a = anchor;
        if (a == null || !a.capitalSet || a.capitalVersion < CAPITAL_VERSION) return List.of();
        List<InnRoom> out = new java.util.ArrayList<>();
        for (dev.hytalerpg.core.CapitalPlan.InnRoomSpec r : dev.hytalerpg.core.CapitalPlan.INN_ROOMS) {
            Integer dy = a.capitalSiteY.get(r.id() + "_door"), by = a.capitalSiteY.get(r.id() + "_bed");
            if (dy == null || by == null) continue;
            int dx = a.capitalX + r.doorX(), dz = a.capitalZ + r.doorZ();
            out.add(new InnRoom(r.id(), r.tier(), List.of(new org.joml.Vector3i(dx, dy, dz), new org.joml.Vector3i(dx, dy + 1, dz)),
                a.capitalX + r.bedX() + 0.5, by, a.capitalZ + r.bedZ() + 0.5));
        }
        return out;
    }

    public Anchor anchor() {
        return anchor;
    }

    public Spawner spawner() {
        return spawner;
    }

    public EffectRunner effects() {
        return effects;
    }

    public EndlessLeveling endlessLeveling() {
        return el;
    }

    /** With Endless Leveling: mobs in each zone get the zone's level range (and quest mobs are pinned). */
    private void registerZoneLevels(GameEngine e) {
        if (el == null || !el.active()) return;
        World world = defaultWorld();
        String worldId = world == null ? "default" : world.getName();
        for (var z : e.content().zones) {
            for (int i = 0; i < z.areas.size(); i++) {
                int[] a = z.areas.get(i);
                double cx = (a[0] + a[2]) / 2.0, cz = (a[1] + a[3]) / 2.0;
                double r = Math.hypot(a[2] - a[0], a[3] - a[1]) / 2.0;
                el.areaLevels("hytalerpg-" + z.id + "-" + i, worldId, cx, cz, r, z.minLevel, z.maxLevel);
            }
        }
    }

    // ---- events -----------------------------------------------------------------------------------

    private void onPlayerReady(@Nonnull PlayerReadyEvent event) {
        try {
            playerReady(event);
        } catch (RuntimeException e) {
            // the event system doesn't always report handler errors: never fail silently
            getLogger().atSevere().withCause(e).log("Hytale RPG: player join failed");
        }
    }

    private void playerReady(@Nonnull PlayerReadyEvent event) {
        Ref<EntityStore> ref = event.getPlayerRef();
        if (!ref.isValid()) {
            // the game can announce "ready" before the player's entity exists (seen in logs, other mods hit it
            // too): the once-a-second sweep in tick() picks the player up as soon as they're really there
            getLogger().atInfo().log("Player ready before their entity exists; joining them as soon as it does");
            return;
        }
        Store<EntityStore> store = ref.getStore();
        PlayerRef playerRef = store.getComponent(ref, PlayerRef.getComponentType());
        if (playerRef == null) {
            getLogger().atInfo().log("Player ready without a PlayerRef yet; joining them as soon as it exists");
            return;
        }
        handleJoin(playerRef, ref, store.getExternalData().getWorld());
    }

    /** Players whose join is queued on a world thread (so the sweep doesn't queue them twice). */
    private final java.util.Set<UUID> joining = ConcurrentHashMap.newKeySet();
    /** True while the first player's join is finding a site and building Fairford. */
    private volatile boolean founding;
    private int guardTicks;

    /** Safety net for the ready-event race: join any player in a world that we haven't joined yet. */
    private void sweepJoins() {
        for (World world : Universe.get().getWorlds().values()) {
            for (PlayerRef pr : world.getPlayerRefs()) {
                UUID id = pr.getUuid();
                if (online.containsKey(id) || !joining.add(id)) continue;
                Ref<EntityStore> ref = pr.getReference();
                if (ref == null || !ref.isValid()) {
                    joining.remove(id);
                    continue;
                }
                world.execute(() -> {
                    try {
                        if (ref.isValid()) handleJoin(pr, ref, world);
                    } catch (RuntimeException e) {
                        getLogger().atSevere().withCause(e).log("Hytale RPG: player join failed");
                    } finally {
                        joining.remove(id);
                    }
                });
            }
        }
    }

    /** A player is really in the world (on its thread): start or continue their story, building the town first if needed. */
    private final QuestMarkerProvider questMarkers = new QuestMarkerProvider(this);
    private final TravelMarkerProvider travelMarkers = new TravelMarkerProvider(this);

    /**
     * A player at a Travel Master looking at the real world map (2026-12-23): the stops are pinned on their map until
     * they walk more than {@link #ROUTE_RANGE} blocks away or {@link #ROUTE_MINUTES} minutes pass.
     */
    record RouteSession(String here, double x, double z, long started) { }
    static final double ROUTE_RANGE = 24;
    static final long ROUTE_MINUTES = 10;
    private final Map<UUID, RouteSession> routeSessions = new ConcurrentHashMap<>();

    RouteSession routeSession(UUID player) {
        return routeSessions.get(player);
    }

    void endRouteSession(UUID player) {
        routeSessions.remove(player);
    }

    /**
     * A Travel Master's routes (and Caravan Routes' "Open world map"): pin the stops on this player's map and open it
     * (world thread). False if it couldn't (then the caller shows Caravan Routes instead).
     */
    boolean openRouteMap(Ref<EntityStore> ref, Store<EntityStore> store, PlayerRef pr, String here) {
        TransformComponent tc = store.getComponent(ref, TransformComponent.getComponentType());
        Player player = store.getComponent(ref, Player.getComponentType());
        if (tc == null || player == null) return false;
        routeSessions.put(pr.getUuid(), new RouteSession(here, tc.getPosition().x(), tc.getPosition().z(), System.currentTimeMillis()));
        player.getPageManager().setPage(ref, store, com.hypixel.hytale.protocol.packets.interface_.Page.Map);
        pr.sendMessage(com.hypixel.hytale.server.core.Message.raw(
            "[RPG] Caravan stops are on your map. Right-click a red wagon wheel to ride there.").color("#e0b85a"));
        return true;
    }

    /** Ends a route session once the player has walked away or it's old (called from the per-player tick). */
    private void checkRouteSession(UUID player, double x, double z) {
        RouteSession s = routeSessions.get(player);
        if (s == null) return;
        double dx = x - s.x(), dz = z - s.z();
        if (dx * dx + dz * dz > ROUTE_RANGE * ROUTE_RANGE
                || System.currentTimeMillis() - s.started() > ROUTE_MINUTES * 60_000) routeSessions.remove(player);
    }
    private final Toolbelt toolbelt = new Toolbelt(this);

    private void handleJoin(PlayerRef playerRef, Ref<EntityStore> ref, World world) {
        if (online.putIfAbsent(playerRef.getUuid(), playerRef) != null) return;   // already joined
        mapMemory.forgetShown(playerRef.getUuid());   // a fresh client map: put the explored tiles back
        try {
            world.getWorldMapManager().addMarkerProvider(QuestMarkerProvider.KEY, questMarkers);
            world.getWorldMapManager().addMarkerProvider(TravelMarkerProvider.KEY, travelMarkers);
        } catch (RuntimeException ex) {
            getLogger().atWarning().withCause(ex).log("Could not add quest markers to the map");
        }
        Store<EntityStore> store = ref.getStore();
        effects.forgetHud(playerRef.getUuid());
        if (!anchor.isSet()) {
            if (founding) return;   // another player's join is already building it; they join after via the build callback
            founding = true;
            // First player ever: the town goes near where they stand (the world spawn), on dry land.
            TransformComponent t = store.getComponent(ref, TransformComponent.getComponentType());
            Vector3d pos = t == null ? new Vector3d(0, 100, 0) : t.getPosition();
            getLogger().atInfo().log("First join in world %s at %.1f %.1f %.1f: finding a dry spot for Fairford", world.getName(), pos.x(), pos.y(), pos.z());
            playerRef.sendMessage(com.hypixel.hytale.server.core.Message.raw("Fairford is being founded nearby... this can take a minute.").color("#e8c170"));
            new TownBuilder(this, world).findSite((int) Math.floor(pos.x()), (int) Math.floor(pos.y()), (int) Math.floor(pos.z()),
                at -> buildTownAt(world, at[0], at[1], at[2], () -> {
                    founding = false;
                    for (PlayerRef p : online.values()) join(p);
                    getTaskRegistry().schedule(() -> ensureCapital(world), CAPITAL_DELAY_S, TimeUnit.SECONDS);
                }));
            return;
        }
        if (engine == null) loadEngine();
        if (engine != null) snapGroundPlaces(engine.content(), world);
        if (!anchor.suppressor) {
            // towns built before the safe-zone update: add the spawn suppressor now
            try {
                TownGuard.placeSuppressor(world, anchor.x, anchor.y, anchor.z);
                anchor.suppressor = true;
                anchor.save();
                getLogger().atInfo().log("Added Fairford's spawn suppressor");
            } catch (RuntimeException ex) {
                getLogger().atWarning().withCause(ex).log("Could not place the town's spawn suppressor");
            }
        }
        placeTowerSuppressor(world);
        fillLootChests(world);
        scanWoodOnce(world);
        getLogger().atInfo().log("Player joined; Fairford is at %d %d %d", anchor.x, anchor.y, anchor.z);
        join(playerRef);
        afterDeparture(world);
        if (anchor.rideWaiting && capitalBuilt()) rideOut(playerRef);
        // the capital is built quietly in the background while the player is busy in Fairford
        getTaskRegistry().schedule(() -> ensureCapital(world), CAPITAL_DELAY_S, TimeUnit.SECONDS);
    }

    // ---- the capital and the caravans' departure (djsaintg 2026-12-19) --------------------------------

    /** Blocks east of Fairford the capital is looked for (the story's "road east"). */
    static final int CAPITAL_DISTANCE = 600;
    /** Seconds after a join before the background build starts (Fairford's own work goes first). */
    static final int CAPITAL_DELAY_S = 20;
    public static final String CAPITAL_BUILT = "capital_built";
    public static final String CARAVANS_DEPART = "caravans_depart";
    public static final String ROADS_BUILT = "roads_built";
    /** World event: the Trork Chieftain (the gateway golem) was beaten for the gateway quest; it's removed if it respawns. */
    public static final String GATEWAY_BOSS_DEFEATED = "gateway_boss_defeated";

    /** Camp group -> when it first came up short (ms), for the ambient refill delay. */
    private final Map<String, Long> campShortSince = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Ambient camps (e.g. the Trork camp) top themselves up: missing members respawn {@code respawnSeconds} after
     * the camp came up short, only while a player is within 160 blocks and none closer than 32 (no popping in
     * under your nose). Bosses never refill. World thread.
     */
    private void refillCamps(World w, GameEngine e, java.util.List<Vector3d> near) {
        long now = System.currentTimeMillis();
        for (var en : e.content().mobGroups.entrySet()) {
            Content.MobGroup g = en.getValue();
            if (!g.ambient || g.boss) continue;
            int missing = g.count - spawner.aliveCount(en.getKey());
            if (missing <= 0) {
                campShortSince.remove(en.getKey());
                continue;
            }
            long since = campShortSince.computeIfAbsent(en.getKey(), k -> now);
            if (now - since < g.respawnSeconds * 1000L) continue;
            Content.Place p = e.content().places.get(g.place);
            if (p == null) continue;
            double closest = Double.MAX_VALUE;
            for (Vector3d v : near) closest = Math.min(closest, Math.hypot(v.x() - p.x, v.z() - p.z));
            if (closest > 160 || closest < 32) continue;
            spawner.topUp(w, e.content(), en.getKey(), g, missing);
            campShortSince.remove(en.getKey());
            getLogger().atInfo().log("Camp %s: %d respawned", en.getKey(), missing);
        }
    }
    /**
     * 2 = the whole city (step 1 built only the gate); 3 = keep hall without the tower walls inside it, canal bridge
     * rails on the deck (2026-12-20). Older capitals are rebuilt in place on the next join.
     */
    static final int CAPITAL_VERSION = 16;   // 16 (2026-12-23): windows + banners behind the dais at the dais level.     // 15 (2026-12-23): rebuild with the two-pass writer (tall furniture on a section line).   // 14: Regent's Hall + apartment in rooms, mithril guards, runner, throne + side desk.   // 10 (2026-12-23): lantern arms are deadwood beams.   // 9 (2026-12-23): Cinder Row alleys walkable, lanterns on the walls.   // 8 (2026-12-23): hanging signs straight above their doors.   // 7 (2026-12-20): hanging shop signs.   // 6 (2026-12-20): inn tables moved, flight B two wide, corner rails (inn + guild).   // 5 (2026-12-20): specialist shops in houses across the city, Cinder Row (the slums).   // 4 (2026-12-20): the 3-storey inn with rooms to rent, the 2-storey artisans' guild
    private volatile boolean buildingRoads;
    final Taxi taxi = new Taxi(this);
    /** Floating quest markers + the title line under townsfolk names. */
    Overheads overheads;   // made in setup(), once the logger is ready
    private volatile boolean buildingCapital;

    public boolean capitalBuilt() {
        return anchor.events.contains(CAPITAL_BUILT);
    }

    /** The places of the NPCs who have left (their market stalls are laid out empty). */
    public java.util.Set<String> departedSites() {
        GameEngine e = engine;
        java.util.Set<String> out = new java.util.HashSet<>();
        if (e == null) return out;
        for (Content.Npc n : e.content().npcs.values()) {
            if (!n.present(anchor.events)) out.add(n.place);
        }
        return out;
    }

    /** Finds a site for the capital and builds it, once, in the background. Safe to call any time. */
    public synchronized void ensureCapital(World world) {
        if (buildingCapital || !anchor.isSet() || world == null) return;
        if (capitalBuilt() && anchor.capitalVersion >= CAPITAL_VERSION) {
            ensureRoads(world);
            return;
        }
        buildingCapital = true;
        if (anchor.capitalSet) {
            world.execute(() -> buildCapitalAt(world, anchor.capitalX, anchor.capitalY, anchor.capitalZ));
            return;
        }
        getLogger().atInfo().log("Capital: looking for a site about %d blocks east of Fairford", CAPITAL_DISTANCE);
        world.execute(() -> new TownBuilder(this, world).findCapitalSite(anchor.x, anchor.y, anchor.z, CAPITAL_DISTANCE,
            at -> buildCapitalAt(world, at[0], at[1], at[2])));
    }

    /** Builds (or rebuilds) the capital's gate with its anchor at (x, y, z). */
    public void buildCapitalAt(World world, int x, int y, int z) {
        buildCapitalAt(world, x, y, z, null);
    }

    public void buildCapitalAt(World world, int x, int y, int z, Runnable after) {
        buildingCapital = true;
        if (!anchor.capitalSet || x != anchor.capitalX || z != anchor.capitalZ) anchor.capitalGround.clear();
        anchor.capitalX = x;
        anchor.capitalY = y;
        anchor.capitalZ = z;
        anchor.capitalSet = true;
        anchor.save();
        getLogger().atInfo().log("Capital: building the gate at %d %d %d", x, y, z);
        new TownBuilder(this, world).buildPlan(x, y, z, dev.hytalerpg.core.TownPlan.CAPITAL_AREAS, anchor.capitalGround,
            dev.hytalerpg.core.TownPlan::capitalGate, sites -> {
                anchor.capitalSiteY.clear();
                for (var st : sites) anchor.capitalSiteY.put(st.id(), st.y());
                anchor.events.add(CAPITAL_BUILT);
                anchor.capitalVersion = CAPITAL_VERSION;
                anchor.save();
                loadEngine();
                GameEngine e1 = engine;
                // the capital's people stand at the new plan's places: send any old ones off, they come back there
                if (e1 != null) world.execute(() -> spawner.removeTown(world, e1.content(), "capital"));
                for (var st : sites) {
                    if (!st.id().startsWith("suppress_")) continue;
                    try {
                        TownGuard.placeSuppressor(world, x + st.x(), st.y(), z + st.z());
                    } catch (RuntimeException ex) {
                        getLogger().atWarning().withCause(ex).log("Could not place a capital spawn suppressor");
                    }
                }
                buildingCapital = false;
                getLogger().atInfo().log("Capital: city built at %d %d %d", x, y, z);
                ensureRoads(world);
                if (anchor.rideWaiting) {
                    for (PlayerRef p : online.values()) rideOut(p);
                }
                if (after != null) after.run();
            });
    }

    // ---- travel (djsaintg 2026-12-19): Travel Masters, the travel window, the caravan taxi ----------------------

    /** The player picked a destination in the travel window. */
    public void travel(PlayerRef playerRef, String from, String to) {
        GameEngine e = engine;
        if (e == null || from.equals(to)) return;
        Content.TravelStop dest = e.content().travel.get(to);
        Content.Place place = dest == null ? null : e.content().places.get(dest.place);
        if (place == null) return;
        if (taxi.riding(playerRef.getUuid())) return;
        Ref<EntityStore> r = playerRef.getReference();
        if (r == null || !r.isValid()) return;
        r.getStore().getExternalData().getWorld().execute(() -> {
            if (anchor.events.contains(ROADS_BUILT) && startTaxi(playerRef, from, to, "Caravan to " + dest.name, "Sit back and enjoy the ride")) return;
            // no road (yet) or no cart: the quick way
            run(playerRef, List.of(new Effect.Title("Caravan to " + dest.name, "The wagons roll..."), new Effect.CloseDialogue()));
            getTaskRegistry().schedule(() -> {
                Ref<EntityStore> r2 = playerRef.getReference();
                if (r2 != null && r2.isValid()) r2.getStore().getExternalData().getWorld().execute(() ->
                    run(playerRef, List.of(new Effect.Teleport(place), new Effect.Title(dest.name, "The caravan rolls to a stop"))));
            }, 4, TimeUnit.SECONDS);
        });
    }

    /** Seats the player in a cart for the route from -> to. World thread. False if there's no route or no cart. */
    private boolean startTaxi(PlayerRef playerRef, String from, String to, String title, String subtitle) {
        GameEngine e = engine;
        if (e == null) return false;
        List<int[]> route = route(from, to);
        Content.TravelStop dest = e.content().travel.get(to);
        Content.Place place = dest == null ? null : e.content().places.get(dest.place);
        if (route.size() < 2 || place == null) return false;
        Ref<EntityStore> r = playerRef.getReference();
        if (r == null || !r.isValid()) return false;
        if (!taxi.start(playerRef, r.getStore().getExternalData().getWorld(), route, place, dest.name)) return false;
        run(playerRef, List.of(new Effect.Title(title, subtitle), new Effect.CloseDialogue()));
        return true;
    }

    /** The road from one stop's yard to the other's, as {x, roadY, z} points (empty if the roads aren't built). */
    List<int[]> route(String from, String to) {
        List<int[]> fc = new java.util.ArrayList<>();
        for (String piece : new String[] {"f_spur", "f_ring_n", "east", "c_ring_a", "c_spur"}) {
            List<int[]> p = anchor.roads.get(piece);
            if (p == null || p.isEmpty()) return List.of();
            fc.addAll(p);
        }
        GameEngine e = engine;
        Content.Place fy = e == null ? null : e.content().places.get("arrival");
        Content.Place cy = e == null ? null : e.content().places.get("capital_yard_stop");
        if (fy != null) fc.add(0, new int[] {(int) Math.floor(fy.x), (int) Math.floor(fy.y) - 1, (int) Math.floor(fy.z)});
        if (cy != null) fc.add(new int[] {(int) Math.floor(cy.x), (int) Math.floor(cy.y) - 1, (int) Math.floor(cy.z)});
        if (from.equals("fairford") && to.equals("capital")) return fc;
        if (from.equals("capital") && to.equals("fairford")) {
            java.util.Collections.reverse(fc);
            return fc;
        }
        return List.of();
    }

    /** Lays the travel roads once (Fairford's ring, the east road, the capital's ring and spurs), in order. */
    public synchronized void ensureRoads(World world) {
        if (buildingRoads || anchor.events.contains(ROADS_BUILT) || !capitalBuilt() || anchor.capitalVersion < CAPITAL_VERSION || world == null) return;
        buildingRoads = true;
        int fx = anchor.x, fz = anchor.z, cx = anchor.capitalX, cz = anchor.capitalZ;
        java.util.function.BiFunction<Integer, Integer, int[]> f = (a, b) -> new int[] {fx + a, fz + b};
        java.util.function.BiFunction<Integer, Integer, int[]> c = (a, b) -> new int[] {cx + a, cz + b};
        int fy = anchor.y, cy = anchor.capitalY;
        Integer fPad = anchor.siteY.get("arrival"), cYard = anchor.capitalSiteY.get("capital_yard_stop"), cGate = anchor.capitalSiteY.get("capital_gate");
        TownBuilder b = new TownBuilder(this, world);
        Map<String, List<int[]>> built = new java.util.LinkedHashMap<>();
        getLogger().atInfo().log("Roads: laying Fairford's ring, the east road and the capital's ring");
        Runnable[] steps = new Runnable[1];
        java.util.function.Function<String, Integer> endY = n -> { List<int[]> l = built.get(n); return l == null || l.isEmpty() ? null : l.get(l.size() - 1)[1]; };
        java.util.function.Function<String, Integer> startY = n -> { List<int[]> l = built.get(n); return l == null || l.isEmpty() ? null : l.get(0)[1]; };
        world.execute(() -> b.layRoad(List.of(f.apply(-46, 0), f.apply(-60, 0)), fy, fPad == null ? null : fPad - 1, null, true, l1 -> {
            built.put("f_spur", l1);
            b.layRoad(List.of(f.apply(-60, 0), f.apply(-60, -52), f.apply(58, -52), f.apply(58, 0)), fy, endY.apply("f_spur"), null, true, l2 -> {
                built.put("f_ring_n", l2);
                b.layRoad(List.of(f.apply(58, 0), c.apply(-40, 0)), (fy + cy) / 2, endY.apply("f_ring_n"), null, true, l3 -> {
                    built.put("east", l3);
                    b.layRoad(List.of(c.apply(-40, 0), c.apply(-40, -18)), cy, endY.apply("east"), null, true, l4 -> {
                        built.put("c_ring_a", l4);
                        b.layRoad(List.of(c.apply(-40, -18), c.apply(-35, -18)), cy, endY.apply("c_ring_a"), cYard == null ? null : cYard - 1, false, l5 -> {
                            built.put("c_spur", l5);
                            b.layRoad(List.of(f.apply(58, 0), f.apply(58, 60), f.apply(-60, 60), f.apply(-60, 0)), fy, endY.apply("f_ring_n"), startY.apply("f_ring_n"), true, l6 -> {
                                built.put("f_ring_s", l6);
                                b.layRoad(List.of(c.apply(-40, -18), c.apply(-40, -80), c.apply(148, -80), c.apply(148, 80), c.apply(-40, 80), c.apply(-40, 0)),
                                    cy, endY.apply("c_ring_a"), startY.apply("c_ring_a"), true, l7 -> {
                                    built.put("c_ring_b", l7);
                                    b.layRoad(List.of(c.apply(-40, 0), c.apply(-36, 0)), cy, startY.apply("c_ring_a"), cGate == null ? null : cGate - 1, false, l8 -> {
                                        built.put("c_link", l8);
                                        finishRoads(world, built);
                                    });
                                });
                            });
                        });
                    });
                });
            });
        }));
    }

    private void finishRoads(World world, Map<String, List<int[]>> built) {
        anchor.roads.clear();
        anchor.roads.putAll(built);
        anchor.roadZones.clear();
        int n = 0;
        for (List<int[]> line : built.values()) {
            for (int i = 0; i < line.size(); i += 24) {
                int x1 = Integer.MAX_VALUE, z1 = Integer.MAX_VALUE, x2 = Integer.MIN_VALUE, z2 = Integer.MIN_VALUE;
                long ys = 0;
                int k = 0;
                for (int j = i; j < Math.min(line.size(), i + 24); j++, k++) {
                    int[] p = line.get(j);
                    x1 = Math.min(x1, p[0] - 7); x2 = Math.max(x2, p[0] + 7); z1 = Math.min(z1, p[2] - 7); z2 = Math.max(z2, p[2] + 7);
                    ys += p[1];
                }
                anchor.roadZones.add(new int[] {x1, z1, x2, z2, (int) (ys / Math.max(1, k))});
            }
            for (int i = 20; i < line.size(); i += 40) {
                int[] p = line.get(i);
                try {
                    TownGuard.placeSuppressor(world, p[0], p[1], p[2], TownGuard.ROAD);
                    n++;
                } catch (RuntimeException ex) {
                    getLogger().atWarning().withCause(ex).log("Could not place a road spawn suppressor");
                }
            }
        }
        anchor.events.add(ROADS_BUILT);
        anchor.save();
        buildingRoads = false;
        loadEngine();
        int total = built.values().stream().mapToInt(List::size).sum();
        getLogger().atInfo().log("Roads: done, %d blocks of road, %d safe-zone boxes, %d spawn suppressors", total, anchor.roadZones.size(), n);
    }

    /** A world event from the story (see {@link Effect.WorldEvent}). */
    public void onWorldEvent(PlayerRef playerRef, String id) {
        if (!CARAVANS_DEPART.equals(id)) {
            getLogger().atWarning().log("Unknown world event %s", id);
            return;
        }
        Ref<EntityStore> ref = playerRef.getReference();
        World world = ref != null && ref.isValid() ? ref.getStore().getExternalData().getWorld() : defaultWorld();
        if (anchor.events.add(CARAVANS_DEPART)) {
            anchor.marketQuiet = false;
            anchor.save();
            getLogger().atInfo().log("World event: the caravans leave Fairford");
        }
        rideOut(playerRef);
        // the market empties behind you while the screen shows the ride
        getTaskRegistry().schedule(() -> afterDeparture(world), 3, TimeUnit.SECONDS);
    }

    /** After the caravans left: their merchants and animals are gone and their stalls stand empty. Idempotent. */
    private void afterDeparture(World world) {
        if (!anchor.events.contains(CARAVANS_DEPART) || world == null) return;
        GameEngine e = engine;
        if (e == null) return;
        world.execute(() -> {
            int n = spawner.removeAbsent(world, e.content());
            if (n > 0) getLogger().atInfo().log("Caravans: %d merchant(s) and animal(s) left Fairford", n);
            if (anchor.marketQuiet) return;
            Integer plaza = anchor.siteY.get("plaza");
            if (plaza == null) return;
            anchor.marketQuiet = true;
            anchor.save();
            new TownBuilder(this, world).writePlan(dev.hytalerpg.core.TownPlan.quietMarket(plaza - 1, departedSites()),
                anchor.x, anchor.z, () -> getLogger().atInfo().log("Caravans: their stalls stand empty now"));
        });
    }

    /** "You ride out with Wexley's caravan...": a title card, then the capital's gate (your new home point). */
    public void rideOut(PlayerRef playerRef) {
        GameEngine e = engine;
        if (e == null) return;
        if (!capitalBuilt()) {
            anchor.rideWaiting = true;
            anchor.save();
            playerRef.sendMessage(com.hypixel.hytale.server.core.Message.raw(
                "Caravan Master Wexley: \"The road crew's still clearing the way east. We set off the moment it's ready.\"").color("#e6e9ee"));
            Ref<EntityStore> r = playerRef.getReference();
            ensureCapital(r != null && r.isValid() ? r.getStore().getExternalData().getWorld() : defaultWorld());
            return;
        }
        anchor.rideWaiting = false;
        anchor.save();
        Content.Place gate = e.content().places.get("capital_gate");
        if (gate == null) {
            getLogger().atSevere().log("Capital: no capital_gate place in the content");
            return;
        }
        PlayerState ps = players.get(playerRef.getUuid());
        List<Effect> unlocks = new java.util.ArrayList<>(e.unlockTravel(ps, "fairford"));
        unlocks.addAll(e.unlockTravel(ps, "capital"));
        ps.spawnPlace = "capital_gate";
        unlocks.add(new Effect.SetSpawn(gate));
        run(playerRef, unlocks);
        // with the road built: the real ride, in Wexley's cart
        if (anchor.events.contains(ROADS_BUILT) && startTaxi(playerRef, "fairford", "capital",
                "The Road East", "You ride out with Wexley's caravan...")) return;
        run(playerRef, List.of(new Effect.Title("The Road East", "You ride out with Wexley's caravan...")));
        getTaskRegistry().schedule(() -> {
            Ref<EntityStore> r = playerRef.getReference();
            if (r == null || !r.isValid()) {
                anchor.rideWaiting = true;   // left mid-ride: finish it on the next join
                anchor.save();
                return;
            }
            r.getStore().getExternalData().getWorld().execute(() -> {
                PlayerState s = players.get(playerRef.getUuid());
                s.spawnPlace = "capital_gate";
                run(playerRef, List.of(new Effect.Teleport(gate), new Effect.SetSpawn(gate),
                    new Effect.Title("Corvenhall", "Days later, the walls rise out of the haze"),
                    new Effect.Message("Your home point is now the gate of Corvenhall.", "#7fd7ff")));
            });
        }, 5, TimeUnit.SECONDS);
    }

    /** A window key: EL page command when Endless Leveling runs, else our own screen (or a hint). */
    private void window(String action, String elPage, String ownScreen) {
        registerInputAction(com.hypixel.hytale.server.core.event.events.player.PlayerInputActionEvent.Started.class, action, ev -> {
            PlayerRef pr = ev.getPlayerRefComponent();
            if (el != null && el.active() && "classes".equals(elPage)) {
                // P (djsaintg 2026-12-20): "/lvl classes" shows nothing before you've picked a race + class, which is
                // exactly when the first quest says to press P. Open character creation first, then the classes page.
                UUID id = pr.getUuid();
                boolean ok = el.raceId(id) == null || el.classId(id) == null ? el.openIdentity(id) : el.openClasses(id);
                if (!ok) com.hypixel.hytale.server.core.command.system.CommandManager.get().handleCommand(pr, "lvl " + elPage);
                return;
            }
            if (el != null && el.active()) {
                com.hypixel.hytale.server.core.command.system.CommandManager.get().handleCommand(pr, "lvl " + elPage);
                return;
            }
            Ref<EntityStore> r = ev.getPlayerRef();
            if (ownScreen != null && r != null && r.isValid()) {
                effects.openScreen(pr, r, r.getStore(), ev.getPlayer(), ownScreen);
            } else {
                pr.sendMessage(com.hypixel.hytale.server.core.Message.raw("That window needs Endless Leveling.").color("#9aa3b2"));
            }
        });
    }

    /** Towns built before the wood scan (2026-12-18): count the trees round town once, then reload the quests. */
    private volatile boolean scanningWood;

    private void scanWoodOnce(World world) {
        if (anchor.localWood != null || scanningWood) return;
        scanningWood = true;
        new TownBuilder(this, world).scanWood(anchor.x, anchor.y, anchor.z, wood -> {
            anchor.localWood = wood;
            anchor.save();
            scanningWood = false;
            loadEngine();
        });
    }

    /** Beside the spawn temple: a path from its door to the caravan stop (once per town). */
    private void layTemplePath(World world) {
        if (!anchor.nearTemple || anchor.templePath) return;
        SpawnTemple t = SpawnTemple.find(world);
        if (t == null) return;
        anchor.templePath = true;
        anchor.save();
        new TownBuilder(this, world).templePath(t, anchor.x, anchor.y, anchor.z,
            () -> getLogger().atInfo().log("Temple path laid"));
    }

    /**
     * Loot in the town plan's "loot_*" chests (e.g. the Trork camp): the content's drop list is set on each chest's
     * container and rolled into it with the game's own stash code, like a vanilla chest. Once per build.
     */
    private void fillLootChests(World world) {
        GameEngine e = engine;
        if (anchor.chestsFilled || e == null || e.content().chestLoot.isEmpty()) return;
        anchor.chestsFilled = true;
        anchor.save();
        for (dev.hytalerpg.core.TownPlan.Site s : dev.hytalerpg.core.TownPlan.fairford((x, z) -> 64).sites()) {
            String drops = e.content().chestLoot.get(s.id());
            Integer y = anchor.siteY.get(s.id());
            if (drops == null || y == null) continue;
            int wx = anchor.x + s.x(), wz = anchor.z + s.z();
            fillChest(world, s.id(), drops, wx, y, wz, 1);
        }
    }

    /** One loot chest; the chest's block entity appears a moment after the block is written, so retry a little. */
    private void fillChest(World world, String id, String drops, int wx, int y, int wz, int attempt) {
        // cubic worlds load 32-high sections separately: load the chest's own section, not just the column
        world.getChunkStore().getChunkSectionReferenceAtBlockAsync(wx, y, wz,
                com.hypixel.hytale.server.core.universe.world.storage.GetChunkFlags.HIGH_PRIORITY)
            .whenComplete((c, err) -> world.execute(() -> {
                try {
                    var ref = com.hypixel.hytale.server.core.modules.block.BlockModule.getBlockEntity(world, wx, y, wz);
                    var store = world.getChunkStore().getStore();
                    var box = ref == null ? null : store.getComponent(ref, com.hypixel.hytale.server.core.modules.block.components.ItemContainerBlock.getComponentType());
                    var info = ref == null ? null : store.getComponent(ref, com.hypixel.hytale.server.core.modules.block.BlockModule.BlockStateInfo.getComponentType());
                    if (box == null || info == null) {
                        // not live yet (no player near): put the drop list on the chest's parked block entity;
                        // the game's stash system rolls it into the chest when the chest goes live
                        var sectionRef = world.getChunkStore().getChunkSectionReferenceAtBlock(wx, y, wz);
                        var comps = sectionRef == null ? null : store.getComponent(sectionRef,
                            com.hypixel.hytale.server.core.universe.world.chunk.section.BlockComponentSection.getComponentType());
                        var holder = comps == null ? null : comps.getBlockHolder(com.hypixel.hytale.math.util.ChunkUtil.indexBlock(wx, y, wz));
                        var parked = holder == null ? null : holder.getComponent(com.hypixel.hytale.server.core.modules.block.components.ItemContainerBlock.getComponentType());
                        if (parked != null) {
                            parked.setDroplist(drops);
                            var section = store.getComponent(sectionRef, com.hypixel.hytale.server.core.universe.world.chunk.section.ChunkSection.getComponentType());
                            if (section != null) section.markNeedsSaving();
                            getLogger().atInfo().log("Loot chest %s: %s set, fills when the chest loads", id, drops);
                            return;
                        }
                        if (attempt < 4) {
                            getTaskRegistry().schedule(() -> fillChest(world, id, drops, wx, y, wz, attempt + 1), 3, TimeUnit.SECONDS);
                        } else {
                            var rd = new com.hypixel.hytale.server.core.universe.world.accessor.SectionReader(world.getChunkStore());
                            StringBuilder seen = new StringBuilder();
                            for (int dy = -2; dy <= 2; dy++) {
                                var bt = com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType.getAssetMap().getAsset(rd.getBlock(wx, y + dy, wz));
                                seen.append(" y").append(y + dy).append('=').append(bt == null ? "?" : bt.getId());
                            }
                            getLogger().atWarning().log("Loot chest %s: no chest found at %d %d %d (blocks:%s)", id, wx, y, wz, seen);
                        }
                        return;
                    }
                    box.setDroplist(drops);
                    com.hypixel.hytale.builtin.adventure.stash.StashPlugin.stash(info, box, true);
                    getLogger().atInfo().log("Loot chest %s filled from %s", id, drops);
                } catch (RuntimeException ex) {
                    getLogger().atWarning().withCause(ex).log("Could not fill loot chest %s", id);
                }
            }));
    }

    /** The watchtower is a safe haven too: its own small spawn suppressor (once per town). */
    private void placeTowerSuppressor(World world) {
        GameEngine e = engine;
        if (anchor.towerSuppressor || e == null) return;
        Content.Place t = e.content().places.get("tower");
        if (t == null) return;
        try {
            TownGuard.placeSuppressor(world, (int) Math.floor(t.x), (int) Math.floor(t.y), (int) Math.floor(t.z), TownGuard.OUTPOST);
            anchor.towerSuppressor = true;
            anchor.save();
            getLogger().atInfo().log("Added the watchtower's spawn suppressor");
        } catch (RuntimeException ex) {
            getLogger().atWarning().withCause(ex).log("Could not place the watchtower's spawn suppressor");
        }
    }

    private void join(PlayerRef playerRef) {
        GameEngine e = engine;
        if (e == null) return;
        PlayerState s = players.get(playerRef.getUuid());
        // bags: older saves' vanilla backpack becomes worn packs, then the backpack is sized to the worn bags
        Ref<EntityStore> pref = playerRef.getReference();
        if (pref != null && pref.isValid()) {
            pref.getStore().getExternalData().getWorld().execute(() -> {
                if (!pref.isValid()) return;
                Bags.migrate(e.content(), s, pref.getStore(), pref);
                Bags.sync(e.content(), s, pref.getStore(), pref);
            });
        }
        run(playerRef, e.onJoin(s));
    }

    private void onPlayerDisconnect(@Nonnull PlayerDisconnectEvent event) {
        UUID id = event.getPlayerRef().getUuid();
        online.remove(id);
        toolbelt.forget(id);
        effects.forgetHud(id);
        players.unload(id);
    }

    /** Builds (or rebuilds) Fairford with its centre at (x, y, z), then respawns the NPCs. */
    public void buildTownAt(World world, int x, int y, int z, Runnable after) {
        anchor.set(x, y, z);
        anchor.save();
        new TownBuilder(this, world).build(x, y, z, sites -> {
            anchor.setSites(sites);
            anchor.save();
            loadEngine();
            GameEngine e = engine;
            if (e == null) {
                getLogger().atSevere().log("Town built, but the content didn't load: NPCs not spawned (see errors above)");
                return;
            }
            spawner.respawnTownsfolk(world, e.content());
            try {
                TownGuard.placeSuppressor(world, x, y, z);
                anchor.suppressor = true;
                anchor.save();
            } catch (RuntimeException ex) {
                getLogger().atWarning().withCause(ex).log("Could not place the town's spawn suppressor");
            }
            anchor.chestsFilled = false;
            fillLootChests(world);
            anchor.towerSuppressor = false;
            placeTowerSuppressor(world);
            layTemplePath(world);
            getLogger().atInfo().log("Fairford built at %d %d %d", x, y, z);
            if (after != null) after.run();
        });
    }

    /** An NPC was talked to (F key), on the world thread. */
    public void onTalk(PlayerRef playerRef, String npcId) {
        GameEngine e = engine;
        if (e == null) return;
        PlayerState s = players.get(playerRef.getUuid());
        run(playerRef, e.onInteract(s, npcId, effects.inventoryOf(playerRef)));
    }

    /** A dialogue button was clicked. */
    public void onChoice(PlayerRef playerRef, String dialogueId, int choice) {
        GameEngine e = engine;
        if (e == null) return;
        PlayerState s = players.get(playerRef.getUuid());
        run(playerRef, e.onChoice(s, dialogueId, choice, effects.inventoryOf(playerRef)));
    }

    /** A player made {@code qty} of {@code itemId} (a bench recipe or a guild craftsman's card). */
    public void onCraft(PlayerRef playerRef, String itemId, int qty) {
        GameEngine e = engine;
        if (e == null || itemId == null) return;
        run(playerRef, e.onCraft(players.get(playerRef.getUuid()), itemId, qty));
    }

    /** A player killed something. {@code tag} is the quest tag (if it was a quest mob) or null. */
    public void onKill(PlayerRef playerRef, String tag, int level, float maxHealth) {
        GameEngine e = engine;
        if (e == null) return;
        PlayerState s = players.get(playerRef.getUuid());
        // the gateway's guardian (the Trork Chieftain) beaten for the quest: it never comes back (djsaintg 2026-12-20).
        // Beaten before the quest, it still respawns, so the quest can always be done.
        if (("role:" + NameplateColors.GATEWAY_BOSS_ROLE).equals(tag) && s.status("gateway") == dev.hytalerpg.core.PlayerState.QuestStatus.ACTIVE
                && anchor.events.add(GATEWAY_BOSS_DEFEATED)) {
            anchor.save();
            getLogger().atInfo().log("The gateway's guardian is defeated for good");
        }
        // Every kill gives XP (quest mobs included): roughly a quarter of the victim's max health.
        // With Endless Leveling installed, EL already gives kill XP, so we only add quest credit.
        List<Effect> out = new java.util.ArrayList<>();
        if (!e.externalLeveling()) out.addAll(e.addXp(s, Math.max(1, Math.round(maxHealth / 4f))));
        if (tag != null) {
            out.addAll(e.onKill(s, tag, level));
        }
        run(playerRef, out);
    }

    public void learnTalent(PlayerRef playerRef, String talentId) {
        GameEngine e = engine;
        if (e == null) return;
        run(playerRef, e.learn(players.get(playerRef.getUuid()), talentId));
    }

    public void run(PlayerRef playerRef, List<Effect> list) {
        effects.run(playerRef, list);
        players.save(playerRef.getUuid());
    }

    // ---- once a second ----------------------------------------------------------------------------

    private int gatewayTries;

    /** The world wasn't up when the content loaded: find the gateway now (every 10 s, a few times), then reload. */
    private void retryGateway() {
        if (anchor.gatewaySet || engine == null || gatewayTries >= 12 || (++gatewayTicks % 10) != 1) return;
        World w = defaultWorld();
        if (w == null) return;
        gatewayTries++;
        int[] g = SpawnTemple.findGateway(w);
        if (g == null) {
            if (gatewayTries == 12) getLogger().atWarning().log("Forgotten Temple Gateway not found: the gateway quest relies on the game's compass marker");
            return;
        }
        loadEngine();   // finds it again, saves it in the anchor, places the quest marker
    }

    private int gatewayTicks;

    private void tick() {
        try {
            retryGateway();
        } catch (RuntimeException ex) {
            getLogger().atWarning().withCause(ex).log("Gateway search failed");
        }
        try {
            sweepJoins();
        } catch (RuntimeException ex) {
            getLogger().atWarning().withCause(ex).log("RPG join sweep failed");
        }
        GameEngine e = engine;
        if (e == null) return;
        if (anchor.isSet() && (++guardTicks % 2) == 0) {
            java.util.Set<World> worlds = new java.util.HashSet<>();
            for (PlayerRef pr : online.values()) {
                Ref<EntityStore> r = pr.getReference();
                if (r != null && r.isValid()) worlds.add(r.getStore().getExternalData().getWorld());
            }
            for (World w : worlds) {
                w.execute(() -> {
                    try {
                        NameplateColors.apply(w, spawner, e);
                    } catch (RuntimeException ex) {
                        getLogger().atWarning().withCause(ex).log("Nameplate colours failed");
                    }
                    try {
                        java.util.List<Vector3d> near = new java.util.ArrayList<>();
                        for (PlayerRef pr : online.values()) {
                            Ref<EntityStore> r = pr.getReference();
                            if (r == null || !r.isValid() || r.getStore().getExternalData().getWorld() != w) continue;
                            TransformComponent tc = r.getStore().getComponent(r, TransformComponent.getComponentType());
                            if (tc != null) near.add(tc.getPosition());
                        }
                        int gone = spawner.removeDeleted(w, e.content());
                        if (gone > 0) getLogger().atInfo().log("Removed %d townsperson(s) no longer in the content", gone);
                        spawner.ensureNearby(w, e.content(), near);
                        refillCamps(w, e, near);
                    } catch (RuntimeException ex) {
                        getLogger().atWarning().withCause(ex).log("Townsfolk check failed");
                    }
                    try {
                        TownGuard.leash(w, e, spawner);
                    } catch (RuntimeException ex) {
                        getLogger().atWarning().withCause(ex).log("Quest mob leash failed");
                    }
                    try {
                        int n = TownGuard.sweep(w, e, spawner, anchor);
                        if (n > 0) getLogger().atInfo().log("Town guard: walked %d wild creature(s) out of Fairford", n);
                    } catch (RuntimeException ex) {
                        getLogger().atWarning().withCause(ex).log("Town guard sweep failed");
                    }
                });
            }
        }
        for (PlayerRef playerRef : online.values()) {
            try {
                Ref<EntityStore> ref = playerRef.getReference();
                if (ref == null || !ref.isValid()) continue;
                World world = ref.getStore().getExternalData().getWorld();
                world.execute(() -> {
                    tickPlayer(world, playerRef, e);
                    try {
                        Ref<EntityStore> r = playerRef.getReference();
                        TransformComponent tc = r == null || !r.isValid() ? null : r.getStore().getComponent(r, TransformComponent.getComponentType());
                        if (tc != null) {
                            mapMemory.update(world, playerRef, tc.getPosition().x(), tc.getPosition().z());
                            checkRouteSession(playerRef.getUuid(), tc.getPosition().x(), tc.getPosition().z());
                        }
                    } catch (RuntimeException ex) {
                        getLogger().atWarning().withCause(ex).log("Explored map update failed");
                    }
                });
            } catch (RuntimeException ex) {
                getLogger().atWarning().withCause(ex).log("RPG tick failed");
            }
        }
        mapMemory.tickDone();
    }

    private int breachTicks;
    /** player -> end of the EL starter-kit watch (millis); see tickPlayer. */
    private final Map<UUID, Long> kitWatchUntil = new ConcurrentHashMap<>();
    /** Endless Leveling's starter-kit items (its onboarding roster), taken back from brand-new characters. */
    private final java.util.Set<String> elKitItems = new java.util.LinkedHashSet<>(java.util.List.of(
        "Armor_Iron_Head", "Armor_Iron_Chest", "Armor_Iron_Hands", "Armor_Iron_Legs", "Weapon_Sword_Iron", "Weapon_Staff_Iron",
        "Weapon_Shortbow_Iron", "Weapon_Arrow_Iron", "Weapon_Daggers_Iron", "Weapon_Mace_Iron", "Weapon_Shield_Iron"));

    /**
     * No starter gear from Endless Leveling (djsaintg 2026-12-20: our quests are the progression). Empties the world's
     * EL onboarding roster kits (kit_armor + kits.*), remembering what they held so new characters can have them
     * taken back if EL already loaded the old roster this boot. EL's classes and skills are untouched.
     */
    private void emptyElKits() {
        java.nio.file.Path roster = getDataDirectory().getParent().resolve("Airijko_EndlessLevelingCore/data/onboarding/roster.json");
        if (!java.nio.file.Files.isRegularFile(roster)) return;
        try {
            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(roster)).getAsJsonObject();
            boolean changed = false;
            if (o.has("kit_armor") && o.get("kit_armor").isJsonArray() && o.getAsJsonArray("kit_armor").size() > 0) {
                for (var it : o.getAsJsonArray("kit_armor")) elKitItems.add(it.getAsString().replaceAll("\\*\\d+$", ""));
                o.add("kit_armor", new com.google.gson.JsonArray());
                changed = true;
            }
            if (o.has("kits") && o.get("kits").isJsonObject()) {
                for (var en : o.getAsJsonObject("kits").entrySet()) {
                    if (en.getValue().isJsonArray() && en.getValue().getAsJsonArray().size() > 0) {
                        for (var it : en.getValue().getAsJsonArray()) elKitItems.add(it.getAsString().replaceAll("\\*\\d+$", ""));
                        en.setValue(new com.google.gson.JsonArray());
                        changed = true;
                    }
                }
            }
            if (changed) {
                java.nio.file.Files.writeString(roster, new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(o));
                getLogger().atInfo().log("Endless Leveling starter kits emptied (gear comes from the quests)");
            }
        } catch (IOException | RuntimeException ex) {
            getLogger().atWarning().withCause(ex).log("Could not empty Endless Leveling's starter kits");
        }
    }
    /** The capital inn: rentals, sunrise check-out, door locks. */
    final Inn inn = new Inn(this);

    Inn inn() {
        return inn;
    }

    /** player -> {x, y, z} of a guard's directions, and its name. */
    private final Map<UUID, double[]> directions = new ConcurrentHashMap<>();
    private final Map<UUID, String> directionNames = new ConcurrentHashMap<>();

    double[] directionsOf(UUID player) {
        return directions.get(player);
    }

    String directionsLabel(UUID player) {
        return directionNames.getOrDefault(player, "Directions");
    }

    /** A guard pointed the way: pin the place until the player is within 6 blocks of it. */
    void setDirections(PlayerRef playerRef, String place, String label) {
        GameEngine e = engine;
        Content.Place p = e == null ? null : e.content().places.get(place);
        if (p == null) return;
        directions.put(playerRef.getUuid(), new double[] {p.x, p.y, p.z});
        directionNames.put(playerRef.getUuid(), label);
        playerRef.sendMessage(com.hypixel.hytale.server.core.Message.raw(label + " is marked on your map and compass.").color("#7fd7ff"));
    }

    private void checkArrival(PlayerRef playerRef, Vector3d at) {
        double[] d = directions.get(playerRef.getUuid());
        if (d == null || Math.hypot(at.x() - d[0], at.z() - d[2]) > 6) return;
        String name = directionNames.remove(playerRef.getUuid());
        directions.remove(playerRef.getUuid());
        playerRef.sendMessage(com.hypixel.hytale.server.core.Message.raw("You've arrived: " + name + ".").color("#6fcf73"));
    }
    public static final String BREACH_PLACE = "goblin_breach";

    /**
     * Points quests with {@code "track": "goblin_breach"} at the active Goblin Breach nearest the player (2026-12-20).
     * No breach open: the place is removed, so the tracker shows the hint text instead. World thread.
     */
    private void trackBreach(GameEngine e, Store<EntityStore> store, Vector3d at) {
        boolean wanted = false;
        for (Content.Quest q : e.content().quests) if (BREACH_PLACE.equals(q.track)) { wanted = true; break; }
        if (!wanted) return;
        org.joml.Vector3i b = Breaches.nearest(store, at.x(), at.z());
        Map<String, Content.Place> places = e.content().places;
        if (b == null) {
            places.remove(BREACH_PLACE);
            return;
        }
        Content.Place p = places.computeIfAbsent(BREACH_PLACE, k -> new Content.Place());
        p.x = b.x;
        p.y = b.y;
        p.z = b.z;
        p.radius = 12;
        p.town = "breach";   // absolute: never shifted by a town anchor
    }

    /** player uuid + "|" + world name: other worlds already logged this visit. */
    private final java.util.Set<String> otherWorldSeen = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private void tickPlayer(World world, PlayerRef playerRef, GameEngine e) {
        Ref<EntityStore> ref = playerRef.getReference();
        if (ref == null || !ref.isValid()) return;
        TransformComponent t = ref.getStore().getComponent(ref, TransformComponent.getComponentType());
        if (t == null) return;
        Player playerComp = ref.getStore().getComponent(ref, Player.getComponentType());
        if (playerComp != null) toolbelt.tick(playerComp);
        PlayerState s = players.get(playerRef.getUuid());
        World home = defaultWorld();
        if (home != null && world != home) {
            // another dimension, e.g. through the Forgotten Temple Gateway's portal (2026-12-20). Our towns, zones
            // and places are all in the main world, so only this event counts here.
            if (otherWorldSeen.add(playerRef.getUuid() + "|" + world.getName())) {
                getLogger().atInfo().log("%s entered world %s", playerRef.getUsername(), world.getName());
            }
            effects.run(playerRef, e.onEvent(s, "entered_other_world"));
            return;
        }
        otherWorldSeen.removeIf(k -> k.startsWith(playerRef.getUuid() + "|"));
        Vector3d p = t.getPosition();
        List<Effect> out = new java.util.ArrayList<>(e.onMove(s, p.x(), p.y(), p.z(), null));
        if (e.externalLeveling()) {
            UUID id = playerRef.getUuid();
            if (el.raceId(id) != null && el.classId(id) != null) {
                // a brand-new character (still on the arrival step): take back any EL starter weapons/armour, the
                // quests hand out gear as you progress (djsaintg 2026-12-20). Older characters are left alone.
                boolean fresh = s.status("arrival") != dev.hytalerpg.core.PlayerState.QuestStatus.DONE;
                // EL hands the kit out on a timer a few seconds after the class is picked, so keep checking for
                // 2 minutes after we first see the class, not just once (djsaintg's fresh world 2026-12-20 kept it).
                if (!s.flags.contains("el_kit_checked")) {
                    s.flags.add("el_kit_checked");
                    if (fresh) kitWatchUntil.put(id, System.currentTimeMillis() + 120_000L);
                }
                Long until = kitWatchUntil.get(id);
                if (until != null) {
                    if (System.currentTimeMillis() > until) kitWatchUntil.remove(id);
                    else for (String item : elKitItems) out.add(new Effect.TakeItem(item, 999));
                }
                out.addAll(e.onEvent(s, "character_created"));
            }
            int pts = el.skillPoints(id);
            Integer before = elPoints.put(id, pts);
            if (before != null && pts >= 0 && pts < before) out.addAll(e.onEvent(s, "talent_learned"));
        }
        // WoW-style money: coin items (loot, rewards, sold goods) go straight into the wallet
        out.addAll(e.bankCoins(s, effects.inventoryOf(playerRef)));
        // finished the gateway quest before the guardian's defeat was recorded (saves from before 2026-12-20 ~07:40)
        if (s.status("gateway") == dev.hytalerpg.core.PlayerState.QuestStatus.DONE && anchor.events.add(GATEWAY_BOSS_DEFEATED)) anchor.save();
        inn.tick(playerRef, world, s);
        checkArrival(playerRef, p);
        // a quest tracking the nearest Goblin Breach (Chapter 1): keep the "goblin_breach" place on it (every 5 s)
        if ((++breachTicks % 5) == 1) trackBreach(e, ref.getStore(), p);
        // "have the item" quest objectives follow the inventory live
        out.addAll(e.onInventory(s, effects.inventoryOf(playerRef)));
        // keep quest mobs around while their quest is active
        for (String group : e.wantedGroups(s)) {
            if (!spawner.groupAlive(group)) {
                Content.MobGroup g = e.content().mobGroups.get(group);
                if (g != null) out.add(new Effect.SpawnGroup(group, g));
            }
        }
        out.add(new Effect.RefreshTracker());
        effects.run(playerRef, out);
        spawner.updateMarkers(world, e.content(), e.npcMarkers(s), playerRef.getUuid());
    }

    public Iterable<PlayerRef> onlinePlayers() {
        return online.values();
    }

    public static World defaultWorld() {
        return Universe.get().getWorlds().values().stream().findFirst().orElse(null);
    }
}
