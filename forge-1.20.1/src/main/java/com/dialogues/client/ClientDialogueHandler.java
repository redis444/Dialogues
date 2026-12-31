package com.dialogues.client;

import com.dialogues.DialoguesMod;
import com.dialogues.config.DialoguesConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

@Mod.EventBusSubscriber(modid = DialoguesMod.MOD_ID, value = Dist.CLIENT)
public class ClientDialogueHandler {

    private static final Random RNG = new Random();
    private record QueuedSpeech(UUID speakerId, String speakerName, String rawText, String voiceType, float voicePitch, int priority, boolean notifyBanter) {}
    private static final Queue<QueuedSpeech> SPEECH_QUEUE = new ConcurrentLinkedQueue<>();
    public static final Map<UUID, ActiveDialogue> activeDialogues = new ConcurrentHashMap<>(); public static volatile boolean serverChatSpeechMode = false; public static boolean isChatSpeechModeActive() { Minecraft mc = Minecraft.getInstance(); if (mc != null && !mc.hasSingleplayerServer()) return serverChatSpeechMode; return DialoguesConfig.COMMON.chatSpeechMode.get(); }

    public static class ActiveDialogue {
        public final UUID speakerId;
        public final String speakerName;
        public final Component speakerNameComponent;
        public final String fullText;
        public final int totalCodePoints;
        public final String voiceType;
        public final float voicePitch;
        public final int priority;
        public boolean notifyBanterDone = false;
        public long lastUpdateMs;
        public double progressCp = 1.0;
        private int lastSoundedCodePoint = 1;
        private int cachedLen = -1;
        private int cachedColor = Integer.MIN_VALUE;
        private DialoguesConfig.TextAnimationType cachedAnim = null;
        private Component cachedComp = Component.empty();
        private List<FormattedCharSequence> cachedWorldLines = null;
        private List<FormattedCharSequence> cachedOwnLines = null;

        public ActiveDialogue(UUID speakerId, String speakerName, String fullText, String voiceType, float voicePitch, int priority) {
            this.speakerId = speakerId;
            this.speakerName = speakerName != null ? speakerName : "";
            this.speakerNameComponent = this.speakerName.isBlank() ? null : Component.literal(this.speakerName);
            this.fullText = fullText;
            this.totalCodePoints = fullText.codePointCount(0, fullText.length());
            this.voiceType = voiceType;
            this.voicePitch = voicePitch;
            this.priority = priority;
            this.lastUpdateMs = System.currentTimeMillis();
        }

        private boolean isEllipsisAt(int cpIdx) {
            if (cpIdx < 0 || cpIdx >= totalCodePoints) return false;
            int ch = fullText.codePointAt(fullText.offsetByCodePoints(0, cpIdx));
            if (ch == 0x2026) return true;
            if (ch != '.') return false;
            int run = 1;
            for (int i = cpIdx - 1; i >= 0 && fullText.codePointAt(fullText.offsetByCodePoints(0, i)) == '.'; i--) run++;
            for (int i = cpIdx + 1; i < totalCodePoints && fullText.codePointAt(fullText.offsetByCodePoints(0, i)) == '.'; i++) run++;
            return run >= 3;
        }

        public void advance(long nowMs) {
            if (Minecraft.getInstance().isPaused()) {
                if (pausedAtMs == 0L) pausedAtMs = nowMs;
                return;
            }
            long dt = Math.max(0L, nowMs - lastUpdateMs);
            lastUpdateMs = nowMs;
            if (dt == 0L) return;
            double stepMs = Math.max(1, DialoguesConfig.safeInt(DialoguesConfig.CLIENT.typingSpeedTicks, 1)) * 50.0;
            double rem = dt;
            while (rem > 0.0 && progressCp < totalCodePoints) {
                int curIdx = Math.min(totalCodePoints - 1, (int) progressCp);
                boolean rightAfterEllipsis = curIdx > 0 && isEllipsisAt(curIdx - 1) && !isEllipsisAt(curIdx);
double mult = isEllipsisAt(curIdx) ? 3.5 : (rightAfterEllipsis ? 8.0 : 1.0);
                double effStep = stepMs * mult;
                double toNext = (Math.floor(progressCp) + 1.0 - progressCp) * effStep;
                if (rem >= toNext) {
                    rem -= toNext;
                    progressCp = Math.floor(progressCp) + 1.0;
                } else {
                    progressCp += rem / effStep;
                    rem = 0.0;
                }
            }
            if (progressCp >= totalCodePoints && rem > 0.0) {
                progressCp += rem / stepMs;
            }
        }

