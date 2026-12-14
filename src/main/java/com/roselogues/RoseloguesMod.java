package com.roselogues;

import com.roselogues.client.ClientDialogueHandler;
import com.roselogues.client.WorldDialogueRenderer;
import com.roselogues.config.PhraseManager;
import com.roselogues.config.RoseloguesConfig;
import com.roselogues.network.ModNetwork;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(RoseloguesMod.MOD_ID)
public class RoseloguesMod {
    public static final String MOD_ID = "roselogues";

    public RoseloguesMod() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        PhraseManager.loadDefaults();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, RoseloguesConfig.COMMON_SPEC, "roselogues-common.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, RoseloguesConfig.CLIENT_SPEC, "roselogues-client.toml");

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
        if (spec == RoseloguesConfig.COMMON_SPEC) {
            try {
                var cfg = modConfig.getConfigData();
                if (cfg != null) {
                    if (cfg.contains("general.enableRoseGoldLore")) {
                        Object oldLore = cfg.get("general.enableRoseGoldLore");
                        if (oldLore instanceof Boolean b) RoseloguesConfig.COMMON.enableRoseGoldLore.set(b);
                        cfg.remove("general.enableRoseGoldLore");
                    }
                    if (cfg.contains("general.oreBlocks")) {
                        Object oldOres = cfg.get("general.oreBlocks");
                        if (oldOres instanceof java.util.List<?> list) {
                            java.util.List<String> migrated = new java.util.ArrayList<>();
                            for (Object o : list) if (o instanceof String s && !s.isBlank()) migrated.add(s);
                            if (!migrated.isEmpty()) RoseloguesConfig.COMMON.valuableOres.set(migrated);
                        }
                        cfg.remove("general.oreBlocks");
                    }
                }
            } catch (Throwable ignored) {}
            RoseloguesConfig.COMMON.refreshCaches();
        } else if (spec == RoseloguesConfig.CLIENT_SPEC) {
            RoseloguesConfig.CLIENT.refreshCaches();
            PhraseManager.syncFromConfig();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                WorldDialogueRenderer.refreshRenderCache();
                ClientDialogueHandler.syncVoiceToServer();
            });
        }
    }
}