package dev.hytalerpg.hytale;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.protocol.packets.interface_.EventTitleStyle;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.data.PlayerWorldData;
import com.hypixel.hytale.protocol.packets.interface_.Page;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.modules.entity.component.EntityScaleComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.modules.entitystats.modifier.Modifier;
import com.hypixel.hytale.server.core.modules.entitystats.modifier.StaticModifier;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.entity.entities.player.data.PlayerRespawnPointData;
import com.hypixel.hytale.server.core.universe.world.SoundUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.util.EventTitleUtil;
import com.hypixel.hytale.protocol.SoundCategory;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.Effect;
import dev.hytalerpg.core.GameEngine;
import dev.hytalerpg.core.PlayerState;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.joml.Vector3d;
import org.joml.Vector3i;

/** Carries out the engine's {@link Effect}s for one player. Always runs on the player's world thread. */
public final class EffectRunner {
    private static final String MOD_KEY = "hytalerpg";

    private final RpgPlugin plugin;
    private final Map<UUID, TrackerHud> huds = new ConcurrentHashMap<>();
    /** Damage multiplier per player (1.0 = normal), read by DamageBoostSystem. */
    private final Map<UUID, Float> damage = new ConcurrentHashMap<>();

    public EffectRunner(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    public void forgetHud(UUID id) {
        huds.remove(id);
    }

    /** The tracker HUD of a player, if it's been shown (for the navigation arrow). */
    public TrackerHud hudOf(UUID id) {
        return huds.get(id);
    }

    private Boolean arrows;

    /** Whether our arrow images were loaded (the asset pack is enabled). */
    private boolean arrowsAvailable() {
        if (arrows == null) {
            arrows = com.hypixel.hytale.server.core.asset.common.CommonAssetRegistry.hasCommonAsset("UI/Custom/" + TrackerHud.ARROW_DOCUMENT);
        }
        return arrows;
    }

    public float damageMultiplier(UUID player) {
        return damage.getOrDefault(player, 1f);
    }

    public void run(PlayerRef playerRef, List<Effect> effects) {
        if (effects.isEmpty()) return;
        Ref<EntityStore> ref = playerRef.getReference();
        if (ref == null || !ref.isValid()) return;
        Store<EntityStore> store = ref.getStore();
        World world = store.getExternalData().getWorld();
        world.execute(() -> {
            if (!ref.isValid()) return;
            for (Effect e : effects) {
                try {
                    apply(playerRef, ref, store, world, e);
                } catch (RuntimeException ex) {
                    plugin.getLogger().atWarning().withCause(ex).log("RPG effect failed: %s", e);
                }
            }
        });
    }

    private void apply(PlayerRef playerRef, Ref<EntityStore> ref, Store<EntityStore> store, World world, Effect effect) {
        Player player = store.getComponent(ref, Player.getComponentType());
        switch (effect) {
            case Effect.ShowDialogue d -> {
                if (player != null) {
                    player.getPageManager().openCustomPage(ref, store, new DialoguePage(playerRef, d.dialogueId(), d.dialogue()));
                }
            }
            case Effect.CloseDialogue c -> {
                if (player != null) player.getPageManager().setPage(ref, store, Page.None);
            }
            case Effect.Message m -> playerRef.sendMessage(Message.raw(m.text()).color(m.color()));
            case Effect.Title t -> EventTitleUtil.showEventTitleToPlayer(playerRef, Message.raw(t.title()), Message.raw(t.subtitle()),
                EventTitleStyle.Major, null, 3.0f, 0.4f, 0.8f);
            case Effect.GiveItem g -> give(ref, store, playerRef, g.itemId(), g.count());
            case Effect.TakeItem t -> take(ref, store, t.itemId(), t.count());
            case Effect.ApplyStats s -> {
                GameEngine eng = plugin.engine();
                if (eng != null && eng.externalLeveling()) break;   // Endless Leveling owns stats
                applyStats(playerRef, ref, store, s.stats());
                // race height (Wood Elf 1.12, Dwarf 0.82): synced to clients by the entity tracker
                store.putComponent(ref, EntityScaleComponent.getComponentType(), new EntityScaleComponent((float) s.scale()));
            }
            case Effect.Teleport t -> teleportSafely(ref, store, world, t.place());
            case Effect.SetSpawn s -> setSpawn(player, world, s.place());
            case Effect.SpawnGroup g -> {
                GameEngine e = plugin.engine();
                if (e != null) plugin.spawner().spawnGroup(world, e.content(), g.groupId(), g.group());
            }
            case Effect.DespawnGroup d -> { }
            case Effect.Sound s -> {
                try {
                    SoundUtil.playSoundEvent2dToPlayer(playerRef, s.soundId(), SoundCategory.UI);
                } catch (RuntimeException ignored) {
                    // unknown sound id: not worth a warning every time
                }
            }
            case Effect.RefreshTracker r -> refreshHud(playerRef, player);
            case Effect.LevelUp l -> { }
            case Effect.GrantXp g -> plugin.endlessLeveling().grantXp(playerRef.getUuid(), g.amount());
            case Effect.OpenShop o -> {
                GameEngine eng0 = plugin.engine();
                var walletShop = eng0 == null ? null : eng0.content().shops.get(o.shopId());
                if (player != null && walletShop != null) {
                    player.getPageManager().openCustomPage(ref, store, new RpgShopPage(playerRef, walletShop));
                } else if (player != null) {
                    player.getPageManager().openCustomPage(ref, store,
                        new com.hypixel.hytale.builtin.adventure.shop.barter.BarterPage(playerRef, o.shopId()));
                }
            }
            case Effect.ApplyTraining t -> plugin.endlessLeveling().attributeBonus(playerRef.getUuid(), "hytalerpg_" + t.trainingId(), t.attribute(), t.amount());
            case Effect.TutorialComplete t -> { }
            case Effect.WorldEvent w -> plugin.onWorldEvent(playerRef, w.eventId());
            case Effect.OpenTravel o -> {
                // the real world map with the stops pinned (djsaintg 2026-12-23: the default); Caravan Routes as backup
                if (player != null && !plugin.openRouteMap(ref, store, playerRef, o.fromStop())) {
                    player.getPageManager().openCustomPage(ref, store, new TravelPage(playerRef, o.fromStop()));
                }
            }
            case Effect.OpenScreen o -> openScreen(playerRef, ref, store, player, o.screen());
            case Effect.RentRoom r -> plugin.inn().rent(playerRef, world, r.tier());
            case Effect.CheckOut c -> plugin.inn().checkOut(playerRef);
            case Effect.Directions d -> plugin.setDirections(playerRef, d.place(), d.label());
            case Effect.OpenCraftShop o -> {
                GameEngine eng = plugin.engine();
                var shop = eng == null ? null : eng.content().craftShops.get(o.shopId());
                if (player != null && shop != null) {
                    player.getPageManager().openCustomPage(ref, store, new CraftShopPage(playerRef, shop, eng.content()));
                }
            }
        }
    }

    /**
     * A game screen by name. With Endless Leveling: "identity" = its race/class registration, "character" =
     * its classes menu, "talents" = a hint for its Attributes page (K). Without: our ledger / talents window.
     */
    public void openScreen(PlayerRef playerRef, Ref<EntityStore> ref, Store<EntityStore> store, Player player, String screen) {
        GameEngine e = plugin.engine();
        EndlessLeveling el = plugin.endlessLeveling();
        boolean ext = e != null && e.externalLeveling() && el.active();
        UUID id = playerRef.getUuid();
        if (ext) {
            boolean ok = switch (screen) {
                case "identity" -> el.openIdentity(id);
                case "character" -> el.raceId(id) == null || el.classId(id) == null ? el.openIdentity(id) : el.openClasses(id);
                default -> false;
            };
            if (!ok) {
                String hint = screen.equals("talents")
                    ? "Spend skill points on your Talents: press N (Endless Leveling's attributes page)."
                    : "Press P for your class and race (Endless Leveling), or type /lvl classes.";
                playerRef.sendMessage(Message.raw(hint).color("#ffd36a"));
            }
            return;
        }
        if (player == null || e == null) return;
        if (screen.equals("identity") && !plugin.players().get(id).hasClass()) {
            var race = e.content().dialogues.get("race");
            if (race != null) {
                player.getPageManager().openCustomPage(ref, store, new DialoguePage(playerRef, "race", race));
                return;
            }
        }
        player.getPageManager().openCustomPage(ref, store, new TalentPage(playerRef));
    }

    // ---- HUD ----------------------------------------------------------------------------------------

    private void refreshHud(PlayerRef playerRef, Player player) {
        GameEngine e = plugin.engine();
        if (e == null || player == null) return;
        PlayerState s = plugin.players().get(playerRef.getUuid());
        TrackerHud hud = huds.get(playerRef.getUuid());
        if (hud == null) {
            hud = new TrackerHud(playerRef, arrowsAvailable());
            player.getHudManager().addCustomHud(playerRef, hud);
            huds.put(playerRef.getUuid(), hud);
            player.getHudManager().addCustomHud(playerRef, new MenuBarHud(playerRef));   // WoW-style micro menu
            // one quest window: Endless Leveling's own tracker steps aside, its quests show in ours
            if (plugin.endlessLeveling().active()) plugin.endlessLeveling().hideOwnTracker(playerRef.getUuid());
        }
        dev.hytalerpg.core.Tracker t = e.tracker(s);
        String who = characterLine(e.content(), s);
        if (e.externalLeveling()) {
            EndlessLeveling el = plugin.endlessLeveling();
            UUID id = playerRef.getUuid();
            java.util.List<dev.hytalerpg.core.Tracker.Entry> all = new java.util.ArrayList<>(t.quests());
            all.addAll(el.quests(id));   // ours first (the story), then EL's
            t = new dev.hytalerpg.core.Tracker(all, el.level(id), el.barFill(id), 0);
            String race = el.raceId(id), cls = el.classId(id);
            who = race == null && cls == null ? "Traveller" : pretty(race) + " " + pretty(cls);
        }
        // MMO Skill Tree's accepted quests join the same window (after the story and EL's)
        java.util.List<dev.hytalerpg.core.Tracker.Entry> mmo = MmoQuests.quests(playerRef);
        if (!mmo.isEmpty()) {
            java.util.List<dev.hytalerpg.core.Tracker.Entry> all = new java.util.ArrayList<>(t.quests());
            all.addAll(mmo);
            t = new dev.hytalerpg.core.Tracker(all, t.level(), t.xpFill(), t.skillPoints());
        }
        long money = s.copper;   // the wallet (WoW-style money)
        hud.render(t, who.strip() + "  -  " + GameEngine.money((int) Math.min(Integer.MAX_VALUE, money)));
    }

    private static String pretty(String id) {
        if (id == null) return "";
        String t = id.replace('_', ' ').replace('-', ' ');
        return t.isEmpty() ? "" : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static String characterLine(Content c, PlayerState s) {
        Content.Race r = c.races.get(s.race);
        Content.PlayerClass k = c.classes.get(s.playerClass);
        if (r == null && k == null) return "Traveller";
        return (r == null ? "" : r.name + " ") + (k == null ? "" : k.name);
    }

    // ---- inventory ----------------------------------------------------------------------------------

    public GameEngine.Inventory inventoryOf(PlayerRef playerRef) {
        Ref<EntityStore> ref = playerRef.getReference();
        if (ref == null || !ref.isValid()) return id -> 0;
        Store<EntityStore> store = ref.getStore();
        return id -> count(ref, store, id);
    }

    private static int count(Ref<EntityStore> ref, Store<EntityStore> store, String itemId) {
        ItemContainer inv = InventoryComponent.getCombined(store, ref, InventoryComponent.EVERYTHING);
        int total = 0;
        for (short i = 0; i < inv.getCapacity(); i++) {
            ItemStack stack = inv.getItemStack(i);
            if (!ItemStack.isEmpty(stack) && itemId.equals(stack.getItemId())) total += stack.getQuantity();
        }
        return total;
    }

    private void give(Ref<EntityStore> ref, Store<EntityStore> store, PlayerRef playerRef, String itemId, int count) {
        if (!Validation.itemExists(itemId)) {
            plugin.getLogger().atWarning().log("Skipping unknown item %s (fix it in content/%s.json)", itemId, RpgPlugin.CONTENT);
            return;
        }
        ItemContainer inv = InventoryComponent.getCombined(store, ref, InventoryComponent.HOTBAR_FIRST);
        inv.addItemStack(new ItemStack(itemId, count));
    }

    private static void take(Ref<EntityStore> ref, Store<EntityStore> store, String itemId, int count) {
        ItemContainer inv = InventoryComponent.getCombined(store, ref, InventoryComponent.EVERYTHING);
        if (count >= 999) {   // "all of them" (e.g. Endless Leveling's starter kit): only what's actually there
            count = count(ref, store, itemId);
            if (count <= 0) return;
        }
        inv.removeItemStack(new ItemStack(itemId, count));
    }

    // ---- stats --------------------------------------------------------------------------------------

    private void applyStats(PlayerRef playerRef, Ref<EntityStore> ref, Store<EntityStore> store, Content.Stats s) {
        EntityStatMap stats = store.getComponent(ref, EntityStatMap.getComponentType());
        if (stats != null) {
            putMax(stats, DefaultEntityStatTypes.getHealth(), s.health);
            putMax(stats, DefaultEntityStatTypes.getMana(), s.mana);
            putMax(stats, DefaultEntityStatTypes.getStamina(), s.stamina);
        }
        damage.put(playerRef.getUuid(), (float) (1.0 + s.damage + s.spellPower * 0.5));
    }

    private static void putMax(EntityStatMap stats, int stat, double amount) {
        if (amount == 0) {
            stats.removeModifier(stat, MOD_KEY);
        } else {
            stats.putModifier(stat, MOD_KEY, new StaticModifier(Modifier.ModifierTarget.MAX, StaticModifier.CalculationType.ADDITIVE, (float) amount));
        }
    }

    // ---- respawn ------------------------------------------------------------------------------------

    private static void setSpawn(Player player, World world, Content.Place p) {
        if (player == null) return;
        PlayerWorldData data = player.getPlayerConfigData().getPerWorldData(world.getName());
        int bx = (int) Math.floor(p.x), by = (int) Math.floor(p.y), bz = (int) Math.floor(p.z);
        data.setRespawnPoints(new PlayerRespawnPointData[] {
            new PlayerRespawnPointData(new Vector3i(bx, by, bz), new Vector3d(bx + 0.5, by, bz + 0.5), "capital".equals(p.town) ? "Corvenhall" : "Fairford")
        });
    }

    /**
     * Loads the destination chunk first, then puts the player on a real standing spot near the place
     * (solid block below, two open blocks above), so nobody lands in ground that is still generating.
     */
    private void teleportSafely(Ref<EntityStore> ref, Store<EntityStore> store, World world, Content.Place place) {
        int x = (int) Math.floor(place.x), z = (int) Math.floor(place.z), want = (int) Math.floor(place.y);
        var chunks = world.getChunkStore();
        chunks.getChunkReferenceAsync(com.hypixel.hytale.math.util.ChunkUtil.indexChunkFromBlock(x, z),
                com.hypixel.hytale.server.core.universe.world.storage.GetChunkFlags.NONE)
            .whenComplete((col, err) -> world.execute(() -> {
                if (!ref.isValid()) return;
                int y = standingY(new com.hypixel.hytale.server.core.universe.world.accessor.SectionReader(chunks), x, want, z);
                store.putComponent(ref, Teleport.getComponentType(), Teleport.createForPlayer(
                    new Vector3d(x + 0.5, y, z + 0.5), new Rotation3f(0f, (float) Math.toRadians(place.yaw), 0f)));
            }));
    }

    /** The open spot closest to {@code want} with solid ground under it (searching 24 up and down). */
    static int standingY(com.hypixel.hytale.server.core.universe.world.accessor.SectionReader r, int x, int want, int z) {
        for (int d = 0; d <= 24; d++) {
            for (int y : new int[] {want + d, want - d}) {
                if (solid(r, x, y - 1, z) && !solid(r, x, y, z) && !solid(r, x, y + 1, z)) return y;
            }
        }
        return want + 1;
    }

    private static boolean solid(com.hypixel.hytale.server.core.universe.world.accessor.SectionReader r, int x, int y, int z) {
        int id = r.getBlock(x, y, z);
        if (id == com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType.EMPTY_ID) return false;
        var t = com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType.getAssetMap().getAsset(id);
        return t != null && com.hypixel.hytale.server.core.asset.type.fluid.FluidTicker.isFullySolid(t);
    }
}
