
    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        hasActiveProjections = false;
        if (!projectedPositions.isEmpty()) {
            for (MutablePos mp : projectedPositions.values()) mp.active = false;
        }

        if (!cachedEnableWorld || !ClientDialogueHandler.hasWorldDialogues()) {
            if (!projectedPositions.isEmpty()) projectedPositions.clear();
            if (!losCache.isEmpty()) losCache.clear();
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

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
    }

    @SubscribeEvent
    public static void onRenderGuiOverlay(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        List<FormattedCharSequence> ownLines = ClientDialogueHandler.getOwnWrappedLines(mc);
        if (ownLines.isEmpty() && !hasActiveProjections) return;

        GuiGraphics guiGraphics = event.getGuiGraphics();
        Font font = mc.font;
        long nowMs = System.currentTimeMillis();
        int baseRgb = RoseloguesConfig.CLIENT.getSubtitleRgb() & 0xFFFFFF;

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