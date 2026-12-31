package com.dialogues.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.dialogues.DialoguesMod;
import com.dialogues.config.DialoguesConfig;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = DialoguesMod.MOD_ID, value = Dist.CLIENT)
public class WorldDialogueRenderer {

    private static final class MutablePos {
        float x, y;
        boolean active;
    }

    private static final class LosCacheEntry {
        boolean visible;
        long expiresAtMs;
    }

    private static final Map<UUID, MutablePos> projectedPositions = new Object2ObjectOpenHashMap<>();
    private static final Map<UUID, LosCacheEntry> losCache = new Object2ObjectOpenHashMap<>();
    private static final Vector4f tempVec = new Vector4f();
    private static final Matrix4f combinedMatrix = new Matrix4f();

    private static long lastItemNameRenderMs = 0L;
    private static float thoughtScreenX = 0f, thoughtScreenY = 0f;
    private static boolean hasThoughtTarget = false;
    private static boolean hasActiveProjections = false;

    private static volatile boolean cachedEnableWorld = true;
    private static volatile double cachedMaxDistSq = 256.0;
    private static volatile double cachedHeightMult = 0.55;
    private static volatile float cachedScale = 1.0f;
    private static volatile int cachedOffsetY = 0; private static long lastRenderCacheMs = 0L;

    public static void refreshRenderCache() {
        cachedEnableWorld = DialoguesConfig.CLIENT.enableWorldSubtitles.get();
        double dist = DialoguesConfig.safeDouble(DialoguesConfig.CLIENT.worldSubtitleDistance, 24.0);
        cachedMaxDistSq = dist * dist;
        cachedHeightMult = DialoguesConfig.safeDouble(DialoguesConfig.CLIENT.worldSubtitleHeight, 0.55);
        cachedScale = (float) DialoguesConfig.safeDouble(DialoguesConfig.CLIENT.worldSubtitleScale, 1.0);
        cachedOffsetY = DialoguesConfig.safeInt(DialoguesConfig.CLIENT.ownSubtitleOffsetY, 0);
    }

    public static void clearCache() {
        projectedPositions.clear();
        losCache.clear();
        lastItemNameRenderMs = 0L;
        hasActiveProjections = false;
    }

    private static boolean checkLineOfSightCached(Player viewer, Player target, long nowMs) {
        if (losCache.size() > 64) losCache.values().removeIf(e -> nowMs >= e.expiresAtMs); UUID targetUuid = target.getUUID();
        LosCacheEntry cached = losCache.get(targetUuid);
        if (cached != null && nowMs < cached.expiresAtMs) {
            return cached.visible;
        }
        boolean visible = viewer.hasLineOfSight(target);
        if (cached == null) {
            cached = new LosCacheEntry();
            losCache.put(targetUuid, cached);
        }
        cached.visible = visible;
        cached.expiresAtMs = nowMs + 150L;
        return visible;
    }

    private static int getDynamicBottomOffset(Minecraft mc, long nowMs) {
        int barHeight = 39;
        if (mc.gui instanceof ForgeGui forgeGui) {
            barHeight = Math.max(forgeGui.leftHeight, forgeGui.rightHeight);
        }
        if (mc.gameMode != null && !mc.gameMode.canHurtPlayer()) {
            barHeight = 25;
        }
        int itemNameShift = (nowMs - lastItemNameRenderMs <= 150L) ? 18 : 0;
        if (!mc.options.hideGui) lastHudBarHeight = barHeight + 36 + itemNameShift;
        return (mc.options.hideGui ? lastHudBarHeight : barHeight + 36 + itemNameShift) + cachedOffsetY;
    }

