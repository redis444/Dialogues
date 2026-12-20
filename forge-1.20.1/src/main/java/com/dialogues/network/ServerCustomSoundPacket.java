package com.dialogues.network;

import com.dialogues.client.CustomVoiceSoundManager;
import com.dialogues.util.OggValidation;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public class ServerCustomSoundPacket {
    private final UUID playerUuid;
    private final byte[] oggData;

    public ServerCustomSoundPacket(UUID playerUuid, byte[] oggData) {
        this.playerUuid = playerUuid;
        this.oggData = (oggData != null && oggData.length <= OggValidation.MAX_FILE_BYTES) ? oggData : new byte[0];
    }

    public static void encode(ServerCustomSoundPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.playerUuid);
        buf.writeByteArray(msg.oggData);
    }

    public static ServerCustomSoundPacket decode(FriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        byte[] data = buf.readByteArray(OggValidation.MAX_FILE_BYTES);
        return new ServerCustomSoundPacket(id, data);
    }

    public static void handle(ServerCustomSoundPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                CustomVoiceSoundManager.setRemoteOgg(msg.playerUuid, msg.oggData)
        ));
        ctx.get().setPacketHandled(true);
    }
}