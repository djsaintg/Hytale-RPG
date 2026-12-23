# Hytale server API cheat sheet (for Hytale RPG, target Update 8 / 0.8.x)

Compiled 2026-12-15 from `reference/llms-full.txt` (hytalemodding.dev full-text dump) plus the
Objective Tracker plugin (`../Objective Tracker`, verified working on 0.7.4).

## Legend (read this first)

- **[DOC]**: stated in the docs. `L12345` = line number in `reference/llms-full.txt`.
- **[OT]**: used in Objective Tracker, compiled and ran on 0.7.4. Strongest evidence we have.
- **[INFERRED]**: my guess from naming or patterns. Check it against the real jar before relying on it.
- **[NOT DOCUMENTED]**: the docs don't cover it.

**Version caveat:** the guides were written against different builds. Several say "From Hytale Server
build `2026.01.13`" (early Update 5/6 era). Only a few mention 0.8 (`updating-your-mod`, `player-input-guide`).
APIs have already moved: the old `player.getInventory()` became `InventoryComponent.*`, and
`HudManager.setCustomHud` became keyed `addCustomHud` (see [OT]). When a doc and [OT] disagree, trust [OT].

**The docs' import lines are often wrong.** For example, the spawning-npcs guide imports
`com.example.npc.NPCPlugin` and `hytale.server.plugin.npc.NPCEntity`, which are made up. Only trust the FQNs
listed in section 0.

---

## 0. BIGGEST FINDING: the server jar is on a public Maven repo

[DOC] L92780 ("Setting Up Your Development Environment" › "Alternate Approach: Hytale Dependency"):

```kotlin
repositories {
    mavenCentral()
    maven { name = "hytale"; url = uri("https://maven.hytale.com/release") } // or .../pre-release
}
dependencies {
    compileOnly("com.hypixel.hytale:Server:0.8.2")   // doc uses implementation(...:+); compileOnly is what we want
}
```

I checked this live on 2026-12-15 by reading `maven-metadata.xml` only (nothing downloaded):

- `release`: 0.5.10, 0.6.9, 0.7.7, **0.8.1, 0.8.2** (latest 0.8.2)
- `pre-release`: ..., 0.8.0-pre.8, 0.9.0-pre.1.1
- `Server-0.8.2.jar` returns HTTP 200, and **`Server-0.8.2-sources.jar` also returns HTTP 200**. No javadoc jar (404).
- The POM has no dependencies. License: "Hypixel Studios Proprietary License".

The sources jar would turn every [INFERRED] item below into a certain answer. Per djsaintg's rule, list
downloads and get his OK first. The Javadoc site linked from the docs is `https://release.server.docs.hytale.com/`
(e.g. `.../com/hypixel/hytale/builtin/triggervolumes/effect/TriggerEffect`, L81153).

### Known-good FQNs (from [OT] imports, or docs code with real imports)

```
com.hypixel.hytale.server.core.plugin.JavaPlugin / JavaPluginInit                 [OT]
com.hypixel.hytale.server.core.Message                                             [OT][DOC]
com.hypixel.hytale.server.core.HytaleServer                                        [OT]
com.hypixel.hytale.server.core.universe.Universe / PlayerRef                       [OT][DOC]
com.hypixel.hytale.server.core.universe.world.World                                [OT][DOC]
com.hypixel.hytale.server.core.universe.world.storage.EntityStore / ChunkStore     [OT][DOC]
com.hypixel.hytale.server.core.universe.world.events.AddWorldEvent                 [OT]
com.hypixel.hytale.server.core.universe.world.WorldMapTracker                      [OT] (zone/region names)
com.hypixel.hytale.server.core.universe.world.worldmap.WorldMapManager             [OT]
com.hypixel.hytale.server.core.universe.world.worldmap.markers.MapMarkerBuilder / MarkersCollector [OT]
com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection           [OT]
com.hypixel.hytale.server.core.entity.entities.Player                              [OT][DOC]
com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud / HudManager [OT]
com.hypixel.hytale.server.core.entity.entities.ProjectileComponent                 [DOC]
com.hypixel.hytale.server.core.entity.nameplate.Nameplate                          [DOC]
com.hypixel.hytale.server.core.entity.UUIDComponent                                [DOC]
com.hypixel.hytale.server.core.event.events.player.PlayerReadyEvent / PlayerDisconnectEvent [OT]
com.hypixel.hytale.server.core.event.events.player.PlayerInputActionEvent          [DOC] (0.8+)
com.hypixel.hytale.server.core.inventory.InventoryComponent / ItemStack            [OT]
com.hypixel.hytale.server.core.inventory.container.ItemContainer                   [OT]
com.hypixel.hytale.server.core.inventory.Inventory                                 [DOC] (older API)
com.hypixel.hytale.server.core.ui.builder.UICommandBuilder                         [OT]
com.hypixel.hytale.server.core.util.NotificationUtil                               [OT]
com.hypixel.hytale.protocol.packets.interface_.NotificationStyle                   [OT]
com.hypixel.hytale.server.core.asset.type.item.config.Item                         [OT][DOC]
com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType               [OT]
com.hypixel.hytale.server.core.command.system.CommandContext                       [OT]
com.hypixel.hytale.server.core.command.system.basecommands.{AbstractPlayerCommand, AbstractCommandCollection, CommandBase} [OT][DOC]
com.hypixel.hytale.server.core.command.system.arguments.system.RequiredArg         [OT]
com.hypixel.hytale.server.core.command.system.arguments.types.ArgTypes             [OT]
com.hypixel.hytale.server.core.modules.entity.component.TransformComponent         [DOC]
com.hypixel.hytale.server.core.modules.entity.component.PersistentDisplayName      [DOC]
com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId                    [DOC]
com.hypixel.hytale.server.core.modules.entity.damage.{Damage, DamageCause, DamageModule, DamageSystems, DeathComponent, DeathSystems} [DOC]
com.hypixel.hytale.server.npc.NPCPlugin                                            [DOC] L79589
com.hypixel.hytale.component.{Ref, Store, Holder, CommandBuffer, Component, ComponentType, ArchetypeChunk, SystemGroup, AddReason} [DOC][OT]
com.hypixel.hytale.component.query.Query                                           [DOC]
com.hypixel.hytale.component.system.tick.{TickingSystem, EntityTickingSystem}      [OT][DOC]
com.hypixel.hytale.math.vector.{Transform, Rotation3f}                             [OT]
com.hypixel.hytale.math.util.ChunkUtil                                             [OT]
com.hypixel.hytale.codec.{Codec, KeyedCodec}; com.hypixel.hytale.codec.builder.BuilderCodec [DOC]
com.hypixel.hytale.logger.HytaleLogger                                             [DOC][OT]
com.hypixel.hytale.protocol.Color                                                  [DOC] (nameplate colour)
com.hypixel.hytale.builtin.triggervolumes.effect.{TriggerEffect, TriggerContext, TriggerCondition} [DOC] (javadoc URL)
```

