
        int typingSpeed = Math.max(1, RoseloguesConfig.CLIENT.typingSpeedTicks.get());
        int everyN = Math.max(1, RoseloguesConfig.CLIENT.soundEveryNChars.get());

        Iterator<Map.Entry<UUID, ActiveDialogue>> it = activeDialogues.entrySet().iterator();
        while (it.hasNext()) {
            ActiveDialogue dlg = it.next().getValue();
            if (dlg.isTyping()) {
                dlg.tickCounter++;
                if (dlg.tickCounter >= typingSpeed) {
                    dlg.tickCounter = 0;
                    int charIdx = dlg.fullText.offsetByCodePoints(0, dlg.visibleCodePoints);
                    int codePoint = dlg.fullText.codePointAt(charIdx);
                    dlg.visibleCodePoints++;
                    if (!Character.isWhitespace(codePoint) && (dlg.visibleCodePoints % everyN == 0)) {
                        playSpeechSound(mc, dlg.speakerId, dlg.voiceType, dlg.voicePitch);
                    }
                }
            } else {
                dlg.stayTicksLeft--;
                if (dlg.stayTicksLeft <= 0) it.remove();
            }
        }

        if (!SPEECH_QUEUES.isEmpty()) {
            Iterator<Map.Entry<UUID, Queue<QueuedSpeech>>> qIt = SPEECH_QUEUES.entrySet().iterator();
            while (qIt.hasNext()) {
                Map.Entry<UUID, Queue<QueuedSpeech>> entry = qIt.next();
                UUID speakerId = entry.getKey();
                Queue<QueuedSpeech> q = entry.getValue();
                if (q == null || q.isEmpty()) {
                    qIt.remove();
                    continue;
                }
                if (!activeDialogues.containsKey(speakerId)) {
                    QueuedSpeech next = q.poll();
                    if (next != null) {
                        startDialogueNow(mc, next.speakerId(), next.speakerName(), next.rawText(), next.voiceType(), next.voicePitch(), next.priority());
                    }
                    if (q.isEmpty()) qIt.remove();
                }
            }
        }
    }

    private static void playSpeechSound(Minecraft mc, UUID speakerId, String voiceType, float voicePitch) {
        if (mc.player == null || mc.level == null || mc.player.isDeadOrDying() || mc.screen instanceof DeathScreen) return;
        float volume = Math.max(0.0f, Math.min(2.0f, RoseloguesConfig.CLIENT.voiceVolume.get().floatValue()));
        if (volume <= 0.001f) return;

        SoundEvent sound = getPreviewSound(speakerId, voiceType);
        float cleanPitch = (Float.isNaN(voicePitch) || Float.isInfinite(voicePitch)) ? 0.0f : voicePitch;
        float basePitch = cleanPitch > 0.0f ? Math.max(0.5f, Math.min(1.5f, cleanPitch)) : getPreviewDefaultPitch(speakerId, voiceType);
        float pitch = basePitch + RNG.nextFloat() * 0.12f;

        if (speakerId.equals(mc.player.getUUID())) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
        } else {
            Player speaker = mc.level.getPlayerByUUID(speakerId);
            if (speaker == null) return;
            double maxDist = Math.max(4.0, RoseloguesConfig.COMMON.hearRadius.get());
            double dist = Math.sqrt(mc.player.distanceToSqr(speaker));
            if (dist > maxDist) return;
            float distScale = (float) Math.max(0.10, 1.0 - (dist / maxDist));
            mc.getSoundManager().play(new SimpleSoundInstance(
                    sound.getLocation(),
                    SoundSource.PLAYERS,
                    volume * distScale,
                    pitch,
                    SOUND_RNG,
                    false,
                    0,
                    SoundInstance.Attenuation.LINEAR,
                    speaker.getX(),
                    speaker.getEyeY(),
                    speaker.getZ(),
                    false
            ));
        }
    }

    public static SoundEvent getPreviewSound(UUID uuid, String voiceType) {
        String type = voiceType == null ? "auto" : voiceType.toLowerCase(Locale.ROOT);
        if ("auto".equals(type)) {
            int hash = Math.abs(uuid.hashCode()) % 6;
            type = switch (hash) {
                case 0 -> "harp";
                case 1 -> "flute";
                case 2 -> "guitar";
                case 3 -> "xylophone";
                case 4 -> "banjo";
                default -> "bass";
            };
        }
        return switch (type) {
            case "flute" -> SoundEvents.NOTE_BLOCK_FLUTE.value();
            case "guitar" -> SoundEvents.NOTE_BLOCK_GUITAR.value();
            case "xylophone" -> SoundEvents.NOTE_BLOCK_XYLOPHONE.value();
            case "banjo" -> SoundEvents.NOTE_BLOCK_BANJO.value();
            case "bass", "note_bass" -> SoundEvents.NOTE_BLOCK_BASS.value();
            case "bell", "note_bell" -> SoundEvents.NOTE_BLOCK_BELL.value();
            case "chime", "note_chime" -> SoundEvents.NOTE_BLOCK_CHIME.value();
            default -> SoundEvents.NOTE_BLOCK_HARP.value();
        };
    }

    public static float getPreviewDefaultPitch(UUID uuid, String voiceType) {
        int hash = Math.abs(uuid.hashCode()) % 5;
        return 0.88f + (hash * 0.06f);
    }

    public static ActiveDialogue getOwnDialogue() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? activeDialogues.get(mc.player.getUUID()) : null;
    }

    public static int getAlpha(ActiveDialogue dlg) {
        if (dlg == null) return 0;
        if (dlg.isTyping() || dlg.stayTicksLeft > 10) return 255;
        return Math.max(0, Math.min(255, (int) (255.0 * (dlg.stayTicksLeft / 10.0))));
    }

    public static int getOwnAlpha() { return getAlpha(getOwnDialogue()); }
    public static int getWorldAlpha(UUID uuid) { return getAlpha(activeDialogues.get(uuid)); }
    public static boolean hasActiveDialogue(UUID uuid) { return uuid != null && activeDialogues.containsKey(uuid); }

    public static boolean hasWorldDialogues() {
        Minecraft mc = Minecraft.getInstance();
        UUID self = mc.player != null ? mc.player.getUUID() : null;
        for (UUID id : activeDialogues.keySet()) {
            if (!id.equals(self)) return true;
        }
        return false;
    }

    public static List<FormattedCharSequence> getOwnWrappedLines(Minecraft mc) {
        ActiveDialogue dlg = getOwnDialogue();
        if (dlg == null) return List.of();
        return dlg.getOwnWrappedLines(mc, RoseloguesConfig.CLIENT.getSubtitleRgb());
    }

    public static List<FormattedCharSequence> getCachedWorldLines(UUID uuid, Minecraft mc) {
        ActiveDialogue dlg = activeDialogues.get(uuid);
        if (dlg == null) return List.of();
        return dlg.getWrappedLines(mc, RoseloguesConfig.CLIENT.getSubtitleRgb());
    }

    public static void onBroadcastReceived(String key, UUID speakerId, String voiceType, float voicePitch, String personality, ResourceLocation targetId, int phraseIndex) {
        Minecraft mc = Minecraft.getInstance();
        if (!isDialogueAllowedInCurrentMode(mc)) return;
        String lang = RoseloguesConfig.CLIENT.languageMode.get().name().toLowerCase(Locale.ROOT);
        if ("auto".equals(lang)) {
            String mcLang = mc.getLanguageManager().getSelected();
            lang = (mcLang != null && mcLang.startsWith("ru")) ? "ru" : "en";
        }
        String pers = (personality != null && !personality.isBlank()) ? personality.toLowerCase(Locale.ROOT) : "default";
        if (pers.contains("|")) pers = pers.split("\\|")[1];
        String actualVoice = (voiceType != null && voiceType.contains("|")) ? voiceType.split("\\|")[0] : voiceType;
        String text = com.roselogues.config.PhraseManager.pickPhrase(lang, key, pers, targetId, phraseIndex);
        int prio = (key != null && com.roselogues.server.ServerDialogueHandler.CRITICAL_KEYS.contains(key)) ? 3 : 1;
        String speakerName = "";
        if (mc.level != null && speakerId != null) {
            Player speaker = mc.level.getPlayerByUUID(speakerId);
            if (speaker != null) speakerName = speaker.getName().getString();
        }
        handleDialoguePacket(speakerId, speakerName, text, actualVoice, voicePitch, prio);
    }

    public static void syncVoiceToServer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;
        String vt = RoseloguesConfig.CLIENT.voiceType.get().name().toLowerCase(Locale.ROOT);
        float vp = RoseloguesConfig.CLIENT.voicePitch.get().floatValue();
        String pers = RoseloguesConfig.CLIENT.personality.get().name().toLowerCase(Locale.ROOT);
        com.roselogues.network.ModNetwork.CHANNEL.sendToServer(new com.roselogues.network.ClientVoiceSyncPacket(vt, vp, pers));
    }

    @SubscribeEvent
    public static void onClientLogin(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingIn event) { syncVoiceToServer(); }

    @SubscribeEvent
    public static void onClientLogout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        clearAll(Minecraft.getInstance());
        WorldDialogueRenderer.clearCache();
        lastSyncedVoice = "";
        lastSyncedPitch = -1f;
        lastSyncedPers = "";
    }

    @SubscribeEvent
    public static void onConfigReload(net.minecraftforge.fml.event.config.ModConfigEvent.Reloading event) {
        Minecraft mc = Minecraft.getInstance();
        if (!isDialogueAllowedInCurrentMode(mc)) clearAll(mc);
        if (event.getConfig().getType() == net.minecraftforge.fml.config.ModConfig.Type.CLIENT) syncVoiceToServer();
    }
}