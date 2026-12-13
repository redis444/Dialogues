package com.roselogues.client;

import com.roselogues.RoseloguesMod;
import com.roselogues.config.RoseloguesConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Iterator;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

@Mod.EventBusSubscriber(modid = RoseloguesMod.MOD_ID, value = Dist.CLIENT)
public class ClientDialogueHandler {

    private static final Random RNG = new Random();
    private record QueuedSpeech(UUID speakerId, String speakerName, String rawText, String voiceType, float voicePitch, int priority) {}
    private static final Queue<QueuedSpeech> SPEECH_QUEUE = new ConcurrentLinkedQueue<>();
    public static final Map<UUID, ActiveDialogue> activeDialogues = new ConcurrentHashMap<>();
    private static SoundEvent lastPlayedSound = null;
    private static int syncCheckTicks = 0;
    private static String lastSyncedVoice = "";
    private static float lastSyncedPitch = -1f;
    private static String lastSyncedPers = "";

    public static class ActiveDialogue {
        public final UUID speakerId;
        public final String speakerName;
        public final String fullText;
        public final String voiceType;
        public final float voicePitch;
        public final int priority;
        public int visibleChars = 0;
        public int tickCounter = 0;
        public int stayTicksLeft;
        private int cachedLen = -1;
        private int cachedColor = Integer.MIN_VALUE;
        private Component cachedComp = Component.empty();
        private java.util.List<net.minecraft.util.FormattedCharSequence> cachedLines = java.util.List.of();

        public ActiveDialogue(UUID speakerId, String speakerName, String fullText, String voiceType, float voicePitch, int priority) {
            this.speakerId = speakerId;
            this.speakerName = speakerName;
            this.fullText = fullText;
            this.voiceType = voiceType;
            this.voicePitch = voicePitch;
            this.priority = priority;
            this.stayTicksLeft = RoseloguesConfig.CLIENT.stayDurationTicks.get();
        }

        private void ensureCache(int rgb) {
            int len = Math.min(visibleChars, fullText.length());
            if (len != cachedLen || rgb != cachedColor) {
                cachedLen = len;
                cachedColor = rgb;
                String shown = fullText.substring(0, len);
                cachedComp = Component.literal(shown).withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(rgb));
                cachedLines = null;
            }
        }

        public Component getVisibleComponent(int rgb) {
            ensureCache(rgb);
            return cachedComp;
        }

        public java.util.List<net.minecraft.util.FormattedCharSequence> getWrappedLines(Minecraft mc, int rgb) {
            ensureCache(rgb);
            if (cachedLines == null) {
                cachedLines = mc.font.split(cachedComp, 160);
            }
            return cachedLines;
        }

