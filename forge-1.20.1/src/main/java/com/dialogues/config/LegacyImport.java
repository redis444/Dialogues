package com.dialogues.config;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

public final class LegacyImport {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final List<String> STEPS = List.of("idle_chat", "banter_step_2", "banter_step_3", "banter_step_4");
    private static final Map<String, List<String>> REACTIONS = Map.of(
            "customBiomePhrases", List.of("biome_enter"), "customEquipPhrases", List.of("equip_item"),
            "customCraftPhrases", List.of("craft_item"), "customOrePhrases", List.of("rare_ore"),
            "customKillPhrases", List.of("attack"), "customHurtByPhrases", List.of("hurt"),
            "customPassiveAttackPhrases", List.of("attack_passive"), "customThoughtEntityPhrases", List.of("thought_hostile"),
            "customThoughtItemPhrases", List.of("thought_item"));

    public record Lines(String lang, String cat, List<String> user, List<String> own, boolean replaced) {}

    public static void run() {
        try {
            Path cfg = FMLPaths.CONFIGDIR.get(), legacy = cfg.resolve("dialogues").resolve("legacy"), manual = legacy.resolve("import");
            cooldownsToSeconds(cfg.resolve("dialogues-common.toml"));
            Files.createDirectories(manual);
            Map<String, Map<String, List<String>>> defaults = defaults();
            Path done = legacy.resolve("imported.txt");
            Set<String> seen = Files.isRegularFile(done) ? new HashSet<>(Files.readAllLines(done)) : new HashSet<>();
            boolean newest = true;
            for (Path p : list(cfg, false)) {
                UnmodifiableConfig c = read(p);
                if (c == null || !hasData(c, defaults)) continue;
                String mark = backup(p, legacy);
                if (newest && !Files.exists(done)) apply(c, defaults, legacy, done, mark);
                newest = false;
            }
            for (Path p : list(manual, true)) {
                UnmodifiableConfig c = read(p);
                String mark = Integer.toHexString(Files.readString(p, StandardCharsets.UTF_8).hashCode());
                if (c != null && seen.add(mark)) apply(c, defaults, legacy, done, mark);
            }
        } catch (Exception e) {
            LogUtils.getLogger().error("Dialogues!: legacy phrase import failed", e);
        }
    }

