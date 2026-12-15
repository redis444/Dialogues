package com.roselogues.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "com.mrcrayfish.configured.client.screen.EditListScreen$StringEntry", remap = false)
public abstract class StringEntryMixin implements ContainerEventHandler {

    @Unique
    private String roselogues$trim(Font font, String text, int x) {
        if (text == null || text.isEmpty()) return text;
        int minBtnX = Integer.MAX_VALUE;
        for (GuiEventListener child : this.children()) {
            if (child instanceof AbstractWidget w && w.getX() > x && w.getX() < minBtnX) {
                minBtnX = w.getX();
            }
        }
        int maxW = (minBtnX == Integer.MAX_VALUE) ? -1 : (minBtnX - x - 6);
        if (maxW > 16 && font.width(text) > maxW) {
            int dotsW = font.width("...");
            return font.plainSubstrByWidth(text, Math.max(0, maxW - dotsW)) + "...";
        }
        return text;
    }

    @Redirect(method = "m_6311_", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;m_280509_(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;III)I"), require = 0)
    private int roselogues$trimSeq(GuiGraphics g, Font font, FormattedCharSequence seq, int x, int y, int color) {
        if (seq == null) return g.drawString(font, (FormattedCharSequence) null, x, y, color);
        StringBuilder sb = new StringBuilder();
        seq.accept((idx, style, cp) -> { sb.appendCodePoint(cp); return true; });
        String raw = sb.toString();
        String trimmed = roselogues$trim(font, raw, x);
        if (!raw.equals(trimmed)) {
            return g.drawString(font, Component.literal(trimmed).getVisualOrderText(), x, y, color);
        }
        return g.drawString(font, seq, x, y, color);
    }

    @Redirect(method = "m_6311_", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;m_280430_(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I"), require = 0)
    private int roselogues$trimComp(GuiGraphics g, Font font, Component comp, int x, int y, int color, boolean shadow) {
        if (comp == null) return g.drawString(font, Component.empty(), x, y, color, shadow);
        String raw = comp.getString();
        String trimmed = roselogues$trim(font, raw, x);
        if (!raw.equals(trimmed)) {
            return g.drawString(font, Component.literal(trimmed).withStyle(comp.getStyle()), x, y, color, shadow);
        }
        return g.drawString(font, comp, x, y, color, shadow);
    }
}