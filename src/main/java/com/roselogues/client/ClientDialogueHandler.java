package com.roselogues.client;

import com.roselogues.RoseloguesMod;
import com.roselogues.config.RoseloguesConfig;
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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

@Mod.EventBusSubscriber(modid = RoseloguesMod.MOD_ID, value = Dist.CLIENT)
public class ClientDialogueHandler {

    private static final Random RNG = new Random();
    private record QueuedSpeech(UUID speakerId, String speakerName, String rawText, String voiceType, float voicePitch, int priority) {}
    private static final Map<UUID, Queue<QueuedSpeech>> SPEECH_QUEUES = new ConcurrentHashMap<>();
    public static final Map<UUID, ActiveDialogue> activeDialogues = new ConcurrentHashMap<>();
    private static final Set<SoundInstance> ACTIVE_SOUNDS = ConcurrentHashMap.newKeySet();

    private static int syncCheckTicks = 0;
    private static String lastSyncedVoice = "";
    private static float lastSyncedPitch = -1f;
    private static String lastSyncedPers = "";

    public static class ActiveDialogue {
        public final UUID speakerId;
        public final String speakerName;
        // Cached once when the dialogue starts; never allocate a Component in the render loop.
        public final Component speakerNameComponent;
        public final String fullText;
        public final int totalCodePoints;
        public final String voiceType;
        public final float voicePitch;
        public final int priority;
        public int visibleCodePoints = 0;
        public int tickCounter = 0;
        public int stayTicksLeft;
        private int cachedLen = -1;
        private int cachedColor = Integer.MIN_VALUE;
        private Component cachedComp = Component.empty();
        private List<FormattedCharSequence> cachedWorldLines = null;
        private List<FormattedCharSequence> cachedOwnLines = null;

        public ActiveDialogue(UUID speakerId, String speakerName, String fullText, String voiceType, float voicePitch, int priority) {
            this.speakerId = speakerId;
            this.speakerName = speakerName != null ? speakerName : "";
            this.speakerNameComponent = this.speakerName.isBlank()
                    ? null
                    : Component.literal(this.speakerName);
            this.fullText = fullText;
            this.totalCodePoints = fullText.codePointCount(0, fullText.length());
            this.voiceType = voiceType;
            this.voicePitch = voicePitch;
            this.priority = priority;
            this.stayTicksLeft = RoseloguesConfig.CLIENT.stayDurationTicks.get();
        }

        private void ensureCache(int rgb) {
            int cpLen = Math.min(visibleCodePoints, totalCodePoints);
            if (cpLen != cachedLen || rgb != cachedColor) {
                cachedLen = cpLen;
                cachedColor = rgb;
                int charEnd = fullText.offsetByCodePoints(0, cpLen);
                String shown = fullText.substring(0, charEnd);
                cachedComp = Component.literal(shown).withStyle(Style.EMPTY.withColor(rgb));
                cachedWorldLines = null;
                cachedOwnLines = null;
            }
        }

        public Component getVisibleComponent(int rgb) {
            ensureCache(rgb);
            return cachedComp;
        }

        public List<FormattedCharSequence> getWrappedLines(Minecraft mc, int rgb) {
            ensureCache(rgb);
            if (cachedWorldLines == null) {
                cachedWorldLines = mc.font.split(cachedComp, 160);
            }
            return cachedWorldLines;
        }

        public List<FormattedCharSequence> getOwnWrappedLines(Minecraft mc, int rgb) {
            ensureCache(rgb);
            if (cachedOwnLines == null) {
                int maxWidth = Math.max(180, mc.getWindow().getGuiScaledWidth() - 80);
                cachedOwnLines = mc.font.split(cachedComp, maxWidth);
            }
            return cachedOwnLines;
        }

        public boolean isTyping() {
            return visibleCodePoints < totalCodePoints;
        }

        public boolean isExpired() {
            return !isTyping() && stayTicksLeft <= 0;
        }
    }

