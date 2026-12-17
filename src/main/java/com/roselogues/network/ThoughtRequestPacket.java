package com.roselogues.network;

import com.roselogues.server.ServerDialogueHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ThoughtRequestPacket {
    private final String category;
    private final ResourceLocation targetId;

    public ThoughtRequestPacket(String category, ResourceLocation targetId) {
        this.category = category != null ? category : "thought_item";
        this.targetId = targetId;
    }

    public static void encode(ThoughtRequestPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.category, 32);
        buf.writeBoolean(msg.targetId != null);
        if (msg.targetId != null) buf.writeResourceLocation(msg.targetId);
    }

    public static ThoughtRequestPacket decode(FriendlyByteBuf buf) {
        String cat = buf.readUtf(32);
        ResourceLocation id = buf.readBoolean() ? buf.readResourceLocation() : null;
        return new ThoughtRequestPacket(cat, id);
    }

    public static void handle(ThoughtRequestPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) {
                ServerDialogueHandler.handleThoughtRequest(sender, msg.category, msg.targetId);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}