package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.plugin.PluginBase;
import com.hypixel.hytale.server.core.plugin.PluginManager;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * MMO Skill Tree tie-in (djsaintg, 2026-12-17): levelling up a combat skill (swords, daggers, staves, archery...)
 * refills the player's health and mana to full. Listens through {@code MMOSkillTreeAPI.addXpListener}; the event
 * says which skill and whether it was a level-up, the skill's category comes from its {@code SkillType}.
 * Reflection only: without MMO Skill Tree this does nothing.
 */
final class MmoSkills {
    private MmoSkills() {}

    static void register(HytaleLogger log) {
        ClassLoader loader = null;
        for (PluginBase p : PluginManager.get().getPlugins()) {
            if (p.getClass().getName().startsWith("com.ziggfreed.mmoskilltree")) {
                loader = p.getClass().getClassLoader();
                break;
            }
        }
        if (loader == null) return;
        try {
            Class<?> api = Class.forName("com.ziggfreed.mmoskilltree.api.MMOSkillTreeAPI", true, loader);
            Class<?> event = Class.forName("com.ziggfreed.mmoskilltree.api.events.PlayerGainXpEvent", true, loader);
            Class<?> skillType = Class.forName("com.ziggfreed.mmoskilltree.data.SkillType", true, loader);
            Method isLevelUp = event.getMethod("isLevelUp"), skillId = event.getMethod("getSkillId"),
                player = event.getMethod("getPlayerRef"), levelAfter = event.getMethod("getLevelAfter"),
                category = skillType.getMethod("getCategory"), displayName = skillType.getMethod("getDisplayName");
            Consumer<Object> listener = ev -> {
                try {
                    if (!(boolean) isLevelUp.invoke(ev)) return;
                    String id = String.valueOf(skillId.invoke(ev));
                    Object type = null;
                    for (Object t : skillType.getEnumConstants()) {
                        if (((Enum<?>) t).name().equalsIgnoreCase(id)) type = t;
                    }
                    if (type == null || !"COMBAT".equals(String.valueOf(category.invoke(type)))) return;
                    PlayerRef pr = (PlayerRef) player.invoke(ev);
                    refill(pr, String.valueOf(displayName.invoke(type)), (int) levelAfter.invoke(ev));
                } catch (ReflectiveOperationException | RuntimeException e) {
                    log.atWarning().withCause(e).log("MMO Skill Tree level-up refill failed");
                }
            };
            api.getMethod("addXpListener", Consumer.class).invoke(null, listener);
            log.atInfo().log("MMO Skill Tree found: combat skill level-ups refill health and mana");
            // (its quest tracker is merged into ours: see MmoQuests)
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().withCause(e).log("MMO Skill Tree found, but its XP listener couldn't be bound");
        }
    }

    /**
     * MMO Skill Tree's quest tracker ("Getting Started", HUD key Quest_Tracker) drew on top of our quest window at the
     * top right (djsaintg, 2026-12-17). Both grow with their quests, so it gets its own column: top left, under
     * Endless Leveling's banner. Only when the server hasn't placed it itself (MMO's hud-layout.json / admin page).
     */
    private static void placeQuestTracker(ClassLoader loader, HytaleLogger log) {
        try {
            Class<?> cfg = Class.forName("com.ziggfreed.mmoskilltree.config.HudLayoutConfig", true, loader);
            Class<?> pos = Class.forName("com.ziggfreed.common.ui.hud.HudPosition", true, loader);
            Class<?> edge = Class.forName("com.ziggfreed.common.ui.hud.HudPosition$AnchorEdge", true, loader);
            Class<?> side = Class.forName("com.ziggfreed.common.ui.hud.HudPosition$HorizontalEdge", true, loader);
            Object layout = cfg.getMethod("getInstance").invoke(null);
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object top = Enum.valueOf((Class) edge, "TOP");
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object left = Enum.valueOf((Class) side, "LEFT");
            Object where = pos.getConstructor(edge, side, int.class, int.class).newInstance(top, left, 18, 320);
            for (String key : new String[] {"Quest_Tracker", "mmoskilltree:quest_tracker"}) {
                if ((boolean) cfg.getMethod("hasPosition", String.class).invoke(layout, key)) continue;
                cfg.getMethod("setPosition", String.class, pos).invoke(layout, key, where);
            }
            log.atInfo().log("MMO Skill Tree's quest tracker moved to the top left (out from under ours)");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().withCause(e).log("Could not move MMO Skill Tree's quest tracker");
        }
    }

    /** Health and mana to full, on the player's world thread. */
    private static void refill(PlayerRef pr, String skill, int level) {
        Ref<EntityStore> ref = pr == null ? null : pr.getReference();
        if (ref == null || !ref.isValid()) return;
        World world = ref.getStore().getExternalData().getWorld();
        world.execute(() -> {
            if (!ref.isValid()) return;
            Store<EntityStore> store = ref.getStore();
            EntityStatMap stats = store.getComponent(ref, EntityStatMap.getComponentType());
            if (stats == null) return;
            stats.maximizeStatValue(DefaultEntityStatTypes.getHealth());
            stats.maximizeStatValue(DefaultEntityStatTypes.getMana());
            pr.sendMessage(Message.raw(skill + " " + level + "! You feel renewed: health and mana restored.").color("#7fd7ff"));
        });
    }
}