    public static void handleDialoguePacket(UUID speakerId, String speakerName, String rawText, String voiceType, float voicePitch, int priority) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.player.isDeadOrDying() || mc.screen instanceof DeathScreen || !isDialogueAllowedInCurrentMode(mc)) {
            clearAll(mc);
            return;
        }

        if (priority >= 3) {
            SPEECH_QUEUES.remove(speakerId);
        } else if (activeDialogues.containsKey(speakerId)) {
            Queue<QueuedSpeech> q = SPEECH_QUEUES.computeIfAbsent(speakerId, k -> new ConcurrentLinkedQueue<>());
            if (q.size() < 4) {
                q.offer(new QueuedSpeech(speakerId, speakerName, rawText, voiceType, voicePitch, priority));
            }
            return;
        }

        startDialogueNow(mc, speakerId, speakerName, rawText, voiceType, voicePitch, priority);
    }

    private static void startDialogueNow(Minecraft mc, UUID speakerId, String speakerName, String rawText, String voiceType, float voicePitch, int priority) {
        if (mc.player == null || mc.level == null || mc.player.isDeadOrDying() || mc.screen instanceof DeathScreen) return;
        String cleanText = rawText == null ? "" : rawText.trim();
        if (cleanText.isEmpty()) return;

        ActiveDialogue dlg = new ActiveDialogue(speakerId, speakerName, cleanText, voiceType, voicePitch, priority);
        activeDialogues.put(speakerId, dlg);
        playSpeechSound(mc, speakerId, voiceType, voicePitch);
    }

    private static boolean isDialogueAllowedInCurrentMode(Minecraft mc) {
        if (mc == null) return false;
        boolean isMultiplayer = !mc.hasSingleplayerServer()
                || (mc.getSingleplayerServer() != null && mc.getSingleplayerServer().isPublished());
        return isMultiplayer
                ? RoseloguesConfig.CLIENT.enableInMultiplayer.get()
                : RoseloguesConfig.CLIENT.enableInSingleplayer.get();
    }

    public static void clearAll(Minecraft mc) {
        SPEECH_QUEUES.clear();
        activeDialogues.clear();
        if (mc != null && mc.getSoundManager() != null) {
            for (SoundInstance si : ACTIVE_SOUNDS) {
                mc.getSoundManager().stop(si);
            }
        }
        ACTIVE_SOUNDS.clear();
    }
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.player.isDeadOrDying() || mc.screen instanceof DeathScreen || !isDialogueAllowedInCurrentMode(mc)) {
            if (!activeDialogues.isEmpty() || !SPEECH_QUEUES.isEmpty() || !ACTIVE_SOUNDS.isEmpty()) clearAll(mc);
            return;
        }
        if (++syncCheckTicks >= 20) {
            syncCheckTicks = 0;
            String curV = RoseloguesConfig.CLIENT.voiceType.get().name().toLowerCase(Locale.ROOT);
            float curP = RoseloguesConfig.CLIENT.voicePitch.get().floatValue();
            String curPers = RoseloguesConfig.CLIENT.personality.get().name().toLowerCase(Locale.ROOT);
            if (!curV.equals(lastSyncedVoice) || curP != lastSyncedPitch || !curPers.equals(lastSyncedPers)) {
                lastSyncedVoice = curV;
                lastSyncedPitch = curP;
                lastSyncedPers = curPers;
                syncVoiceToServer();
            }
            ACTIVE_SOUNDS.removeIf(si -> !mc.getSoundManager().isActive(si));
        }
        if (mc.isPaused()) return;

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

        SoundInstance instance;
        if (speakerId.equals(mc.player.getUUID())) {
            instance = SimpleSoundInstance.forUI(sound, pitch, volume);
        } else {
            Player speaker = mc.level.getPlayerByUUID(speakerId);
            if (speaker == null) return;
            double maxDist = Math.max(4.0, RoseloguesConfig.COMMON.hearRadius.get());
            double dist = Math.sqrt(mc.player.distanceToSqr(speaker));
            if (dist > maxDist) return;
            float distScale = (float) Math.max(0.10, 1.0 - (dist / maxDist));
            instance = new SimpleSoundInstance(
                    sound.getLocation(),
                    SoundSource.PLAYERS,
                    volume * distScale,
                    pitch,
                    SoundInstance.createUnseededRandom(),
                    false,
                    0,
                    SoundInstance.Attenuation.LINEAR,
                    speaker.getX(),
                    speaker.getEyeY(),
                    speaker.getZ(),
                    false
            );
        }
        ACTIVE_SOUNDS.add(instance);
        mc.getSoundManager().play(instance);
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

    public static Component formatSubtitle(ActiveDialogue dlg) {
        int charEnd = dlg.fullText.offsetByCodePoints(0, Math.min(dlg.visibleCodePoints, dlg.totalCodePoints));
        return Component.literal(dlg.fullText.substring(0, charEnd));
    }

    public static int getAlpha(ActiveDialogue dlg) {
        if (dlg == null) return 0;
        if (dlg.isTyping() || dlg.stayTicksLeft > 10) return 255;
        return Math.max(0, Math.min(255, (int) (255.0 * (dlg.stayTicksLeft / 10.0))));
    }

    public static int getOwnAlpha() { return getAlpha(getOwnDialogue()); }
    public static int getWorldAlpha(UUID uuid) { return getAlpha(activeDialogues.get(uuid)); }
    public static boolean hasActiveDialogue(UUID uuid) { return uuid != null && activeDialogues.containsKey(uuid); }

    public static Component getSpeakerNameComponent(UUID uuid) {
        ActiveDialogue dialogue = uuid == null ? null : activeDialogues.get(uuid);
        return dialogue == null ? null : dialogue.speakerNameComponent;
    }

    public static boolean hasWorldDialogues() {
        Minecraft mc = Minecraft.getInstance();
        UUID self = mc.player != null ? mc.player.getUUID() : null;
        for (UUID id : activeDialogues.keySet()) {
            if (!id.equals(self)) return true;
        }
        return false;
    }

    public static Component getOwnVisibleComponent() {
        ActiveDialogue dlg = getOwnDialogue();
        if (dlg == null) return Component.empty();
        return dlg.getVisibleComponent(RoseloguesConfig.CLIENT.getSubtitleRgb());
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