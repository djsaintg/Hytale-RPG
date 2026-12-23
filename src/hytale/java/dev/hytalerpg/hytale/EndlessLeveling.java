package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.plugin.PluginBase;
import com.hypixel.hytale.server.core.plugin.PluginManager;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Optional bridge to the Endless Leveling plugin (by Airijko), through its public API
 * (com.airijko.endlessleveling.api.EndlessLevelingAPI, see github.com/Airijko/Endless-Leveling-API).
 * Called by reflection so Hytale RPG builds and runs without it: when EL isn't loaded, every call is
 * a safe no-op / default and our own leveling is used instead.
 */
public final class EndlessLeveling {
    private static final String API = "com.airijko.endlessleveling.api.EndlessLevelingAPI";

    private final HytaleLogger log;
    private Object api;
    private Method grantXp, level, xp, xpToNext, raceId, classId, snapshot, areaOverride, removeArea, pinMob, attrBonus;
    /** Per-mob "name only" nameplates (EL API): no level / health number, our health bar shows instead. */
    private Method nameOnlySet, nameOnlyIs;

    public EndlessLeveling(HytaleLogger log) {
        this.log = log;
    }

    /** Looks for the EL plugin among loaded plugins and binds its API. */
    public boolean detect() {
        try {
            ClassLoader loader = null;
            for (PluginBase p : PluginManager.get().getPlugins()) {
                if (p.getClass().getName().startsWith("com.airijko.endlessleveling")) {
                    loader = p.getClass().getClassLoader();
                    break;
                }
            }
            if (loader == null) return false;
            Class<?> c = Class.forName(API, true, loader);
            api = c.getMethod("get").invoke(null);
            grantXp = c.getMethod("grantXp", UUID.class, double.class);
            level = c.getMethod("getPlayerLevel", UUID.class);
            xp = c.getMethod("getPlayerXp", UUID.class);
            xpToNext = c.getMethod("getXpForNextLevel", UUID.class, int.class);
            raceId = c.getMethod("getRaceId", UUID.class);
            classId = c.getMethod("getPrimaryClassId", UUID.class);
            snapshot = c.getMethod("getPlayerSnapshot", UUID.class);
            areaOverride = c.getMethod("registerMobAreaLevelOverride", String.class, String.class,
                double.class, double.class, double.class, int.class, int.class);
            removeArea = c.getMethod("removeMobAreaLevelOverride", String.class);
            pinMob = c.getMethod("setMobEntityLevelOverride", Ref.class, int.class);
            try {
                nameOnlySet = c.getMethod("setEntityNameplateNameOnly", Ref.class, boolean.class);
                nameOnlyIs = c.getMethod("isEntityNameplateNameOnly", Ref.class);
            } catch (NoSuchMethodException ignored) {
                // older EL: its nameplates keep their numbers
            }
            try {
                attrBonus = c.getMethod("setExternalAttributeBonus", UUID.class, String.class, String.class, double.class, long.class);
            } catch (NoSuchMethodException e) {
                log.atWarning().log("Endless Leveling has no external attribute bonuses: trainings won't add stats");
            }
            log.atInfo().log("Endless Leveling found: it owns levels, races, classes and skills; Hytale RPG keeps quests, town and zones");
            bindQuests(loader);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().withCause(e).log("Endless Leveling is loaded but its API couldn't be bound; using Hytale RPG's own leveling");
            api = null;
            return false;
        }
    }

    // ---- quests + its own tracker (EL's quest API and HUD preferences, not in the public API stub) ----

