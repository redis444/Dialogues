package com.dialogues;

import com.dialogues.client.ClientDialogueHandler;
import com.dialogues.client.WorldDialogueRenderer;
import com.dialogues.config.PhraseManager;
import com.dialogues.config.DialoguesConfig;
import com.dialogues.network.ModNetwork;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(DialoguesMod.MOD_ID)
public class DialoguesMod {
    public static final String MOD_ID = "dialogues";

        private static void migrateLegacyConfig() {
        try {
            java.nio.file.Path cfgDir = net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get();
            for (String type : new String[]{"client", "common"}) {
                java.nio.file.Path oldFile = cfgDir.resolve("roselogues-" + type + ".toml");
                java.nio.file.Path newFile = cfgDir.resolve("dialogues-" + type + ".toml");
                if (java.nio.file.Files.isRegularFile(oldFile) && !java.nio.file.Files.exists(newFile)) {
                    java.nio.file.Files.copy(oldFile, newFile);
                }
            }
            java.nio.file.Path oldSounds = cfgDir.resolve("roselogues").resolve("sounds");
            java.nio.file.Path newSounds = cfgDir.resolve("dialogues").resolve("sounds");
            if (java.nio.file.Files.isDirectory(oldSounds)) {
                java.nio.file.Files.createDirectories(newSounds);
                try (java.util.stream.Stream<java.nio.file.Path> st = java.nio.file.Files.list(oldSounds)) {
                    st.filter(java.nio.file.Files::isRegularFile).forEach(src -> {
                        try {
                            java.nio.file.Path dst = newSounds.resolve(src.getFileName().toString());
                            if (!java.nio.file.Files.exists(dst)) {
                                java.nio.file.Files.copy(src, dst);
                            }
                        } catch (Exception ignored) {}
                    });
                }
            }
        } catch (Exception ignored) {}
    }

    public DialoguesMod() {
        migrateLegacyConfig();
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
            com.dialogues.client.CustomVoiceSoundManager.refreshCustomFiles();
        }
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        migrateLegacyRoseloguesConfig();
        PhraseManager.loadDefaults();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, DialoguesConfig.COMMON_SPEC, "dialogues-common.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, DialoguesConfig.CLIENT_SPEC, "dialogues-client.toml");

        modEventBus.addListener(this::commonSetup);
        modEventBus.addListener(this::onConfigLoad);
        modEventBus.addListener(this::onConfigReload);
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(ModNetwork::register);
    }

    private void onConfigLoad(final ModConfigEvent.Loading event) {
        handleConfigSync(event.getConfig());
    }

    private void onConfigReload(final ModConfigEvent.Reloading event) {
        handleConfigSync(event.getConfig());
    }

    private void handleConfigSync(ModConfig modConfig) {
        if (modConfig == null) return;
        Object spec = modConfig.getSpec();
        if (spec == DialoguesConfig.COMMON_SPEC) {
            try {
                var cfg = modConfig.getConfigData();
                if (cfg != null) {
                    if (cfg.contains("general.oreBlocks")) {
                        Object oldOres = cfg.get("general.oreBlocks");
                        if (oldOres instanceof java.util.List<?> list) {
                            java.util.List<String> migrated = new java.util.ArrayList<>();
                            for (Object o : list) if (o instanceof String s && !s.isBlank()) migrated.add(s);
                            if (!migrated.isEmpty()) DialoguesConfig.COMMON.valuableOres.set(migrated);
                        }
                        cfg.remove("general.oreBlocks");
                    }
                }
            } catch (Throwable ignored) {}
            DialoguesConfig.COMMON.refreshCaches();
        } else if (spec == DialoguesConfig.CLIENT_SPEC) {
            DialoguesConfig.CLIENT.refreshCaches();
            PhraseManager.syncFromConfig();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                WorldDialogueRenderer.refreshRenderCache();
                ClientDialogueHandler.syncVoiceToServer();
            });
        }
    }
    private static void migrateLegacyRoseloguesConfig() {
        try {
            java.nio.file.Path cfgDir = net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get();
            for (String suffix : new String[]{"-client.toml", "-common.toml"}) {
                java.nio.file.Path oldFile = cfgDir.resolve("roselogues" + suffix);
                java.nio.file.Path newFile = cfgDir.resolve("dialogues" + suffix);
                if (java.nio.file.Files.isRegularFile(oldFile) && !java.nio.file.Files.exists(newFile)) {
                    String content = java.nio.file.Files.readString(oldFile, java.nio.charset.StandardCharsets.UTF_8);
                    content = content.replace("roselogues", "dialogues");
                    java.nio.file.Files.writeString(newFile, content, java.nio.charset.StandardCharsets.UTF_8);
                }
            }
            java.nio.file.Path oldSounds = cfgDir.resolve("roselogues").resolve("sounds");
            java.nio.file.Path newSounds = cfgDir.resolve("dialogues").resolve("sounds");
            if (java.nio.file.Files.isDirectory(oldSounds)) {
                java.nio.file.Files.createDirectories(newSounds);
                try (var stream = java.nio.file.Files.list(oldSounds)) {
                    stream.filter(java.nio.file.Files::isRegularFile).forEach(src -> {
                        try {
                            java.nio.file.Path dst = newSounds.resolve(src.getFileName().toString());
                            if (!java.nio.file.Files.exists(dst)) java.nio.file.Files.copy(src, dst);
                        } catch (Exception ignored) {}
                    });
                }
            }
        } catch (Exception ignored) {}
    }
}