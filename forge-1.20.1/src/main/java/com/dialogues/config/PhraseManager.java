package com.dialogues.config;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import java.io.*;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public class PhraseManager {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int MAX_LEN = 128, MAX_CAT = 64;
    static volatile Map<String, Map<String, List<String>>> defaultPhrases = Map.of();
    private static volatile Map<String, Map<String, List<String>>> customOverrides = Map.of();
    private static volatile Map<String, Map<String, List<String>>> draftOverrides = null;
    private static volatile Map<String, Map<String, List<String>>> activePhrases = Map.of();

    private static List<String> sanitize(List<? extends String> raw) {
        if (raw == null || raw.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String s : raw) {
            if (s == null) continue;
            String tr = s.trim();
            if (tr.isEmpty()) continue;
            out.add(tr.length() > MAX_LEN ? tr.substring(0, MAX_LEN) : tr);
            if (out.size() >= MAX_CAT) break;
        }
        return Collections.unmodifiableList(out);
    }

    private static Map<String, Map<String, List<String>>> parseMap(Map<String, Map<String, List<String>>> raw) {
        if (raw == null || raw.isEmpty()) return Map.of();
        Map<String, Map<String, List<String>>> res = new HashMap<>();
        for (var le : raw.entrySet()) {
            if (le.getValue() == null) continue;
            Map<String, List<String>> cm = new HashMap<>();
            for (var ce : le.getValue().entrySet()) {
                List<String> cl = sanitize(ce.getValue());
                if (!cl.isEmpty()) cm.put(ce.getKey(), cl);
            }
            if (!cm.isEmpty()) res.put(le.getKey(), Collections.unmodifiableMap(cm));
        }
        return Collections.unmodifiableMap(res);
    }

    private static Path customFile() { return FMLPaths.CONFIGDIR.get().resolve("dialogues").resolve("custom_phrases.json"); }

    public static synchronized void loadDefaults() {
        try (InputStream is = PhraseManager.class.getResourceAsStream("/assets/dialogues/dialogues.json")) {
            if (is != null) {
                Type t = new TypeToken<Map<String, Map<String, List<String>>>>() {}.getType();
                defaultPhrases = parseMap(GSON.fromJson(new InputStreamReader(is, StandardCharsets.UTF_8), t));
            }
        } catch (Exception e) { LOGGER.error("Dialogues!: failed to parse dialogues.json", e); }
        loadCustomOverrides();
    }

    public static synchronized void loadCustomOverrides() {
        Path p = customFile();
        if (Files.isRegularFile(p)) {
            try {
                Type t = new TypeToken<Map<String, Map<String, List<String>>>>() {}.getType();
                customOverrides = parseMap(GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), t));
            } catch (Exception e) { customOverrides = Map.of(); }
        } else customOverrides = Map.of();
        draftOverrides = null;
        rebuildActive();
    }
    private static void rebuildActive() {
        var src = (draftOverrides != null) ? draftOverrides : customOverrides;
        Map<String, Map<String, List<String>>> next = new HashMap<>();
        for (String l : Set.of("en", "ru")) {
            Map<String, List<String>> m = new HashMap<>(defaultPhrases.getOrDefault(l, Map.of()));
            m.putAll(src.getOrDefault(l, Map.of()));
            next.put(l, Collections.unmodifiableMap(m));
        }
        activePhrases = Collections.unmodifiableMap(next);
    }

    public static List<String> getPool(String lang, String cat) {
        var lm = activePhrases.getOrDefault(lang, activePhrases.get("en"));
        return lm == null ? List.of() : lm.getOrDefault(cat, List.of());
    }

    public static synchronized void setCustomPhrase(String lang, String cat, int idx, String text) {
        if (text == null || text.trim().isEmpty()) return;
        String clean = text.trim();
        if (clean.length() > MAX_LEN) clean = clean.substring(0, MAX_LEN);
        List<String> list = new ArrayList<>(getPool(lang, cat));
        if (list.isEmpty()) list.add(clean); else list.set(Math.floorMod(idx, list.size()), clean);
        saveCat(lang, cat, list);
    }

    public static synchronized void resetCustomPhrase(String lang, String cat, int idx) {
        List<String> def = defaultPhrases.getOrDefault(lang, Map.of()).getOrDefault(cat, List.of());
        List<String> list = new ArrayList<>(getPool(lang, cat));
        if (list.isEmpty()) return;
        int i = Math.floorMod(idx, list.size());
        if (i < def.size()) list.set(i, def.get(i)); else list.remove(i);
        saveCat(lang, cat, list.equals(def) ? List.of() : list);
    }

    public static synchronized boolean hasDirtyDraft() { return draftOverrides != null && !draftOverrides.equals(customOverrides); }
    public static synchronized void commitDraft() { if (draftOverrides == null) return; customOverrides = draftOverrides; draftOverrides = null; try { Path p = customFile(); if (customOverrides.isEmpty()) Files.deleteIfExists(p); else { Files.createDirectories(p.getParent()); Files.writeString(p, GSON.toJson(customOverrides), StandardCharsets.UTF_8); } } catch (Exception ignored) {} rebuildActive(); }
    public static synchronized void discardDraft() { if (draftOverrides != null) { draftOverrides = null; rebuildActive(); } }
    private static void saveCat(String lang, String cat, List<String> list) { var base = (draftOverrides != null) ? draftOverrides : customOverrides; Map<String, Map<String, List<String>>> mut = new HashMap<>(); for (var e : base.entrySet()) mut.put(e.getKey(), new HashMap<>(e.getValue())); if (list.isEmpty()) { var lm = mut.get(lang); if (lm != null) { lm.remove(cat); if (lm.isEmpty()) mut.remove(lang); } } else mut.computeIfAbsent(lang, k -> new HashMap<>()).put(cat, list); draftOverrides = parseMap(mut); rebuildActive(); }

    public static String pickPhrase(String lang, String cat, String pers, ResourceLocation targetId, int seed) {
        if (targetId != null) {
            List<String> c = switch (cat) {
                case "rare_ore" -> DialoguesConfig.CLIENT.getCustomOrePhrases(targetId, pers);
                case "biome_enter" -> DialoguesConfig.CLIENT.getCustomBiomePhrases(targetId, pers);
                case "equip_item" -> DialoguesConfig.CLIENT.getCustomEquipPhrases(targetId, pers);
                case "craft_item", "anvil_use" -> DialoguesConfig.CLIENT.getCustomCraftPhrases(targetId, pers);
                case "attack", "victory", "boss_kill" -> DialoguesConfig.CLIENT.getCustomKillPhrases(targetId, pers);
                case "hurt" -> DialoguesConfig.CLIENT.getCustomHurtByPhrases(targetId, pers);
                case "attack_passive" -> DialoguesConfig.CLIENT.getCustomPassiveAttackPhrases(targetId, pers);
                case "thought_hostile", "thought_passive", "thought_boss" -> DialoguesConfig.CLIENT.getCustomThoughtEntityPhrases(targetId, pers);
                case "thought_weapon", "thought_armor", "thought_food", "thought_tool", "thought_item" -> DialoguesConfig.CLIENT.getCustomThoughtItemPhrases(targetId, pers);
                default -> null;
            };
            if (c != null && !c.isEmpty()) return c.get(Math.floorMod(seed, c.size()));
        }
        List<String> pool = getPool(lang, cat);
        return pool.isEmpty() ? null : pool.get(Math.floorMod(seed, pool.size()));
    }
}