        public int getCurrentVisibleCodePoints(long nowMs) {
            advance(nowMs);
            return Math.max(1, Math.min(totalCodePoints, (int) progressCp));
        }

        public long getRemainingStayMs(long nowMs) {
            advance(nowMs);
            double stepMs = Math.max(1, DialoguesConfig.safeInt(DialoguesConfig.CLIENT.typingSpeedTicks, 1)) * 50.0;
            double stayCp = (DialoguesConfig.safeInt(DialoguesConfig.CLIENT.stayDurationTicks, 50) * 50.0) / stepMs;
            double remCp = (totalCodePoints + stayCp) - progressCp;
            return (long) (remCp * stepMs);
        }

        public void updateAudioAndProgress(Minecraft mc, long nowMs) {
            int visible = getCurrentVisibleCodePoints(nowMs);
            if (visible > lastSoundedCodePoint) {
                int everyN = Math.max(1, DialoguesConfig.safeInt(DialoguesConfig.CLIENT.soundEveryNChars, 2));
                for (int cpIdx = lastSoundedCodePoint; cpIdx < visible; cpIdx++) {
                    int nextCount = cpIdx + 1;
                    if (isEllipsisAt(cpIdx) || (nextCount % everyN == 0)) {
                        int charIdx = fullText.offsetByCodePoints(0, cpIdx);
                        if (!Character.isWhitespace(fullText.codePointAt(charIdx))) {
                            playSpeechSound(mc, speakerId, voiceType, voicePitch);
                            break;
                        }
                    }
                }
                lastSoundedCodePoint = visible;
            }
        }

        private void ensureCache(int rgb, long nowMs) {
            int cpLen = getCurrentVisibleCodePoints(nowMs);
            DialoguesConfig.TextAnimationType anim = DialoguesConfig.CLIENT.getTextAnimation();
            if (cpLen != cachedLen || rgb != cachedColor || anim != cachedAnim) {
                cachedLen = cpLen;
                cachedColor = rgb;
                cachedAnim = anim;
                int charEnd = fullText.offsetByCodePoints(0, cpLen);
                String shown = fullText.substring(0, charEnd);
                if (anim != null && anim != DialoguesConfig.TextAnimationType.NONE) {
                    shown = anim.wrap(shown);
                }
                cachedComp = Component.literal(shown).withStyle(Style.EMPTY.withColor(rgb));
                cachedWorldLines = null;
                cachedOwnLines = null;
            }
        }

