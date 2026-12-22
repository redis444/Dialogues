package com.dialogues.client;

import com.dialogues.DialoguesMod;
import com.dialogues.config.DialoguesConfig;
import com.dialogues.config.PhraseManager;
import com.rosegold.ui.scene.DialogueStageScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import java.util.*;

public final class DialoguesSimulatorScreen extends DialogueStageScreen {
    private static final Random RNG = new Random();
    private static final DialoguesConfig.Personality[] PERS = DialoguesConfig.Personality.values();
    private static final Map<String, String> REPLIES = Map.ofEntries(
        Map.entry("hurt", "reply_hurt"), Map.entry("low_hp", "reply_low_hp"), Map.entry("call_help", "reply_help"),
        Map.entry("rare_ore", "reply_rare_ore"), Map.entry("boss_kill", "reply_boss_kill"),
        Map.entry("totem_used", "reply_totem"), Map.entry("totem_last", "reply_totem"),
        Map.entry("handover_give", "reply_handover"), Map.entry("attack_passive", "reply_attack_passive"),
        Map.entry("dimension_overworld", "reply_dimension_overworld"), Map.entry("raid_start", "reply_raid_start"),
        Map.entry("raid_victory", "reply_raid_victory"), Map.entry("equip_item", "reply_equip_item")
    );
    private static final Set<String> MP_ONLY = Set.of(
        "idle_chat", "ally_death", "ally_kill", "call_help", "friendly_fire_attack", "friendly_fire_hurt",
        "handover_give", "vial_revive", "vial_miss", "raid_start", "raid_victory", "raid_defeat"
    );

    private final int[] pIdx = {0, 1, 2, 3};
    private final int[] vIdx = {0, 1, 2, 3};
    private int evIdx = 0;
    private int phraseSeed = 0;
    private int sampleNotesLeft = 0;
    private long nextSampleMs = 0L;
    private int sampleSlot = 0;

    public DialoguesSimulatorScreen(Screen parent) {
        super(parent, Component.literal("Dialogue Simulator"));
        this.pIdx[0] = DialoguesConfig.CLIENT.personality.get().ordinal();
    }

    private List<String> getFilteredEvents() {
        if (participantCount >= 3) return List.of("idle_chat");
        List<String> list = new ArrayList<>();
        for (String key : DialoguesConfig.ACTIVE_TRIGGERS) {
            if (key.startsWith("reply_") || key.startsWith("banter_step_")) continue;
            if (participantCount == 1 && (MP_ONLY.contains(key) || REPLIES.containsKey(key))) continue;
            if (participantCount == 2 && !"idle_chat".equals(key) && !REPLIES.containsKey(key)) continue;
            list.add(key);
        }
        return list.isEmpty() ? List.of(participantCount == 1 ? "solo_idle" : "idle_chat") : list;
    }

    private List<String> getVoiceOptions() {
        List<String> list = new ArrayList<>();
        for (var vt : DialoguesConfig.VoiceType.values()) list.add(vt.name());
        for (String ogg : CustomVoiceSoundManager.listLocalOggFiles()) list.add("OGG:" + ogg);
        return list;
    }

    private String currentTrigger() {
        List<String> ev = getFilteredEvents();
        return ev.get(Math.floorMod(evIdx, ev.size()));
    }