Not given anywhere: the packages for `InteractiveCustomUIPage`, `CustomUIPage`, `UIEventBuilder`,
`CustomUIEventBindingType`, `EventData`, `CustomPageLifetime`, `Page`, `PageManager`, `INonPlayerCharacter`,
`NPCEntity`, `EntityStatMap`, `DefaultEntityStatTypes`, `EntityStatValue`, `Teleport`, `SoundUtil`, `SoundEvent`,
`SoundCategory`, `InstancesPlugin`, `EntityEventSystem`, `Pair`.
**[INFERRED]** The UI ones probably sit next to `UICommandBuilder` (`...server.core.ui.builder` / `...server.core.entity.entities.player.pages`). Look them up in the sources jar.

---

## 1. Custom UI PAGES (NPC dialogue window)

Sources: "Custom UI" guide (`guides/plugin/ui`, English text in the lv-LV copy, **L55885-56165**), official
"Custom UI" overview (L75689), element type docs (TextButton L123227, Label L121664, LabelStyle L123569),
"Common Styling" (L75812).

### Facts [DOC]
- `.ui` files go in `src/main/resources/Common/UI/Custom/`, and the manifest needs `"IncludesAssetPack": true` (L55889).
- **`CustomUIPage`**: a page with no input. **`InteractiveCustomUIPage<T>`**: a page that receives events (L55993-56000).
- Pages "prevent the player from interacting with the game and unlock the player's mouse". The player can close them with ESC (L75725).
- Constructor: `InteractiveCustomUIPage(PlayerRef, CustomPageLifetime, BuilderCodec<T>)`. `CustomPageLifetime` is an "enum controlling if the player can close the UI or not" (L56051). **Enum constant names are [NOT DOCUMENTED].**
- Build method (exact signature from the doc):
  ```java
  @Override
  public void build(@Nonnull Ref<EntityStore> ref, @Nonnull UICommandBuilder uiCommandBuilder,
                    @Nonnull UIEventBuilder uiEventBuilder, @Nonnull Store<EntityStore> store)
  ```
- Event binding: `uiEventBuilder.addEventBinding(CustomUIEventBindingType.ValueChanged, "#MyInput", EventData.of("@MyInput", "#MyInput.Value"), false);`
  (4th arg is a boolean; what it means is [NOT DOCUMENTED].)
- Handler (override the overload that takes your typed `T`, **not** the `String raw` JSON one):
  ```java
  @Override
  public void handleDataEvent(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, Data data)
  ```
- **"You must always either switch to a new UI or call `sendUpdate();` otherwise the Hytale client will display
  'Loading...' forever"** (L56107).
- Open and close (L56113):
  ```java
  player.getPageManager().openCustomPage(ref, store, new MyUI(playerRef));
  player.getPageManager().setPage(ref, store, Page.None);   // closes it
  ```
  `Page` enum values (older guide L54071): `None, Bench, Inventory, ToolsSettings, Map, MachinimaEditor, ContentCreation, Custom`.
- Live update from Java, inside the page class (L56124):
  ```java
  UICommandBuilder b = new UICommandBuilder();
  b.set("#MyLabel.TextSpans", Message.raw(newText));
  update(false, b);   // false = don't clear existing UI
  ```
- Selectors (L75790): `#Id`, `#List[0]`, `#List[0] #Title`, `#Label.TextColor`. `UICommandBuilder` has `append()`, `set()`, `clear()`.
- **TextButton** event callbacks (L123270): `Activating`, `DoubleClicking`, `RightClicking`, `MouseEntered`, `MouseExited`.
  Properties include `Text`, `TextSpans`, `Disabled`, `Visible`, `Style`, `Anchor`, `Padding`, `FlexWeight`.
  **Label** has a `LinkActivating` callback. **LabelStyle** has `Wrap`, `FontSize`, `TextColor`, `HorizontalAlignment`, `RenderBold`...
- Common styles: `$Common = "Common.ui";` (use `"../Common.ui"` from subfolders), then `$Common.@TextButton { @Text = "My Button"; }`,
  `$Common.@Container { ... }`. The in-game command `/ui-gallery` shows every style (L75830).
- Localised text: `uiCommandBuilder.set("#MyButton.Text", Message.translation(key));` (L56140).
- Diagnostics: Settings › General › "Diagnostic Mode" gives better UI errors. "Could not find document X for Custom UI
  Append command" means a wrong path. "Failed to apply Custom UI HUD commands" means a bad .ui file (L56146).
- Future: the Q&A (L26386, May 2026) says legacy `.ui` will move to **NoesisGUI** "in an upcoming update", but legacy
  "will not be removed in the near future". The UI guide still says `.ui` is the only way. **Check that `.ui` pages still work on 0.8.2.**
- Example repos named by the docs: `github.com/underscore95/Hytale-Sandbox-Plugin/tree/ui-pages` (simple InteractiveCustomUIPage),
  `github.com/Buuz135/AdminUI` (complex).

