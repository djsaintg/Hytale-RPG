package dev.hytalerpg.hytale;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Content;
import javax.annotation.Nonnull;

/** The NPC dialogue window: speaker, paragraphs, up to 4 choices. Clicks go back to the engine. */
public final class DialoguePage extends InteractiveCustomUIPage<DialoguePage.Data> {
    public static final String LAYOUT = "HytaleRPG/Dialogue.ui";
    static final int MAX_TEXT = 4;
    static final int MAX_CHOICES = 4;

    private final String dialogueId;
    private final Content.Dialogue dialogue;

    public DialoguePage(@Nonnull PlayerRef playerRef, String dialogueId, Content.Dialogue dialogue) {
        super(playerRef, dialogue.canClose ? CustomPageLifetime.CanDismissOrCloseThroughInteraction : CustomPageLifetime.CantClose, Data.CODEC);
        this.dialogueId = dialogueId;
        this.dialogue = dialogue;
    }

    @Override
    public void build(@Nonnull Ref<EntityStore> ref, @Nonnull UICommandBuilder ui, @Nonnull UIEventBuilder events, @Nonnull Store<EntityStore> store) {
        ui.append(LAYOUT);
        ui.set("#Speaker.Text", dialogue.speaker);
        for (int i = 0; i < MAX_TEXT; i++) {
            boolean used = i < dialogue.text.size();
            ui.set("#Text" + i + ".Visible", used);
            if (used) ui.set("#Text" + i + ".Text", dialogue.text.get(i));
        }
        StringBuilder tips = new StringBuilder();
        for (int i = 0; i < MAX_CHOICES; i++) {
            boolean used = i < dialogue.choices.size();
            ui.set("#Choice" + i + ".Visible", used);
            if (!used) continue;
            Content.Choice c = dialogue.choices.get(i);
            ui.set("#Choice" + i + ".Text", c.label);
            if (!c.tooltip.isEmpty()) tips.append(c.label).append(": ").append(c.tooltip).append("\n");
            events.addEventBinding(CustomUIEventBindingType.Activating, "#Choice" + i, EventData.of(Data.CHOICE, Integer.toString(i)), false);
        }
        ui.set("#Tooltip.Text", tips.toString().strip());
        ui.set("#Tooltip.Visible", tips.length() > 0);
    }

    @Override
    public void handleDataEvent(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull Data data) {
        int choice = data.index();
        if (choice < 0) {
            sendUpdate();
            return;
        }
        // The engine decides what's next: another dialogue (replaces this page) or a close.
        RpgPlugin.get().onChoice(playerRef, dialogueId, choice);
    }

    /** Client -> server: which button was pressed. Same shape as ChoiceBasePage's event data. */
    public static final class Data {
        static final String CHOICE = "Choice";
        public static final BuilderCodec<Data> CODEC = BuilderCodec.builder(Data.class, Data::new)
            .append(new KeyedCodec<>(CHOICE, Codec.STRING), (d, s) -> d.raw = s, d -> d.raw).add()
            .build();
        private String raw;

        int index() {
            try {
                return raw == null ? -1 : Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                return -1;
            }
        }
    }
}
