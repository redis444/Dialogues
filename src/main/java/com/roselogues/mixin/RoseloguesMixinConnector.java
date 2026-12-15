package com.roselogues.mixin;

import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.connect.IMixinConnector;

public class RoseloguesMixinConnector implements IMixinConnector {
    @Override
    public void connect() {
        Mixins.addConfiguration("roselogues.mixins.json");
    }
}