    private Method trackedQuest, questName, questDesc, questProgress, questTarget, questStatus, assignedJson, guideHeld,
        settingsSet, openIdentity, openClasses;
    private Object settings, panelEnabledKey;
    private final java.util.Set<UUID> loggedQuests = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Binds EL's quest API and the switches for its own tracker. Each part is optional. */
    private void bindQuests(ClassLoader loader) {
        try {
            Class<?> q = Class.forName("com.airijko.endlessleveling.questsandrewards.api.EndlessQuestsAPI", true, loader);
            trackedQuest = q.getMethod("getTrackedQuestId", UUID.class);
            questName = q.getMethod("getQuestName", String.class);
            questDesc = q.getMethod("getQuestDescription", String.class);
            questProgress = q.getMethod("getQuestProgress", UUID.class, String.class);
            questTarget = q.getMethod("getQuestTarget", String.class);
            questStatus = q.getMethod("getQuestStatus", UUID.class, String.class);
            assignedJson = q.getMethod("getAssignedQuestsJson", UUID.class);
            try {
                openIdentity = q.getMethod("openIdentityRegistration", UUID.class);
                openClasses = q.getMethod("openClassesMenu", UUID.class);
            } catch (NoSuchMethodException e) {
                log.atWarning().log("Endless Leveling screen openers not found: hotkeys/dialogue fall back to chat hints");
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().withCause(e).log("Endless Leveling quest API not found: its quests won't show in our tracker");
        }
        try {
            guideHeld = Class.forName("com.airijko.endlessleveling.api.QuestGuidePreference", true, loader)
                .getMethod("setHeld", UUID.class, String.class, boolean.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().withCause(e).log("Endless Leveling quest guide switch not found");
        }
        try {
            Object el = Class.forName("com.airijko.endlessleveling.EndlessLeveling", true, loader).getMethod("getInstance").invoke(null);
            settings = el.getClass().getMethod("getSettingsService").invoke(el);
            Class<?> key = Class.forName("com.airijko.endlessleveling.settings.SettingKey", true, loader);
            settingsSet = settings.getClass().getMethod("setTransient", UUID.class, key, Object.class);
            panelEnabledKey = Class.forName("com.airijko.endlessleveling.ui.objective.ObjectivePanelSettings", true, loader)
                .getField("ENABLED").get(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().withCause(e).log("Endless Leveling objective panel switch not found");
            settings = null;
        }
    }

    /**
     * Our tracker shows EL's quests too, so EL's own quest guide and objective panel step aside for this
     * player. Both are session-only holds: the player's saved EL settings aren't changed.
     */
    public void hideOwnTracker(UUID player) {
        if (guideHeld != null) {
            try {
                guideHeld.invoke(null, player, "hytalerpg", true);
            } catch (ReflectiveOperationException | RuntimeException e) {
                log.atWarning().withCause(e).log("Could not hold Endless Leveling's quest guide");
            }
        }
        if (settings != null && settingsSet != null && panelEnabledKey != null) {
            try {
                settingsSet.invoke(settings, player, panelEnabledKey, Boolean.FALSE);
            } catch (ReflectiveOperationException | RuntimeException e) {
                log.atWarning().withCause(e).log("Could not hide Endless Leveling's objective panel");
            }
        }
    }

    /** Opens EL's race + class registration screen. False if it couldn't. */
    public boolean openIdentity(UUID player) {
        return Boolean.TRUE.equals(staticCall(openIdentity, player));
    }

    /** Opens EL's classes menu. False if it couldn't. */
    public boolean openClasses(UUID player) {
        return Boolean.TRUE.equals(staticCall(openClasses, player));
    }

    /** EL's quests for this player (tracked first, then other assigned ones), as tracker entries. */
    public java.util.List<dev.hytalerpg.core.Tracker.Entry> quests(UUID player) {
        java.util.List<dev.hytalerpg.core.Tracker.Entry> out = new java.util.ArrayList<>();
        if (trackedQuest == null) return out;
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
        Object tracked = staticCall(trackedQuest, player);
        if (tracked instanceof String t && !t.isBlank()) ids.add(t);
        Object json = assignedJson == null ? null : staticCall(assignedJson, player);
        if (json instanceof String js && !js.isBlank()) collectIds(js, ids);
        if (loggedQuests.add(player)) {
            log.atInfo().log("Endless Leveling quests for this player: tracked=%s assigned=%s", tracked,
                json == null ? "null" : json.toString().substring(0, Math.min(400, json.toString().length())));
        }
        for (String id : ids) {
            Object st = staticCall(questStatus, player, id);
            String status = st == null ? "" : st.toString();
            if (status.equals("CLAIMED") || status.equals("UNKNOWN")) continue;
            Object name = staticCall(questName, id), desc = staticCall(questDesc, id);
            Object have = staticCall(questProgress, player, id), need = staticCall(questTarget, id);
            int h = have instanceof Number n ? n.intValue() : 0, t = need instanceof Number n ? n.intValue() : 0;
            String line = status.equals("COMPLETED") ? "Done: claim your reward" : t > 1 ? "Progress: " + Math.min(h, t) + "/" + t : "";
            out.add(new dev.hytalerpg.core.Tracker.Entry("el:" + id, name instanceof String s0 && !s0.isBlank() ? s0 : id,
                desc instanceof String d ? d : "", line.isEmpty() ? java.util.List.of() : java.util.List.of(new dev.hytalerpg.core.Tracker.Line(line, false)),
                "", null, false, "Endless Leveling"));
        }
        return out;
    }

    /** Quest ids anywhere in EL's assigned-quests JSON (fields named id / questId / quest_id). */
    private static void collectIds(String json, java.util.Set<String> ids) {
        try {
            walk(com.google.gson.JsonParser.parseString(json), ids);
        } catch (RuntimeException ignored) {
            // unknown format: tracked quest only
        }
    }

    private static void walk(com.google.gson.JsonElement e, java.util.Set<String> ids) {
        if (e.isJsonArray()) {
            for (com.google.gson.JsonElement c : e.getAsJsonArray()) walk(c, ids);
        } else if (e.isJsonObject()) {
            for (var en : e.getAsJsonObject().entrySet()) {
                String k = en.getKey();
                com.google.gson.JsonElement v = en.getValue();
                if ((k.equals("id") || k.equals("questId") || k.equals("quest_id")) && v.isJsonPrimitive()) ids.add(v.getAsString());
                else walk(v, ids);
            }
        }
    }

    private Object staticCall(Method m, Object... args) {
        if (m == null) return null;
        try {
            return m.invoke(null, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    public boolean active() {
        return api != null;
    }

    public void grantXp(UUID player, double amount) {
        call(grantXp, player, amount);
    }

    public int level(UUID player) {
        Object v = call(level, player);
        return v instanceof Integer i ? i : 1;
    }

    /** XP into the current level and the XP needed for the next, as a 0..1 bar fill. */
    public double barFill(UUID player) {
        Object x = call(xp, player);
        Object next = call(xpToNext, player, level(player));
        if (!(x instanceof Double cur) || !(next instanceof Double n) || n <= 0 || n.isInfinite()) return 1.0;
        return Math.min(1.0, cur / n);
    }

    public String raceId(UUID player) {
        return call(raceId, player) instanceof String s && !s.isBlank() ? s : null;
    }

    public String classId(UUID player) {
        return call(classId, player) instanceof String s && !s.isBlank() ? s : null;
    }

    /** Unspent EL skill points, or -1 if unknown. */
    public int skillPoints(UUID player) {
        Object snap = call(snapshot, player);
        if (snap == null) return -1;
        try {
            Object v = snap.getClass().getMethod("skillPoints").invoke(snap);
            return v instanceof Number n ? n.intValue() : -1;
        } catch (ReflectiveOperationException e) {
            return -1;
        }
    }

    public void areaLevels(String id, String worldId, double x, double z, double radius, int min, int max) {
        call(removeArea, id);
        call(areaOverride, id, worldId, x, z, radius, min, max);
    }

    /**
     * A lasting attribute bonus from our trainings (EL's external bonus API; expiry 0 = no expiry). EL keeps
     * these in memory only, so the engine re-applies them on every join.
     */
    public void attributeBonus(UUID player, String source, String attribute, double amount) {
        Object ok = call(attrBonus, player, source, attribute, amount, 0L);
        if (Boolean.FALSE.equals(ok)) log.atWarning().log("Endless Leveling refused training bonus %s (%s +%s)", source, attribute, amount);
    }

    /**
     * djsaintg 2026-12-20: mob nameplates show just the name, with the game's health bar under it (not EL's "[39/145]").
     * EL rebuilds its config files from defaults on every boot, so this is set per mob through its API instead.
     */
    public void nameOnly(Ref<EntityStore> mob) {
        if (nameOnlySet == null || Boolean.TRUE.equals(call(nameOnlyIs, mob))) return;
        call(nameOnlySet, mob, true);
    }

    /**
     * djsaintg 2026-12-20: keep the game's own inventory on Tab (EL's custom inventory page hid things like the backpack
     * and gets between us and vanilla features). Uses EL's own supported route, as its /campaign switch does: write
     * the whitelisted override `config.custom_inventory.enabled = false` with ServerOverrides.applyPendingOverrides,
     * then reload its config. EL's other pages stay reachable through our hotkeys (C, N, P, U, I).
     */
    /**
     * Makes EL re-read its onboarding roster (2026-12-20). On a brand-new world EL writes roster.json with its iron
     * starter kits and loads it before we empty it, so without this the first boot still hands the kits out.
     * StarterRoster.install(dir) is what EL itself calls at start: it loads dir/roster.json.
     */
    public void reloadRoster(java.nio.file.Path onboardingDir) {
        if (api == null) return;
        try {
            Class<?> sr = Class.forName("com.airijko.endlessleveling.roster.StarterRoster", true, api.getClass().getClassLoader());
            sr.getMethod("install", java.nio.file.Path.class).invoke(null, onboardingDir);
            log.atInfo().log("Endless Leveling roster reloaded (no starter kits)");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().withCause(e).log("Could not reload Endless Leveling's roster; starter kits are taken back instead");
        }
    }

    /**
     * djsaintg 2026-12-20: no Endless Leveling extras that talk over our story.
     * <ul>
     *   <li>"The Fall of Orbis: type /join server": EL's spotlight objective (banner on join + a pinned row). Off via
     *       its own switch, system property {@code endless.spotlight.enabled=false} (read when it installs; RpgPlugin
     *       also sets it at class load), plus {@code SpotlightObjectives.shutdown()} in case it already installed.</li>
     *   <li>Daily quests ("Quest Started: Mine Copper Ore"): handed out by EL's wandering daily givers. We claim the
     *       {@code daily_givers} capability through EL's public EndlessQuestsAPI.registerAdvancedProvider, which makes
     *       "EL's own director stand down" (its words). We host nothing in its place.</li>
     * </ul>
     */
    public void quietExtras(String providerId) {
        if (api == null) return;
        ClassLoader loader = api.getClass().getClassLoader();
        System.setProperty("endless.spotlight.enabled", "false");
        try {
            Class.forName("com.airijko.endlessleveling.spotlight.SpotlightObjectives", true, loader).getMethod("shutdown").invoke(null);
            log.atInfo().log("Endless Leveling spotlight (Fall of Orbis banner) switched off");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().withCause(e).log("Could not switch off Endless Leveling's spotlight banner");
        }
        try {
            Class<?> q = Class.forName("com.airijko.endlessleveling.questsandrewards.api.EndlessQuestsAPI", true, loader);
            Object ok = q.getMethod("registerAdvancedProvider", String.class, java.util.Collection.class)
                .invoke(null, providerId, java.util.List.of("daily_givers"));
            log.atInfo().log("Endless Leveling daily givers off (capability claimed by %s: %s)", providerId, ok);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().withCause(e).log("Could not switch off Endless Leveling's daily quests");
        }
    }

    public void useNativeInventory(java.nio.file.Path overridesFile) {
        if (api == null || !java.nio.file.Files.isRegularFile(overridesFile)) return;
        try {
            ClassLoader loader = api.getClass().getClassLoader();
            Class<?> so = Class.forName("com.airijko.endlessleveling.config.ServerOverrides", true, loader);
            java.io.File f = overridesFile.toFile();
            Object now = so.getMethod("readOverlayValue", java.io.File.class, String.class, String.class).invoke(null, f, "config", "custom_inventory.enabled");
            if (Boolean.FALSE.equals(now) || "false".equals(String.valueOf(now))) return;
            so.getMethod("applyPendingOverrides", java.io.File.class, java.util.Map.class)
                .invoke(null, f, java.util.Map.of("config", java.util.Map.of("custom_inventory.enabled", false)));
            for (PluginBase p : PluginManager.get().getPlugins()) {
                if (!p.getClass().getName().startsWith("com.airijko.endlessleveling")) continue;
                try {
                    Object cm = p.getClass().getMethod("getConfigManager").invoke(p);
                    cm.getClass().getMethod("load").invoke(cm);
                    break;
                } catch (NoSuchMethodException ignored) {
                    // not the main plugin class
                }
            }
            log.atInfo().log("Endless Leveling: Tab keeps the native inventory now (custom_inventory.enabled=false)");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().withCause(e).log("Could not switch Endless Leveling to the native inventory");
        }
    }

    public void pinMobLevel(Ref<EntityStore> mob, int level) {
        call(pinMob, mob, level);
    }

    private Object call(Method m, Object... args) {
        if (api == null || m == null) return null;
        try {
            return m.invoke(api, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            log.atWarning().withCause(e).log("Endless Leveling call %s failed", m.getName());
            return null;
        }
    }
}
