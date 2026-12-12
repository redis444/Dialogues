package com.roselogues.network;

import com.roselogues.server.ServerDialogueHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ClientVoiceSyncPacket {
    private final String voiceType;
    private final float voicePitch;
    private final String personality;

    public ClientVoiceSyncPacket(String voiceType, float voicePitch, String personality) {
        this.voiceType = voiceType != null ? voiceType : "auto";
        this.voicePitch = voicePitch;
        this.personality = personality != null ? personality : "default";
    }

    public static void encode(ClientVoiceSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.voiceType, 32);
        buf.writeFloat(msg.voicePitch);
        buf.writeUtf(msg.personality, 32);
    }

    public static ClientVoiceSyncPacket decode(FriendlyByteBuf buf) {
        return new ClientVoiceSyncPacket(buf.readUtf(32), buf.readFloat(), buf.readUtf(32));
    }

    public static void handle(ClientVoiceSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) {
                ServerDialogueHandler.updatePlayerProfile(sender, msg.voiceType, msg.voicePitch, msg.personality);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}