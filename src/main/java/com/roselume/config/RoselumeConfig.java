package com.roselume.config;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class RoselumeConfig {
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Common COMMON;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        COMMON = new Common(builder);
        COMMON_SPEC = builder.build();
    }

    public static class Common {
        public final ForgeConfigSpec.BooleanValue enabled;
        public final ForgeConfigSpec.IntValue lightThreshold;
        public final ForgeConfigSpec.BooleanValue onlyIndoorsOrUnderground;
        public final ForgeConfigSpec.BooleanValue ignoreWithNightVision;
        public final ForgeConfigSpec.BooleanValue onlySurvivalOrAdventure;
        public final ForgeConfigSpec.BooleanValue moveWholeStack;
        public final ForgeConfigSpec.BooleanValue autoReturnOnLight;
        public final ForgeConfigSpec.BooleanValue playEquipSound;
        public final ForgeConfigSpec.IntValue manualUnequipCooldownMs;
        public final ForgeConfigSpec.IntValue fallbackCheckIntervalMs;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> allowedTorchItems;

        private volatile Set<Item> cachedItems = Set.of();

        public Common(ForgeConfigSpec.Builder builder) {
            builder.translation("roselume.config.category.general").push("general");

            enabled = builder
                    .translation("roselume.config.enabled")
                    .define("enabled", true);

            lightThreshold = builder
                    .translation("roselume.config.lightThreshold")
                    .defineInRange("lightThreshold", 7, 0, 15);

            onlyIndoorsOrUnderground = builder
                    .translation("roselume.config.onlyIndoorsOrUnderground")
                    .define("onlyIndoorsOrUnderground", false);

            ignoreWithNightVision = builder
                    .translation("roselume.config.ignoreWithNightVision")
                    .define("ignoreWithNightVision", true);

            onlySurvivalOrAdventure = builder
                    .translation("roselume.config.onlySurvivalOrAdventure")
                    .define("onlySurvivalOrAdventure", true);

            moveWholeStack = builder
                    .translation("roselume.config.moveWholeStack")
                    .define("moveWholeStack", true);

            autoReturnOnLight = builder
                    .translation("roselume.config.autoReturnOnLight")
                    .define("autoReturnOnLight", true);

            playEquipSound = builder
                    .translation("roselume.config.playEquipSound")
                    .define("playEquipSound", true);

            manualUnequipCooldownMs = builder
                    .translation("roselume.config.manualUnequipCooldownMs")
                    .defineInRange("manualUnequipCooldownMs", 4000, 0, 60000);

            fallbackCheckIntervalMs = builder
                    .translation("roselume.config.fallbackCheckIntervalMs")
                    .defineInRange("fallbackCheckIntervalMs", 1000, 0, 10000);

            allowedTorchItems = builder
                    .translation("roselume.config.allowedTorchItems")
                    .defineListAllowEmpty("allowedTorchItems",
                            List.of(
                                    "minecraft:torch",
                                    "minecraft:soul_torch",
                                    "minecraft:redstone_torch",
                                    "minecraft:lantern",
                                    "minecraft:soul_lantern"
                            ),
                            o -> o instanceof String);

            builder.pop();
        }

        public void refreshCaches() {
            Set<Item> resolved = new HashSet<>();
            for (String raw : allowedTorchItems.get()) {
                if (raw == null || raw.isBlank()) continue;
                ResourceLocation id = ResourceLocation.tryParse(raw.trim().toLowerCase(Locale.ROOT));
                if (id == null) continue;
                Item item = ForgeRegistries.ITEMS.getValue(id);
                if (item != null && item != Items.AIR) {
                    resolved.add(item);
                }
            }
            cachedItems = Collections.unmodifiableSet(resolved);
        }

        public boolean isAllowedTorch(Item item) {
            if (item == null || item == Items.AIR) return false;
            if (cachedItems.isEmpty() && !allowedTorchItems.get().isEmpty()) {
                refreshCaches();
            }
            return cachedItems.contains(item);
        }
    }
}