package com.dialogues.server;

import com.dialogues.config.DialoguesConfig;
import com.dialogues.config.PhraseManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class DiscoveryTracker {
    public static void scan(ServerPlayer p) {
        if (!PhraseManager.hasFirstLines() || !DialoguesConfig.COMMON.firstDiscovery.get() || DialoguesConfig.COMMON.chatSpeechMode.get()) return;
        if (p.isCreative() || p.isSpectator() || !p.isAlive() || DialogueMute.isMuted(p)) return;
        CompoundTag data = p.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        CompoundTag seen = persisted.getCompound("dialogues_seen");
        persisted.put("dialogues_seen", seen);
        var level = p.serverLevel();
        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var structure : level.structureManager().getAllStructuresAt(p.blockPosition()).keySet()) {
            if (level.structureManager().getStructureWithPieceAt(p.blockPosition(), structure).isValid() && fire(p, seen, structures.getKey(structure))) return;
        }
        for (Mob mob : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(10.0), m -> m.isAlive() && !m.isInvisible())) {
            if (p.hasLineOfSight(mob) && fire(p, seen, BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()))) return;
        }
        var inventory = p.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && fire(p, seen, BuiltInRegistries.ITEM.getKey(stack.getItem()))) return;
        }
        level.getBiome(p.blockPosition()).unwrapKey().ifPresent(k -> fire(p, seen, k.location()));
    }

    private static boolean fire(ServerPlayer p, CompoundTag seen, ResourceLocation id) {
        if (id == null || seen.getBoolean(id.toString())) return false;
        String line = PhraseManager.firstLine(id.toString());
        if (line == null || !ServerDialogueHandler.firstReady(p)) return false;
        seen.putBoolean(id.toString(), true);
        ServerDialogueHandler.forceTriggerCustomText(p, line);
        return true;
    }
}
