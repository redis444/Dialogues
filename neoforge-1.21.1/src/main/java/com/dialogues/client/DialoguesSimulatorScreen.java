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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import java.util.*;

public final class DialoguesSimulatorScreen extends DialogueStageScreen {
    private static final Random RNG = new Random();
    private String eventQuery = "";
    private boolean eventSearchFocused = false;

    @Override
    protected void init() {
        super.init();
        int w = Math.min(130, Math.max(90, width - 360)), x = (width - w) / 2;
        EditBox search = new EditBox(font, x + 5, 17, w - 10, 12, Component.translatable("rosegold.config.search")) {
            @Override
            public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
                RoseGoldTheme.drawCard(g, x, 12, w, 18, isFocused() ? 1f : 0f, isFocused());
                super.renderWidget(g, mouseX, mouseY, partialTick);
            }
        };
        search.setBordered(false);
        search.setTextColor(RoseGoldTheme.TEXT_PRIMARY);
        search.setMaxLength(40);
        search.setValue(eventQuery);
        search.setHint(Component.translatable("rosegold.config.search"));
        search.setResponder(this::searchEvent);
        addRenderableWidget(search);
        if (eventSearchFocused) setInitialFocus(search);
        eventSearchFocused = false;
    }

    private void searchEvent(String text) {
        String before = currentTrigger();
        eventQuery = text;
        evIdx = Math.max(0, getFilteredEvents().indexOf(before));
        if (currentTrigger().equals(before)) return;
        onCycleEvent(0);
        eventSearchFocused = true;
        rebuildWidgets();
    }
    private static final Map<String, String> REPLIES = Map.ofEntries(
        Map.entry("hurt", "reply_hurt"), Map.entry("low_hp", "reply_low_hp"), Map.entry("call_help", "reply_help"),
        Map.entry("rare_ore", "reply_rare_ore"), Map.entry("boss_kill", "reply_boss_kill"),
        Map.entry("totem_used", "reply_totem"), Map.entry("totem_last", "reply_totem_last"),
        Map.entry("handover_give", "reply_handover"), Map.entry("attack_passive", "reply_attack_passive"),
        Map.entry("dimension_overworld", "reply_dimension_overworld"), Map.entry("raid_start", "reply_raid_start"),
        Map.entry("raid_victory", "reply_raid_victory"), Map.entry("equip_item", "reply_equip_item")
    );
    private static final Set<String> MP_ONLY = Set.of("idle_chat", "ally_death", "ally_kill", "call_help", "friendly_fire_attack", "friendly_fire_hurt", "raid_start", "raid_victory", "raid_defeat");
    private static final Set<String> ID_EVENTS = Set.of(
        "structure_enter", "rare_ore", "boss_kill", "attack", "hurt", "attack_passive", "equip_item", "craft_item", "anvil_use", "biome_enter",
        "thought_hostile", "thought_passive", "thought_boss", "thought_weapon", "thought_armor", "thought_food", "thought_tool", "thought_item"
    );

    private final int[] vIdx = {0, 1, 2, 3};
    private final int[] lineSeeds = {0, 0, 0, 0};
    private int evIdx = 0, banterCursor = 0, sampleNotesLeft = 0, sampleSlot = 0;
    private long nextSampleMs = 0L;

    public DialoguesSimulatorScreen(Screen parent) { super(parent, Component.translatable("dialogues.gui.simulator.title")); }
    private int lastPCount = 1;
    private String lang() { return ClientDialogueHandler.getGameLang(Minecraft.getInstance()); }
    private boolean isBanter() { return "idle_chat".equals(currentTrigger()); }
    private boolean supportsCustomId() { return ID_EVENTS.contains(currentTrigger()); }

    private List<Integer> matchingBanters() { return PhraseManager.getBanterIndicesForTurns(lang(), participantCount); }
    private int currentGlobalBanterIdx() {
        List<Integer> m = matchingBanters();
        return m.isEmpty() ? -1 : m.get(Math.floorMod(banterCursor, m.size()));
    }

    private List<String> getFilteredEvents() {
        List<String> all = allEvents();
        String query = eventQuery.trim().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) return all;
        List<String> found = new ArrayList<>();
        for (String key : all) if (key.contains(query) || I18n.get("dialogues.config.trigger." + key).toLowerCase(Locale.ROOT).contains(query)) found.add(key);
        return found.isEmpty() ? all : found;
    }

    private List<String> allEvents() {
        if (participantCount >= 3) return List.of("idle_chat");
        List<String> list = new ArrayList<>();
        boolean has2Banter = !PhraseManager.getBanterIndicesForTurns(lang(), 2).isEmpty();
        for (String key : java.util.stream.Stream.concat(DialoguesConfig.getActiveTriggers().stream(), java.util.stream.Stream.of("thought_hostile", "thought_passive", "thought_boss", "thought_ally", "thought_weapon", "thought_armor", "thought_tool", "thought_food", "thought_item")).toList()) {
            if (participantCount == 1 && "thought_ally".equals(key)) continue;
            if (key.startsWith("reply_") || key.startsWith("banter_step_")) continue;
            if (participantCount == 1 && MP_ONLY.contains(key)) continue;
            if (participantCount == 2) {
                if ("idle_chat".equals(key) && !has2Banter) continue;
                if (!"idle_chat".equals(key) && !"thought_ally".equals(key) && !REPLIES.containsKey(key) && !"vial_revive".equals(key) && !"vial_miss".equals(key)) continue;
            }
            list.add(key);
        }
        return list.isEmpty() ? List.of(participantCount == 1 ? "solo_idle" : "equip_item") : list;
    }

    private List<String> getVoiceOptions() {
        List<String> list = new ArrayList<>();
        for (var vt : DialoguesConfig.VoiceType.values()) list.add(vt.name());
        for (String ogg : CustomVoiceSoundManager.listLocalOggFiles()) list.add("OGG:" + ogg);
        return list;
    }

    private String currentTrigger() { if (lastPCount != participantCount) { lastPCount = participantCount; evIdx = 0; banterCursor = 0; } List<String> ev = getFilteredEvents(); return ev.get(Math.floorMod(evIdx, ev.size())); }
    private String keyForLine(int idx) { String t = currentTrigger(); return idx == 0 ? t : ("idle_chat".equals(t) ? "banter_step_" + (idx + 1) : REPLIES.getOrDefault(t, t)); }
    private int totalPrimaryCount(String cat) { return PhraseManager.getPool(lang(), cat).size() + PhraseManager.getReactionsForCategory(cat).size(); }
    private int seedForLine(int idx) { int g = currentGlobalBanterIdx(); return isBanter() ? Math.max(0, g) : lineSeeds[Math.min(3, idx)]; }

    @Override protected ResourceLocation getBackdropTexture() { ResourceLocation bg = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "textures/gui/stage_backdrop.png"); return RoseGoldTheme.hasResourceCached(bg) ? bg : null; }
    @Override protected ResourceLocation getCharacterTexture(int slot) { ResourceLocation sp = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "textures/gui/poses/p" + (slot + 1) + ".png"); if (RoseGoldTheme.hasResourceCached(sp)) return sp; ResourceLocation sh = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "textures/gui/poses/default.png"); return RoseGoldTheme.hasResourceCached(sh) ? sh : null; }
    @Override protected String getEventLabel() {
        String k = currentTrigger(), tk = "dialogues.config.trigger." + k, base = I18n.exists(tk) ? I18n.get(tk) : k;
        if (!isBanter()) return base;
        int g = currentGlobalBanterIdx();
        return g < 0 ? (I18n.get("dialogues.gui.simulator.banter_empty", base, participantCount)) : PhraseManager.getBanterTopicName(lang(), base, g);
    }
    @Override protected String getVoiceLabel(int slot) { List<String> v = getVoiceOptions(); String s = v.get(Math.floorMod(vIdx[slot], v.size())); return s.startsWith("OGG:") ? s.substring(4) : s; }

    @Override protected boolean canCreateTopic() { return true; }
    @Override protected String getTopicButtonLabel() { return I18n.get(isBanter() ? "dialogues.gui.simulator.add_banter" : "dialogues.gui.simulator.add_line"); }
    @Override protected boolean canDeleteTopic() {
        if (isBanter()) { int g = currentGlobalBanterIdx(); return g >= 0 && PhraseManager.isCustomBanterTopic(lang(), g); }
        int idx = Math.max(0, activeLineIndex);
        String key = keyForLine(idx);
        if (idx == 0 && supportsCustomId()) {
            int baseSz = PhraseManager.getPool(lang(), key).size(), tot = totalPrimaryCount(key);
            if (tot > baseSz && Math.floorMod(lineSeeds[0], tot) >= baseSz) return true;
        }
        return PhraseManager.isAddedPhrase(lang(), key, seedForLine(idx));
    }
    @Override protected void onCreateTopic() {
        if (minecraft == null) return;
        if (isBanter()) minecraft.setScreen(new NewBanterScreen(this, participantCount, () -> { this.banterCursor = Math.max(0, matchingBanters().size() - 1); this.activeLineIndex = -1; }));
        else { int idx = Math.max(0, activeLineIndex); String cat = keyForLine(idx); boolean allowId = (idx == 0 && supportsCustomId()); minecraft.setScreen(new AddLineScreen(this, cat, allowId, isId -> { if (isId) lineSeeds[0] = totalPrimaryCount(cat) - 1; else lineSeeds[Math.min(3, idx)] = PhraseManager.getPool(lang(), cat).size() - 1; activeLineIndex = idx; })); }
    }
    @Override protected void onDeleteTopic() {
        if (isBanter()) { int g = currentGlobalBanterIdx(); if (g >= 0) { PhraseManager.deleteCustomBanter(lang(), g); banterCursor = Math.max(0, banterCursor - 1); activeLineIndex = -1; } return; }
        int idx = Math.max(0, activeLineIndex); String key = keyForLine(idx);
        if (idx == 0 && supportsCustomId()) {
            int baseSz = PhraseManager.getPool(lang(), key).size(), tot = totalPrimaryCount(key), s = Math.floorMod(lineSeeds[0], Math.max(1, tot));
            if (s >= baseSz) { PhraseManager.removeCustomReactionInCategory(key, s - baseSz); lineSeeds[0] = Math.max(0, lineSeeds[0] - 1); return; }
        }
        if (PhraseManager.isAddedPhrase(lang(), key, seedForLine(idx))) { PhraseManager.resetCustomPhrase(lang(), key, seedForLine(idx)); lineSeeds[Math.min(3, idx)] = Math.max(0, lineSeeds[Math.min(3, idx)] - 1); }
    }
    @Override protected void onCycleEvent(int dir) {
        super.onCycleEvent(dir); List<String> ev = getFilteredEvents(); String cur = currentTrigger(); int tot = matchingBanters().size();
        if ("idle_chat".equals(cur) && ev.size() == 1) { if (tot > 0) banterCursor = Math.floorMod(banterCursor + dir, tot); return; }
        if ("idle_chat".equals(cur) && tot > 0) { int nextT = banterCursor + dir; if (nextT >= 0 && nextT < tot) { banterCursor = nextT; return; } }
        evIdx = Math.floorMod(evIdx + dir, ev.size()); String nextEv = getFilteredEvents().get(evIdx); int nextTot = matchingBanters().size();
        banterCursor = ("idle_chat".equals(nextEv) && dir < 0 && nextTot > 0) ? (nextTot - 1) : 0; Arrays.fill(lineSeeds, 0);
    }

    @Override protected boolean canCycleDialogueLine(int idx) {
        if (isBanter()) return false;
        String key = keyForLine(idx);
        return (idx == 0 && supportsCustomId() ? totalPrimaryCount(key) : PhraseManager.getPool(lang(), key).size()) > 1;
    }

    @Override protected void onCycleDialogueLine(int idx, int dir) { if (!isBanter()) lineSeeds[Math.min(3, idx)] += dir; }

    @Override protected boolean canResetDialogueLine(int idx) {
        String key = keyForLine(idx);
        if (idx == 0 && supportsCustomId()) {
            int baseSz = PhraseManager.getPool(lang(), key).size(), tot = totalPrimaryCount(key);
            if (tot > baseSz && Math.floorMod(lineSeeds[0], tot) >= baseSz) return false;
        }
        return PhraseManager.isLineModified(lang(), key, seedForLine(idx));
    }

    @Override protected void onEditDialogueLine(int idx, String text) {
        String key = keyForLine(idx);
        if (idx == 0 && supportsCustomId()) {
            int baseSz = PhraseManager.getPool(lang(), key).size(), tot = totalPrimaryCount(key), s = Math.floorMod(lineSeeds[0], tot);
            if (s >= baseSz) { PhraseManager.updateCustomReactionText(key, s - baseSz, text); return; }
        }
        PhraseManager.setCustomPhrase(lang(), key, seedForLine(idx), text);
    }

    @Override protected void onResetDialogueLine(int idx) { PhraseManager.resetCustomPhrase(lang(), keyForLine(idx), seedForLine(idx)); }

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
        String l = lang();
        int subRgb = 0xFF000000 | (DialoguesConfig.CLIENT.getSubtitleRgb() & 0xFFFFFF);
        List<DialogueLine> list = new ArrayList<>();
        if (isBanter() && currentGlobalBanterIdx() < 0) return list;
        int turns = isBanter() ? PhraseManager.getBanterTurnCount(l, currentGlobalBanterIdx()) : (REPLIES.containsKey(currentTrigger()) ? Math.min(2, participantCount) : 1);
        for (int i = 0; i < turns; i++) {
            String key = keyForLine(i), text, badge = null;
            if (i == 0 && supportsCustomId()) {
                int baseSz = PhraseManager.getPool(l, key).size(), tot = totalPrimaryCount(key), s = Math.floorMod(lineSeeds[0], Math.max(1, tot));
                if (s >= baseSz) { var cr = PhraseManager.getReactionsForCategory(key).get(s - baseSz); badge = "[" + cr.targetId() + "]"; text = cr.text(); }
                else text = PhraseManager.pickPhrase(l, key, "default", null, s);
            } else text = PhraseManager.pickPhrase(l, key, "default", null, seedForLine(i));
            list.add(new DialogueLine(i % Math.max(1, participantCount), (text == null || text.isBlank()) ? "[" + key + "]" : text, subRgb, badge));
        }
        return list;
    }

    private static final class NewBanterScreen extends Screen {
        private final Screen parent; private final int turns; private final Runnable onCreated; private final AnimationEngine anim = new AnimationEngine();
        private EditBox nameBox; private final EditBox[] lineBoxes = new EditBox[4];
        private final String[] kept = {"", "", "", ""}; private String keptName = ""; private int count = 2;
        NewBanterScreen(Screen p, int turns, Runnable cb) { super(Component.translatable("dialogues.gui.banter.title", Math.max(2, Math.min(4, turns)))); this.parent = p; this.turns = Math.max(2, Math.min(4, turns)); this.onCreated = cb; }
        @Override protected void init() {
            int w = Math.min(360, width - 36), x = (width - w) / 2, y = 42;
            nameBox = new EditBox(font, x + 6, y + 5, w - 12, 12, Component.literal("Name")); nameBox.setBordered(false); nameBox.setTextColor(RoseGoldTheme.TEXT_PRIMARY); nameBox.setMaxLength(40); nameBox.setValue(keptName); nameBox.setResponder(s -> keptName = s); nameBox.setHint(Component.translatable("dialogues.gui.banter.name_hint")); addRenderableWidget(nameBox); setInitialFocus(nameBox);
            for (int i = 0; i < count; i++) { int idx = i; int ly = y + 28 + i * 24; EditBox eb = new EditBox(font, x + 6, ly + 5, w - 12, 12, Component.literal("L" + (i + 1))); eb.setBordered(false); eb.setTextColor(RoseGoldTheme.TEXT_PRIMARY); eb.setMaxLength(128); eb.setHint(Component.translatable("dialogues.gui.banter.line_hint", (i % turns) + 1)); eb.setValue(kept[idx]); eb.setResponder(s -> kept[idx] = s); lineBoxes[i] = eb; addRenderableWidget(eb); }
            int footY = y + 28 + count * 24 + 6;
            if (count < 4) addRenderableWidget(new RoseButton(anim, "more", x + 100, footY, 80, 20, Component.translatable("dialogues.gui.add"), false, b -> { count++; rebuildWidgets(); }));
            if (count > 2) addRenderableWidget(new RoseButton(anim, "less", x + 184, footY, 80, 20, Component.translatable("dialogues.gui.banter.remove"), false, b -> { count--; kept[count] = ""; rebuildWidgets(); }));
            addRenderableWidget(new RoseButton(anim, "create", x, footY, 96, 20, Component.translatable("dialogues.gui.create"), true, b -> {
                String nm = nameBox.getValue().trim(); List<String> ls = new ArrayList<>();
                for (int i = 0; i < count; i++) { String v = lineBoxes[i].getValue().trim(); if (!v.isEmpty()) ls.add(v); }
                if (!nm.isEmpty() && ls.size() >= 2) { PhraseManager.addCustomBanter(nm, ls, turns); onCreated.run(); onClose(); }
            }));
            addRenderableWidget(new RoseButton(anim, "cancel", x + w - 80, footY, 80, 20, Component.translatable("rosegold.config.back"), false, b -> onClose()));
        }
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}
        @Override public void render(GuiGraphics g, int mx, int my, float pt) {
            anim.beginFrame(); RoseGoldTheme.drawBackdrop(g, width, height, 0f, 0f);
            int w = Math.min(360, width - 36), x = (width - w) / 2, y = 42;
            g.drawString(font, title, x, 22, RoseGoldTheme.ACCENT_GOLD);
            RoseGoldTheme.drawCard(g, x, y, w, 18, nameBox != null && nameBox.isFocused() ? 1f : 0f, nameBox != null && nameBox.isFocused());
            for (int i = 0; i < count; i++) RoseGoldTheme.drawCard(g, x, y + 28 + i * 24, w, 18, lineBoxes[i] != null && lineBoxes[i].isFocused() ? 1f : 0f, lineBoxes[i] != null && lineBoxes[i].isFocused());
            super.render(g, mx, my, pt);
        }
        @Override public void removed() { anim.clear(); super.removed(); }
        @Override public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }
    }
    private static final class AddLineScreen extends Screen {
        private final Screen parent; private final String cat; private final boolean allowId; private final java.util.function.Consumer<Boolean> onAdded; private final AnimationEngine anim = new AnimationEngine();
        private EditBox textBox, idBox; private String errorMsg = ""; private boolean firstOnly = false; private RoseButton firstToggle;
        AddLineScreen(Screen p, String cat, boolean allowId, java.util.function.Consumer<Boolean> cb) { super(Component.translatable("dialogues.gui.add_line.title")); this.parent = p; this.cat = cat; this.allowId = allowId; this.onAdded = cb; }

        private String exampleForCat() {
            return switch (cat) {
                case "rare_ore" -> "minecraft:diamond_ore";
                case "boss_kill", "thought_boss" -> "minecraft:ender_dragon";
                case "attack", "hurt", "thought_hostile" -> "minecraft:creeper";
                case "attack_passive", "thought_passive" -> "minecraft:cow";
                case "equip_item", "thought_armor" -> "minecraft:diamond_chestplate";
                case "thought_weapon" -> "minecraft:diamond_sword";
                case "thought_food" -> "minecraft:golden_apple";
                case "thought_tool" -> "minecraft:diamond_pickaxe";
                case "craft_item", "anvil_use", "thought_item" -> "minecraft:totem_of_undying";
                case "structure_enter" -> "minecraft:village_plains";
                case "biome_enter" -> "minecraft:cherry_grove";
                default -> "minecraft:stone";
            };
        }

        private String validateTargetId(ResourceLocation rl) {
            if ("structure_enter".equals(cat)) {
                var server = Minecraft.getInstance().getSingleplayerServer();
                if (server == null || server.registryAccess().registry(Registries.STRUCTURE).map(r -> r.containsKey(rl)).orElse(false)) return null;
                return I18n.get("dialogues.gui.error.unknown_structure");
            }
            if ("biome_enter".equals(cat)) {
                var lvl = Minecraft.getInstance().level;
                if (lvl != null && lvl.registryAccess().registry(Registries.BIOME).map(r -> r.containsKey(rl)).orElse(false)) return null;
                return I18n.get("dialogues.gui.error.unknown_biome");
            }
            if ("rare_ore".equals(cat)) return (BuiltInRegistries.BLOCK.containsKey(rl) && BuiltInRegistries.BLOCK.get(rl) != Blocks.AIR) ? null : I18n.get("dialogues.gui.error.unknown_block");
            if (cat.equals("boss_kill") || cat.equals("attack") || cat.equals("hurt") || cat.equals("attack_passive") || cat.startsWith("thought_hostile") || cat.startsWith("thought_passive") || cat.startsWith("thought_boss")) {
                if (!BuiltInRegistries.ENTITY_TYPE.containsKey(rl)) return I18n.get("dialogues.gui.error.unknown_entity");
                EntityType<?> et = BuiltInRegistries.ENTITY_TYPE.get(rl);
                return (et == EntityType.PLAYER || et.getCategory() == MobCategory.MISC) ? I18n.get("dialogues.gui.error.living_entity") : null;
            }
            if (!BuiltInRegistries.ITEM.containsKey(rl) || BuiltInRegistries.ITEM.get(rl) == Items.AIR) return I18n.get("dialogues.gui.error.unknown_item");
            Item it = BuiltInRegistries.ITEM.get(rl);
            return switch (cat) {
                case "equip_item" -> (it instanceof Equipable || it instanceof ArmorItem || it instanceof ShieldItem || it instanceof ElytraItem) ? null : I18n.get("dialogues.gui.error.equip_item");
                case "thought_armor" -> (it instanceof ArmorItem) ? null : I18n.get("dialogues.gui.error.armor_item");
                case "thought_weapon" -> (it instanceof SwordItem || it instanceof BowItem || it instanceof CrossbowItem || it instanceof TridentItem || it instanceof AxeItem) ? null : I18n.get("dialogues.gui.error.weapon_item");
                case "thought_food" -> (it.components().has(net.minecraft.core.component.DataComponents.FOOD)) ? null : I18n.get("dialogues.gui.error.food_item");
                case "thought_tool" -> (it instanceof DiggerItem || it instanceof ShearsItem || it instanceof FlintAndSteelItem || it instanceof FishingRodItem) ? null : I18n.get("dialogues.gui.error.tool_item");
                default -> null;
            };
        }

        @Override protected void init() {
            int w = Math.min(360, width - 36), x = (width - w) / 2, y = 46;
            textBox = new EditBox(font, x + 6, y + 5, w - 12, 12, Component.literal("Phrase")); textBox.setBordered(false); textBox.setTextColor(RoseGoldTheme.TEXT_PRIMARY); textBox.setMaxLength(128); textBox.setHint(Component.translatable("dialogues.gui.add_line.text_hint")); addRenderableWidget(textBox); setInitialFocus(textBox);
            if (allowId) {
                idBox = new EditBox(font, x + 6, y + 33, w - 12, 12, Component.literal("ID")); idBox.setBordered(false); idBox.setTextColor(RoseGoldTheme.TEXT_PRIMARY); idBox.setMaxLength(80); idBox.setHint(Component.translatable("dialogues.gui.add_line.id_hint", exampleForCat())); addRenderableWidget(idBox);
            }
            if (allowId) addRenderableWidget(firstToggle = new RoseButton(anim, "first", x, y + 58, w, 20, Component.translatable("dialogues.gui.add_line.first_off"), false, b -> { firstOnly = !firstOnly; firstToggle.setMessage(Component.translatable(firstOnly ? "dialogues.gui.add_line.first_on" : "dialogues.gui.add_line.first_off")); }));
            int btnY = allowId ? (y + 88) : (y + 34);
            addRenderableWidget(new RoseButton(anim, "add", x, btnY, 96, 20, Component.translatable("dialogues.gui.add"), true, b -> {
                String txt = textBox.getValue().trim();
                if (txt.isEmpty()) { errorMsg = I18n.get("dialogues.gui.error.empty_line"); return; }
                String id = (allowId && idBox != null) ? idBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
                if (firstOnly && id.isEmpty()) { errorMsg = I18n.get("dialogues.gui.error.first_needs_id"); return; }
                if (id.isEmpty()) {
                    String lang = ClientDialogueHandler.getGameLang(Minecraft.getInstance());
                    PhraseManager.addCustomPhrase(lang, cat, txt);
                    onAdded.accept(false); onClose(); return;
                }
                ResourceLocation rl = id.contains(":") ? ResourceLocation.tryParse(id) : null;
                if (rl == null) { errorMsg = I18n.get("dialogues.gui.error.invalid_id"); return; }
                String err = firstOnly && !"structure_enter".equals(cat) ? null : validateTargetId(rl);
                if (err != null) { errorMsg = err; return; }
                PhraseManager.addCustomReaction(cat, id, txt, firstOnly);
                onAdded.accept(true); onClose();
            }));
            addRenderableWidget(new RoseButton(anim, "cancel", x + w - 80, btnY, 80, 20, Component.translatable("rosegold.config.back"), false, b -> onClose()));
        }
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}
        @Override public void render(GuiGraphics g, int mx, int my, float pt) {
            anim.beginFrame(); RoseGoldTheme.drawBackdrop(g, width, height, 0f, 0f);
            int w = Math.min(360, width - 36), x = (width - w) / 2, y = 46;
            g.drawString(font, title, x, 24, RoseGoldTheme.ACCENT_GOLD);
            RoseGoldTheme.drawCard(g, x, y, w, 18, textBox != null && textBox.isFocused() ? 1f : 0f, textBox != null && textBox.isFocused());
            if (allowId) RoseGoldTheme.drawCard(g, x, y + 28, w, 18, idBox != null && idBox.isFocused() ? 1f : 0f, idBox != null && idBox.isFocused());
            if (!errorMsg.isEmpty()) g.drawString(font, errorMsg, x, y + (allowId ? 51 : 22), 0xFFFF6B6B);
            super.render(g, mx, my, pt);
        }
        @Override public void removed() { anim.clear(); super.removed(); }
        @Override public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }
    }
}
