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
    public record CustomBanter(String name, List<String> lines, int players) {
        public CustomBanter(String name, List<String> lines) { this(name, lines, 0); }
    }

    private static int playersOf(CustomBanter b) { return Math.max(2, Math.min(4, b.players() > 0 ? b.players() : b.lines().size())); }

    public static int getBanterPlayers(String lang, int idx) {
        int b = builtinBantersCount(lang), t = Math.floorMod(idx, totalBanterTopics(lang));
        return t < b ? builtinTurns(lang, t) : playersOf(activeBanters().get(t - b));
    }
    public record CustomReaction(String category, String targetId, String text, boolean firstOnly) {
        public CustomReaction(String category, String targetId, String text) { this(category, targetId, text, false); }
    }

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

    private static void keepCopy(Path p, String suffix) {
        try { if (Files.isRegularFile(p)) Files.copy(p, p.resolveSibling(p.getFileName() + suffix), StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) {}
    }

    private static <T> T readJson(Path p, Type type, T def) {
        if (!Files.isRegularFile(p)) return def;
        try { T v = GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), type); return v != null ? v : def; } catch (Exception e) { keepCopy(p, ".broken"); return def; }
    }

    public static synchronized void loadDefaults() {
        try (InputStream is = PhraseManager.class.getResourceAsStream("/assets/dialogues/dialogues.json")) {
            if (is != null) defaultPhrases = parseMap(GSON.fromJson(new InputStreamReader(is, StandardCharsets.UTF_8), new TypeToken<Map<String, Map<String, List<String>>>>() {}.getType()));
        } catch (Exception ignored) {}
        loadCustomOverrides();
    }

    public static final class Edits {
        Map<String, String> replace = new LinkedHashMap<>();
        Map<String, Integer> at = new LinkedHashMap<>();
        List<String> add = new ArrayList<>(), remove = new ArrayList<>();
    }

    private static Path editsFile() { return dir().resolve("custom_edits.json"); }
    private static boolean isBanterCat(String cat) { return cat.equals("idle_chat") || cat.startsWith("banter_step_"); }
    private static List<String> anchors(Map<String, List<String>> defs, String cat) { return defs.getOrDefault(cat.startsWith("banter_step_") ? "idle_chat" : cat, List.of()); }

    private static Map<String, Map<String, Edits>> toEdits(Map<String, Map<String, List<String>>> full) {
        Map<String, Map<String, Edits>> res = new LinkedHashMap<>();
        for (var le : full.entrySet()) {
            var defs = defaultPhrases.getOrDefault(le.getKey(), Map.of());
            for (var ce : le.getValue().entrySet()) {
                String cat = ce.getKey();
                List<String> user = ce.getValue(), def = defs.getOrDefault(cat, List.of()), anchor = anchors(defs, cat);
                Edits e = new Edits();
                for (int i = 0; i < user.size(); i++) {
                    if (i >= def.size()) { if (!isBanterCat(cat)) e.add.add(user.get(i)); }
                    else if (!user.get(i).equals(def.get(i)) && i < anchor.size()) { e.replace.put(anchor.get(i), user.get(i)); e.at.put(anchor.get(i), i); }
                }
                if (!isBanterCat(cat)) for (int i = user.size(); i < def.size(); i++) e.remove.add(def.get(i));
                if (!e.replace.isEmpty() || !e.add.isEmpty() || !e.remove.isEmpty() || (le.getKey().equals("es") && full.getOrDefault("en", Map.of()).containsKey(cat))) res.computeIfAbsent(le.getKey(), k -> new LinkedHashMap<>()).put(cat, e);
            }
        }
        return res;
    }

    private static Map<String, Map<String, List<String>>> fromEdits(Map<String, Map<String, Edits>> edits) {
        Map<String, Map<String, List<String>>> res = new HashMap<>();
        for (var le : edits.entrySet()) {
            if (le.getValue() == null) continue;
            var defs = defaultPhrases.getOrDefault(le.getKey(), Map.of());
            for (var ce : le.getValue().entrySet()) {
                String cat = ce.getKey();
                Edits e = ce.getValue();
                if (e == null) continue;
                List<String> out = new ArrayList<>(defs.getOrDefault(cat, List.of())), anchor = anchors(defs, cat);
                if (e.replace != null) for (var r : e.replace.entrySet()) {
                    int i = anchor.indexOf(r.getKey());
                    if (i < 0 && isBanterCat(cat) && e.at != null) i = e.at.getOrDefault(r.getKey(), -1);
                    if (i >= 0 && i < out.size()) out.set(i, r.getValue());
                    else if (!isBanterCat(cat)) out.add(r.getValue());
                }
                if (e.remove != null) out.removeAll(e.remove);
                if (e.add != null) out.addAll(e.add);
                res.computeIfAbsent(le.getKey(), k -> new HashMap<>()).put(cat, out);
            }
        }
        return res;
    }

    private static void loadOverrides() {
        Type fullType = new TypeToken<Map<String, Map<String, List<String>>>>() {}.getType();
        if (Files.isRegularFile(editsFile())) {
            Type editsType = new TypeToken<Map<String, Map<String, Edits>>>() {}.getType();
            customOverrides = parseMap(fromEdits(readJson(editsFile(), editsType, Map.of())));
            if (!customOverrides.isEmpty()) writeJson(editsFile(), toEdits(customOverrides), false);
        } else {
            Map<String, Map<String, List<String>>> legacy = readJson(customFile(), fullType, Map.of());
            customOverrides = parseMap(legacy);
            if (!customOverrides.isEmpty()) writeJson(editsFile(), toEdits(parseMap(legacy)), false);
        }
    }

    private static Set<String> legacyEnglish;

    private static Set<String> legacyEnglish() {
        if (legacyEnglish != null) return legacyEnglish;
        Set<String> out = new HashSet<>();
        try (InputStream is = PhraseManager.class.getResourceAsStream("/assets/dialogues/legacy_152.json")) {
            Map<String, Map<String, List<String>>> all = GSON.fromJson(new InputStreamReader(is, StandardCharsets.UTF_8), new TypeToken<Map<String, Map<String, List<String>>>>() {}.getType());
            for (List<String> hashes : all.getOrDefault("en", Map.of()).values()) out.addAll(hashes);
        } catch (Exception ignored) {}
        return legacyEnglish = out;
    }

    private static Map<String, List<String>> translatedEnglish(Map<String, Map<String, List<String>>> src) {
        Map<String, List<String>> out = new HashMap<>();
        for (var e : src.getOrDefault("en", Map.of()).entrySet()) {
            List<String> defaults = defaultPhrases.getOrDefault("en", Map.of()).getOrDefault(e.getKey(), List.of());
            if (e.getValue().stream().noneMatch(s -> !s.isEmpty() && (defaults.contains(s) || legacyEnglish().contains(Integer.toHexString(s.hashCode()))))) out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    private static List<String> baseList(String lang, String cat, List<String> def) {
        var src = draftOverrides != null ? draftOverrides : customOverrides;
        List<String> own = src.getOrDefault(lang, Map.of()).get(cat);
        if (own == null && lang.equals("es")) own = translatedEnglish(src).get(cat);
        return own != null ? own : def;
    }

    static synchronized void importLegacy(List<LegacyImport.Lines> lines, List<CustomReaction> reactions, List<CustomBanter> banters) {
        Map<String, Map<String, List<String>>> mut = new HashMap<>();
        for (var e : customOverrides.entrySet()) mut.put(e.getKey(), new HashMap<>(e.getValue()));
        for (var l : lines) {
            List<String> def = defaultPhrases.getOrDefault(l.lang(), Map.of()).get(l.cat());
            if (def == null) continue;
            List<String> current = mut.getOrDefault(l.lang(), Map.of()).get(l.cat());
            List<String> out = new ArrayList<>(current != null ? current : (l.replaced() ? l.user() : def));
            if (current != null || !l.replaced()) for (String s : l.own()) if (!out.contains(clean(s, MAX_LEN))) out.add(s);
            mut.computeIfAbsent(l.lang(), k -> new HashMap<>()).put(l.cat(), out);
        }
        customOverrides = parseMap(mut);
        if (!customOverrides.isEmpty()) writeJson(editsFile(), toEdits(customOverrides), false);
        if (!reactions.isEmpty()) {
            Set<CustomReaction> all = new LinkedHashSet<>(savedReactions);
            all.addAll(sanitizeReactions(reactions));
            savedReactions = sanitizeReactions(new ArrayList<>(all));
            writeJson(reactionsFile(), savedReactions, false);
        }
        if (!banters.isEmpty()) {
            Set<CustomBanter> all = new LinkedHashSet<>(savedBanters);
            all.addAll(sanitizeBanters(banters));
            savedBanters = sanitizeBanters(new ArrayList<>(all));
            writeJson(bantersFile(), savedBanters, false);
        }
        rebuildActive();
    }

    public static synchronized void loadCustomOverrides() {
        loadOverrides();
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
            out.add(new CustomBanter(clean(b.name(), 40), Collections.unmodifiableList(ls), b.players()));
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
            if (!cat.isEmpty() && tid.contains(":") && ResourceLocation.tryParse(tid) != null && !txt.isEmpty()) out.add(new CustomReaction(cat, tid, txt, r.firstOnly()));
            if (out.size() >= 2048) break;
        }
        return Collections.unmodifiableList(out);
    }

    private static void rebuildActive() {
        var src = draftOverrides != null ? draftOverrides : customOverrides;
        var banters = activeBanters();
        Map<String, Map<String, List<String>>> next = new HashMap<>();
        String[] bKeys = {"idle_chat", "banter_step_2", "banter_step_3", "banter_step_4"};
        for (String l : Set.of("en", "ru", "es")) {
            Map<String, List<String>> m = new HashMap<>(defaultPhrases.getOrDefault(l, Map.of()));
            if (l.equals("es")) m.putAll(translatedEnglish(src));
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

    public static synchronized int addCustomBanter(String name, List<String> lines, int players) {
        List<CustomBanter> next = new ArrayList<>(activeBanters());
        List<String> ls = new ArrayList<>(4);
        for (int i = 0; i < Math.min(4, lines.size()); i++) { String c = clean(lines.get(i), MAX_LEN); if (!c.isEmpty()) ls.add(c); }
        next.add(new CustomBanter(clean(name, 40), Collections.unmodifiableList(ls), players));
        draftBanters = sanitizeBanters(next); rebuildActive();
        return builtinBantersCount("en") + draftBanters.size() - 1;
    }

    public static synchronized void deleteCustomBanter(String lang, int idx) {
        int b = builtinBantersCount(lang), t = Math.floorMod(idx, totalBanterTopics(lang));
        if (t < b) return;
        List<CustomBanter> next = new ArrayList<>(activeBanters()); next.remove(t - b);
        draftBanters = sanitizeBanters(next); rebuildActive();
    }

    public static boolean hasFirstLines() {
        for (CustomReaction r : activeReactions()) if (r.firstOnly()) return true;
        return false;
    }

    public static String firstLine(String id) {
        List<String> found = new ArrayList<>();
        for (CustomReaction r : activeReactions()) if (r.firstOnly() && r.targetId().equals(id)) found.add(r.text());
        return found.isEmpty() ? null : found.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(found.size()));
    }

    public static synchronized void addCustomReaction(String cat, String id, String text, boolean firstOnly) {
        List<CustomReaction> next = new ArrayList<>(activeReactions());
        next.add(new CustomReaction(clean(cat, 40), clean(id, 80).toLowerCase(Locale.ROOT), clean(text, MAX_LEN), firstOnly));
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
            int tc = (i < b) ? builtinTurns(lang, i) : playersOf(activeBanters().get(i - b));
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
                if (seen == catIdx) { all.set(i, new CustomReaction(cat, all.get(i).targetId(), c, all.get(i).firstOnly())); draftReactions = sanitizeReactions(all); return; }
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
        for (CustomReaction r : activeReactions()) if (r.category().equals(cat) && r.targetId().equals(s) && !r.firstOnly()) return true;
        return false;
    }

    public static List<String> getPool(String lang, String cat) { var lm = activePhrases.getOrDefault(lang, activePhrases.get("en")); return lm == null ? List.of() : lm.getOrDefault(cat, List.of()); }
    public static synchronized boolean hasDirtyDraft() { return (draftOverrides != null && !draftOverrides.equals(customOverrides)) || (draftBanters != null && !draftBanters.equals(savedBanters)) || (draftReactions != null && !draftReactions.equals(savedReactions)); }

    public static synchronized void addCustomPhrase(String lang, String cat, String text) {
        String c = clean(text, MAX_LEN); if (c.isEmpty()) return;
        List<String> def = defaultPhrases.getOrDefault(lang, Map.of()).getOrDefault(cat, List.of());
        List<String> list = new ArrayList<>(baseList(lang, cat, def));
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
            next.set(ci, new CustomBanter(old.name(), Collections.unmodifiableList(ls), old.players()));
            draftBanters = sanitizeBanters(next); rebuildActive(); return;
        }
        List<String> def = defaultPhrases.getOrDefault(lang, Map.of()).getOrDefault(cat, List.of());
        List<String> list = new ArrayList<>(baseList(lang, cat, def));
        if (list.isEmpty()) list.add(c); else list.set(Math.floorMod(idx, list.size()), c);
        saveCat(lang, cat, list);
    }

    public static synchronized void resetCustomPhrase(String lang, String cat, int idx) {
        List<String> def = defaultPhrases.getOrDefault(lang, Map.of()).getOrDefault(cat, List.of());
        List<String> list = new ArrayList<>(baseList(lang, cat, def));
        if (list.isEmpty()) return;
        int i = Math.floorMod(idx, list.size()); if (i < def.size()) list.set(i, def.get(i)); else list.remove(i);
        boolean overEnglish = lang.equals("es") && (draftOverrides != null ? draftOverrides : customOverrides).getOrDefault("en", Map.of()).containsKey(cat);
        saveCat(lang, cat, list.equals(def) && !overEnglish ? List.of() : list);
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
        if (draftOverrides != null) { customOverrides = draftOverrides; draftOverrides = null; writeJson(editsFile(), toEdits(customOverrides), false); }
        if (draftBanters != null) { savedBanters = draftBanters; draftBanters = null; writeJson(bantersFile(), savedBanters, savedBanters.isEmpty()); }
        if (draftReactions != null) { savedReactions = draftReactions; draftReactions = null; writeJson(reactionsFile(), savedReactions, savedReactions.isEmpty()); }
        rebuildActive();
    }

    private static void writeJson(Path p, Object obj, boolean del) { try { keepCopy(p, ".prev"); if (del) Files.deleteIfExists(p); else { Files.createDirectories(p.getParent()); Files.writeString(p, GSON.toJson(obj), StandardCharsets.UTF_8); } } catch (Exception ignored) {} }
    public static synchronized void discardDraft() { if (draftOverrides != null || draftBanters != null || draftReactions != null) { draftOverrides = null; draftBanters = null; draftReactions = null; rebuildActive(); } }

    public static String pickPhrase(String lang, String cat, String pers, ResourceLocation targetId, int seed) {
        if (targetId != null) {
            String tid = targetId.toString().toLowerCase(Locale.ROOT);
            List<String> matched = new ArrayList<>();
            for (CustomReaction r : activeReactions()) if (r.category().equals(cat) && r.targetId().equals(tid) && !r.firstOnly()) matched.add(r.text());
            if (matched.isEmpty()) {
                List<String> group = cat.startsWith("thought_") ? List.of("thought_item", "thought_hostile") : (cat.equals("victory") || cat.equals("boss_kill")) ? List.of("attack") : cat.equals("anvil_use") ? List.of("craft_item") : List.of();
                for (CustomReaction r : activeReactions()) if (group.contains(r.category()) && r.targetId().equals(tid) && !r.firstOnly()) matched.add(r.text());
            }
            if (!matched.isEmpty()) return matched.get(Math.floorMod(seed, matched.size()));
        }
        List<String> pool = getPool(lang, cat);
        return pool.isEmpty() ? null : pool.get(Math.floorMod(seed, pool.size()));
    }
}
