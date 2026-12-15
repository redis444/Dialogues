package com.roselogues.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.mrcrayfish.configured.client.screen.EditListScreen$StringEntry", remap = false)
public abstract class StringEntryMixin {

    @Unique private int roselogues$rightLimit = -1;

    @Inject(method = "m_6311_", at = @At("HEAD"), require = 0)
    private void roselogues$captureBounds(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY, boolean hovered, float pt, CallbackInfo ci) {
        this.roselogues$rightLimit = left + width - 48;
    }

    @Unique
    private String roselogues$trim(Font font, String text, int x) {
        if (text == null || text.isEmpty() || roselogues$rightLimit <= x + 16) return text;
        int maxW = roselogues$rightLimit - x;
        if (font.width(text) > maxW) {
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
        return raw.equals(trimmed) ? g.drawString(font, seq, x, y, color) : g.drawString(font, Component.literal(trimmed).getVisualOrderText(), x, y, color);
    }

    @Redirect(method = "m_6311_", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;m_280430_(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I"), require = 0)
    private int roselogues$trimComp(GuiGraphics g, Font font, Component comp, int x, int y, int color, boolean shadow) {
        if (comp == null) return g.drawString(font, Component.empty(), x, y, color, shadow);
        String raw = comp.getString();
        String trimmed = roselogues$trim(font, raw, x);
        return raw.equals(trimmed) ? g.drawString(font, comp, x, y, color, shadow) : g.drawString(font, Component.literal(trimmed).withStyle(comp.getStyle()), x, y, color, shadow);
    }
}