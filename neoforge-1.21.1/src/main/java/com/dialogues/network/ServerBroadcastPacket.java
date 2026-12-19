package com.dialogues.network;
import com.dialogues.DialoguesMod;
import com.dialogues.client.ClientDialogueHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.UUID;
public record ServerBroadcastPacket(String key, UUID speakerUuid, String voiceType, float voicePitch, String personality, ResourceLocation targetId, int phraseIndex) implements CustomPacketPayload {
    public static final Type<ServerBroadcastPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "broadcast"));
    public static final StreamCodec<FriendlyByteBuf, ServerBroadcastPacket> STREAM_CODEC = StreamCodec.of(
        (buf, msg) -> {
            buf.writeUtf(msg.key, 64); buf.writeUUID(msg.speakerUuid); buf.writeUtf(msg.voiceType != null ? msg.voiceType : "auto", 32);
            buf.writeFloat(msg.voicePitch); buf.writeUtf(msg.personality != null ? msg.personality : "default", 256);
            buf.writeBoolean(msg.targetId != null); if (msg.targetId != null) buf.writeResourceLocation(msg.targetId); buf.writeVarInt(msg.phraseIndex);
        },
        buf -> new ServerBroadcastPacket(buf.readUtf(64), buf.readUUID(), buf.readUtf(32), buf.readFloat(), buf.readUtf(256), buf.readBoolean() ? buf.readResourceLocation() : null, buf.readVarInt())
    );
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void handle(ServerBroadcastPacket msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientDialogueHandler.onBroadcastReceived(msg.key, msg.speakerUuid, msg.voiceType, msg.voicePitch, msg.personality, msg.targetId, msg.phraseIndex));
    }
}