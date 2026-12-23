package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractCommandCollection;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractPlayerCommand;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Effect;
import dev.hytalerpg.core.GameEngine;
import dev.hytalerpg.core.PlayerState;
import java.util.List;
import javax.annotation.Nonnull;
import org.joml.Vector3d;

/** {@code /rpg <talents|quest|stats|help>} for players; settown/rebuild/reset/skip/check for admins. */
public final class RpgCommand extends AbstractCommandCollection {
    private static Anchor a2(RpgPlugin plugin) {
        return plugin.anchor();
    }

    /** Every quest with its steps and hint, in chat (/rpg quest and the L hotkey). */
    static void printQuests(RpgPlugin plugin, PlayerRef p) {
        GameEngine e = plugin.engine();
        if (e == null) return;
        var t = e.tracker(plugin.players().get(p.getUuid()));
        if (t.quests().isEmpty()) {
            p.sendMessage(info("No quests right now. Explore the world."));
            return;
        }
        for (var q : t.quests()) {
            p.sendMessage(info((q.available() ? "[!] " : "") + q.title()));
            for (var l : q.lines()) p.sendMessage(Message.raw((l.done() ? "  [x] " : "  > ") + l.text()));
            if (!q.hint().isEmpty()) p.sendMessage(Message.raw("  " + q.hint()).color("#9aa3b2"));
        }
    }