### Codec for client→server data [DOC] (L56040)
```java
public static class Data {
  public static final BuilderCodec<Data> CODEC = BuilderCodec.builder(Data.class, Data::new)
    .append(new KeyedCodec<>("@MyInput", Codec.STRING), (d, v) -> d.value = v, d -> d.value).add()
    .build();
  private String value;
}
```
(Config-file codecs must use **capitalised** keys, L92434. The `@` key here comes from the UI guide.)

### HUD notes from [OT] (0.7.4), which differ from the docs
- `class GuideHud extends CustomUIHud { GuideHud(PlayerRef p){ super(p, KEY); } protected void build(@Nonnull UICommandBuilder c){...} }`
- `player.getHudManager().addCustomHud(playerRef, hud)`, `getCustomHud(KEY)`, `removeCustomHud(playerRef, KEY)`. The docs only
  know the older single `setCustomHud` / `hideHudComponents`.
- `UICommandBuilder.appendInline(null, uiSourceString)` and `.append("#Slot", "File.ui")` both work. `update(false, commands)` works from a HUD too.

### NPC dialogue page sketch [INFERRED: put together from the pieces above]
`resources/Common/UI/Custom/RpgDialogue.ui`:
```
$Common = "Common.ui";
Group {
  LayoutMode: Center;
  Group #Panel {
    Anchor: (Width: 700, Height: 520);
    LayoutMode: Top;
    Padding: (Full: 20);
    Background: "#1b1f27";                 // Background accepts PatchStyle or a String colour [DOC]; exact colour syntax: see Markup page L75464
    Label #Title { Style: (FontSize: 30, RenderBold: true); Text: "Name"; }
    Label #Body  { Style: (FontSize: 18, Wrap: true); Anchor: (Top: 12); Text: "..."; }
    TextButton #Choice0 { Anchor: (Top: 10, Height: 44); Text: "..."; }
    TextButton #Choice1 { Anchor: (Top: 10, Height: 44); Text: "..."; }
    TextButton #Choice2 { Anchor: (Top: 10, Height: 44); Text: "..."; }
    TextButton #Choice3 { Anchor: (Top: 10, Height: 44); Text: "..."; }
  }
}
```
```java
public final class DialoguePage extends InteractiveCustomUIPage<DialoguePage.Data> {
  public static final class Data {
    public static final BuilderCodec<Data> CODEC = BuilderCodec.builder(Data.class, Data::new)
        .append(new KeyedCodec<>("Choice", Codec.STRING), (d, v) -> d.choice = v, d -> d.choice).add()
        .build();
    String choice;
  }
  public DialoguePage(PlayerRef p /*, node */) {
    super(p, CustomPageLifetime.CanDismiss /* [INFERRED] constant name */, Data.CODEC);
  }
  @Override public void build(Ref<EntityStore> ref, UICommandBuilder ui, UIEventBuilder ev, Store<EntityStore> store) {
    ui.append("RpgDialogue.ui");
    ui.set("#Title.Text", "Elder Mira");
    ui.set("#Body.Text", "Paragraph one...\n\nParagraph two...");
    for (int i = 0; i < 4; i++) {
      boolean used = i < choices.size();
      ui.set("#Choice" + i + ".Visible", used);
      if (used) {
        ui.set("#Choice" + i + ".Text", choices.get(i));
        // [INFERRED] Activating = click. Literal value "0".."3" (docs only show the "#El.Value" reference form; a plain
        // string may be sent as-is, or may need a hidden element whose value you read). CHECK in the sources jar / Sandbox example.
        ev.addEventBinding(CustomUIEventBindingType.Activating, "#Choice" + i, EventData.of("Choice", String.valueOf(i)), false);
      }
    }
  }
  @Override public void handleDataEvent(Ref<EntityStore> ref, Store<EntityStore> store, Data data) {
    super.handleDataEvent(ref, store, data);
    // advance the dialogue: rebuild with new text via update(...) then sendUpdate(), OR close:
    Player player = store.getComponent(ref, Player.getComponentType());
    player.getPageManager().setPage(ref, store, Page.None);
  }
}
```

---

## 2. NPCs

### 2a. Spawning from code [DOC] "Spawning NPCs" (L90318)
```java
Pair<Ref<EntityStore>, INonPlayerCharacter> result =
    NPCPlugin.get().spawnNPC(store, "Kweebec_Sapling", null, position /*Vector3d*/, rotation /*Vector3f*/);
if (result != null) {
    Ref<EntityStore> npcRef = result.first();
    INonPlayerCharacter npc = result.second();
}
```
- The 2nd arg is described as "the key/name of the entity model/type". **[INFERRED]** It is really the **role** name (a file in `Server/NPC/Roles/`), since the plugin is role-driven. The 3rd arg (`null`) is "optional configuration".
- Run it on the world thread (inside `world.execute(...)`, or from an `AbstractPlayerCommand.execute`, which is already on the world thread).
- NPC inventory: `NPCEntity npcComponent = store.getComponent(npcRef, NPCEntity.getComponentType()); npcComponent.setInventorySize(3, 9, 0);`
  `npcComponent.getInventory().getHotbar().addItemStackToSlot((short)0, new ItemStack("Weapon_Mace_Thorium", 1));`
  `InventoryHelper.useArmor(inventory.getArmor(), "Armor_Thorium_Head"); inventory.setActiveHotbarSlot((byte)0);`
- `com.hypixel.hytale.server.npc.NPCPlugin` is "your bible *and* documentation for NPCs" (L79589).
- Reading an NPC's role name back from an entity (`NPCEntity.getRoleName()`?) is **[NOT DOCUMENTED]**.
- Raw (non-NPC) entity spawning, "Spawning Entities" (L87626): `EntityStore.REGISTRY.newHolder()`, add `TransformComponent`,
  `PersistentModel`, `ModelComponent(Model.createScaledModel(ModelAsset.getAssetMap().getAsset("Minecart"), 1.0f))`,
  `BoundingBox`, `NetworkId(store.getExternalData().takeNextNetworkId())`, `Interactions`, then
  `holder.ensureComponent(UUIDComponent.getComponentType()); holder.ensureComponent(Interactable.getComponentType());`
  and `store.addEntity(holder, AddReason.SPAWN)`. NetworkId is not saved: re-add it on load with a `HolderSystem` (L87750) or use `PropComponent`.
  **`Model.createScaledModel(asset, scale)` is the only documented model-scale hook.**

