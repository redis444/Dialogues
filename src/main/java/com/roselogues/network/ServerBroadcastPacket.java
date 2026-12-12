package com.roselogues.network;

import com.roselogues.client.ClientDialogueHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public class ServerBroadcastPacket {
    private final String key;
    private final UUID speakerUuid;
    private final String voiceType;
    private final float voicePitch;
    private final String personality;
    private final ResourceLocation targetId;
    private final int phraseIndex;

    public ServerBroadcastPacket(String key, UUID speakerUuid, String voiceType, float voicePitch,
                                 String personality, ResourceLocation targetId, int phraseIndex) {
        this.key = key;
        this.speakerUuid = speakerUuid;
        this.voiceType = voiceType != null ? voiceType : "auto";
        this.voicePitch = voicePitch;
        this.personality = personality != null ? personality : "default";
        this.targetId = targetId;
        this.phraseIndex = phraseIndex;
    }

    public static void encode(ServerBroadcastPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.key, 64);
        buf.writeUUID(msg.speakerUuid);
        buf.writeUtf(msg.voiceType, 32);
        buf.writeFloat(msg.voicePitch);
        buf.writeUtf(msg.personality, 32);
        buf.writeBoolean(msg.targetId != null);
        if (msg.targetId != null) {
            buf.writeResourceLocation(msg.targetId);
        }
        buf.writeVarInt(msg.phraseIndex);
    }

    public static ServerBroadcastPacket decode(FriendlyByteBuf buf) {
        String key = buf.readUtf(64);
        UUID uuid = buf.readUUID();
        String vType = buf.readUtf(32);
        float vPitch = buf.readFloat();
        String pers = buf.readUtf(32);
        ResourceLocation tId = buf.readBoolean() ? buf.readResourceLocation() : null;
        int idx = buf.readVarInt();
        return new ServerBroadcastPacket(key, uuid, vType, vPitch, pers, tId, idx);
    }

    public static void handle(ServerBroadcastPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientDialogueHandler.onBroadcastReceived(
                        msg.key, msg.speakerUuid, msg.voiceType, msg.voicePitch,
                        msg.personality, msg.targetId, msg.phraseIndex
                )
        ));
        ctx.get().setPacketHandled(true);
    }
}