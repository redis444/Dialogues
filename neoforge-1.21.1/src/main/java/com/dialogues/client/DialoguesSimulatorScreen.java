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
        "handover_give", "raid_start", "raid_victory", "raid_defeat"
    );

    private final int[] vIdx = {0, 1, 2, 3};
    private final int[] lineSeeds = {0, 0, 0, 0};
    private int evIdx = 0, banterTopicIdx = 0, sampleNotesLeft = 0, sampleSlot = 0;
    private long nextSampleMs = 0L;

    public DialoguesSimulatorScreen(Screen parent) { super(parent, Component.literal("Dialogue Simulator")); }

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

    private String currentTrigger() { List<String> ev = getFilteredEvents(); return ev.get(Math.floorMod(evIdx, ev.size())); }
    private String keyForLine(int idx) { String t = currentTrigger(); return idx == 0 ? t : ("idle_chat".equals(t) ? "banter_step_" + (idx + 1) : REPLIES.getOrDefault(t, t)); }
    private int banterTopicsCount() { return Math.max(1, PhraseManager.getPool(ClientDialogueHandler.getGameLang(Minecraft.getInstance()), "idle_chat").size()); }
    private int seedForLine(int idx) { return "idle_chat".equals(currentTrigger()) ? Math.floorMod(banterTopicIdx, banterTopicsCount()) : lineSeeds[Math.min(3, idx)]; }

    @Override protected ResourceLocation getBackdropTexture() { ResourceLocation bg = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "textures/gui/stage_backdrop.png"); return com.rosegold.ui.theme.RoseGoldTheme.hasResourceCached(bg) ? bg : null; }
    @Override protected ResourceLocation getCharacterTexture(int slot) { ResourceLocation sp = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "textures/gui/poses/p" + (slot + 1) + ".png"); if (com.rosegold.ui.theme.RoseGoldTheme.hasResourceCached(sp)) return sp; ResourceLocation sh = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "textures/gui/poses/default.png"); return com.rosegold.ui.theme.RoseGoldTheme.hasResourceCached(sh) ? sh : null; }
    @Override protected String getEventLabel() { String k = currentTrigger(), tk = "dialogues.config.trigger." + k; String base = I18n.exists(tk) ? I18n.get(tk) : k; return "idle_chat".equals(k) ? (base + " #" + (seedForLine(0) + 1)) : base; }
    @Override protected String getVoiceLabel(int slot) { List<String> v = getVoiceOptions(); String s = v.get(Math.floorMod(vIdx[slot], v.size())); return s.startsWith("OGG:") ? s.substring(4) : s; }

    @Override protected void onCycleEvent(int dir) { super.onCycleEvent(dir); List<String> ev = getFilteredEvents(); String cur = currentTrigger(); if ("idle_chat".equals(cur) && ev.size() == 1) { banterTopicIdx = Math.floorMod(banterTopicIdx + dir, banterTopicsCount()); return; } if ("idle_chat".equals(cur)) { int nextT = banterTopicIdx + dir; if (nextT >= 0 && nextT < banterTopicsCount()) { banterTopicIdx = nextT; return; } } evIdx = Math.floorMod(evIdx + dir, ev.size()); String nextEv = getFilteredEvents().get(evIdx); banterTopicIdx = ("idle_chat".equals(nextEv) && dir < 0) ? (banterTopicsCount() - 1) : 0; Arrays.fill(lineSeeds, 0); }
    @Override protected boolean canCycleDialogueLine(int idx) { if ("idle_chat".equals(currentTrigger())) return false; return PhraseManager.getPool(ClientDialogueHandler.getGameLang(Minecraft.getInstance()), keyForLine(idx)).size() > 1; }
    @Override protected void onCycleDialogueLine(int idx, int dir) { if (!"idle_chat".equals(currentTrigger())) lineSeeds[Math.min(3, idx)] += dir; }
    @Override protected void onEditDialogueLine(int idx, String text) { PhraseManager.setCustomPhrase(ClientDialogueHandler.getGameLang(Minecraft.getInstance()), keyForLine(idx), seedForLine(idx), text); }
    @Override protected void onResetDialogueLine(int idx) { PhraseManager.resetCustomPhrase(ClientDialogueHandler.getGameLang(Minecraft.getInstance()), keyForLine(idx), seedForLine(idx)); }
    @Override protected boolean hasDirtyDialogueLines() { return PhraseManager.hasDirtyDraft(); }
    @Override protected void onSaveDialogueLines() { PhraseManager.commitDraft(); }
    @Override protected void onDiscardDialogueLines() { PhraseManager.discardDraft(); }

    @Override protected void onCycleVoice(int slot, int dir) {
        List<String> voices = getVoiceOptions();
        vIdx[slot] = Math.floorMod(vIdx[slot] + dir, voices.size());
        if (slot == 0) {
            String sel = voices.get(vIdx[0]);
            if (sel.startsWith("OGG:")) CustomVoiceSoundManager.setSelectedCustomFile(sel.substring(4));
            else { CustomVoiceSoundManager.setSelectedCustomFile(""); DialoguesConfig.CLIENT.voiceType.set(DialoguesConfig.VoiceType.valueOf(sel)); }
            ClientDialogueHandler.syncVoiceToServer();
        }
    }

    @Override protected void onPlayVoicePreview(int slot) { this.sampleSlot = slot; this.sampleNotesLeft = 4; this.nextSampleMs = System.currentTimeMillis(); }
    @Override protected void onOpenSoundsFolder() { CustomVoiceSoundManager.openSoundsFolder(); }
    @Override protected void onPlayTypingSound(int slot) { playSlotSound(slot); }

    private void playSlotSound(int slot) {
        Minecraft mc = Minecraft.getInstance(); if (mc.getSoundManager() == null) return;
        float vol = Math.max(0.1f, Math.min(2.0f, (float) DialoguesConfig.safeDouble(DialoguesConfig.CLIENT.voiceVolume, 0.8)));
        float cfgPitch = (float) DialoguesConfig.safeDouble(DialoguesConfig.CLIENT.voicePitch, 1.0);
        float pitch = ((slot == 0 && cfgPitch > 0.0f) ? cfgPitch : (0.88f + ((slot * 2) % 5) * 0.06f)) + RNG.nextFloat() * 0.12f;
        List<String> voices = getVoiceOptions(); String sel = voices.get(Math.floorMod(vIdx[slot], voices.size()));
        if (sel.startsWith("OGG:")) {
            UUID fakeId = new UUID(0L, slot + 100L);
            if (CustomVoiceSoundManager.tryPlayCustomVoice(mc, fakeId, sel.substring(4), pitch, vol)) return;
            if (CustomVoiceSoundManager.tryPlayCustomVoice(mc, mc.player != null ? mc.player.getUUID() : fakeId, sel.substring(4), pitch, vol)) return;
        }
        mc.getSoundManager().play(SimpleSoundInstance.forUI(ClientDialogueHandler.getPreviewSound(new UUID(0L, slot + 1L), sel.startsWith("OGG:") ? "auto" : sel), pitch, vol));
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        this.typingMsPerChar = Math.max(1, DialoguesConfig.safeInt(DialoguesConfig.CLIENT.typingSpeedTicks, 1)) * 50;
        this.soundEveryNChars = Math.max(1, DialoguesConfig.safeInt(DialoguesConfig.CLIENT.soundEveryNChars, 2));
        if (sampleNotesLeft > 0 && System.currentTimeMillis() >= nextSampleMs) { playSlotSound(sampleSlot); sampleNotesLeft--; nextSampleMs = System.currentTimeMillis() + 100L; }
        super.render(g, mx, my, pt);
    }

    @Override protected List<DialogueLine> getDialogueLines() {
        String lang = ClientDialogueHandler.getGameLang(Minecraft.getInstance()), trig = currentTrigger();
        int subRgb = 0xFF000000 | (DialoguesConfig.CLIENT.getSubtitleRgb() & 0xFFFFFF);
        List<DialogueLine> list = new ArrayList<>();
        int turns = "idle_chat".equals(trig) ? participantCount : Math.min(2, participantCount);
        for (int i = 0; i < turns; i++) {
            String key = keyForLine(i), text = PhraseManager.pickPhrase(lang, key, "default", null, seedForLine(i));
            list.add(new DialogueLine(i, (text == null || text.isBlank()) ? "[" + key + "]" : text, subRgb));
        }
        return list;
    }
}