### 2b. Standing still, invulnerable, interactable: do it in the role JSON [DOC]
From "Interactable NPCs" (L89677, the vanilla Kweebec Merchant) and the NPC Meta reference (L30396+):

| Field | Meaning |
|---|---|
| `"Type": "Generic"` | Self-contained role. `Abstract` = template, `Variant` = `{"Reference": "...", "Modify": {...}}` |
| `"Appearance"` | Model asset (Required) |
| `"MaxHealth"` | Integer > 0 (Required) |
| `"NameTranslationKey"` | **Required**, e.g. `"server.npcRoles.MyNpc.name"` |
| `"DisplayNames"` | StringList of possible names, picks one |
| `"Invulnerable": true` | Can't take damage |
| `"DefaultPlayerAttitude"` | `HOSTILE` (default!), `REVERED`, `FRIENDLY`, `IGNORE`, `NEUTRAL` |
| `"DefaultNPCAttitude"` | default `NEUTRAL` |
| `"AttitudeGroup"` | Asset, e.g. a group file `{"Groups": {"Friendly": ["Goblin"], "Hostile": []}}` (L76090) |
| `"StartState"` | e.g. `"Idle"` |
| `"BusyStates": ["$Interaction"]` | Other players' F presses are rejected while the NPC is in that state |
| `"DropList"`, `"KnockbackScale"`, `"CombatConfig"`, `"DeathInteraction"`, `"InteractionInstruction"`, `"DeathInstruction"` | see L30396 |
| `"MotionControllerList"` | `[{"Type":"Walk","MaxWalkSpeed":3,"Gravity":10,"MaxFallSpeed":8,"Acceleration":10}]` |

Stand still: `{"Sensor": {"Type": "Any"}, "BodyMotion": {"Type": "Nothing"}}` in `Instructions`.
Face the player: `{"Continue": true, "Sensor": {"Type":"Player","Range":12}, "HeadMotion": {"Type":"Watch"}}`.

