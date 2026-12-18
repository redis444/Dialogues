package com.dialogues.client;

import com.dialogues.config.DialoguesConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;

public class CustomVoiceWarningScreen extends Screen {
    private Screen previousScreen;
    private MultiLineLabel messageLabel = MultiLineLabel.EMPTY;

    public CustomVoiceWarningScreen(Screen previousScreen) {
        super(Component.translatable("dialogues.gui.voice_warn.title").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        this.previousScreen = (previousScreen instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen || previousScreen instanceof net.minecraft.client.gui.screens.ConnectScreen) ? null : previousScreen;
    }

    @Override
    protected void init() {
        super.init();
        Component body = Component.translatable("dialogues.gui.voice_warn.body");
        this.messageLabel = MultiLineLabel.create(this.font, body, Math.max(200, this.width - 60));

        int btnW = 220;
        int btnH = 20;
        int centerX = this.width / 2 - btnW / 2;
        int startY = Math.min(this.height - 84, 90 + this.messageLabel.getLineCount() * 11 + 16);

        this.addRenderableWidget(Button.builder(
                Component.translatable("dialogues.gui.voice_warn.accept").withStyle(ChatFormatting.GREEN),
                btn -> {
                    CustomVoiceSoundManager.setSessionConsent(true);
                    Minecraft.getInstance().setScreen(this.previousScreen);
                }
        ).bounds(centerX, startY, btnW, btnH).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("dialogues.gui.voice_warn.mute"),
                btn -> {
                    DialoguesConfig.CLIENT.allowNetworkCustomVoices.set(false);
                    DialoguesConfig.CLIENT_SPEC.save();
                    CustomVoiceSoundManager.setSessionConsent(true);
                    Minecraft.getInstance().setScreen(this.previousScreen);
                }
        ).bounds(centerX, startY + 24, btnW, btnH).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("dialogues.gui.voice_warn.disconnect").withStyle(ChatFormatting.RED),
                btn -> disconnectFromServer()
        ).bounds(centerX, startY + 48, btnW, btnH).build());
    }

    private void disconnectFromServer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            boolean singleplayer = mc.isLocalServer();
            mc.level.disconnect();
            if (singleplayer) {
                mc.clearLevel(new GenericDirtMessageScreen(Component.translatable("menu.savingLevel")));
                mc.setScreen(new TitleScreen());
            } else {
                mc.clearLevel();
                mc.setScreen(new JoinMultiplayerScreen(new TitleScreen()));
            }
        } else {
            mc.setScreen(new JoinMultiplayerScreen(new TitleScreen()));
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderDirtBackground(graphics);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 55, 0xFFFFFF);
        this.messageLabel.renderCentered(graphics, this.width / 2, 82, 11, 0xE0E0E0);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}