    public RpgCommand(RpgPlugin plugin) {
        super("rpg", "Hytale RPG: talents, quests and your character");
        setPermissionGroups("hytale:Adventurer");
        addSubCommand(new Sub("talents", "Open your talents", (p, ref, store, world, player) -> {
            GameEngine e = plugin.engine();
            if (e != null && e.externalLeveling()) {
                p.sendMessage(info("Talents and skills come from Endless Leveling: use its character screen."));
                return;
            }
            player.getPageManager().openCustomPage(ref, store, new TalentPage(p));
        }));
        addSubCommand(new Sub("quest", "Show your current quest", (p, ref, store, world, player) -> printQuests(plugin, p)));
        addSubCommand(new Sub("stats", "Show your level and bonuses", (p, ref, store, world, player) -> {
            GameEngine e = plugin.engine();
            if (e == null) return;
            PlayerState s = plugin.players().get(p.getUuid());
            var st = e.stats(s).stats();
            p.sendMessage(info("Level " + s.level + "  -  " + s.xp + "/" + e.leveling().xpToNext(s.level) + " XP  -  " + s.skillPoints + " talent pts"));
            p.sendMessage(Message.raw(String.format("  +%.0f health  +%.0f mana  +%.0f stamina  +%.0f%% damage  +%.0f%% spell power",
                st.health, st.mana, st.stamina, st.damage * 100, st.spellPower * 100)));
        }));
        addSubCommand(new Sub("help", "List the RPG commands", (p, ref, store, world, player) -> {
            p.sendMessage(info("/rpg talents  -  /rpg quest  -  /rpg stats"));
            p.sendMessage(Message.raw("Keys (change them in Settings > Controls): C character, N talents, P class, U augments, "
                + "I dungeons, L quests, B bags; CapsLock Endless Leveling's menu wheel").color("#9aa3b2"));
            p.sendMessage(Message.raw("Admins: /rpg settown  -  /rpg rebuild  -  /rpg capital  -  /rpg rebuildcapital  -  /rpg roads  -  /rpg travel  -  /rpg depart  -  /rpg check  -  /rpg skip  -  /rpg reset").color("#9aa3b2"));
        }));
        // admin
        addSubCommand(admin(new Sub("settown", "Build Fairford centred where you stand", (p, ref, store, world, player) -> {
            TransformComponent t = store.getComponent(ref, TransformComponent.getComponentType());
            if (t == null) return;
            Vector3d pos = t.getPosition();
            p.sendMessage(info("Building Fairford here... (a few seconds)"));
            plugin.buildTownAt(world, (int) Math.floor(pos.x()), (int) Math.floor(pos.y()), (int) Math.floor(pos.z()),
                () -> p.sendMessage(info("Fairford is ready.")));
        })));
        addSubCommand(admin(new Sub("rebuild", "Rebuild Fairford at its current spot", (p, ref, store, world, player) -> {
            Anchor a = plugin.anchor();
            if (!a.isSet()) {
                p.sendMessage(info("No town yet: use /rpg settown"));
                return;
            }
            plugin.buildTownAt(world, a.x, a.y, a.z, () -> p.sendMessage(info("Fairford rebuilt.")));
        })));
        addSubCommand(admin(new Sub("capital", "Show where the capital is (builds it now if it isn't yet)", (p, ref, store, world, player) -> {
            Anchor a = plugin.anchor();
            if (plugin.capitalBuilt()) {
                p.sendMessage(info("The capital's gate is at " + a.capitalX + " " + a.capitalY + " " + a.capitalZ
                    + (a.events.contains(RpgPlugin.CARAVANS_DEPART) ? " (the caravans have left Fairford)" : "")));
            } else {
                p.sendMessage(info(a.capitalSet ? "The capital is being built at " + a.capitalX + " " + a.capitalZ + "..." : "Looking for a site for the capital..."));
                plugin.ensureCapital(world);
            }
        })));
        addSubCommand(admin(new Sub("rebuildcapital", "Rebuild the capital city at its spot", (p, ref, store, world, player) -> {
            Anchor a = plugin.anchor();
            if (!a.capitalSet) {
                p.sendMessage(info("No capital yet: /rpg capital"));
                return;
            }
            a.capitalVersion = 0;
            a.save();
            p.sendMessage(info("Rebuilding the capital... (this takes a while; the log says \"Capital: city built\")"));
            plugin.ensureCapital(world);
        })));
        addSubCommand(admin(new Sub("fixfences", "Turn the fences within 48 blocks to run along their neighbours (old bridges)", (p, ref, store, world, player) -> {
            TransformComponent t = store.getComponent(ref, TransformComponent.getComponentType());
            if (t == null) return;
            Vector3d at = t.getPosition();
            p.sendMessage(info("Straightening fences near you..."));
            new TownBuilder(plugin, world).reorientFences((int) Math.floor(at.x()), (int) Math.floor(at.y()), (int) Math.floor(at.z()), 48,
                n -> p.sendMessage(info(n == 0 ? "No fences found within 48 blocks (walk closer to the bridge)." : n + " fences straightened.")));
        })));
        addSubCommand(admin(new Sub("roads", "Show the travel roads (lays them again if missing)", (p, ref, store, world, player) -> {
            Anchor a = plugin.anchor();
            if (a.events.contains(RpgPlugin.ROADS_BUILT)) {
                int total = a.roads.values().stream().mapToInt(List::size).sum();
                p.sendMessage(info("Roads built: " + a.roads.keySet() + ", " + total + " blocks; Fairford -> capital route "
                    + plugin.route("fairford", "capital").size() + " points"));
            } else {
                p.sendMessage(info("Laying the roads... (the log says \"Roads: done\")"));
                plugin.ensureRoads(world);
            }
        })));
        addSubCommand(admin(new Sub("travel", "Open the travel window (testing; unlocks Fairford + the capital)", (p, ref, store, world, player) -> {
            GameEngine e = plugin.engine();
            if (e == null) return;
            PlayerState s = plugin.players().get(p.getUuid());
            List<Effect> out = new java.util.ArrayList<>(e.unlockTravel(s, "fairford"));
            out.addAll(e.unlockTravel(s, "capital"));
            // "here" = the nearer stop
            TransformComponent t = store.getComponent(ref, TransformComponent.getComponentType());
            String here = "fairford";
            if (t != null && a2(plugin).capitalSet) {
                double df = Math.hypot(t.getPosition().x() - a2(plugin).x, t.getPosition().z() - a2(plugin).z);
                double dc = Math.hypot(t.getPosition().x() - a2(plugin).capitalX, t.getPosition().z() - a2(plugin).capitalZ);
                if (dc < df) here = "capital";
            }
            out.add(new Effect.OpenTravel(here));
            plugin.run(p, out);
        })));
        addSubCommand(admin(new Sub("depart", "Finish the road quest and ride out with the caravan (testing)", (p, ref, store, world, player) -> {
            GameEngine e = plugin.engine();
            if (e == null) return;
            PlayerState s = plugin.players().get(p.getUuid());
            s.quests.put("east_road", PlayerState.QuestStatus.DONE);
            plugin.run(p, List.of(new Effect.RefreshTracker(), new Effect.WorldEvent(RpgPlugin.CARAVANS_DEPART)));
        })));
        addSubCommand(admin(new Sub("check", "Check content against the game", (p, ref, store, world, player) -> {
            List<String> problems = Validation.problems(plugin);
            p.sendMessage(info(problems.isEmpty() ? "All content checks passed." : problems.size() + " problem(s):"));
            for (String s : problems) p.sendMessage(Message.raw("  " + s).color("#ff9b6a"));
        })));
        addSubCommand(admin(new Sub("skip", "Skip the tutorial", (p, ref, store, world, player) -> {
            GameEngine e = plugin.engine();
            if (e == null) return;
            PlayerState s = plugin.players().get(p.getUuid());
            for (var q : e.content().quests) if (q.tutorial) s.quests.put(q.id, PlayerState.QuestStatus.DONE);
            if (!s.hasRace()) s.race = "human";
            plugin.run(p, List.of(e.stats(s), new Effect.RefreshTracker(), new Effect.Message("Tutorial skipped.", "#e0b85a")));
        })));
        addSubCommand(admin(new Sub("reset", "Start your character over", (p, ref, store, world, player) -> {
            plugin.players().reset(p.getUuid());
            GameEngine e = plugin.engine();
            if (e != null) plugin.run(p, e.onJoin(plugin.players().get(p.getUuid())));
        })));
    }

