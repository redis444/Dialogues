package com.dialogues.network;

import com.dialogues.DialoguesMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public class ModNetwork {
    private static final String PROTOCOL_VERSION = "6";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(DialoguesMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    public static void register() {
        int id = 0;

        CHANNEL.messageBuilder(ServerBroadcastPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .decoder(ServerBroadcastPacket::decode)
                .encoder(ServerBroadcastPacket::encode)
                .consumerMainThread(ServerBroadcastPacket::handle)
                .add();

        CHANNEL.messageBuilder(ClientVoiceSyncPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .decoder(ClientVoiceSyncPacket::decode)
                .encoder(ClientVoiceSyncPacket::encode)
                .consumerMainThread(ClientVoiceSyncPacket::handle)
                .add();

        CHANNEL.messageBuilder(ClientCustomSoundPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .decoder(ClientCustomSoundPacket::decode)
                .encoder(ClientCustomSoundPacket::encode)
                .consumerMainThread(ClientCustomSoundPacket::handle)
                .add();

        CHANNEL.messageBuilder(ServerCustomSoundPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .decoder(ServerCustomSoundPacket::decode)
                .encoder(ServerCustomSoundPacket::encode)
                .consumerMainThread(ServerCustomSoundPacket::handle)
                .add();

        CHANNEL.messageBuilder(ThoughtRequestPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .decoder(ThoughtRequestPacket::decode)
                .encoder(ThoughtRequestPacket::encode)
                .consumerMainThread(ThoughtRequestPacket::handle)
                .add();
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }

    public static void sendToPlayer(ServerPlayer player, Object packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}