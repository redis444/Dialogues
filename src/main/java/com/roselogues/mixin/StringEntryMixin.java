package com.roselogues.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "com.mrcrayfish.configured.client.screen.EditListScreen$StringEntry", remap = false)
public abstract class StringEntryMixin implements ContainerEventHandler {

    @Unique
    private String roselogues$trim(Font font, String text, int x) {
        if (text == null) return null;
        int maxW = -1;
        for (GuiEventListener child : this.children()) {
            if (child instanceof AbstractWidget w) { maxW = w.getX() - x - 6; break; }
        }
        if (maxW > 16 && font.width(text) > maxW) {
            int dotsW = font.width("...");
            return font.plainSubstrByWidth(text, Math.max(0, maxW - dotsW)) + "...";
        }
        return text;
    }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;m_280056_(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)I"), require = 0)
    private int roselogues$trimStrShadow(GuiGraphics g, Font font, String text, int x, int y, int color, boolean shadow) {
        return g.drawString(font, roselogues$trim(font, text, x), x, y, color, shadow);
    }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;m_280430_(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I"), require = 0)
    private int roselogues$trimCompShadow(GuiGraphics g, Font font, Component comp, int x, int y, int color, boolean shadow) {
        String trimmed = comp == null ? null : roselogues$trim(font, comp.getString(), x);
        return g.drawString(font, trimmed == null ? Component.empty() : Component.literal(trimmed).withStyle(comp.getStyle()), x, y, color, shadow);
    }
}