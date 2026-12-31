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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class DiscoveryTracker {
    public static void scan(ServerPlayer p) {
        if (DialoguesConfig.COMMON.chatSpeechMode.get() || p.isCreative() || p.isSpectator() || !p.isAlive() || DialogueMute.isMuted(p)) return;
        CompoundTag data = p.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        long posLong = p.blockPosition().asLong();
        boolean samePos = persisted.contains("dialogues_scan_pos") && persisted.getLong("dialogues_scan_pos") == posLong;
        boolean hasFirst = DialoguesConfig.COMMON.firstDiscovery.get() && PhraseManager.hasFirstLines();
        if (samePos && !hasFirst) return;
        persisted.putLong("dialogues_scan_pos", posLong);
        var level = p.serverLevel();
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<ResourceLocation> inside = new ArrayList<>();
        for (var structure : level.structureManager().getAllStructuresAt(p.blockPosition()).keySet()) {
            ResourceLocation id = registry.getKey(structure);
            if (id != null && level.structureManager().getStructureWithPieceAt(p.blockPosition(), structure).isValid()) inside.add(id);
        }
        inside.sort(Comparator.comparing(ResourceLocation::toString));
        String now = inside.isEmpty() ? "" : inside.get(0).toString();
        long time = level.getGameTime();
        boolean entered = !now.isEmpty() && (!now.equals(persisted.getString("dialogues_structure")) || time - persisted.getLong("dialogues_structure_time") > 1200L);
        if (!now.isEmpty()) persisted.putLong("dialogues_structure_time", time);
        if (hasFirst && scanFirst(p, persisted, inside)) {
            persisted.putString("dialogues_structure", now);
            return;
        }
        if (entered && ServerDialogueHandler.canEnter(p, "structure_enter")) {
            persisted.putString("dialogues_structure", now);
            ServerDialogueHandler.tryTriggerDialogue(p, "structure_enter", inside.get(0));
        }
    }

    private static boolean scanFirst(ServerPlayer p, CompoundTag persisted, List<ResourceLocation> inside) {
        CompoundTag seen = persisted.getCompound("dialogues_seen");
        persisted.put("dialogues_seen", seen);
        long posLong = p.blockPosition().asLong();
        boolean samePos = persisted.contains("dialogues_scan_pos") && persisted.getLong("dialogues_scan_pos") == posLong;
        boolean hasFirst = DialoguesConfig.COMMON.firstDiscovery.get() && PhraseManager.hasFirstLines();
        if (samePos && !hasFirst) return;
        persisted.putLong("dialogues_scan_pos", posLong);
        var level = p.serverLevel();
        for (ResourceLocation id : inside) if (fire(p, seen, id)) return true;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(10.0), m -> m.isAlive() && !m.isInvisible())) {
            ResourceLocation mobId = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
            if (mobId != null && !seen.getBoolean(mobId.toString()) && PhraseManager.firstLine(mobId.toString()) != null && p.hasLineOfSight(mob) && fire(p, seen, mobId)) return true;
        }
        var inventory = p.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && fire(p, seen, BuiltInRegistries.ITEM.getKey(stack.getItem()))) return true;
        }
        var biome = level.getBiome(p.blockPosition()).unwrapKey();
        return biome.isPresent() && fire(p, seen, biome.get().location());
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
