package com.dialogues.server;

import com.dialogues.config.DialoguesConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;

public final class DialogueMute {
    public static boolean isMuted(ServerPlayer p) {
        if (p.getTags().contains("dialogues_mute")) return true;
        if (DialoguesConfig.COMMON.mutedDimensions.get().contains(p.level().dimension().location().toString())) return true;
        var ids = DialoguesConfig.COMMON.mutedNearbyEntities.get();
        if (ids.isEmpty()) return false;
        return !p.level().getEntities(p, p.getBoundingBox().inflate(32.0), e -> ids.contains(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString())).isEmpty();
    }
}
