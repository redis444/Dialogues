package com.roselume;

import com.roselume.config.RoselumeConfig;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(RoselumeMod.MOD_ID)
public class RoselumeMod {
    public static final String MOD_ID = "roselume";

    public RoselumeMod() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, RoselumeConfig.COMMON_SPEC, "roselume-common.toml");

        modEventBus.addListener(this::onConfigLoad);
        modEventBus.addListener(this::onConfigReload);
    }

    private void onConfigLoad(final ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == RoselumeConfig.COMMON_SPEC) {
            RoselumeConfig.COMMON.refreshCaches();
        }
    }

    private void onConfigReload(final ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == RoselumeConfig.COMMON_SPEC) {
            RoselumeConfig.COMMON.refreshCaches();
        }
    }
}