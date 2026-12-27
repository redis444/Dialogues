package com.dialogues.config;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.loading.FMLPaths;
import java.io.*;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public class PhraseManager {
    public record CustomBanter(String name, List<String> lines) {}
    public record CustomReaction(String category, String targetId, String text) {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int MAX_LEN = 128, MAX_CAT = 64;
    static volatile Map<String, Map<String, List<String>>> defaultPhrases = Map.of();
    private static volatile Map<String, Map<String, List<String>>> customOverrides = Map.of(), draftOverrides = null, activePhrases = Map.of();
    private static volatile List<CustomBanter> savedBanters = List.of(), draftBanters = null;
    private static volatile List<CustomReaction> savedReactions = List.of(), draftReactions = null;

    private static Path dir() { return FMLPaths.CONFIGDIR.get().resolve("dialogues"); }
    private static Path customFile() { return dir().resolve("custom_phrases.json"); }
    private static Path bantersFile() { return dir().resolve("custom_banters.json"); }
    private static Path reactionsFile() { return dir().resolve("custom_reactions.json"); }
    private static String clean(String s, int max) { if (s == null) return ""; String t = s.trim(); return t.length() > max ? t.substring(0, max) : t; }

    private static Map<String, Map<String, List<String>>> parseMap(Map<String, Map<String, List<String>>> raw) {
        if (raw == null || raw.isEmpty()) return Map.of();
        Map<String, Map<String, List<String>>> res = new HashMap<>();
        for (var le : raw.entrySet()) {
            if (le.getValue() == null) continue;
            Map<String, List<String>> cm = new HashMap<>();
            for (var ce : le.getValue().entrySet()) {
                if (ce.getValue() == null) continue;
                List<String> out = new ArrayList<>();
                boolean keepEmpty = ce.getKey().startsWith("banter_step_"); for (String s : ce.getValue()) { String c = clean(s, MAX_LEN); if ((keepEmpty || !c.isEmpty()) && out.size() < MAX_CAT) out.add(c); }
                if (!out.isEmpty()) cm.put(ce.getKey(), Collections.unmodifiableList(out));
            }
            if (!cm.isEmpty()) res.put(le.getKey(), Collections.unmodifiableMap(cm));
        }
        return Collections.unmodifiableMap(res);
    }

    private static <T> T readJson(Path p, Type type, T def) {
        if (!Files.isRegularFile(p)) return def;
        try { T v = GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), type); return v != null ? v : def; } catch (Exception e) { return def; }
    }

    public static synchronized void loadDefaults() {
        try (InputStream is = PhraseManager.class.getResourceAsStream("/assets/dialogues/dialogues.json")) {
            if (is != null) defaultPhrases = parseMap(GSON.fromJson(new InputStreamReader(is, StandardCharsets.UTF_8), new TypeToken<Map<String, Map<String, List<String>>>>() {}.getType()));
        } catch (Exception ignored) {}
        loadCustomOverrides();
    }

    public static synchronized void loadCustomOverrides() {
        customOverrides = parseMap(readJson(customFile(), new TypeToken<Map<String, Map<String, List<String>>>>() {}.getType(), Map.of()));
        savedBanters = sanitizeBanters(readJson(bantersFile(), new TypeToken<List<CustomBanter>>() {}.getType(), List.of()));
        savedReactions = sanitizeReactions(readJson(reactionsFile(), new TypeToken<List<CustomReaction>>() {}.getType(), List.of()));
        draftOverrides = null; draftBanters = null; draftReactions = null;
        rebuildActive();
    }

    private static List<CustomBanter> sanitizeBanters(List<CustomBanter> raw) {
        if (raw == null || raw.isEmpty()) return List.of();
        List<CustomBanter> out = new ArrayList<>();
        for (CustomBanter b : raw) {
            if (b == null || clean(b.name(), 40).isEmpty() || b.lines() == null || b.lines().size() < 2) continue;
            List<String> ls = new ArrayList<>(4);
            for (int i = 0; i < Math.min(4, b.lines().size()); i++) { String c = clean(b.lines().get(i), MAX_LEN); if (!c.isEmpty()) ls.add(c); }
            if (ls.size() < 2) continue;
            out.add(new CustomBanter(clean(b.name(), 40), Collections.unmodifiableList(ls)));
            if (out.size() >= 32) break;
        }
        return Collections.unmodifiableList(out);
    }
    private static List<CustomReaction> sanitizeReactions(List<CustomReaction> raw) {
        if (raw == null || raw.isEmpty()) return List.of();
        List<CustomReaction> out = new ArrayList<>();
        for (CustomReaction r : raw) {
            if (r == null) continue;
            String cat = clean(r.category(), 40), tid = clean(r.targetId(), 80).toLowerCase(Locale.ROOT), txt = clean(r.text(), MAX_LEN);
            if (!cat.isEmpty() && tid.contains(":") && ResourceLocation.tryParse(tid) != null && !txt.isEmpty()) out.add(new CustomReaction(cat, tid, txt));
            if (out.size() >= 256) break;
        }
        return Collections.unmodifiableList(out);
    }

    private static void rebuildActive() {
        var src = draftOverrides != null ? draftOverrides : customOverrides;
        var banters = activeBanters();
        Map<String, Map<String, List<String>>> next = new HashMap<>();
        String[] bKeys = {"idle_chat", "banter_step_2", "banter_step_3", "banter_step_4"};
        for (String l : Set.of("en", "ru")) {
            Map<String, List<String>> m = new HashMap<>(defaultPhrases.getOrDefault(l, Map.of()));
            m.putAll(src.getOrDefault(l, Map.of()));
            if (!banters.isEmpty()) {
                for (int s = 0; s < 4; s++) {
                    List<String> merged = new ArrayList<>(m.getOrDefault(bKeys[s], List.of()));
                    for (CustomBanter cb : banters) merged.add(s < cb.lines().size() ? cb.lines().get(s) : "");
                    m.put(bKeys[s], Collections.unmodifiableList(merged));
                }
            }
            next.put(l, Collections.unmodifiableMap(m));
        }
        activePhrases = Collections.unmodifiableMap(next);
    }

    public static List<CustomBanter> activeBanters() { return draftBanters != null ? draftBanters : savedBanters; }
    public static List<CustomReaction> activeReactions() { return draftReactions != null ? draftReactions : savedReactions; }
    public static int builtinBantersCount(String lang) { return defaultPhrases.getOrDefault(lang, defaultPhrases.getOrDefault("en", Map.of())).getOrDefault("idle_chat", List.of()).size(); }
    public static int totalBanterTopics(String lang) { return Math.max(1, builtinBantersCount(lang) + activeBanters().size()); }
    public static boolean isCustomBanterTopic(String lang, int idx) { return Math.floorMod(idx, totalBanterTopics(lang)) >= builtinBantersCount(lang); }
    public static String getBanterTopicName(String lang, String base, int idx) { int b = builtinBantersCount(lang), t = Math.floorMod(idx, totalBanterTopics(lang)); if (t >= b) return activeBanters().get(t - b).name(); int turns = builtinTurns(lang, t), localNum = 1; for (int i = 0; i < t; i++) if (builtinTurns(lang, i) == turns) localNum++; return base + " #" + localNum; }

    public static synchronized int addCustomBanter(String name, List<String> lines) {
        List<CustomBanter> next = new ArrayList<>(activeBanters());
        List<String> ls = new ArrayList<>(4);
        for (int i = 0; i < Math.min(4, lines.size()); i++) { String c = clean(lines.get(i), MAX_LEN); if (!c.isEmpty()) ls.add(c); }
        next.add(new CustomBanter(clean(name, 40), Collections.unmodifiableList(ls)));
        draftBanters = sanitizeBanters(next); rebuildActive();
        return builtinBantersCount("en") + draftBanters.size() - 1;
    }

    public static synchronized void deleteCustomBanter(String lang, int idx) {
        int b = builtinBantersCount(lang), t = Math.floorMod(idx, totalBanterTopics(lang));
        if (t < b) return;
        List<CustomBanter> next = new ArrayList<>(activeBanters()); next.remove(t - b);
        draftBanters = sanitizeBanters(next); rebuildActive();
    }

    public static synchronized void addCustomReaction(String cat, String id, String text) {
        List<CustomReaction> next = new ArrayList<>(activeReactions());
        next.add(new CustomReaction(clean(cat, 40), clean(id, 80).toLowerCase(Locale.ROOT), clean(text, MAX_LEN)));
        draftReactions = sanitizeReactions(next);
    }

    public static synchronized void removeCustomReaction(int idx) {
        List<CustomReaction> next = new ArrayList<>(activeReactions());
        if (idx >= 0 && idx < next.size()) { next.remove(idx); draftReactions = sanitizeReactions(next); }
    }

    private static int builtinTurns(String lang, int i) {
        var lm = defaultPhrases.getOrDefault(lang, defaultPhrases.getOrDefault("en", Map.of()));
        String[] k = {"idle_chat", "banter_step_2", "banter_step_3", "banter_step_4"};
        int c = 0;
        for (String s : k) { var l = lm.getOrDefault(s, List.of()); if (i < l.size() && !l.get(i).isBlank()) c++; else break; }
        return Math.max(2, c);
    }
    public static List<Integer> getBanterIndicesForTurns(String lang, int turns) {
        List<Integer> res = new ArrayList<>();
        int b = builtinBantersCount(lang), tot = totalBanterTopics(lang);
        for (int i = 0; i < tot; i++) {
            int tc = (i < b) ? builtinTurns(lang, i) : activeBanters().get(i - b).lines().size();
            if (tc == turns) res.add(i);
        }
        return res;
    }
    public static int getBanterTurnCount(String lang, int idx) {
        int b = builtinBantersCount(lang), t = Math.floorMod(idx, totalBanterTopics(lang));
        return t < b ? builtinTurns(lang, t) : activeBanters().get(t - b).lines().size();
    }
    public static List<CustomReaction> getReactionsForCategory(String cat) {
        List<CustomReaction> out = new ArrayList<>();
        for (CustomReaction r : activeReactions()) if (r.category().equals(cat)) out.add(r);
        return out;
    }
    public static synchronized void updateCustomReactionText(String cat, int catIdx, String text) {
        String c = clean(text, MAX_LEN); if (c.isEmpty()) return;
        List<CustomReaction> all = new ArrayList<>(activeReactions());
        int seen = 0;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).category().equals(cat)) {
                if (seen == catIdx) { all.set(i, new CustomReaction(cat, all.get(i).targetId(), c)); draftReactions = sanitizeReactions(all); return; }
                seen++;
            }
        }
    }
    public static synchronized void removeCustomReactionInCategory(String cat, int catIdx) {
        List<CustomReaction> all = new ArrayList<>(activeReactions());
        int seen = 0;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).category().equals(cat)) {
                if (seen == catIdx) { all.remove(i); draftReactions = sanitizeReactions(all); return; }
                seen++;
            }
        }
    }
    public static boolean hasCustomTarget(String cat, ResourceLocation id) {
        if (id == null) return false;
        String s = id.toString().toLowerCase(Locale.ROOT);
        for (CustomReaction r : activeReactions()) if (r.category().equals(cat) && r.targetId().equals(s)) return true;
        return false;
    }

    public static List<String> getPool(String lang, String cat) { var lm = activePhrases.getOrDefault(lang, activePhrases.get("en")); return lm == null ? List.of() : lm.getOrDefault(cat, List.of()); }
    public static synchronized boolean hasDirtyDraft() { return (draftOverrides != null && !draftOverrides.equals(customOverrides)) || (draftBanters != null && !draftBanters.equals(savedBanters)) || (draftReactions != null && !draftReactions.equals(savedReactions)); }

    public static synchronized void addCustomPhrase(String lang, String cat, String text) {
        String c = clean(text, MAX_LEN); if (c.isEmpty()) return;
        List<String> def = defaultPhrases.getOrDefault(lang, Map.of()).getOrDefault(cat, List.of());
        List<String> list = new ArrayList<>((draftOverrides != null ? draftOverrides : customOverrides).getOrDefault(lang, Map.of()).getOrDefault(cat, def));
        if (list.size() < MAX_CAT) { list.add(c); saveCat(lang, cat, list); }
    }
    public static boolean isAddedPhrase(String lang, String cat, int idx) {
        int defSz = defaultPhrases.getOrDefault(lang, Map.of()).getOrDefault(cat, List.of()).size();
        int curSz = getPool(lang, cat).size();
        return curSz > defSz && Math.floorMod(idx, curSz) >= defSz;
    }
    public static boolean isLineModified(String lang, String cat, int idx) {
        List<String> def = defaultPhrases.getOrDefault(lang, Map.of()).getOrDefault(cat, List.of());
        List<String> cur = getPool(lang, cat);
        if (cur.isEmpty()) return false;
        int i = Math.floorMod(idx, cur.size());
        return i >= def.size() || !Objects.equals(cur.get(i), def.get(i));
    }
    public static synchronized void setCustomPhrase(String lang, String cat, int idx, String text) {
        String c = clean(text, MAX_LEN); if (c.isEmpty()) return;
        int b = builtinBantersCount(lang), step = switch (cat) { case "idle_chat" -> 0; case "banter_step_2" -> 1; case "banter_step_3" -> 2; case "banter_step_4" -> 3; default -> -1; };
        if (step >= 0 && Math.floorMod(idx, totalBanterTopics(lang)) >= b) {
            int ci = Math.floorMod(idx, totalBanterTopics(lang)) - b;
            List<CustomBanter> next = new ArrayList<>(activeBanters()); CustomBanter old = next.get(ci);
            List<String> ls = new ArrayList<>(old.lines()); if (step < ls.size()) ls.set(step, c);
            next.set(ci, new CustomBanter(old.name(), Collections.unmodifiableList(ls)));
            draftBanters = sanitizeBanters(next); rebuildActive(); return;
        }
        List<String> def = defaultPhrases.getOrDefault(lang, Map.of()).getOrDefault(cat, List.of());
        List<String> list = new ArrayList<>((draftOverrides != null ? draftOverrides : customOverrides).getOrDefault(lang, Map.of()).getOrDefault(cat, def));
        if (list.isEmpty()) list.add(c); else list.set(Math.floorMod(idx, list.size()), c);
        saveCat(lang, cat, list);
    }

    public static synchronized void resetCustomPhrase(String lang, String cat, int idx) {
        List<String> def = defaultPhrases.getOrDefault(lang, Map.of()).getOrDefault(cat, List.of());
        List<String> list = new ArrayList<>((draftOverrides != null ? draftOverrides : customOverrides).getOrDefault(lang, Map.of()).getOrDefault(cat, def));
        if (list.isEmpty()) return;
        int i = Math.floorMod(idx, list.size()); if (i < def.size()) list.set(i, def.get(i)); else list.remove(i);
        saveCat(lang, cat, list.equals(def) ? List.of() : list);
    }

    private static void saveCat(String lang, String cat, List<String> list) {
        var base = draftOverrides != null ? draftOverrides : customOverrides;
        Map<String, Map<String, List<String>>> mut = new HashMap<>();
        for (var e : base.entrySet()) mut.put(e.getKey(), new HashMap<>(e.getValue()));
        if (list.isEmpty()) { var lm = mut.get(lang); if (lm != null) { lm.remove(cat); if (lm.isEmpty()) mut.remove(lang); } }
        else mut.computeIfAbsent(lang, k -> new HashMap<>()).put(cat, list);
        draftOverrides = parseMap(mut); rebuildActive();
    }

    public static synchronized void commitDraft() {
        if (draftOverrides != null) { customOverrides = draftOverrides; draftOverrides = null; writeJson(customFile(), customOverrides, customOverrides.isEmpty()); }
        if (draftBanters != null) { savedBanters = draftBanters; draftBanters = null; writeJson(bantersFile(), savedBanters, savedBanters.isEmpty()); }
        if (draftReactions != null) { savedReactions = draftReactions; draftReactions = null; writeJson(reactionsFile(), savedReactions, savedReactions.isEmpty()); }
        rebuildActive();
    }

    private static void writeJson(Path p, Object obj, boolean del) { try { if (del) Files.deleteIfExists(p); else { Files.createDirectories(p.getParent()); Files.writeString(p, GSON.toJson(obj), StandardCharsets.UTF_8); } } catch (Exception ignored) {} }
    public static synchronized void discardDraft() { if (draftOverrides != null || draftBanters != null || draftReactions != null) { draftOverrides = null; draftBanters = null; draftReactions = null; rebuildActive(); } }

    public static String pickPhrase(String lang, String cat, String pers, ResourceLocation targetId, int seed) {
        if (targetId != null) {
            String tid = targetId.toString().toLowerCase(Locale.ROOT);
            List<String> matched = new ArrayList<>();
            for (CustomReaction r : activeReactions()) if (r.category().equals(cat) && r.targetId().equals(tid)) matched.add(r.text());
            if (!matched.isEmpty()) return matched.get(Math.floorMod(seed, matched.size()));
        }
        List<String> pool = getPool(lang, cat);
        return pool.isEmpty() ? null : pool.get(Math.floorMod(seed, pool.size()));
    }
}
