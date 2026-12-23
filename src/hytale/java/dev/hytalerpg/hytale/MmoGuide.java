package dev.hytalerpg.hytale;

import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.plugin.PluginBase;
import com.hypixel.hytale.server.core.plugin.PluginManager;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.GameEngine;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;

/**
 * Puts MMO Skill Tree's Adventurer's Guide on Fairford's square (djsaintg, 2026-12-17; the campfire beside it was removed 2026-12-18).
 * <p>
 * The guide is a ZiggfreedCommon "NPC placement" asset ({@code Server/ZiggfreedCommon/NpcPlacements/Mmo_Hub.json}),
 * normally anchored at the world spawn. Our asset pack overrides that file with
 * {@code "Anchor": {"Custom": {"Provider": "hytalerpg_plaza"}}}, and this class registers that provider in
 * ZiggfreedCommon's {@code AnchorResolverRegistry}: it answers with our content's {@code guide} place, so the guide
 * follows the town wherever it was founded. Until the town exists it answers nothing (the guide waits).
 * Everything goes through reflection: without ZiggfreedCommon / MMO Skill Tree this does nothing.
 */
final class MmoGuide {
    static final String PROVIDER = "hytalerpg_plaza";
    private static final String REGISTRY = "com.ziggfreed.common.npc.placement.registry.AnchorResolverRegistry";
    private static final String POSITION = "com.ziggfreed.common.npc.placement.anchor.AnchorPosition";

    private MmoGuide() {}

    static void register(RpgPlugin plugin, HytaleLogger log) {
        ClassLoader loader = null;
        for (PluginBase p : PluginManager.get().getPlugins()) {
            if (p.getClass().getName().startsWith("com.ziggfreed.common")) {
                loader = p.getClass().getClassLoader();
                break;
            }
        }
        if (loader == null) return;   // ZiggfreedCommon (MMO Skill Tree's library) isn't installed
        try {
            Class<?> registry = Class.forName(REGISTRY, true, loader);
            Class<?> resolverType = Class.forName(REGISTRY + "$AnchorResolver", true, loader);
            Class<?> requestType = Class.forName(REGISTRY + "$AnchorRequest", true, loader);
            Class<?> position = Class.forName(POSITION, true, loader);
            Class<?> kindType = Class.forName(POSITION + "$AnchorKind", true, loader);
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object custom = Enum.valueOf((Class) kindType, "CUSTOM");
            Method single = position.getMethod("single", kindType, double.class, double.class, double.class, float.class);
            Object resolver = Proxy.newProxyInstance(loader, new Class<?>[] {resolverType}, (proxy, m, args) -> {
                switch (m.getName()) {
                    case "resolve" -> {
                        GameEngine e = plugin.engine();
                        if (e == null || !plugin.anchor().isSet()) return List.of();
                        Content.Place g = e.content().places.get("guide");
                        if (g == null) return List.of();
                        return List.of(single.invoke(null, custom, g.x + 0.5, g.y, g.z + 0.5, (float) g.yaw));
                    }
                    case "toString" -> {
                        return "HytaleRPG plaza anchor";
                    }
                    case "hashCode" -> {
                        return System.identityHashCode(proxy);
                    }
                    case "equals" -> {
                        return proxy == args[0];
                    }
                    default -> {
                        return null;
                    }
                }
            });
            registry.getMethod("register", String.class, resolverType).invoke(null, PROVIDER, resolver);
            log.atInfo().log("MMO Skill Tree's Adventurer's Guide will stand on Fairford's square (anchor %s)", PROVIDER);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            log.atWarning().withCause(e).log("Could not register the Adventurer's Guide anchor; the guide stays at the world spawn");
        }
    }
}