    private static Sub admin(Sub s) {
        s.adminOnly();
        return s;
    }

    private static Message info(String text) {
        return Message.raw("[RPG] " + text).color("#e0b85a");
    }

    interface Action {
        void run(PlayerRef p, Ref<EntityStore> ref, Store<EntityStore> store, World world, Player player);
    }

    /** Admin commands: the owner of a single-player world, or anyone granted this (Creative group on servers). */
    static final String ADMIN_PERMISSION = "hytalerpg.admin";

    static {
        com.hypixel.hytale.server.core.permissions.PermissionsModule.registerPermission(ADMIN_PERMISSION, "hytale:Creative");
    }

    static boolean isAdmin(PlayerRef p) {
        try {
            if (com.hypixel.hytale.server.core.auth.ServerAuthManager.getInstance().isOwner(p.getUuid())) return true;
        } catch (RuntimeException ignored) {
            // no auth manager (e.g. offline test server): fall back to the permission
        }
        return p.hasPermission(ADMIN_PERMISSION);
    }

    private static final class Sub extends AbstractPlayerCommand {
        private final Action action;
        private boolean admin;

        Sub(String name, String description, Action action) {
            super(name, description);
            this.action = action;
        }

        /**
         * Only for admins. Checked when run instead of through a permission group, because the owner of a
         * single-player world plays in Adventure mode and wasn't in the Creative group.
         */
        void adminOnly() {
            admin = true;
        }

        @Override
        protected void execute(@Nonnull CommandContext context, @Nonnull Store<EntityStore> store, @Nonnull Ref<EntityStore> ref,
                               @Nonnull PlayerRef playerRef, @Nonnull World world) {
            if (admin && !isAdmin(playerRef)) {
                playerRef.sendMessage(info("That command is for the world owner or server admins."));
                return;
            }
            Player player = store.getComponent(ref, Player.getComponentType());
            if (player != null) action.run(playerRef, ref, store, world, player);
        }
    }
}