        public Component getVisibleComponent(int rgb) { ensureCache(rgb, System.currentTimeMillis()); return cachedComp; }
        public List<FormattedCharSequence> getWrappedLines(Minecraft mc, int rgb) { ensureCache(rgb, System.currentTimeMillis()); if (cachedWorldLines == null) cachedWorldLines = mc.font.split(cachedComp, 160); return cachedWorldLines; }
        public List<FormattedCharSequence> getOwnWrappedLines(Minecraft mc, int rgb) { ensureCache(rgb, System.currentTimeMillis()); if (cachedOwnLines == null) { int maxWidth = Math.max(180, mc.getWindow().getGuiScaledWidth() - 80); cachedOwnLines = mc.font.split(cachedComp, maxWidth); } return cachedOwnLines; }
        public boolean isTyping(long nowMs) { return getCurrentVisibleCodePoints(nowMs) < totalCodePoints; }
        public boolean isExpired(long nowMs) { return getRemainingStayMs(nowMs) <= 0L; }
    }
    private static String lastSig = ""; private static String pendingSig = ""; private static long pendingSigAtMs = 0L; private static long pausedAtMs = 0L; public static void pumpDialogues(Minecraft mc) { if (mc != null && mc.player != null && mc.getConnection() != null) { String s = DialoguesConfig.CLIENT.voiceType.get() + "|" + DialoguesConfig.CLIENT.voicePitch.get() + "|" + getGameLang(mc) + "|" + CustomVoiceSoundManager.getSelectedCustomFile(); if (!s.equals(pendingSig)) { pendingSig = s; pendingSigAtMs = System.currentTimeMillis() + 600L; } if (!pendingSig.equals(lastSig) && System.currentTimeMillis() >= pendingSigAtMs) { lastSig = pendingSig; syncVoiceToServer(); } }
        if (mc == null || mc.player == null || mc.level == null || mc.player.isDeadOrDying() || mc.screen instanceof DeathScreen || !isDialogueAllowedInCurrentMode(mc) || isMuted(mc)) {
            if (!activeDialogues.isEmpty() || !SPEECH_QUEUE.isEmpty()) clearAll(mc);
            return;
        }
        long nowMs = System.currentTimeMillis(); if (mc.isPaused()) { if (pausedAtMs == 0L) pausedAtMs = nowMs; return; } if (pausedAtMs != 0L) { long delta = nowMs - pausedAtMs; pausedAtMs = 0L; for (ActiveDialogue dlg : activeDialogues.values()) dlg.lastUpdateMs += delta; }
        Iterator<Map.Entry<UUID, ActiveDialogue>> it = activeDialogues.entrySet().iterator();
        while (it.hasNext()) {
            ActiveDialogue dlg = it.next().getValue();
            if (dlg.isExpired(nowMs)) {
                it.remove();
            } else {
                dlg.updateAudioAndProgress(mc, nowMs);
                if (dlg.notifyBanterDone && !dlg.isTyping(nowMs) && mc.player != null && dlg.speakerId.equals(mc.player.getUUID())) {
                    dlg.notifyBanterDone = false;
                    com.dialogues.network.ModNetwork.sendToServer(new com.dialogues.network.ThoughtRequestPacket("__banter_done__", null, null));
                }
            }
        }
        if (activeDialogues.isEmpty() && !SPEECH_QUEUE.isEmpty()) {
            while (!SPEECH_QUEUE.isEmpty()) {
                QueuedSpeech next = SPEECH_QUEUE.poll();
                if (next != null && mc.level.getPlayerByUUID(next.speakerId()) != null) {
                    startDialogueNow(mc, next.speakerId(), next.speakerName(), next.rawText(), next.voiceType(), next.voicePitch(), next.priority(), next.notifyBanter());
                    break;
                }
            }
        }
    }

    public static boolean isMuted(Minecraft mc) {
        if (mc.player == null) return false;
        var client = com.dialogues.config.DialoguesConfig.CLIENT;
        if (client.muteInCutscenes.get() && mc.getCameraEntity() != null && mc.getCameraEntity() != mc.player) return true;
        if (mc.screen == null) return false;
        String screen = mc.screen.getClass().getName();
        for (String prefix : client.muteScreens.get()) if (!prefix.isBlank() && screen.startsWith(prefix.trim())) return true;
        return false;
    }

    public static void handleDialoguePacket(UUID speakerId, String speakerName, String rawText, String voiceType, float voicePitch, int priority) { handleDialoguePacket(speakerId, speakerName, rawText, voiceType, voicePitch, priority, false); }
    public static void handleDialoguePacket(UUID speakerId, String speakerName, String rawText, String voiceType, float voicePitch, int priority, boolean notifyBanter) {
        Minecraft mc = Minecraft.getInstance();
        if (speakerId == null || mc.player == null || mc.level == null || mc.level.getPlayerByUUID(speakerId) == null || mc.player.isDeadOrDying() || mc.screen instanceof DeathScreen || !isDialogueAllowedInCurrentMode(mc) || isMuted(mc)) {
            clearAll(mc);
            return;
        }
        pumpDialogues(mc);

        ActiveDialogue current = activeDialogues.get(speakerId);
        if (current != null && current.priority > priority) return;

        if (priority >= 3) {
            SPEECH_QUEUE.clear();
            activeDialogues.clear();
        } else if (!SPEECH_QUEUE.isEmpty() || (!activeDialogues.isEmpty() && !activeDialogues.containsKey(speakerId))) {
            if (SPEECH_QUEUE.size() < 6) {
                SPEECH_QUEUE.offer(new QueuedSpeech(speakerId, speakerName, rawText, voiceType, voicePitch, priority, notifyBanter));
            }
            return;
        }

        startDialogueNow(mc, speakerId, speakerName, rawText, voiceType, voicePitch, priority, notifyBanter);
    }

