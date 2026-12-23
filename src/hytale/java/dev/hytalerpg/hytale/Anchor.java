package dev.hytalerpg.hytale;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.TownPlan;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Where the town is (its centre) and the real floor height of each built site. Saved as anchor.json. */
public final class Anchor {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public int x, y, z;
    public boolean set;
    /** site id -> absolute floor Y (from the town build) */
    public Map<String, Integer> siteY = new LinkedHashMap<>();
    /**
     * Natural ground heights sampled by the FIRST build at this anchor ("x,z" relative -> Y). Rebuilds reuse
     * them, so our own buildings (e.g. the watchtower) are never measured as terrain.
     */
    public Map<String, Integer> ground = new LinkedHashMap<>();
    /** How {@link #ground} was measured; older caches (v1 counted treetops as ground) are measured again. */
    public int groundVersion;
    /** Whether the town's spawn suppressor entity has been placed (older towns get one on the next join). */
    public boolean suppressor;
    /** Whether the watchtower's own spawn suppressor has been placed. */
    public boolean towerSuppressor;
    /** Fairford was founded beside the spawn temple (players walk in; no arrival teleport). */
    public boolean nearTemple;
    /** The path from the temple's door to the caravan stop has been laid. */
    public boolean templePath;
    /** The loot chests have been filled (reset by every build, since a build places empty chests). */
    public boolean chestsFilled;
    /** The trunk item the log quest asks for: the commonest wood 1-50 blocks outside town (null = not scanned yet). */
    public String localWood;
    /** World events that have happened (single-player world state, e.g. "capital_built", "caravans_depart"). */
    public java.util.Set<String> events = new java.util.LinkedHashSet<>();
    /** The capital's anchor (its gate), found and built in the background once Fairford stands. */
    public int capitalX, capitalY, capitalZ;
    public boolean capitalSet;
    /** The Forgotten Temple Gateway (vanilla, the tutorial boss), read from the world generator once. */
    public int gatewayX, gatewayY, gatewayZ;
    public boolean gatewaySet;
    /** capital site id -> absolute floor Y, and the capital's own natural-ground cache (like {@link #ground}). */
    public Map<String, Integer> capitalSiteY = new LinkedHashMap<>();
    public Map<String, Integer> capitalGround = new LinkedHashMap<>();
    /** The departed caravans' stalls have been rewritten as empty stalls. */
    public boolean marketQuiet;
    /** Which capital plan is built (1 = step 1's gate only, 2 = the city); older ones are rebuilt in place. */
    public int capitalVersion;
    /** The travel roads' centre lines ({x, roadY, z} per block) by piece name, as built (the taxi drives them). */
    public Map<String, List<int[]>> roads = new LinkedHashMap<>();
    /** The roads' safe-zone boxes {x1, z1, x2, z2, y} (absolute; the town guard sweeps them like Fairford). */
    public List<int[]> roadZones = new java.util.ArrayList<>();
    /** The player chose to ride out before the capital was ready: send them when it is. */
    public boolean rideWaiting;
    static final int GROUND_VERSION = 2;
    private transient Path file;

    public static Anchor load(Path dataDir) {
        Path f = dataDir.resolve("anchor.json");
        Anchor a = null;
        if (Files.exists(f)) {
            try {
                a = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), Anchor.class);
            } catch (IOException | RuntimeException ignored) {
                // start over
            }
        }
        if (a == null) a = new Anchor();
        if (a.siteY == null) a.siteY = new LinkedHashMap<>();
        if (a.ground == null) a.ground = new LinkedHashMap<>();
        if (a.events == null) a.events = new java.util.LinkedHashSet<>();
        if (a.capitalSiteY == null) a.capitalSiteY = new LinkedHashMap<>();
        if (a.capitalGround == null) a.capitalGround = new LinkedHashMap<>();
        if (a.roads == null) a.roads = new LinkedHashMap<>();
        if (a.roadZones == null) a.roadZones = new java.util.ArrayList<>();
        if (a.groundVersion < GROUND_VERSION) {
            a.ground.clear();
            a.groundVersion = GROUND_VERSION;
        }
        a.file = f;
        return a;
    }

    public boolean isSet() {
        return set;
    }

    public void set(int x, int y, int z) {
        if (!set || x != this.x || z != this.z) ground.clear();   // new spot: measure the terrain again
        this.x = x;
        this.y = y;
        this.z = z;
        this.set = true;
    }

    public void setSites(List<TownPlan.Site> sites) {
        siteY.clear();
        for (TownPlan.Site s : sites) siteY.put(s.id(), s.y());
    }

    /** Places that match a built site stand on that site's real floor. */
    public void applySiteHeights(Content content) {
        for (var e : content.places.entrySet()) {
            Integer sy = siteY.get(e.getKey());
            if (sy != null && (e.getValue().town == null || e.getValue().town.isEmpty())) e.getValue().y = sy;
        }
    }

    /** The capital's places stand on its built sites' real floors. */
    public void applyCapitalSiteHeights(Content content) {
        for (var e : content.places.entrySet()) {
            Integer sy = capitalSiteY.get(e.getKey());
            if (sy != null && "capital".equals(e.getValue().town)) e.getValue().y = sy;
        }
    }

    public void save() {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Could not save anchor.json", e);
        }
    }
}
