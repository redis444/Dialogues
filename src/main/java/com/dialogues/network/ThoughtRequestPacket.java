package com.dialogues.network;

import com.dialogues.server.ServerDialogueHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public class ThoughtRequestPacket {
    private final String category;
    private final ResourceLocation targetId;
    private final UUID allyUuid;

    public ThoughtRequestPacket(String category, ResourceLocation targetId, UUID allyUuid) {
        this.category = category != null ? category : "thought_item";
        this.targetId = targetId;
        this.allyUuid = allyUuid;
    }

    public static void encode(ThoughtRequestPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.category, 32);
        buf.writeBoolean(msg.targetId != null);
        if (msg.targetId != null) buf.writeResourceLocation(msg.targetId);
        buf.writeBoolean(msg.allyUuid != null);
        if (msg.allyUuid != null) buf.writeUUID(msg.allyUuid);
    }

    public static ThoughtRequestPacket decode(FriendlyByteBuf buf) {
        String cat = buf.readUtf(32);
        ResourceLocation id = buf.readBoolean() ? buf.readResourceLocation() : null;
        UUID ally = buf.readBoolean() ? buf.readUUID() : null;
        return new ThoughtRequestPacket(cat, id, ally);
    }

    public static void handle(ThoughtRequestPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) {
                ServerDialogueHandler.handleThoughtRequest(sender, msg.category, msg.targetId, msg.allyUuid);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}