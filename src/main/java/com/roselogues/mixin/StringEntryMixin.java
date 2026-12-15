package com.roselogues.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "com.mrcrayfish.configured.client.screen.EditListScreen$StringEntry", remap = false)
public abstract class StringEntryMixin implements ContainerEventHandler {

    @Redirect(
        method = "render",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)I", remap = true),
        require = 0
    )
    private int roselogues$trimLongEntry(GuiGraphics graphics, Font font, String text, int x, int y, int color) {
        if (text != null) {
            int maxW = -1;
            for (GuiEventListener child : this.children()) {
                if (child instanceof AbstractWidget w) {
                    maxW = w.getX() - x - 6;
                    break;
                }
            }
            if (maxW > 16 && font.width(text) > maxW) {
                int dotsW = font.width("...");
                text = font.plainSubstrByWidth(text, Math.max(0, maxW - dotsW)) + "...";
            }
        }
        return graphics.drawString(font, text, x, y, color);
    }
}