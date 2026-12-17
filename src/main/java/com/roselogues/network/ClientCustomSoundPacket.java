package com.roselogues.network;

import com.roselogues.client.CustomVoiceSoundManager;
import com.roselogues.server.ServerDialogueHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ClientCustomSoundPacket {
    private final byte[] oggData;

    public ClientCustomSoundPacket(byte[] oggData) {
        this.oggData = (oggData != null && oggData.length <= CustomVoiceSoundManager.MAX_FILE_BYTES) ? oggData : new byte[0];
    }

    public static void encode(ClientCustomSoundPacket msg, FriendlyByteBuf buf) {
        buf.writeByteArray(msg.oggData);
    }

    public static ClientCustomSoundPacket decode(FriendlyByteBuf buf) {
        return new ClientCustomSoundPacket(buf.readByteArray(CustomVoiceSoundManager.MAX_FILE_BYTES));
    }

    public static void handle(ClientCustomSoundPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) {
                ServerDialogueHandler.updatePlayerCustomSound(sender, msg.oggData);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}