    @SubscribeEvent
    public static void onRenderItemNamePre(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() == VanillaGuiOverlay.ITEM_NAME.type() && !event.isCanceled()) {
            lastItemNameRenderMs = System.currentTimeMillis();
        }
    }
    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) { drawWithHiddenHud(); return; }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        hasActiveProjections = false;
        if (projectedPositions.size() > 64) projectedPositions.clear();
        if (!projectedPositions.isEmpty()) {
            for (MutablePos mp : projectedPositions.values()) mp.active = false;
        }

        hasThoughtTarget = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        net.minecraft.world.entity.Entity lookedEntity = ClientThoughtsHandler.getLookedAtEntity(mc);

        long nowCacheMs = System.currentTimeMillis(); if (nowCacheMs - lastRenderCacheMs >= 250L) { lastRenderCacheMs = nowCacheMs; refreshRenderCache(); } if ((!cachedEnableWorld || !ClientDialogueHandler.hasWorldDialogues()) && lookedEntity == null) {
            if (!projectedPositions.isEmpty()) projectedPositions.clear();
            if (!losCache.isEmpty()) losCache.clear();
            return;
        }

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        float partialTick = event.getPartialTick();

        PoseStack poseStack = event.getPoseStack();
        combinedMatrix.set(event.getProjectionMatrix()).mul(poseStack.last().pose());

        int screenWidth = mc.getWindow().getGuiScaledWidth();
        int screenHeight = mc.getWindow().getGuiScaledHeight();
        double maxDistSq = cachedMaxDistSq;
        double heightMult = cachedHeightMult;
        long nowMs = System.currentTimeMillis();

        List<? extends Player> players = mc.level.players();
        for (int i = 0, size = players.size(); i < size; i++) {
            Player player = players.get(i);
            if (player == mc.player || !player.isAlive() || player.isDeadOrDying()) continue;
            UUID uuid = player.getUUID();
            if (!ClientDialogueHandler.hasActiveDialogue(uuid)) {
                projectedPositions.remove(uuid);
                losCache.remove(uuid);
                continue;
            }
            if (player.distanceToSqr(mc.player) > maxDistSq) continue;
            if (!checkLineOfSightCached(mc.player, player, nowMs)) continue;

            double px = player.xo + (player.getX() - player.xo) * partialTick - camPos.x;
            double py = player.yo + (player.getY() - player.yo) * partialTick + player.getBbHeight() * heightMult - camPos.y;
            double pz = player.zo + (player.getZ() - player.zo) * partialTick - camPos.z;

            tempVec.set((float) px, (float) py, (float) pz, 1.0f);
            tempVec.mul(combinedMatrix);

            if (tempVec.w <= 0.05f) continue;

            float ndcX = tempVec.x / tempVec.w;
            float ndcY = tempVec.y / tempVec.w;
            if (ndcX < -1.2f || ndcX > 1.2f || ndcY < -1.2f || ndcY > 1.2f) continue;

            MutablePos mp = projectedPositions.computeIfAbsent(uuid, k -> new MutablePos());
            mp.x = (ndcX * 0.5f + 0.5f) * screenWidth;
            mp.y = (0.5f - ndcY * 0.5f) * screenHeight;
            mp.active = true;
            hasActiveProjections = true;
        }
        if (lookedEntity != null) {
            double ex = lookedEntity.xo + (lookedEntity.getX() - lookedEntity.xo) * partialTick - camPos.x;
            double ey = lookedEntity.yo + (lookedEntity.getY() - lookedEntity.yo) * partialTick + lookedEntity.getBbHeight() * 0.55 - camPos.y;
            double ez = lookedEntity.zo + (lookedEntity.getZ() - lookedEntity.zo) * partialTick - camPos.z;
            tempVec.set((float) ex, (float) ey, (float) ez, 1.0f);
            tempVec.mul(combinedMatrix);
            if (tempVec.w > 0.05f) {
                float ndcX = tempVec.x / tempVec.w;
                float ndcY = tempVec.y / tempVec.w;
                if (ndcX >= -1.1f && ndcX <= 1.1f && ndcY >= -1.1f && ndcY <= 1.1f) {
                    thoughtScreenX = (ndcX * 0.5f + 0.5f) * screenWidth;
                    thoughtScreenY = (0.5f - ndcY * 0.5f) * screenHeight;
                    hasThoughtTarget = true;
                }
            }
        }
    }
    @SubscribeEvent
    public static void onRenderGuiOverlay(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;
        drawSubtitles(event.getGuiGraphics(), Minecraft.getInstance());
    }

    private static void drawWithHiddenHud() {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.hideGui || !com.dialogues.config.DialoguesConfig.CLIENT.subtitlesWithHiddenHud.get() || mc.screen != null || mc.level == null) return;
        com.mojang.blaze3d.platform.Window window = mc.getWindow();
        com.mojang.blaze3d.systems.RenderSystem.clear(256, Minecraft.ON_OSX);
        com.mojang.blaze3d.systems.RenderSystem.backupProjectionMatrix();
        com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(new org.joml.Matrix4f().setOrtho(0.0f, (float) (window.getWidth() / window.getGuiScale()), (float) (window.getHeight() / window.getGuiScale()), 0.0f, 1000.0f, 21000.0f), com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z);
        com.mojang.blaze3d.vertex.PoseStack modelView = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        modelView.translate(0.0f, 0.0f, -11000.0f);
        com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
        try {
            GuiGraphics graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            drawSubtitles(graphics, mc);
            graphics.flush();
        } finally {
            modelView.popPose();
            com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
            com.mojang.blaze3d.systems.RenderSystem.restoreProjectionMatrix();
        }
    }

    private static int lastHudBarHeight = 93;

    private static void drawSubtitles(GuiGraphics guiGraphics, Minecraft mc) {
        if (mc.level == null) return;
        if (ClientDialogueHandler.isMuted(mc)) { ClientDialogueHandler.clearAll(mc); return; }

        List<FormattedCharSequence> ownLines = ClientDialogueHandler.getOwnWrappedLines(mc);
        if (ownLines.isEmpty() && !hasActiveProjections && !hasThoughtTarget) return;

        Font font = mc.font;
        long nowMs = System.currentTimeMillis();
        int baseRgb = DialoguesConfig.CLIENT.getSubtitleRgb() & 0xFFFFFF;

        if (!ownLines.isEmpty()) {
            int alpha = ClientDialogueHandler.getOwnAlpha();
            if (alpha > 4) {
                int color = ((alpha & 0xFF) << 24) | baseRgb;
                int centerX = mc.getWindow().getGuiScaledWidth() / 2;
                int bottomY = mc.getWindow().getGuiScaledHeight() - getDynamicBottomOffset(mc, nowMs);
                int totalLines = Math.min(ownLines.size(), 3);
                int topY = bottomY - ((totalLines - 1) * 10);
                for (int i = 0; i < totalLines; i++) {
                    guiGraphics.drawCenteredString(font, ownLines.get(i), centerX, topY + i * 10, color);
                }
            }
        }

        if (hasThoughtTarget && mc.screen == null && !ClientDialogueHandler.isChatSpeechModeActive()) {
            net.minecraft.world.entity.Entity looked = ClientThoughtsHandler.getLookedAtEntity(mc);
            if (looked != null) {
                boolean allowed = ClientThoughtsHandler.canUseThoughts(mc);
                net.minecraft.network.chat.Component label = ClientThoughtsHandler.getCachedHintComponent(allowed);
                int textW = font.width(label);
                float tScale = cachedScale;
                float baseY = thoughtScreenY;
                if (looked instanceof net.minecraft.world.entity.player.Player && ClientDialogueHandler.hasActiveDialogue(looked.getUUID())) {
                    baseY -= 18.0f * tScale;
                }
                int tx = -(textW / 2);
                int ty = -4;
                guiGraphics.pose().pushPose();
                guiGraphics.pose().translate(thoughtScreenX, baseY, 0.0f);
                if (tScale != 1.0f) guiGraphics.pose().scale(tScale, tScale, 1.0f);
                guiGraphics.drawString(font, label, tx, ty, allowed ? 0xFFE8E8E8 : 0xFF888888, true);
                guiGraphics.pose().popPose();
            }
        }
        if (hasActiveProjections) {
            PoseStack poseStack = guiGraphics.pose();
            float scale = cachedScale;

            Iterator<Map.Entry<UUID, MutablePos>> it = projectedPositions.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, MutablePos> entry = it.next();
                MutablePos pos = entry.getValue();
                if (!pos.active) {
                    it.remove();
                    continue;
                }

                UUID uuid = entry.getKey();
                List<FormattedCharSequence> lines = ClientDialogueHandler.getCachedWorldLines(uuid, mc);
                if (lines == null || lines.isEmpty()) continue;

                int alpha = ClientDialogueHandler.getWorldAlpha(uuid);
                if (alpha <= 4) continue;
                int color = ((alpha & 0xFF) << 24) | baseRgb;

                int lineCount = Math.min(lines.size(), 3);
                int startY = -((lineCount - 1) * 5);

                poseStack.pushPose();
                poseStack.translate(pos.x, pos.y, 0.0f);
                if (scale != 1.0f) poseStack.scale(scale, scale, 1.0f);
                for (int i = 0; i < lineCount; i++) {
                    guiGraphics.drawCenteredString(font, lines.get(i), 0, startY + i * 10, color);
                }
                poseStack.popPose();
            }
        }
    }
}