    @Override
    protected ResourceLocation getBackdropTexture() {
        ResourceLocation bg = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "textures/gui/stage_backdrop.png");
        return com.rosegold.ui.theme.RoseGoldTheme.hasResourceCached(bg) ? bg : null;
    }

    @Override
    protected ResourceLocation getCharacterTexture(int slot) {
        String p = PERS[pIdx[slot]].name().toLowerCase(Locale.ROOT);
        ResourceLocation specific = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "textures/gui/poses/p" + (slot + 1) + "_" + p + ".png");
        if (com.rosegold.ui.theme.RoseGoldTheme.hasResourceCached(specific)) return specific;
        ResourceLocation shared = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "textures/gui/poses/" + p + ".png");
        return com.rosegold.ui.theme.RoseGoldTheme.hasResourceCached(shared) ? shared : null;
    }

    @Override
    protected String getEventLabel() {
        String key = currentTrigger();
        String tKey = "dialogues.config.trigger." + key;
        return I18n.exists(tKey) ? I18n.get(tKey) : key;
    }

    @Override protected String getPersonalityLabel(int slot) { return PERS[pIdx[slot]].name(); }

    @Override
    protected String getVoiceLabel(int slot) {
        List<String> voices = getVoiceOptions();
        String v = voices.get(Math.floorMod(vIdx[slot], voices.size()));
        return v.startsWith("OGG:") ? v.substring(4) : v;
    }

    @Override
    protected void onCycleEvent(int dir) {
        super.onCycleEvent(dir);
        List<String> ev = getFilteredEvents();
        evIdx = Math.floorMod(evIdx + dir, ev.size());
        phraseSeed++;
    }

    @Override protected void onCyclePersonality(int slot, int dir) { pIdx[slot] = Math.floorMod(pIdx[slot] + dir, PERS.length); }

    @Override
    protected void onCycleVoice(int slot, int dir) {
        List<String> voices = getVoiceOptions();
        vIdx[slot] = Math.floorMod(vIdx[slot] + dir, voices.size());
        if (slot == 0) {
            String sel = voices.get(vIdx[0]);
            if (sel.startsWith("OGG:")) CustomVoiceSoundManager.setSelectedCustomFile(sel.substring(4));
            else {
                CustomVoiceSoundManager.setSelectedCustomFile("");
                DialoguesConfig.CLIENT.voiceType.set(DialoguesConfig.VoiceType.valueOf(sel));
            }
            ClientDialogueHandler.syncVoiceToServer();
        }
    }

    @Override protected void onPlayVoicePreview(int slot) { this.sampleSlot = slot; this.sampleNotesLeft = 4; this.nextSampleMs = System.currentTimeMillis(); }
    @Override protected void onOpenSoundsFolder() { CustomVoiceSoundManager.openSoundsFolder(); }
    @Override protected void onPlayTypingSound(int slot) { playSlotSound(slot); }
    private void playSlotSound(int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSoundManager() == null) return;
        float vol = Math.max(0.1f, Math.min(2.0f, (float) DialoguesConfig.safeDouble(DialoguesConfig.CLIENT.voiceVolume, 0.8)));
        float cfgPitch = (float) DialoguesConfig.safeDouble(DialoguesConfig.CLIENT.voicePitch, 1.0);
        float basePitch = (slot == 0 && cfgPitch > 0.0f) ? cfgPitch : (0.88f + ((slot * 2) % 5) * 0.06f);
        float pitch = basePitch + RNG.nextFloat() * 0.12f;

        List<String> voices = getVoiceOptions();
        String sel = voices.get(Math.floorMod(vIdx[slot], voices.size()));
        if (sel.startsWith("OGG:")) {
            UUID fakeId = new UUID(0L, slot + 100L);
            if (CustomVoiceSoundManager.tryPlayCustomVoice(mc, fakeId, sel.substring(4), pitch, vol)) return;
            if (CustomVoiceSoundManager.tryPlayCustomVoice(mc, mc.player != null ? mc.player.getUUID() : fakeId, sel.substring(4), pitch, vol)) return;
        }
        SoundEvent se = ClientDialogueHandler.getPreviewSound(new UUID(0L, slot + 1L), sel.startsWith("OGG:") ? "auto" : sel);
        mc.getSoundManager().play(SimpleSoundInstance.forUI(se, pitch, vol));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.typingMsPerChar = Math.max(1, DialoguesConfig.safeInt(DialoguesConfig.CLIENT.typingSpeedTicks, 1)) * 50;
        this.soundEveryNChars = Math.max(1, DialoguesConfig.safeInt(DialoguesConfig.CLIENT.soundEveryNChars, 2));
        if (sampleNotesLeft > 0 && System.currentTimeMillis() >= nextSampleMs) {
            playSlotSound(sampleSlot);
            sampleNotesLeft--;
            nextSampleMs = System.currentTimeMillis() + 100L;
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    private String resolveLang() {
        String lang = DialoguesConfig.CLIENT.languageMode.get().name().toLowerCase(Locale.ROOT);
        if ("auto".equals(lang)) {
            String mcLang = Minecraft.getInstance().getLanguageManager().getSelected();
            return (mcLang != null && mcLang.startsWith("ru")) ? "ru" : "en";
        }
        return lang;
    }

    @Override
    protected List<DialogueLine> getDialogueLines() {
        String lang = resolveLang();
        String trig = currentTrigger();
        int subRgb = 0xFF000000 | (DialoguesConfig.CLIENT.getSubtitleRgb() & 0xFFFFFF);
        List<DialogueLine> list = new ArrayList<>();

        int turns = "idle_chat".equals(trig) ? participantCount : Math.min(2, participantCount);
        for (int i = 0; i < turns; i++) {
            String pers = PERS[pIdx[i]].name().toLowerCase(Locale.ROOT);
            String key;
            if (i == 0) key = trig;
            else if ("idle_chat".equals(trig)) key = "banter_step_" + (i + 1);
            else if (REPLIES.containsKey(trig)) key = REPLIES.get(trig);
            else key = trig;

            int seed = "idle_chat".equals(trig) ? Math.floorMod(phraseSeed, 6) : (phraseSeed + (i == 0 ? 0 : i));
            String text = PhraseManager.pickPhrase(lang, key, pers, null, seed);
            if (text == null || text.isBlank()) text = "[" + key + "]";
            list.add(new DialogueLine(i, text, subRgb));
        }
        return list;
    }
}