    private static void cooldownsToSeconds(Path file) throws Exception {
        if (!Files.isRegularFile(file)) return;
        String section = "";
        boolean changed = false;
        List<String> out = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.trim().startsWith("[")) section = line.trim();
            int eq = line.indexOf('=');
            if (eq > 0 && (section.contains("trigger_cooldowns") || line.substring(0, eq).trim().endsWith("CooldownMs"))) {
                String value = line.substring(eq + 1).trim();
                if (value.matches("[0-9]{4,9}")) {
                    line = line.substring(0, eq + 1) + " " + (Long.parseLong(value) / 1000);
                    changed = true;
                }
            }
            out.add(line);
        }
        if (changed) Files.write(file, out, StandardCharsets.UTF_8);
    }

    private static List<Path> list(Path dir, boolean any) throws Exception {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isRegularFile).filter(p -> {
                String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                return any || ((n.startsWith("dialogues-client") || n.startsWith("roselogues-client") || n.startsWith("dialogues-common") || n.startsWith("roselogues-common")) && n.contains(".toml"));
            }).sorted(Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed()).toList();
        }
    }

    private static String backup(Path p, Path legacy) throws Exception {
        String mark = Integer.toHexString(Files.readString(p, StandardCharsets.UTF_8).hashCode());
        Path copy = legacy.resolve(mark + "_" + p.getFileName());
        if (!Files.exists(copy)) Files.copy(p, copy, StandardCopyOption.COPY_ATTRIBUTES);
        return mark;
    }

    private static UnmodifiableConfig read(Path p) {
        try { return new TomlParser().parse(Files.readString(p, StandardCharsets.UTF_8)); }
        catch (Exception e) { return null; }
    }

    private static Map<String, Map<String, List<String>>> defaults() throws Exception {
        try (InputStream is = LegacyImport.class.getResourceAsStream("/assets/dialogues/legacy_152.json")) {
            return GSON.fromJson(new InputStreamReader(is, StandardCharsets.UTF_8), new TypeToken<Map<String, Map<String, List<String>>>>() {}.getType());
        }
    }

    private static Map<String, Object> section(UnmodifiableConfig c, String name) {
        Object o = c.get(name);
        if (o instanceof UnmodifiableConfig s) return s.valueMap();
        for (Object child : c.valueMap().values()) {
            if (child instanceof UnmodifiableConfig nested) {
                Map<String, Object> found = section(nested, name);
                if (!found.isEmpty()) return found;
            }
        }
        return Map.of();
    }

    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object v : l) if (v instanceof String s && !s.isBlank()) out.add(s.trim());
        return out;
    }

    private static List<String> hashes(List<String> l) { return l.stream().map(s -> Integer.toHexString(s.hashCode())).toList(); }

    private static boolean hasData(UnmodifiableConfig c, Map<String, Map<String, List<String>>> defaults) {
        for (Object v : section(c, "custom_reactions").values()) if (!strings(v).isEmpty()) return true;
        for (String lang : List.of("en", "ru"))
            for (var e : section(c, "phrases_" + lang).entrySet()) {
                List<String> def = defaults.getOrDefault(lang, Map.of()).get(e.getKey());
                if (def != null && !hashes(strings(e.getValue())).equals(def)) return true;
            }
        return false;
    }

    private static boolean isPersonality(String cat) {
        return cat.endsWith("_optimist") || cat.endsWith("_cynic") || cat.endsWith("_cautious") || cat.endsWith("_reckless");
    }

    private static void apply(UnmodifiableConfig c, Map<String, Map<String, List<String>>> defaults, Path legacy, Path done, String mark) throws Exception {
        List<Lines> lines = new ArrayList<>();
        List<PhraseManager.CustomReaction> reactions = new ArrayList<>();
        List<PhraseManager.CustomBanter> banters = new ArrayList<>();
        Map<String, Object> personality = new LinkedHashMap<>();
        List<String> personalReactions = new ArrayList<>();

        for (String lang : List.of("en", "ru")) {
            Map<String, Object> phrases = section(c, "phrases_" + lang);
            Map<String, List<String>> def = defaults.getOrDefault(lang, Map.of()), personal = new LinkedHashMap<>();
            for (var e : phrases.entrySet()) {
                String cat = e.getKey();
                List<String> user = strings(e.getValue()), base = def.getOrDefault(cat, List.of());
                if (isPersonality(cat)) { personal.put(cat, user); continue; }
                if (STEPS.contains(cat) || user.isEmpty() || hashes(user).equals(base)) continue;
                List<String> own = user.stream().filter(s -> !base.contains(Integer.toHexString(s.hashCode()))).toList();
                lines.add(new Lines(lang, cat, user, own, !new HashSet<>(hashes(user)).containsAll(base)));
            }
            if (!personal.isEmpty()) personality.put(lang, personal);
            List<String> first = strings(phrases.get("idle_chat"));
            for (int i = 0; i < first.size(); i++) {
                List<String> topic = new ArrayList<>();
                boolean changed = false;
                for (String step : STEPS) {
                    List<String> l = strings(phrases.get(step));
                    if (i >= l.size()) break;
                    topic.add(l.get(i));
                    changed |= !def.getOrDefault(step, List.of()).contains(Integer.toHexString(l.get(i).hashCode()));
                }
                if (changed && topic.size() >= 2) banters.add(new PhraseManager.CustomBanter("Imported " + lang + " " + (i + 1), topic));
            }
        }

        for (var e : section(c, "custom_reactions").entrySet()) {
            for (String entry : strings(e.getValue())) {
                String[] part = entry.split("\\|", 3);
                if (part.length < 2) continue;
                String id = part[0].trim(), text = part[part.length - 1].trim(), pers = part.length == 3 ? part[1].trim().toLowerCase(Locale.ROOT) : "default";
                if (!Set.of("default", "optimist", "cynic", "cautious", "reckless").contains(pers)) { text = (part[1] + "|" + part[2]).trim(); pers = "default"; }
                if (!pers.equals("default")) { personalReactions.add(e.getKey() + "|" + entry); continue; }
                for (String cat : REACTIONS.getOrDefault(e.getKey(), List.of())) reactions.add(new PhraseManager.CustomReaction(cat, id, text));
            }
        }

        if (!personality.isEmpty() || !personalReactions.isEmpty()) {
            personality.put("reactions", personalReactions);
            Files.writeString(legacy.resolve("personality_phrases_" + mark + ".json"), GSON.toJson(personality), StandardCharsets.UTF_8);
        }
        PhraseManager.importLegacy(lines, reactions, banters);
        Files.writeString(done, mark + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
