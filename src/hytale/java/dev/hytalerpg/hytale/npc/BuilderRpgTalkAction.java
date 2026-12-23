package dev.hytalerpg.hytale.npc;

import com.google.gson.JsonElement;
import com.hypixel.hytale.server.npc.asset.builder.BuilderDescriptorState;
import com.hypixel.hytale.server.npc.asset.builder.BuilderSupport;
import com.hypixel.hytale.server.npc.asset.builder.InstructionType;
import com.hypixel.hytale.server.npc.corecomponents.builders.BuilderActionBase;
import com.hypixel.hytale.server.npc.instructions.Action;
import java.util.EnumSet;
import javax.annotation.Nonnull;

/** Role JSON: {@code { "Type": "RpgTalk" }} inside an InteractionInstruction. Modelled on BuilderActionOpenBarterShop. */
public class BuilderRpgTalkAction extends BuilderActionBase {
    @Nonnull
    @Override
    public String getShortDescription() {
        return "Hytale RPG: talk to this NPC (opens its dialogue for the interacting player)";
    }

    @Nonnull
    @Override
    public String getLongDescription() {
        return getShortDescription();
    }

    @Nonnull
    @Override
    public Action build(@Nonnull BuilderSupport builderSupport) {
        return new RpgTalkAction(this);
    }

    @Nonnull
    @Override
    public BuilderDescriptorState getBuilderDescriptorState() {
        return BuilderDescriptorState.Stable;
    }

    @Nonnull
    @Override
    public BuilderRpgTalkAction readConfig(@Nonnull JsonElement data) {
        requireInstructionType(EnumSet.of(InstructionType.Interaction));
        return this;
    }
}
