package dev.hytalerpg.hytale;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.protocol.packets.interface_.Page;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import dev.hytalerpg.core.Content;
import dev.hytalerpg.core.GameEngine;
import dev.hytalerpg.core.PlayerState;
import java.util.List;
import javax.annotation.Nonnull;

/** /rpg talents: the class's talents, learned ones ticked, learnable ones with a Learn button. */
public final class TalentPage extends InteractiveCustomUIPage<TalentPage.Data> {
    public static final String LAYOUT = "HytaleRPG/Talents.ui";
    static final int ROWS = 6;

    public TalentPage(@Nonnull PlayerRef playerRef) {
        super(playerRef, CustomPageLifetime.CanDismiss, Data.CODEC);
    }

    @Override
    public void build(@Nonnull Ref<EntityStore> ref, @Nonnull UICommandBuilder ui, @Nonnull UIEventBuilder events, @Nonnull Store<EntityStore> store) {
        ui.append(LAYOUT);
        GameEngine e = RpgPlugin.get().engine();
        PlayerState s = RpgPlugin.get().players().get(playerRef.getUuid());
        Content.PlayerClass cls = e == null ? null : e.content().classes.get(s.playerClass);
        ui.set("#Heading.Text", cls == null ? "Talents" : cls.name + " talents");
        ui.set("#Points.Text", s.skillPoints + " talent point" + (s.skillPoints == 1 ? "" : "s") + " to spend - level " + s.level);
        List<Content.Talent> talents = cls == null ? List.of() : cls.talents;
        List<Content.Talent> learnable = e == null ? List.of() : e.learnable(s);
        for (int i = 0; i < ROWS; i++) {
            boolean used = i < talents.size();
            ui.set("#Row" + i + ".Visible", used);
            if (!used) continue;
            Content.Talent t = talents.get(i);
            boolean have = s.talents.contains(t.id);
            boolean can = learnable.contains(t);
            String req = t.level > 1 ? " (level " + t.level + ")" : "";
            ui.set("#Name" + i + ".Text", (have ? "[x] " : "") + t.name + " - " + t.cost + " pt" + req + "\n" + t.description);
            ui.set("#Learn" + i + ".Visible", can);
            if (can) {
                events.addEventBinding(CustomUIEventBindingType.Activating, "#Learn" + i, EventData.of(Data.ACTION, t.id), false);
            }
        }
        events.addEventBinding(CustomUIEventBindingType.Activating, "#Close", EventData.of(Data.ACTION, "close"), false);
    }

    @Override
    public void handleDataEvent(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull Data data) {
        Player player = store.getComponent(ref, Player.getComponentType());
        if (player == null) return;
        if (data.action == null || data.action.equals("close")) {
            player.getPageManager().setPage(ref, store, Page.None);
            return;
        }
        RpgPlugin.get().learnTalent(playerRef, data.action);
        // redraw with the new points/ticks
        player.getPageManager().openCustomPage(ref, store, new TalentPage(playerRef));
    }

    public static final class Data {
        static final String ACTION = "Action";
        public static final BuilderCodec<Data> CODEC = BuilderCodec.builder(Data.class, Data::new)
            .append(new KeyedCodec<>(ACTION, Codec.STRING), (d, s) -> d.action = s, d -> d.action).add()
            .build();
        private String action;
    }
}
