package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.modules.i18n.I18nModule;
import com.hypixel.hytale.server.core.plugin.PluginBase;
import com.hypixel.hytale.server.core.plugin.PluginManager;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Tracker;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * MMO Skill Tree's quests in our quest window (djsaintg, 2026-12-17: "merge it like EL's"). Its own tracker HUD is
 * switched off (its HUD layout switch for Quest_Tracker), and every quest the player has accepted and not yet
 * claimed shows as an entry with its objectives and progress. Read through its QuestService:
 * {@code getActiveAndUnclaimedQuests(ZigProgressComponent)}, {@code remainingFor(quest, progress, objective)};
 * text through the quest's ContentText messages, translated for the player. Reflection only.
 */
final class MmoQuests {
    private static Method progressType, active, remaining, questId, questText, objectives, titleMsg, flavorMsg, objectiveMsg,
        objectiveId, objectiveAmount, objectiveKind, objectiveTarget;
    private static Object progressComponentType;
    private static boolean bound;

    private MmoQuests() {}

    static void bind(HytaleLogger log) {
        ClassLoader loader = null;
        for (PluginBase p : PluginManager.get().getPlugins()) {
            if (p.getClass().getName().startsWith("com.ziggfreed.mmoskilltree")) {
                loader = p.getClass().getClassLoader();
                break;
            }
        }
        if (loader == null) return;
        try {
            Class<?> progress = Class.forName("com.ziggfreed.common.objectives.store.ZigProgressComponent", true, loader);
            Class<?> service = Class.forName("com.ziggfreed.mmoskilltree.quest.QuestService", true, loader);
            Class<?> quest = Class.forName("com.ziggfreed.common.quest.Quest", true, loader);
            Class<?> objective = Class.forName("com.ziggfreed.common.progress.ObjectiveDef", true, loader);
            Class<?> text = Class.forName("com.ziggfreed.common.progress.ContentText", true, loader);
            progressComponentType = progress.getMethod("getComponentType").invoke(null);
            active = service.getMethod("getActiveAndUnclaimedQuests", progress);
            remaining = service.getMethod("remainingFor", quest, progress, objective);
            questId = quest.getMethod("id");
            questText = quest.getMethod("text");
            objectives = quest.getMethod("objectives");
            titleMsg = text.getMethod("title");
            flavorMsg = text.getMethod("flavor");
            objectiveMsg = text.getMethod("objective", String.class);
            objectiveId = objective.getMethod("id");
            objectiveAmount = objective.getMethod("amountAsInt");
            objectiveKind = objective.getMethod("kind");
            objectiveTarget = objective.getMethod("target");
            bound = true;
            hideOwnTracker(loader, log);
            log.atInfo().log("MMO Skill Tree quests show in our quest window (its own tracker is off)");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().withCause(e).log("MMO Skill Tree quests couldn't be bound: its own tracker stays");
        }
    }

    /** MMO's tracker HUD off (its server-side layout switch), so there's one quest window. */
    private static void hideOwnTracker(ClassLoader loader, HytaleLogger log) throws ReflectiveOperationException {
        Class<?> cfg = Class.forName("com.ziggfreed.mmoskilltree.config.HudLayoutConfig", true, loader);
        Object layout = cfg.getMethod("getInstance").invoke(null);
        for (String key : new String[] {"Quest_Tracker", "mmoskilltree:quest_tracker"}) {
            cfg.getMethod("setEnabled", String.class, boolean.class).invoke(layout, key, false);
        }
    }

    /** The player's accepted MMO quests as tracker entries (world thread). */
    @SuppressWarnings("unchecked")
    static List<Tracker.Entry> quests(PlayerRef playerRef) {
        List<Tracker.Entry> out = new ArrayList<>();
        if (!bound) return out;
        Ref<EntityStore> ref = playerRef.getReference();
        if (ref == null || !ref.isValid()) return out;
        try {
            Store<EntityStore> store = ref.getStore();
            Object progress = store.getComponent(ref, (com.hypixel.hytale.component.ComponentType<EntityStore, ?>) progressComponentType);
            if (progress == null) return out;
            String lang = playerRef.getLanguage();
            for (Object q : (List<Object>) active.invoke(null, progress)) {
                String id = String.valueOf(questId.invoke(q));
                Object text = questText.invoke(q);
                String title = text == null ? id : say(lang, (Message) titleMsg.invoke(text), id.replace('_', ' '));
                String summary = text == null ? "" : say(lang, (Message) flavorMsg.invoke(text), "");
                List<Tracker.Line> lines = new ArrayList<>();
                for (Object o : (List<Object>) objectives.invoke(q)) {
                    String oid = String.valueOf(objectiveId.invoke(o));
                    int amount = (int) objectiveAmount.invoke(o);
                    int left = ((Number) remaining.invoke(null, q, progress, o)).intValue();
                    String fallback = pretty(String.valueOf(objectiveKind.invoke(o))) + " " + pretty(String.valueOf(objectiveTarget.invoke(o)));
                    String label = text == null ? fallback : say(lang, (Message) objectiveMsg.invoke(text, oid), fallback);
                    int have = Math.max(0, amount - left);
                    lines.add(new Tracker.Line(amount > 1 ? label + ": " + have + "/" + amount : label, left <= 0));
                }
                out.add(new Tracker.Entry("mmo:" + id, title, summary, lines, "", null, false, "mmo"));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // a quest the API can't describe is just left out
        }
        return out;
    }

    /** A message's text in the player's language (raw text, or its translation), else the fallback. */
    private static String say(String lang, Message m, String fallback) {
        if (m == null) return fallback;
        if (m.getRawText() != null && !m.getRawText().isBlank()) return m.getRawText();
        String key = m.getMessageId();
        if (key == null) return fallback;
        String t = I18nModule.get().getMessage(lang, key);
        return t == null || t.isBlank() || t.equals(key) ? fallback : t;
    }

    private static String pretty(String s) {
        if (s == null || s.equals("null")) return "";
        String t = s.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return t.isEmpty() ? t : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }
}