**F-key interaction tree** (`InteractionInstruction`, which runs per nearby player every tick) [DOC] L89800:
```json
"InteractionInstruction": {
  "Instructions": [
    { "Sensor": {"Type":"Not","Sensor":{"Type":"CanInteract","ViewSector":180}},
      "Actions": [{"Type":"SetInteractable","Interactable":false}] },
    { "Continue": true, "Sensor": {"Type":"Any"},
      "Actions": [{"Type":"SetInteractable","Interactable":true,"Hint":"server.interactionHints.trade"}] },
    { "Sensor": {"Type":"HasInteracted"},
      "Instructions": [{
        "Sensor": {"Type":"Not","Sensor":{"Type":"State","State":"$Interaction"}},
        "Actions": [
          {"Type":"LockOnInteractionTarget"},
          {"Type":"OpenBarterShop","Shop":"Kweebec_Merchant"},
          {"Type":"State","State":"$Interaction"} ] }] }
  ]
}
```
(The exact wrapper key, i.e. whether `InteractionInstruction` holds an object with `Instructions` or a list, isn't shown verbatim. **[INFERRED]** Copy the vanilla Kweebec Merchant JSON from `Assets.zip` › `Server/NPC/Roles/`.)

Interaction building blocks [DOC] L35744: `CanInteract` (ViewSector, Attitudes), `HasInteracted` (fires once per F press),
`InteractionContext` (Context string), `LockOnInteractionTarget`, `SetInteractable` (Interactable, Hint, ShowPrompt).
NPC actions [DOC] L36561: `OpenBarterShop {Shop}`, `OpenShop {Shop}`, **`StartObjective {Objective}`**, `CompleteTask`, sensor `HasTask {TasksById}`, `Mount`.
AudioVisual: **`DisplayName {DisplayName}`**: "Set the name displayed above NPC" (L34396 section).

### 2c. Getting the F press into Java (for our dialogue page)
- **Documented route:** register a custom NPC *action* and use it in place of `OpenBarterShop`:
  `NPCPlugin.get().registerCoreComponentType("OpenBarterShop", BuilderActionOpenBarterShop::new);` (L89932).
  So: `NPCPlugin.get().registerCoreComponentType("RpgOpenDialogue", BuilderActionRpgOpenDialogue::new);` then
  `{ "Type": "RpgOpenDialogue", "Dialogue": "elder_mira_intro" }` in the role JSON.
  **The builder/action base classes (what `BuilderActionOpenBarterShop` extends, the execute signature, how to get the
  interacting player) are [NOT DOCUMENTED].** The guide shows a working demo ("dialog box with 2 buttons: Browse Wares and Goodbye")
  only as an image. **Read `BuilderActionOpenBarterShop` / `ActionOpenBarterShop` in the sources jar and copy them.**
- Alternatives [INFERRED]: (a) a custom `Interaction` (`SimpleInstantInteraction`, below) wired to the entity's `Interactions`
  component on raw-spawned entities. (b) Packet interception of `SyncInteractionChain` with `InteractionType.Use`
  (`PacketAdapters.registerInbound(...)`, L91790). Both are clunkier than the NPC action.
- Custom Interaction [DOC] "Create Custom Item and Interaction" (L90958):
  ```java
  public class MyInteraction extends SimpleInstantInteraction {
    public static final BuilderCodec<MyInteraction> CODEC =
        BuilderCodec.builder(MyInteraction.class, MyInteraction::new, SimpleInstantInteraction.CODEC).build();
    @Override protected void firstRun(@Nonnull InteractionType type, @Nonnull InteractionContext ctx, @Nonnull CooldownHandler cd) {
      CommandBuffer<EntityStore> cb = ctx.getCommandBuffer();
      Ref<EntityStore> ref = ctx.getEntity();
      Player player = cb.getComponent(ref, Player.getComponentType());
      // on failure: ctx.getState().state = InteractionState.Failed;
    }
  }
  // setup(): this.getCodecRegistry(Interaction.CODEC).register("my_custom_interaction_id", MyInteraction.class, MyInteraction.CODEC);
  ```

### 2d. Nameplates / display names [DOC]
- NPC: role `DisplayNames`/`NameTranslationKey`, or the `DisplayName` action at runtime.
- Any entity: `holder.addComponent(Nameplate.getComponentType(), new Nameplate("Text"));` (Title Holograms, L91600).
  Floating text with no body: a `ProjectileComponent("Projectile")` shell + Transform + UUID + NetworkId + Nameplate.
- Players: `store.putComponent(ref, PersistentDisplayName.getComponentType(), new PersistentDisplayName(Message.raw(name)));`
  Reset: `store.tryRemoveComponent(ref, PersistentDisplayName.getComponentType());`
  Colour: `store.getComponent(ref, Nameplate.getComponentType()).setColor(new com.hypixel.hytale.protocol.Color((byte)255,(byte)190,(byte)76));`
  (world thread). [DOC] "Setting Player Display Names" L90745.

### 2e. Hostile mob role [DOC + INFERRED]
Templates live in `Server/NPC/Roles/_Core/Templates`. The doc pattern (L76377, L79230):
```json
// Template_RpgMob.json
{ "Type": "Abstract",
  "Parameters": {
    "Appearance": {"Value": "Skeleton", "Description": "Model"},
    "MaxHealth":  {"Value": 100, "Description": "HP"},
    "DropList":   {"Value": "Empty", "Description": "Drops"},
    "NameTranslationKey": {"Value": "server.npcRoles.RpgMob.name", "Description": "Name"} },
  "Appearance": {"Compute": "Appearance"}, "MaxHealth": {"Compute": "MaxHealth"},
  "DropList": {"Compute": "DropList"}, "NameTranslationKey": {"Compute": "NameTranslationKey"},
  "DefaultPlayerAttitude": "Hostile", "DefaultNPCAttitude": "Ignore",
  "MotionControllerList": [{"Type":"Walk","MaxWalkSpeed":3,"Gravity":10,"MaxFallSpeed":8,"Acceleration":10}],
  "Instructions": [{"Sensor":{"Type":"Any"},"BodyMotion":{"Type":"Nothing"}}] }
// RpgSkeletonLv5.json
{ "Type": "Variant", "Reference": "Template_RpgMob", "Modify": {"Appearance": "Skeleton", "MaxHealth": 160} }
```
Real combat needs `Component_Instruction_Intelligent_Chase`, `Component_Sensor_Standard_Detection`,
`Component_Instruction_Soft_Leash`, an Attack interaction and `CombatConfig` (NPC tutorials 10-11, L76053 / L77922).
**[INFERRED] Easiest route:** make a `Variant` whose `Reference` is an existing vanilla hostile role and only `Modify` `MaxHealth`/`DropList`.
Which parameters each vanilla template exposes is [NOT DOCUMENTED], so open the vanilla JSON in Assets.zip.
Model names (Skeleton, Trork_Warrior, Goblin_Scrapper, Zombie, Outlander_Brute, Scarak_Fighter...) are listed at "Entities" L29557.
Those are **ModelAsset keys**. Role file names *usually* match, but don't assume they do.
Compute expressions: `+ - * / % ** ( )`, `max()`, `min()`, `random()`, `randomInRange(a,b)`, `== != > >= < <=` (L79300).

**Template_Encounter_Waves: [NOT DOCUMENTED]** (no match anywhere). Related: `TriggerSpawnBeacon` action ("nearest spawn
beacon matching the configuration id", L35067) and `TriggerSpawners` action (manual spawn markers in a radius, `SpawnMarker` attr, L38241).

---

## 3. Combat events

### Death [DOC] "Player Death Event" (L87462)
```java
public class KillSystem extends DeathSystems.OnDeathSystem {
  @Nonnull @Override public Query<EntityStore> getQuery() {
    return Query.and(NPCEntity.getComponentType());   // doc uses Player.getComponentType(); any component works [INFERRED]
  }
  @Override public void onComponentAdded(@Nonnull Ref ref, @Nonnull DeathComponent component,
                                         @Nonnull Store store, @Nonnull CommandBuffer commandBuffer) {
    Damage deathInfo = component.getDeathInfo();      // may be null
    if (deathInfo != null) { float amt = deathInfo.getAmount(); }
  }
}
// setup(): this.getEntityStoreRegistry().registerSystem(new KillSystem());   [INFERRED registration; same as other systems]
```
- The doc says `Damage` gives "the amount of damage and the source of the death", but **the getter for the source/attacker is
  [NOT DOCUMENTED]**. The only source shown is `Damage.NULL_SOURCE` (`new Damage(Damage.NULL_SOURCE, DamageCause.OUT_OF_WORLD, amount)`).
  **[INFERRED]** Expect something like `damage.getSource()` returning an entity-source subtype that holds the attacker `Ref`. Check in the jar.
- Signature is raw-typed in the doc (`Ref`, `Store`, `CommandBuffer`). Use generics `<EntityStore>` if the jar allows.

### Damage pipeline and modification [DOC] "Systems" (L82320)
- 4 stages: **GatherDamageGroup** (collect) → **FilterDamageGroup** (reductions/cancel) → apply to health →
  **InspectDamageGroup** (side effects). Getters: `DamageModule.get().getGatherDamageGroup()`, `.getFilterDamageGroup()`.
  `getInspectDamageGroup()` is [INFERRED].
- Deal damage: `DamageSystems.executeDamage(ref, commandBuffer, new Damage(Damage.NULL_SOURCE, DamageCause.OUT_OF_WORLD, 5f));`
  from a system whose `getGroup()` returns the gather group (Example ECS Plugin, L81400).
- `Damage` is a **CancellableEcsEvent** ("Events" list L28305). ECS events are handled with `EntityEventSystem` (L92948):
  ```java
  class DamageMultiplier extends EntityEventSystem<EntityStore, Damage> {
    DamageMultiplier() { super(Damage.class); }
    @Override public void handle(int index, @Nonnull ArchetypeChunk<EntityStore> chunk, @Nonnull Store<EntityStore> store,
                                 @Nonnull CommandBuffer<EntityStore> cb, @Nonnull Damage damage) {
      // damage.setCancelled(true) is documented for CancellableEcsEvent (CraftRecipeEvent example)
      // damage.setAmount(damage.getAmount() * mult)   <- setAmount [INFERRED]
    }
    @Override public Query<EntityStore> getQuery() { return Archetype.empty(); }   // doc example; or Query.and(Player...)
    // [INFERRED] override getGroup() -> DamageModule.get().getFilterDamageGroup() so it runs before health is applied
  }
  ```
  **[INFERRED]** whether the event's entity (`chunk.getReferenceTo(index)`) is the victim or the attacker. Check it.
- Data-driven alternative [DOC] Interaction reference: `DamageEntity` interactions have `BaseDamage` Map<DamageCause,Float>.
  Wielding/blocking has `DamageModifiers` Map<DamageCause,Float> multipliers (L1106-1120 region of the lv copy, English ~L27325).

---

## 4. Entity stats [DOC] "Player Stats" (L91409) + "Creating Commands" (L88420)

```java
EntityStatMap statMap = store.getComponent(ref, EntityStatMap.getComponentType());
int hp = DefaultEntityStatTypes.getHealth();     // also getStamina(), getMana(), getOxygen(), getSignatureEnergy(), getAmmo()
EntityStatValue v = statMap.get(hp);
float cur = v.get(), max = v.getMax();
statMap.setStatValue(hp, value);
statMap.addStatValue(hp, amount);
statMap.subtractStatValue(hp, amount);
statMap.maximizeStatValue(hp);
statMap.resetStatValue(hp);
```
(One example also calls `stats.addValue(idx, 100)`, probably an older name.) Do all writes on the world thread.
- **Max-value modifiers (`StaticModifier`, `putModifier`, persistent max-HP bonuses): [NOT DOCUMENTED].** The only
  modifier mention is the `ChangeStat`/`ChangeStatWithModifier` interactions (`StatModifiers` Map<EntityStatType,Float>,
  `ValueType` Absolute|Percent, `Behaviour` Add|Set, interaction reference "Stats"). The Q&A (L26525) says "stat
  modifications could be a little bit more complicated... no built-in way to do stat changes" from item metadata.
  **Look for `Modifier` classes next to `EntityStatMap` in the sources jar.** Fallback [INFERRED]: store our own
  bonus in a persistent component and re-apply it on join / respawn.
- Custom stat types (e.g. RPG XP as a stat) are [NOT DOCUMENTED]. Use our own component (section 7).

---

## 5. Player utilities

**Chat** [DOC][OT]: `playerRef.sendMessage(Message.raw("text").color("#6fcf73").bold(true));`, `.italic(true)`,
`.color(Color.RED)` (chat guide, `Color` is probably `java.awt.Color` [INFERRED]), `Message.join(m1, m2, ...)`,
`Message.translation(key)`, broadcast `Universe.get().sendMessage(msg)`, from commands `context.sendMessage(msg)`.
Chat formatting: `PlayerChatEvent` (async) has `getSender()`, `getContent()/setContent()`, `setCancelled()`,
`setFormatter((playerRef, msg) -> Message)`.

**Notification toast** [OT][DOC]: `NotificationUtil.sendNotification(playerRef.getPacketHandler(), Message primary, Message secondary, NotificationStyle.Success);`
(the doc's overload takes an item icon `(ItemWithAllMetadata) new ItemStack("Weapon_Sword_Mithril",1).toPacket()`).

**Big on-screen titles**: a Java util (`EventTitleUtil`) is **[NOT DOCUMENTED]**. It does exist as data: the trigger-volume effect
"Show Event Title" has Primary Title, Secondary Title, Is Major, Icon, Duration, Fade In/Out Duration (L81089). So a server
event-title packet exists. **[INFERRED]** Search the jar for `EventTitle`.

**Sounds** [DOC] "Playing Sounds" (L89615):
```java
int index = SoundEvent.getAssetMap().getIndex("SFX_Cactus_Large_Hit");   // names: "Sounds" page L28396
world.execute(() -> {
  TransformComponent t = store.getComponent(playerRef, EntityModule.get().getTransformComponentType());
  SoundUtil.playSoundEvent3dToPlayer(playerRef, index, SoundCategory.UI, t.getPosition(), store);
});   // SoundCategory: Music, Ambient, SFX, UI
```

**Teleport** [DOC] "Teleporting the player" (L92392): you can only teleport from the world the player is in.
```java
Teleport tp = Teleport.createForPlayer(targetWorld, new Transform(x, y, z));
// or new Transform(new Vector3d(x,y,z), new Rotation(yaw, pitch, 0))
store.addComponent(ref, Teleport.getComponentType(), tp);
```
Position read: `playerRef.getTransform().getPosition()` [OT][DOC]. Head yaw: `playerRef.getHeadRotation().yaw()` [OT].

**Respawn point**: [NOT DOCUMENTED]. Related [DOC]: `world.getWorldConfig().getSpawnProvider()` → `ISpawnProvider.getSpawnPoint(world, uuid)` (Instances L51740).

**Game mode**: setting it from Java is [NOT DOCUMENTED]. Seen: `GameMode.Adventure` (as a command permission group,
`this.setPermissionGroup(GameMode.Adventure)`), the `ChangeGameModeEvent` ECS event, and the "Set Game Mode" trigger-volume effect.

**Inventory** [DOC] "Inventory Management" (L90485), current API:
```java
// Section components: InventoryComponent.Backpack / Tool / Utility / Armor / Storage / Hotbar  (each has getComponentType())
InventoryComponent storage = store.getComponent(ref, InventoryComponent.Storage.getComponentType());
ItemContainer c = storage.getInventory();
c.addItemStack(new ItemStack("Stone", 64));
c.addItemStackToSlot((short)4, stack);
c.removeItemStack(stack);
c.removeItemStackFromSlot((short)4);
// Whole inventory view [OT]:
ItemContainer all = InventoryComponent.getCombined(store, ref, InventoryComponent.EVERYTHING);
all.forEach((slot, stack) -> { /* stack.getItemId(), stack.getQuantity() [INFERRED getQuantity] */ });
```
`ItemStack` constructors: `(id)`, `(id, qty)`, `(id, qty, BsonDocument metadata)`, `(id, qty, durability, maxDurability, metadata)`.
ItemStacks are immutable: `stack.withMetadata(KEY, CODEC, value)`, `getFromMetadataOrDefault(KEY, CODEC)`.
Per-stack custom names/descriptions "supported now, backed by metadata" (Q&A L26520). The API isn't shown.
Item registry: `Item.getAssetMap().getAsset(itemId).getTranslationKey()` (UI guide L56134).
**Counting/removing N of an item by id** (e.g. `removeItemStack(new ItemStack(id, n))` across slots): semantics [NOT DOCUMENTED].

**Model scale**: only `Model.createScaledModel(modelAsset, scale)` when you build an entity (L87686). The Q&A says scaling NPCs at
runtime "should be possible" (L26535). No API is given. A packet named `BuilderToolSetEntityScale` exists (L92015).

---

## 6. World

- **Set block** [DOC] "Block Components" (L81980): `world.setBlock(x, y, z, "Rock_Ice");` on the world thread (`world.execute`).
  Block ids are asset names like `Rock_Ice`, `Rock_Stone`. **Reading a block** has no simple documented call. The Q&A admits
  "getting a block in the world takes ~10 calls". [OT] reads blocks via `ChunkStore` / `BlockSection` / `BlockType` (see `BlockFinder.java`).
- Chunk math: chunks are 32 wide (`globalX = localX + chunk.getX() * 32`). `ChunkUtil.indexBlockInColumn(x,y,z)`, `xFromBlockInColumn(i)`...
- Block ticking / block components: `Component<ChunkStore>`, `getChunkStoreRegistry().registerComponent(...)`,
  `worldChunk.setTicking(x,y,z,true)`, `BlockTickStrategy.CONTINUE/IGNORED` (L81870-82100).
- **Prefabs from code: [NOT DOCUMENTED].** Prefabs are JSON, made with `/editprefab new <world>`, `/prefab save|load|list` (Prefabs guide L12503).
  Code-free options: the trigger-volume effect **"Paste Prefab"** (Prefab or Prefab List asset, L80933), and instance templates (section 8).
  There's a `PrefabPasteEvent` (cancellable ECS event).
- **Time of day get/set: [NOT DOCUMENTED].** There's a `MoonPhaseChangeEvent`, and NPC sensors `Time` / `Weather`.
- **Zone/biome name at a position**: [OT] `player.getWorldMapTracker().getCurrentZone()` → `ZoneDiscoveryInfo` with `zoneName()` /
  `regionName()` (player's current zone only). By arbitrary position: [NOT DOCUMENTED]. Events: `DiscoverZoneEvent`, `DiscoverInstanceEvent`.
- World access: `Universe.get().getWorld(name or uuid)`, `player.getWorld()`, `Universe.get().getWorld(playerRef.getWorldUuid())`,
  `world.getEntityStore().getStore()`, `store.getExternalData().getWorld()`.
- Map markers [OT]: `WorldMapManager` + `MarkersCollector`/`MapMarkerBuilder`, registered on `AddWorldEvent`.

---

## 7. Plugin plumbing

### Manifest (0.8) [DOC] "Updating Your Mod" (L87908)
```json
{
  "Group": "HytaleRPG",
  "Name": "HytaleRPG",
  "Version": "0.1.0",
  "Description": "...",
  "Authors": [ { "Name": "djsaintg" } ],
  "Main": "dev.hytalerpg.HytaleRpgPlugin",
  "ServerVersion": ">=0.8.0-pre <0.9.0",
  "Dependencies": {},
  "OptionalDependencies": {},
  "LoadBefore": {},
  "DisabledByDefault": false,
  "IncludesAssetPack": true,
  "SubPlugins": []
}
```
- Changes from our 0.7.4 manifest: use a **range** `">=0.8.0-pre <0.9.0"` ("all of Update 8"). Without the upper bound the mod
  shows a red triangle when the version doesn't match. The new optional keys are `Dependencies`, `OptionalDependencies`, `LoadBefore`,
  `DisabledByDefault`, `SubPlugins` (I can't tell from the docs if they're new in 0.8 or just weren't shown before).
- Dependencies on built-in modules (fixes the `Query.validateRegistry ... query is null` NPE at startup) [DOC] L82090:
  `"Dependencies": { "Hytale:EntityModule": "*", "Hytale:BlockModule": "*" }`. **[INFERRED]** NPC features may need a similar
  dependency on the NPC plugin. Its id is [NOT DOCUMENTED] (`Hytale:NPCPlugin`?).
- Mod icon: `resources/icon-256.png` (256x256).

### Lifecycle [OT][DOC]
```java
public final class HytaleRpgPlugin extends JavaPlugin {
  public HytaleRpgPlugin(@Nonnull JavaPluginInit init) { super(init); }
  @Override protected void setup() { /* register components, systems, commands, events */ }
  @Override protected void start() { /* world-dependent stuff; block-component example registers ChunkStore systems here */ }
}
// getEventRegistry().registerGlobal(PlayerReadyEvent.class, this::onReady);
// getCommandRegistry().registerCommand(new MyCommand());
// getEntityStoreRegistry().registerSystem(...); getChunkStoreRegistry()...
// getCodecRegistry(Interaction.CODEC).register(id, Cls.class, Cls.CODEC);
// registerInputAction(PlayerInputActionEvent.Started.class, "MyMod_Key", e -> e.getPlayerRefComponent().sendMessage(...)); (0.8.0-pre.8+, L89490)
```
`PlayerReadyEvent`: `event.getPlayer()` (Player) and `event.getPlayerRef()` (**returns `Ref<EntityStore>`**, L90765).

### Threading [DOC]
- `world.execute(() -> { ... })` queues work on that world's thread. Entity spawns, `setBlock`, stat changes and component writes
  must run there. `AbstractPlayerCommand.execute(...)` is already on the right thread. `CommandBase.executeSync` is not (examples wrap in `world.execute`).
- Inside systems, change entities through the `CommandBuffer` (`addComponent`, `removeComponent`, `getComponent`). The block example
  says "you cannot call store functions from a system", so it uses `world.execute`.
- Ticking: `TickingSystem<EntityStore>.tick(float dt, int index, Store<EntityStore>)` [OT], `EntityTickingSystem`,
  `DelayedEntitySystem(float seconds)`, `RefChangeSystem<EntityStore, C>` (onComponentAdded/Set/Removed), `HolderSystem` (onEntityAdd/Removed).

### Persistence
- **Data dir** [OT]: `getDataDirectory()` (a `Path`) is what Objective Tracker uses for its own JSON files.
- **Config file** [DOC] L92460: `private final Config<MyConfig> config = this.withConfig("MyConfig", MyConfig.CODEC);` (must be a
  field/constructor, not later). `config.save()` in setup. `config.get()`. Codec keys must be **Capitalised**. The file lands in the server's mods folder.
- **Per-player saved data** [DOC] "Storing Persistent Data on the Player" (L90057): a `Component<EntityStore>` with a `BuilderCodec`,
  registered with the **codec overload** `getEntityStoreRegistry().registerComponent(MyData.class, "MyDataComponent", MyData.CODEC)`.
  Then `store.putComponent(...)` (persists; `addComponent` is "temporary"), `store.replaceComponent(...)`,
  `store.ensureAndGetComponent(ref, type)`. Codecs: `Codec.INTEGER/STRING/FLOAT`, `new MapCodec<>(Codec.STRING, HashMap::new, false)`,
  `.addValidator(Validators.nonNull())`. Must have a no-arg constructor + `clone()`.
- Logging: `HytaleLogger.forEnclosingClass()`, `LOGGER.atInfo().log("x %s", v)`, `/log MyPlugin --level fine`.

---

## 8. Instances, encounters, quests/objectives

### Instances [DOC] "Instance System" (lv-LV copy, English text, L51636). Very useful for dungeons
```java
CompletableFuture<World> f = InstancesPlugin.get().spawnInstance("Challenge_Combat_1", currentWorld, returnPoint /*Transform*/);
World inst = f.join();                                   // examples call this inside world.execute
InstancesPlugin.teleportPlayerToInstance(playerRefEntity, componentAccessor, inst, null /*return override*/);
InstancesPlugin.teleportPlayerToLoadingInstance(playerRef.getReference(), playerRef.getReference().getStore(), f, null);
InstancesPlugin.exitInstance(player.getReference(), player.getReference().getStore());   // uses saved return point
InstancesPlugin.safeRemoveInstance(instWorld);
```
- Templates: asset pack `Server/Instances/<Name>/` with an `instance.bson` config. The format of `instance.bson` is [NOT DOCUMENTED].
  (A "Challenge_Combat_1" example name suggests vanilla templates exist. Look in Assets.zip `Server/Instances/`.)
- Return point: `world.getWorldConfig().getSpawnProvider().getSpawnPoint(world, uuid)` or `new Transform()`.

### Encounter waves
`Template_Encounter_Waves`: **[NOT DOCUMENTED]**. Closest documented pieces: NPC actions `TriggerSpawnBeacon`, `TriggerSpawners`
(manual spawn markers), `Spawn`, `Die`, `Despawn`, `Remove`. Trigger volumes ("On Enter" → Paste Prefab / Send Message / Show Event Title /
Teleport / Give Item / Damage Entity / Run Root Interaction / Set Game Mode / Trigger NPC Markers, L80627-81140).
Custom trigger effects/conditions in Java (L81146):
```java
public class YourEffect extends TriggerEffect {
  public static final BuilderCodec<YourEffect> CODEC = BuilderCodec.builder(YourEffect.class, YourEffect::new, BASE_CODEC)
      .append(new KeyedCodec<>("SomeKey", Codec.STRING), (o, v) -> o.someValue = v, o -> o.someValue).add().build();
  private String someValue;
  @Override public void execute(@Nonnull TriggerContext context) { }
}
// setup(): TriggerEffect.CODEC.register("YourEffectID", YourEffect.class, YourEffect.CODEC);
// conditions: extends TriggerCondition, boolean test(TriggerContext), TriggerCondition.CODEC.register(...)
```
So the world builder can place a volume that calls into our plugin ("start quest X", "spawn wave 2").

### Built-in objective/quest system
- Q&A (L26542, May 2026): "The objective system is still in the codebase, we just removed all usages of it... likely to make a
  reappearance in dungeons... **The objective plugin works today if you wish to use it.**"
- NPC hooks: `StartObjective {Objective: <asset>}` (start for the interacting player), `CompleteTask`, `HasTask {TasksById}`.
  There's an entity/model `Objective_Location_Marker` (L29759).
- Java API and objective asset format: **[NOT DOCUMENTED]**. Probably under `com.hypixel.hytale.builtin.*` [INFERRED]. Read it in the sources jar before deciding to reuse or skip it.
  Our own quest system (Objective Tracker style) is the safe default.

---

## Biggest gaps (fix these first with the 0.8.2 sources jar)

1. NPC custom action builder classes (`BuilderActionOpenBarterShop` pattern): how an action gets the interacting player. This is the core of NPC dialogue.
2. Package names for the UI page classes, the `CustomPageLifetime` constants, using `Activating` with literal `EventData` values, and closing a page from inside it.
3. The attacker/source getter on `Damage`, and whether `Damage` events can change the amount (`setAmount`?).
4. Stat max modifiers (`StaticModifier` or similar). Nothing in the docs.
5. Event titles, respawn point, game mode setter, time of day, prefab paste from code, block read. None are documented.
6. Getting a role name from an NPC entity (`NPCEntity` / `INonPlayerCharacter` methods).