        public boolean isTyping() {
            return visibleChars < fullText.length();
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

        if (!activeDialogues.isEmpty() && priority < 3) {
            if (SPEECH_QUEUE.size() < 4) {
                SPEECH_QUEUE.offer(new QueuedSpeech(speakerId, speakerName, rawText, voiceType, voicePitch, priority));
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

    private static final boolean CLIENT_THIRST_LOADED = net.minecraftforge.fml.ModList.get().isLoaded("thirst");
    private static boolean thirstReflectInit = false;
    private static net.minecraftforge.common.capabilities.Capability<?> thirstCapability = null;
    private static java.lang.reflect.Method getThirstMethod = null;

    private static void checkThirstAndTrigger(Minecraft mc) {
        if (!CLIENT_THIRST_LOADED || mc.player == null || mc.player.isCreative() || mc.player.isSpectator()) return;
        try {
            if (!thirstReflectInit) {
                thirstReflectInit = true;
                Class<?> capsClass = Class.forName("cn.mlus.thirst.foundation.common.capability.ModCapabilities");
                java.lang.reflect.Field f = capsClass.getField("PLAYER_THIRST");
                thirstCapability = (net.minecraftforge.common.capabilities.Capability<?>) f.get(null);
            }
            if (thirstCapability == null) return;
            mc.player.getCapability(thirstCapability).ifPresent(cap -> {
                try {
                    if (getThirstMethod == null) {
                        getThirstMethod = cap.getClass().getMethod("getThirst");
                    }
                    Object val = getThirstMethod.invoke(cap);
                    if (val instanceof Number n && n.intValue() <= 6) {
                        com.roselogues.network.ModNetwork.CHANNEL.sendToServer(new com.roselogues.network.ClientSayPacket("thirst"));
                    }
                } catch (Throwable ignored) {}
            });
        } catch (Throwable ignored) {}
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
        SPEECH_QUEUE.clear();
        activeDialogues.clear();
        if (lastPlayedSound != null && mc != null) {
            mc.getSoundManager().stop(lastPlayedSound.getLocation(), SoundSource.MASTER);
        }
    }
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.player.isDeadOrDying() || mc.screen instanceof DeathScreen || !isDialogueAllowedInCurrentMode(mc)) {
            if (!activeDialogues.isEmpty() || !SPEECH_QUEUE.isEmpty()) clearAll(mc);
            return;
        }
        if (++syncCheckTicks >= 20) { syncCheckTicks = 0; String curV = RoseloguesConfig.CLIENT.voiceType.get().name().toLowerCase(java.util.Locale.ROOT); float curP = RoseloguesConfig.CLIENT.voicePitch.get().floatValue(); String curPers = RoseloguesConfig.CLIENT.personality.get().name().toLowerCase(java.util.Locale.ROOT); if (!curV.equals(lastSyncedVoice) || curP != lastSyncedPitch || !curPers.equals(lastSyncedPers)) { lastSyncedVoice = curV; lastSyncedPitch = curP; lastSyncedPers = curPers; syncVoiceToServer(); } checkThirstAndTrigger(mc); }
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
                    dlg.visibleChars++;
                    char c = dlg.fullText.charAt(dlg.visibleChars - 1);
                    if (!Character.isWhitespace(c) && (dlg.visibleChars % everyN == 0)) {
                        playSpeechSound(mc, dlg.speakerId, dlg.voiceType, dlg.voicePitch);
                    }
                }
            } else {
                dlg.stayTicksLeft--;
                if (dlg.stayTicksLeft <= 0) it.remove();
            }
        }

        if (activeDialogues.isEmpty() && !SPEECH_QUEUE.isEmpty()) {
            QueuedSpeech next = SPEECH_QUEUE.poll();
            if (next != null) {
                startDialogueNow(mc, next.speakerId(), next.speakerName(), next.rawText(), next.voiceType(), next.voicePitch(), next.priority());
            }
        }
    }

    private static void playSpeechSound(Minecraft mc, UUID speakerId, String voiceType, float voicePitch) {
        if (mc.player == null || mc.level == null || mc.player.isDeadOrDying() || mc.screen instanceof DeathScreen) return;
        float volume = Math.max(0.0f, Math.min(2.0f, RoseloguesConfig.CLIENT.voiceVolume.get().floatValue()));
        if (volume <= 0.001f) return;

        float distScale = 1.0f;
        if (!speakerId.equals(mc.player.getUUID())) {
            Player speaker = mc.level.getPlayerByUUID(speakerId);
            if (speaker == null) return;
            double maxDist = Math.max(4.0, RoseloguesConfig.COMMON.hearRadius.get());
            double dist = Math.sqrt(mc.player.distanceToSqr(speaker));
            if (dist > maxDist) return;
            distScale = (float) Math.max(0.10, 1.0 - (dist / maxDist));
        }

        SoundEvent sound = getPreviewSound(speakerId, voiceType);
        lastPlayedSound = sound;
        float cleanPitch = (Float.isNaN(voicePitch) || Float.isInfinite(voicePitch)) ? 0.0f : voicePitch;
        float basePitch = cleanPitch > 0.0f ? Math.max(0.5f, Math.min(1.5f, cleanPitch)) : getPreviewDefaultPitch(speakerId, voiceType);
        float pitch = basePitch + RNG.nextFloat() * 0.12f;

        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume * distScale));
    }

    public static SoundEvent getPreviewSound(UUID uuid, String voiceType) {
        String type = voiceType == null ? "auto" : voiceType.toLowerCase(java.util.Locale.ROOT);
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
        String shown = dlg.fullText.substring(0, Math.min(dlg.visibleChars, dlg.fullText.length()));
        return Component.literal(shown);
    }

    public static int getAlpha(ActiveDialogue dlg) {
        if (dlg == null) return 0;
        if (dlg.isTyping() || dlg.stayTicksLeft > 10) return 255;
        return Math.max(0, Math.min(255, (int) (255.0 * (dlg.stayTicksLeft / 10.0))));
    }

    public static int getOwnAlpha() {
        return getAlpha(getOwnDialogue());
    }

    public static int getWorldAlpha(UUID uuid) {
        return getAlpha(activeDialogues.get(uuid));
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

    public static java.util.List<net.minecraft.util.FormattedCharSequence> getCachedWorldLines(UUID uuid, Minecraft mc) {
        ActiveDialogue dlg = activeDialogues.get(uuid);
        if (dlg == null) return java.util.List.of();
        return dlg.getWrappedLines(mc, RoseloguesConfig.CLIENT.getSubtitleRgb());
    }

    public static void onBroadcastReceived(String key, UUID speakerId, String voiceType, float voicePitch, String personality, ResourceLocation targetId, int phraseIndex) {
        if (!isDialogueAllowedInCurrentMode(Minecraft.getInstance())) return;
        String lang = RoseloguesConfig.CLIENT.languageMode.get().name().toLowerCase(java.util.Locale.ROOT);
        if ("auto".equals(lang)) {
            String mcLang = Minecraft.getInstance().getLanguageManager().getSelected();
            lang = (mcLang != null && mcLang.startsWith("ru")) ? "ru" : "en";
        }
        String pers = (personality != null && !personality.isBlank()) ? personality.toLowerCase(java.util.Locale.ROOT) : "default";
        if (pers.contains("|")) pers = pers.split("\\|")[1];
        String actualVoice = (voiceType != null && voiceType.contains("|")) ? voiceType.split("\\|")[0] : voiceType;
        String text = com.roselogues.config.PhraseManager.pickPhrase(lang, key, pers, targetId, phraseIndex);
        int prio = (key != null && (key.equals("low_hp") || key.equals("totem_used") || key.equals("totem_last") || key.equals("ally_death") || key.equals("call_help"))) ? 3 : 1;
        handleDialoguePacket(speakerId, "", text, actualVoice, voicePitch, prio);
    }

    public static void syncVoiceToServer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;
        String vt = RoseloguesConfig.CLIENT.voiceType.get().name().toLowerCase(java.util.Locale.ROOT);
        float vp = RoseloguesConfig.CLIENT.voicePitch.get().floatValue();
        String pers = RoseloguesConfig.CLIENT.personality.get().name().toLowerCase(java.util.Locale.ROOT);
        com.roselogues.network.ModNetwork.CHANNEL.sendToServer(new com.roselogues.network.ClientVoiceSyncPacket(vt, vp, pers));
    }

    @SubscribeEvent
    public static void onClientLogin(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingIn event) {
        syncVoiceToServer();
    }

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
        if (event.getConfig().getType() == net.minecraftforge.fml.config.ModConfig.Type.CLIENT) {
            syncVoiceToServer();
        }
    }
}