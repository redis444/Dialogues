package com.dialogues.server;

import com.dialogues.config.DialoguesConfig;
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
        if (!DialoguesConfig.COMMON.firstDiscovery.get() || DialoguesConfig.COMMON.chatSpeechMode.get()) return;
        if (p.isCreative() || p.isSpectator() || !p.isAlive() || DialogueMute.isMuted(p)) return;
        CompoundTag data = p.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        boolean first = !persisted.contains("dialogues_seen");
        CompoundTag seen = persisted.getCompound("dialogues_seen");
        persisted.put("dialogues_seen", seen);
        var level = p.serverLevel();
        var inventory = p.getInventory();
        ResourceLocation biome = level.getBiome(p.blockPosition()).unwrapKey().map(k -> k.location()).orElse(null);
        if (first) {
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                ItemStack stack = inventory.getItem(i);
                if (!stack.isEmpty()) seen.putBoolean("discover_item|" + BuiltInRegistries.ITEM.getKey(stack.getItem()), true);
            }
            if (biome != null) seen.putBoolean("discover_biome|" + biome, true);
            return;
        }
        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var structure : level.structureManager().getAllStructuresAt(p.blockPosition()).keySet()) {
            ResourceLocation id = structures.getKey(structure);
            if (isNew(seen, "discover_structure", id) && level.structureManager().getStructureWithPieceAt(p.blockPosition(), structure).isValid() && discover(p, seen, "discover_structure", id)) return;
        }
        for (Mob mob : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(10.0), m -> m.isAlive() && !m.isInvisible())) {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
            if (isNew(seen, "discover_mob", id) && p.hasLineOfSight(mob) && discover(p, seen, "discover_mob", id)) return;
        }
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) continue;
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (isNew(seen, "discover_item", id) && discover(p, seen, "discover_item", id)) return;
        }
        if (isNew(seen, "discover_biome", biome)) discover(p, seen, "discover_biome", biome);
    }

    private static boolean isNew(CompoundTag seen, String key, ResourceLocation id) {
        return id != null && !seen.getBoolean(key + "|" + id);
    }

    private static boolean discover(ServerPlayer p, CompoundTag seen, String key, ResourceLocation id) {
        if (!ServerDialogueHandler.canDiscover(p, key)) return false;
        seen.putBoolean(key + "|" + id, true);
        ServerDialogueHandler.tryTriggerDialogue(p, key, id);
        return true;
    }
}
