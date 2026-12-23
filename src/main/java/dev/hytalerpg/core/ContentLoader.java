package dev.hytalerpg.core;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Loads content JSON. The default content ships inside the jar and is copied to the plugin's data
 * folder on first start, so server owners can edit it without rebuilding.
 */
public final class ContentLoader {
    private static final Gson GSON = new Gson();

    private ContentLoader() {}

    public static Content parse(Reader reader) {
        Content c = GSON.fromJson(reader, Content.class);
        if (c == null) {
            throw new IllegalArgumentException("empty content file");
        }
        return c;
    }

    public static Content fromResource(String path) throws IOException {
        try (InputStream in = ContentLoader.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("missing resource " + path);
            }
            return parse(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    /** Copies the bundled file to {@code dataDir/content/<name>.json} if it isn't there, then loads that copy. */
    public static Content loadOrExport(Path dataDir, String name) throws IOException {
        return loadOrExport(dataDir, name, msg -> { });
    }

    /**
     * Like {@link #loadOrExport(Path, String)}, but when the bundled content has a higher
     * {@code contentVersion} than the world's copy, the copy is replaced by the bundled file (the old copy
     * is kept next to it as {@code <name>.json.bak-v<old version>}) and {@code log} is told.
     */
    public static Content loadOrExport(Path dataDir, String name, java.util.function.Consumer<String> log) throws IOException {
        Path f = dataDir.resolve("content").resolve(name + ".json");
        String bundledPath = "/content/" + name + ".json";
        if (Files.exists(f)) {
            int bundled = fromResource(bundledPath).contentVersion;
            int mine;
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                mine = parse(r).contentVersion;
            } catch (RuntimeException e) {
                mine = -1;
            }
            if (bundled > mine) {
                Path bak = f.resolveSibling(name + ".json.bak-v" + Math.max(mine, 0));
                Files.move(f, bak, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                log.accept("Content updated to version " + bundled + " (the world had version " + Math.max(mine, 0)
                    + "; old copy kept as " + bak.getFileName() + ")");
            }
        }
        if (!Files.exists(f)) {
            Files.createDirectories(f.getParent());
            try (InputStream in = ContentLoader.class.getResourceAsStream(bundledPath)) {
                if (in == null) {
                    throw new IOException("missing bundled content " + name);
                }
                Files.copy(in, f);
            }
        }
        try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            return parse(r);
        }
    }

    /**
     * Places and zone areas are written relative to the town anchor (so the same content works in any
     * generated world). This shifts them to world coordinates. Call once, right after loading.
     */
    public static void anchor(Content c, double ox, double oy, double oz) {
        anchor(c, "", ox, oy, oz);
    }

    /** Shifts only the places/zones that belong to {@code town} ("" = Fairford, "capital" = the capital). */
    public static void anchor(Content c, String town, double ox, double oy, double oz) {
        for (Content.Place p : c.places.values()) {
            if (!town.equals(p.town == null ? "" : p.town)) continue;
            p.x += ox;
            p.y += oy;
            p.z += oz;
        }
        for (Content.Zone z : c.zones) {
            if (!town.equals(z.town == null ? "" : z.town)) continue;
            for (int[] a : z.areas) {
                a[0] += (int) Math.floor(ox);
                a[2] += (int) Math.floor(ox);
                a[1] += (int) Math.floor(oz);
                a[3] += (int) Math.floor(oz);
            }
        }
    }

    /** Problems a content author should fix: unknown references, quests that can never start, etc. */
    public static List<String> validate(Content c) {
        List<String> problems = new ArrayList<>();
        Set<String> questIds = new HashSet<>();
        for (Content.Quest q : c.quests) {
            if (!questIds.add(q.id)) {
                problems.add("duplicate quest id " + q.id);
            }
        }
        for (var e : c.npcs.entrySet()) {
            if (!e.getValue().place.isEmpty() && !c.places.containsKey(e.getValue().place)) {
                problems.add("npc " + e.getKey() + ": unknown place " + e.getValue().place);
            }
        }
        for (Content.Quest q : c.quests) {
            checkNpc(c, problems, q.giver, "quest " + q.id + " giver");
            checkNpc(c, problems, q.turnIn, "quest " + q.id + " turnIn");
            checkDialogue(c, problems, q.offer, "quest " + q.id + " offer");
            checkDialogue(c, problems, q.waiting, "quest " + q.id + " waiting");
            checkDialogue(c, problems, q.complete, "quest " + q.id + " complete");
            checkDialogue(c, problems, q.completeExternal, "quest " + q.id + " completeExternal");
            if (q.gift != null) checkDialogue(c, problems, q.gift.dialogue, "quest " + q.id + " gift");
            if (q.giver != null && !q.giver.isEmpty() && (q.offer == null || q.offer.isEmpty())) {
                problems.add("quest " + q.id + ": has a giver but no offer dialogue");
            }
            if (q.turnIn != null && !q.turnIn.isEmpty() && (q.complete == null || q.complete.isEmpty())) {
                problems.add("quest " + q.id + ": has a turnIn NPC but no complete dialogue");
            }
            for (String g : q.spawns) {
                if (!c.mobGroups.containsKey(g)) {
                    problems.add("quest " + q.id + ": unknown mob group " + g);
                }
            }
            if (q.requires != null) {
                for (String r : q.requires) {
                    if (!questIds.contains(r)) {
                        problems.add("quest " + q.id + ": requires unknown quest " + r);
                    }
                }
            }
            if (q.requiresAny != null) {
                for (String r : q.requiresAny) {
                    if (!questIds.contains(r)) {
                        problems.add("quest " + q.id + ": requiresAny unknown quest " + r);
                    }
                }
            }
            for (Content.Objective o : q.objectives) {
                switch (o.type) {
                    case "talk" -> checkNpc(c, problems, o.target, "quest " + q.id + " talk objective");
                    case "reach" -> {
                        if (!c.places.containsKey(o.target)) {
                            problems.add("quest " + q.id + ": reach objective unknown place " + o.target);
                        }
                    }
                    case "kill", "collect", "event", "craft" -> { }
                    default -> problems.add("quest " + q.id + ": unknown objective type " + o.type);
                }
            }
        }
        for (var e : c.dialogues.entrySet()) {
            for (Content.Choice ch : e.getValue().choices) {
                for (String a : ch.actions) {
                    String verb = a.contains(":") ? a.substring(0, a.indexOf(':')) : a;
                    String arg = a.contains(":") ? a.substring(a.indexOf(':') + 1) : "";
                    switch (verb) {
                        case "dialogue" -> checkDialogue(c, problems, arg, "dialogue " + e.getKey());
                        case "accept", "turnin", "abandon" -> {
                            if (!questIds.contains(arg)) {
                                problems.add("dialogue " + e.getKey() + ": unknown quest " + arg);
                            }
                        }
                        case "set_race" -> {
                            if (!c.races.containsKey(arg)) {
                                problems.add("dialogue " + e.getKey() + ": unknown race " + arg);
                            }
                        }
                        case "set_class" -> {
                            if (!c.classes.containsKey(arg)) {
                                problems.add("dialogue " + e.getKey() + ": unknown class " + arg);
                            }
                        }
                        case "train" -> {
                            if (!c.trainings.containsKey(arg)) {
                                problems.add("dialogue " + e.getKey() + ": unknown training " + arg);
                            }
                        }
                        case "shop" -> {
                            if (arg.isBlank()) problems.add("dialogue " + e.getKey() + ": shop action without a shop id");
                        }
                        case "gift" -> {
                            checkDialogue(c, problems, arg + "_again", "dialogue " + e.getKey() + " gift");
                            checkDialogue(c, problems, arg + "_none", "dialogue " + e.getKey() + " gift");
                        }
                        case "world" -> {
                            if (arg.isBlank()) problems.add("dialogue " + e.getKey() + ": world action without an event id");
                        }
                        case "craft" -> {
                            if (!c.craftShops.containsKey(arg)) problems.add("dialogue " + e.getKey() + ": unknown craft shop " + arg);
                        }
                        case "open" -> {
                            if (!java.util.Set.of("identity", "character", "talents").contains(arg)) {
                                problems.add("dialogue " + e.getKey() + ": unknown screen " + arg);
                            }
                        }
                        case "close", "event", "flag", "give", "checkout", "innupgrade" -> { }
                        case "rent" -> {
                            if (!List.of("copper", "silver", "gold", "same").contains(arg)) problems.add("dialogue " + e.getKey() + ": unknown room tier " + arg);
                        }
                        case "directions" -> {
                            String place = arg.contains("|") ? arg.substring(0, arg.indexOf('|')) : arg;
                            if (!c.places.containsKey(place)) problems.add("dialogue " + e.getKey() + ": directions to unknown place " + place);
                        }
                        default -> problems.add("dialogue " + e.getKey() + ": unknown action " + a);
                    }
                }
            }
        }
        for (var e : c.npcs.entrySet()) {
            String dl = e.getValue().dialogue;
            if (dl != null && !dl.isEmpty()) checkDialogue(c, problems, dl, "npc " + e.getKey());
        }
        for (var e : c.mobGroups.entrySet()) {
            if (!c.places.containsKey(e.getValue().place)) {
                problems.add("mob group " + e.getKey() + ": unknown place " + e.getValue().place);
            }
        }
        for (String p : List.of(c.tutorial.arrival, c.tutorial.centre)) {
            if (!p.isEmpty() && !c.places.containsKey(p)) {
                problems.add("tutorial: unknown place " + p);
            }
        }
        return problems;
    }

    private static void checkNpc(Content c, List<String> problems, String id, String where) {
        if (id != null && !id.isEmpty() && !c.npcs.containsKey(id)) {
            problems.add(where + ": unknown npc " + id);
        }
    }

    private static void checkDialogue(Content c, List<String> problems, String id, String where) {
        if (id != null && !id.isEmpty() && !c.dialogues.containsKey(id)) {
            problems.add(where + ": unknown dialogue " + id);
        }
    }
}