    private static void startDialogueNow(Minecraft mc, UUID speakerId, String speakerName, String rawText, String voiceType, float voicePitch, int priority, boolean notifyBanter) {
        if (mc.player == null || mc.level == null || mc.player.isDeadOrDying() || mc.screen instanceof DeathScreen) return;
        String cleanText = rawText == null ? "" : rawText.trim();
        if (cleanText.isEmpty()) return;

        ActiveDialogue dlg = new ActiveDialogue(speakerId, speakerName, cleanText, voiceType, voicePitch, priority);
        dlg.notifyBanterDone = notifyBanter;
        activeDialogues.put(speakerId, dlg);
        playSpeechSound(mc, speakerId, voiceType, voicePitch);
    }

    private static boolean isDialogueAllowedInCurrentMode(Minecraft mc) {
        if (mc == null) return false;
        boolean isMultiplayer = !mc.hasSingleplayerServer()
                || (mc.getSingleplayerServer() != null && mc.getSingleplayerServer().isPublished());
        return isMultiplayer
                ? DialoguesConfig.CLIENT.enableInMultiplayer.get()
                : DialoguesConfig.CLIENT.enableInSingleplayer.get();
    }

    public static String getGameLang(Minecraft mc) { if (mc == null || mc.getLanguageManager() == null) return "en"; String l = mc.getLanguageManager().getSelected(); String c = l == null ? "" : l.toLowerCase(Locale.ROOT); return c.startsWith("ru") ? "ru" : c.startsWith("es") ? "es" : "en"; }
    public static void clearAll(Minecraft mc) { pausedAtMs = 0L;
        SPEECH_QUEUE.clear();
        activeDialogues.clear();
    }
    private static void playSpeechSound(Minecraft mc, UUID speakerId, String voiceType, float voicePitch) {
        if (mc.player == null || mc.level == null || mc.player.isDeadOrDying() || mc.screen instanceof DeathScreen) return;
        float volume = Math.max(0.0f, Math.min(2.0f, (float) DialoguesConfig.safeDouble(DialoguesConfig.CLIENT.voiceVolume, 0.8)));
        if (volume <= 0.001f) return;

        float distScale = 1.0f;
        if (!speakerId.equals(mc.player.getUUID())) {
            Player speaker = mc.level.getPlayerByUUID(speakerId);
            if (speaker == null) return;
            double maxDist = Math.max(4.0, DialoguesConfig.safeDouble(DialoguesConfig.COMMON.hearRadius, 24.0));
            double dist = Math.sqrt(mc.player.distanceToSqr(speaker));
            if (dist > maxDist) return;
            distScale = (float) Math.max(0.15, 1.0 - (dist / maxDist));
        }

        float cleanPitch = (Float.isNaN(voicePitch) || Float.isInfinite(voicePitch)) ? 0.0f : voicePitch;
        float basePitch = cleanPitch > 0.0f ? Math.max(0.5f, Math.min(1.5f, cleanPitch)) : getPreviewDefaultPitch(speakerId, voiceType);
        float pitch = basePitch + RNG.nextFloat() * 0.12f;
        if (CustomVoiceSoundManager.tryPlayCustomVoice(mc, speakerId, null, pitch, volume * distScale)) return;
        SoundEvent sound = getPreviewSound(speakerId, voiceType);
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume * distScale));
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

    public static int getAlpha(ActiveDialogue dlg) { if (dlg == null) return 0; long rem = dlg.getRemainingStayMs(pausedAtMs != 0L ? pausedAtMs : System.currentTimeMillis()); if (rem <= 0L) return 0; if (rem > 500L) return 255; return Math.max(0, Math.min(255, (int) (255.0 * (rem / 500.0)))); }

    public static int getOwnAlpha() { return getAlpha(getOwnDialogue()); }
    public static int getWorldAlpha(UUID uuid) { return getAlpha(activeDialogues.get(uuid)); }
    public static boolean hasActiveDialogue(UUID uuid) { pumpDialogues(Minecraft.getInstance()); return uuid != null && activeDialogues.containsKey(uuid); }

    public static boolean hasWorldDialogues() { pumpDialogues(Minecraft.getInstance());
        Minecraft mc = Minecraft.getInstance();
        UUID self = mc.player != null ? mc.player.getUUID() : null;
        for (UUID id : activeDialogues.keySet()) {
            if (!id.equals(self)) return true;
        }
        return false;
    }

    public static List<FormattedCharSequence> getOwnWrappedLines(Minecraft mc) { pumpDialogues(mc);
        ActiveDialogue dlg = getOwnDialogue();
        if (dlg == null) return List.of();
        return dlg.getOwnWrappedLines(mc, DialoguesConfig.CLIENT.getSubtitleRgb());
    }

    public static List<FormattedCharSequence> getCachedWorldLines(UUID uuid, Minecraft mc) {
        ActiveDialogue dlg = activeDialogues.get(uuid);
        if (dlg == null) return List.of();
        return dlg.getWrappedLines(mc, DialoguesConfig.CLIENT.getSubtitleRgb());
    }

    public static void onBroadcastReceived(String key, UUID speakerId, String voiceType, float voicePitch, String personality, ResourceLocation targetId, int phraseIndex) {
        Minecraft mc = Minecraft.getInstance();
        if ("__chat_mode__".equals(key)) { serverChatSpeechMode = "1".equals(personality); if (serverChatSpeechMode) clearAll(mc); return; }
        if (!isDialogueAllowedInCurrentMode(mc)) return;
        String lang = getGameLang(mc);
        String actualVoice = (voiceType != null && voiceType.contains("|")) ? voiceType.split("\\|")[0] : voiceType;
        String text;
        if ("__raw__".equals(key)) {
            text = personality;
        } else {
            text = com.dialogues.config.PhraseManager.pickPhrase(lang, key, "default", targetId, phraseIndex);
        }
        int prio = "__raw__".equals(key) ? (phraseIndex == 3 ? 3 : 1) : ((key != null && com.dialogues.server.ServerDialogueHandler.CRITICAL_KEYS.contains(key)) ? 3 : 1);
        String speakerName = "";
        if (mc.level != null && speakerId != null) {
            Player speaker = mc.level.getPlayerByUUID(speakerId);
            if (speaker != null) speakerName = speaker.getName().getString();
        }
        boolean isBanterTurn = com.dialogues.server.ServerDialogueHandler.BANTER_MARKER.equals(targetId) || (key != null && ("idle_chat".equals(key) || "banter_step_2".equals(key) || "banter_step_3".equals(key) || "banter_step_4".equals(key)));
        handleDialoguePacket(speakerId, speakerName, text, actualVoice, voicePitch, prio, isBanterTurn);
    }

    public static void syncVoiceToServer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;
        String vt = DialoguesConfig.CLIENT.voiceType.get().name().toLowerCase(Locale.ROOT);
        float vp = (float) DialoguesConfig.safeDouble(DialoguesConfig.CLIENT.voicePitch, 1.0);
        com.dialogues.network.ModNetwork.CHANNEL.sendToServer(new com.dialogues.network.ClientVoiceSyncPacket(vt, vp, getGameLang(mc)));
        String customFile = CustomVoiceSoundManager.sanitizeFileName(CustomVoiceSoundManager.getSelectedCustomFile());
        byte[] ogg = customFile.isEmpty() ? new byte[0] : CustomVoiceSoundManager.loadLocalOggBytes(customFile);
        com.dialogues.network.ModNetwork.CHANNEL.sendToServer(new com.dialogues.network.ClientCustomSoundPacket(ogg != null ? ogg : new byte[0]));
    }

    @SubscribeEvent
    public static void onClientLogin(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingIn event) { clearAll(Minecraft.getInstance()); WorldDialogueRenderer.clearCache(); syncVoiceToServer(); } @SubscribeEvent public static void onClientClone(net.minecraftforge.client.event.ClientPlayerNetworkEvent.Clone event) { clearAll(Minecraft.getInstance()); WorldDialogueRenderer.clearCache(); }

    @SubscribeEvent
    public static void onClientLogout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        serverChatSpeechMode = false; clearAll(Minecraft.getInstance());
        lastSig = ""; pendingSig = ""; CustomVoiceSoundManager.clearAll();
        WorldDialogueRenderer.clearCache(); ClientThoughtsHandler.resetState();
        
    }

    @SubscribeEvent
    public static void onConfigReload(net.minecraftforge.fml.event.config.ModConfigEvent.Reloading event) {
        Minecraft mc = Minecraft.getInstance();
        if (!isDialogueAllowedInCurrentMode(mc)) clearAll(mc);
        if (event.getConfig().getType() == net.minecraftforge.fml.config.ModConfig.Type.CLIENT) {
            if (!DialoguesConfig.CLIENT.allowNetworkCustomVoices.get()) CustomVoiceSoundManager.clearRemoteVoices();
            syncVoiceToServer();
        }
    }
}