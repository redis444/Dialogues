package com.dialogues.client;

import com.dialogues.DialoguesMod;
import com.dialogues.config.DialoguesConfig;
import com.dialogues.config.PhraseManager;
import com.rosegold.ui.anim.AnimationEngine;
import com.rosegold.ui.scene.DialogueStageScreen;
import com.rosegold.ui.theme.RoseGoldTheme;
import com.rosegold.ui.widget.RoseButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
    private static final Set<String> MP_ONLY = Set.of("idle_chat", "ally_death", "ally_kill", "call_help", "friendly_fire_attack", "friendly_fire_hurt", "handover_give", "raid_start", "raid_victory", "raid_defeat");
    private static final Set<String> ID_EVENTS = Set.of(
        "rare_ore", "boss_kill", "attack", "hurt", "attack_passive", "equip_item", "craft_item", "anvil_use", "biome_enter",
        "thought_hostile", "thought_passive", "thought_boss", "thought_weapon", "thought_armor", "thought_food", "thought_tool", "thought_item"
    );

    private final int[] vIdx = {0, 1, 2, 3};
    private final int[] lineSeeds = {0, 0, 0, 0};
    private int evIdx = 0, banterTopicIdx = 0, sampleNotesLeft = 0, sampleSlot = 0;
    private long nextSampleMs = 0L;

    public DialoguesSimulatorScreen(Screen parent) { super(parent, Component.literal("Dialogue Simulator")); }
    private String lang() { return ClientDialogueHandler.getGameLang(Minecraft.getInstance()); }
    private boolean isBanter() { return "idle_chat".equals(currentTrigger()); }
    private boolean supportsCustomId() { return ID_EVENTS.contains(currentTrigger()); }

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
    private int totalPrimaryCount(String cat) { return PhraseManager.getPool(lang(), cat).size() + PhraseManager.getReactionsForCategory(cat).size(); }
    private int seedForLine(int idx) { return isBanter() ? Math.floorMod(banterTopicIdx, PhraseManager.totalBanterTopics(lang())) : lineSeeds[Math.min(3, idx)]; }

    @Override protected ResourceLocation getBackdropTexture() { ResourceLocation bg = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "textures/gui/stage_backdrop.png"); return RoseGoldTheme.hasResourceCached(bg) ? bg : null; }
    @Override protected ResourceLocation getCharacterTexture(int slot) { ResourceLocation sp = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "textures/gui/poses/p" + (slot + 1) + ".png"); if (RoseGoldTheme.hasResourceCached(sp)) return sp; ResourceLocation sh = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "textures/gui/poses/default.png"); return RoseGoldTheme.hasResourceCached(sh) ? sh : null; }
    @Override protected String getEventLabel() { String k = currentTrigger(), tk = "dialogues.config.trigger." + k, base = I18n.exists(tk) ? I18n.get(tk) : k; return isBanter() ? PhraseManager.getBanterTopicName(lang(), base, banterTopicIdx) : base; }
    @Override protected String getVoiceLabel(int slot) { List<String> v = getVoiceOptions(); String s = v.get(Math.floorMod(vIdx[slot], v.size())); return s.startsWith("OGG:") ? s.substring(4) : s; }

    @Override protected boolean canCreateTopic() { return isBanter() || supportsCustomId(); }
    @Override protected String getTopicButtonLabel() { return isBanter() ? "New Banter" : "Custom ID"; }
    @Override protected boolean canDeleteTopic() {
        if (isBanter()) return PhraseManager.isCustomBanterTopic(lang(), banterTopicIdx);
        if (!supportsCustomId()) return false;
        String cat = currentTrigger(); int baseSz = PhraseManager.getPool(lang(), cat).size(), tot = totalPrimaryCount(cat);
        return tot > baseSz && Math.floorMod(lineSeeds[0], tot) >= baseSz;
    }
    @Override protected void onCreateTopic() {
        if (minecraft == null) return;
        if (isBanter()) minecraft.setScreen(new NewBanterScreen(this, newIdx -> { this.banterTopicIdx = newIdx; this.activeLineIndex = -1; }));
        else if (supportsCustomId()) { String cat = currentTrigger(); minecraft.setScreen(new AddCustomIdScreen(this, cat, () -> { this.lineSeeds[0] = totalPrimaryCount(cat) - 1; this.activeLineIndex = 0; })); }
    }
    @Override protected void onDeleteTopic() {
        if (isBanter()) { int prev = Math.floorMod(banterTopicIdx, PhraseManager.totalBanterTopics(lang())); PhraseManager.deleteCustomBanter(lang(), prev); banterTopicIdx = Math.max(0, Math.min(prev - 1, PhraseManager.totalBanterTopics(lang()) - 1)); activeLineIndex = -1; }
        else if (canDeleteTopic()) { String cat = currentTrigger(); int baseSz = PhraseManager.getPool(lang(), cat).size(), tot = totalPrimaryCount(cat); PhraseManager.removeCustomReactionInCategory(cat, Math.floorMod(lineSeeds[0], tot) - baseSz); lineSeeds[0] = Math.max(0, lineSeeds[0] - 1); }
    }
    @Override protected void onCycleEvent(int dir) {
        super.onCycleEvent(dir); List<String> ev = getFilteredEvents(); String cur = currentTrigger(); int tot = PhraseManager.totalBanterTopics(lang());
        if ("idle_chat".equals(cur) && ev.size() == 1) { banterTopicIdx = Math.floorMod(banterTopicIdx + dir, tot); return; }
        if ("idle_chat".equals(cur)) { int nextT = banterTopicIdx + dir; if (nextT >= 0 && nextT < tot) { banterTopicIdx = nextT; return; } }
        evIdx = Math.floorMod(evIdx + dir, ev.size()); String nextEv = getFilteredEvents().get(evIdx);
        banterTopicIdx = ("idle_chat".equals(nextEv) && dir < 0) ? (tot - 1) : 0; Arrays.fill(lineSeeds, 0);
    }

    @Override protected boolean canCycleDialogueLine(int idx) {
        if (isBanter()) return false;
        String key = keyForLine(idx);
        return (idx == 0 && supportsCustomId() ? totalPrimaryCount(key) : PhraseManager.getPool(lang(), key).size()) > 1;
    }

    @Override protected void onCycleDialogueLine(int idx, int dir) { if (!isBanter()) lineSeeds[Math.min(3, idx)] += dir; }

    @Override protected void onEditDialogueLine(int idx, String text) {
        String key = keyForLine(idx);
        if (idx == 0 && supportsCustomId()) {
            int baseSz = PhraseManager.getPool(lang(), key).size(), tot = totalPrimaryCount(key), s = Math.floorMod(lineSeeds[0], tot);
            if (s >= baseSz) { String clean = text.replaceFirst("^\\[[^\\]]+\\]\\s*", ""); PhraseManager.updateCustomReactionText(key, s - baseSz, clean); return; }
        }
        PhraseManager.setCustomPhrase(lang(), key, seedForLine(idx), text);
    }

    @Override protected void onResetDialogueLine(int idx) {
        String key = keyForLine(idx);
        if (idx == 0 && supportsCustomId()) {
            int baseSz = PhraseManager.getPool(lang(), key).size(), tot = totalPrimaryCount(key), s = Math.floorMod(lineSeeds[0], tot);
            if (s >= baseSz) { PhraseManager.removeCustomReactionInCategory(key, s - baseSz); lineSeeds[0] = Math.max(0, lineSeeds[0] - 1); return; }
        }
        PhraseManager.resetCustomPhrase(lang(), key, seedForLine(idx));
    }

    @Override protected void onCycleVoice(int slot, int dir) {
        List<String> voices = getVoiceOptions(); vIdx[slot] = Math.floorMod(vIdx[slot] + dir, voices.size());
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
        String l = lang(), trig = currentTrigger();
        int subRgb = 0xFF000000 | (DialoguesConfig.CLIENT.getSubtitleRgb() & 0xFFFFFF);
        List<DialogueLine> list = new ArrayList<>();
        int turns = isBanter() ? Math.min(participantCount, PhraseManager.getBanterTurnCount(l, banterTopicIdx)) : Math.min(2, participantCount);
        for (int i = 0; i < turns; i++) {
            String key = keyForLine(i), text;
            if (i == 0 && supportsCustomId()) {
                int baseSz = PhraseManager.getPool(l, key).size(), tot = totalPrimaryCount(key), s = Math.floorMod(lineSeeds[0], Math.max(1, tot));
                if (s >= baseSz) { var cr = PhraseManager.getReactionsForCategory(key).get(s - baseSz); text = "[" + cr.targetId() + "] " + cr.text(); }
                else text = PhraseManager.pickPhrase(l, key, "default", null, s);
            } else text = PhraseManager.pickPhrase(l, key, "default", null, seedForLine(i));
            list.add(new DialogueLine(i, (text == null || text.isBlank()) ? "[" + key + "]" : text, subRgb));
        }
        return list;
    }
    private static final class NewBanterScreen extends Screen {
        private final Screen parent; private final java.util.function.IntConsumer onCreated; private final AnimationEngine anim = new AnimationEngine();
        private EditBox nameBox; private final EditBox[] lineBoxes = new EditBox[4];
        private int turnCount = 2;
        NewBanterScreen(Screen p, java.util.function.IntConsumer cb) { super(Component.literal("New Banter")); this.parent = p; this.onCreated = cb; }
        @Override protected void init() {
            String prevName = nameBox != null ? nameBox.getValue() : "";
            String[] prevLines = new String[4];
            for (int i = 0; i < 4; i++) prevLines[i] = lineBoxes[i] != null ? lineBoxes[i].getValue() : "";
            int w = Math.min(360, width - 36), x = (width - w) / 2, y = 42;
            nameBox = new EditBox(font, x + 6, y + 5, w - 12, 12, Component.literal("Name")); nameBox.setBordered(false); nameBox.setTextColor(RoseGoldTheme.TEXT_PRIMARY); nameBox.setMaxLength(40); nameBox.setHint(Component.literal("Banter Topic Name...")); nameBox.setValue(prevName); addRenderableWidget(nameBox);
            for (int i = 0; i < turnCount; i++) {
                int ly = y + 28 + i * 24;
                EditBox eb = new EditBox(font, x + 6, ly + 5, w - 12, 12, Component.literal("L" + (i + 1)));
                eb.setBordered(false); eb.setTextColor(RoseGoldTheme.TEXT_PRIMARY); eb.setMaxLength(128);
                eb.setHint(Component.literal("Turn " + (i + 1) + "..."));
                eb.setValue(prevLines[i]);
                lineBoxes[i] = eb; addRenderableWidget(eb);
            }
            for (int i = turnCount; i < 4; i++) lineBoxes[i] = null;
            int ctrlY = y + 28 + turnCount * 24 + 4;
            if (turnCount < 4) addRenderableWidget(new RoseButton(anim, "add_t", x, ctrlY, 88, 16, Component.literal("+ Add Turn"), false, b -> { turnCount++; rebuildWidgets(); }));
            if (turnCount > 2) addRenderableWidget(new RoseButton(anim, "rem_t", x + (turnCount < 4 ? 94 : 0), ctrlY, 96, 16, Component.literal("- Remove Turn"), false, b -> { turnCount--; rebuildWidgets(); }));
            int footY = ctrlY + 26;
            addRenderableWidget(new RoseButton(anim, "create", x, footY, 96, 20, Component.literal("Create"), true, b -> {
                String nm = nameBox.getValue().trim(); List<String> ls = new ArrayList<>();
                for (int i = 0; i < turnCount; i++) { String v = lineBoxes[i].getValue().trim(); if (!v.isEmpty()) ls.add(v); }
                if (!nm.isEmpty() && ls.size() == turnCount) { int idx = PhraseManager.addCustomBanter(nm, ls); onCreated.accept(idx); onClose(); }
            }));
            addRenderableWidget(new RoseButton(anim, "cancel", x + w - 80, footY, 80, 20, Component.translatable("rosegold.config.back"), false, b -> onClose()));
        }
        @Override public void render(GuiGraphics g, int mx, int my, float pt) {
            anim.beginFrame(); RoseGoldTheme.drawBackdrop(g, width, height, 0f, 0f);
            int w = Math.min(360, width - 36), x = (width - w) / 2, y = 42;
            g.drawString(font, title, x, 22, RoseGoldTheme.ACCENT_GOLD);
            RoseGoldTheme.drawCard(g, x, y, w, 18, nameBox != null && nameBox.isFocused() ? 1f : 0f, nameBox != null && nameBox.isFocused());
            for (int i = 0; i < turnCount; i++) RoseGoldTheme.drawCard(g, x, y + 28 + i * 24, w, 18, lineBoxes[i] != null && lineBoxes[i].isFocused() ? 1f : 0f, lineBoxes[i] != null && lineBoxes[i].isFocused());
            super.render(g, mx, my, pt);
        }
        @Override public void removed() { anim.clear(); super.removed(); }
        @Override public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }
    }
    private static final class AddCustomIdScreen extends Screen {
        private final Screen parent; private final String cat; private final Runnable onAdded; private final AnimationEngine anim = new AnimationEngine();
        private EditBox idBox, textBox;
        AddCustomIdScreen(Screen p, String cat, Runnable cb) { super(Component.literal("Add Custom ID Reaction")); this.parent = p; this.cat = cat; this.onAdded = cb; }
        @Override protected void init() {
            int w = Math.min(360, width - 36), x = (width - w) / 2, y = 46;
            idBox = new EditBox(font, x + 6, y + 5, w - 12, 12, Component.literal("ID")); idBox.setBordered(false); idBox.setTextColor(RoseGoldTheme.TEXT_PRIMARY); idBox.setMaxLength(80); idBox.setHint(Component.literal("Target ID (e.g. minecraft:diamond_ore)")); addRenderableWidget(idBox); setInitialFocus(idBox);
            textBox = new EditBox(font, x + 6, y + 33, w - 12, 12, Component.literal("Phrase")); textBox.setBordered(false); textBox.setTextColor(RoseGoldTheme.TEXT_PRIMARY); textBox.setMaxLength(128); textBox.setHint(Component.literal("Dialogue line (max 128 chars)...")); addRenderableWidget(textBox);
            addRenderableWidget(new RoseButton(anim, "add", x, y + 64, 96, 20, Component.literal("Add"), true, b -> {
                String id = idBox.getValue().trim().toLowerCase(Locale.ROOT), txt = textBox.getValue().trim();
                if (id.contains(":") && ResourceLocation.tryParse(id) != null && !txt.isEmpty()) { PhraseManager.addCustomReaction(cat, id, txt); onAdded.run(); onClose(); }
            }));
            addRenderableWidget(new RoseButton(anim, "cancel", x + w - 80, y + 64, 80, 20, Component.translatable("rosegold.config.back"), false, b -> onClose()));
        }
        @Override public void render(GuiGraphics g, int mx, int my, float pt) {
            anim.beginFrame(); RoseGoldTheme.drawBackdrop(g, width, height, 0f, 0f);
            int w = Math.min(360, width - 36), x = (width - w) / 2, y = 46;
            g.drawString(font, title, x, 24, RoseGoldTheme.ACCENT_GOLD);
            RoseGoldTheme.drawCard(g, x, y, w, 18, idBox != null && idBox.isFocused() ? 1f : 0f, idBox != null && idBox.isFocused());
            RoseGoldTheme.drawCard(g, x, y + 28, w, 18, textBox != null && textBox.isFocused() ? 1f : 0f, textBox != null && textBox.isFocused());
            super.render(g, mx, my, pt);
        }
        @Override public void removed() { anim.clear(); super.removed(); }
        @Override public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }
    }
}
