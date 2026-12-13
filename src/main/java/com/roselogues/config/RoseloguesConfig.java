package com.roselogues.config;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class RoseloguesConfig {
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Common COMMON;

    public static final ForgeConfigSpec CLIENT_SPEC;
    public static final Client CLIENT;

    public enum LanguageMode { AUTO, EN, RU }
    public enum VoiceType { AUTO, HARP, FLUTE, GUITAR, XYLOPHONE, BANJO, BASS }
    public enum Personality { DEFAULT, OPTIMIST, CYNIC, CAUTIOUS, RECKLESS }

    public enum TextAnimationType {
        NONE("", ""), WAVE("wave", "WaveEffect"), SHAKE("shake", "ShakeEffect"),
        WIGGLE("wiggle", "WiggleEffect"), BOUNCE("bounce", "BounceEffect"),
        RAINBOW("rainb", "RainbowEffect"), GLITCH("glitch", "GlitchEffect"),
        NEON("neon", "NeonEffect"), SWING("swing", "SwingEffect"), TURBULENCE("turb", "TurbulenceEffect");

        public final String tag;
        public final String className;

        TextAnimationType(String tag, String className) {
            this.tag = tag;
            this.className = className;
        }

        public static String classNameFromTag(String rawTag) {
            if (rawTag == null || rawTag.isEmpty()) return "";
            String lower = rawTag.toLowerCase(Locale.ROOT).trim();
            for (TextAnimationType type : values()) {
                if (type.tag.equals(lower) || type.name().toLowerCase(Locale.ROOT).equals(lower)) return type.className;
            }
            return "";
        }
    }

    public static final Map<String, String> MOD_REQUIRED_TRIGGERS = Map.of(
            "thirst", "thirst", "heat", "cold_sweat", "cool_down", "cold_sweat", "drink_rain", "cold_sweat",
            "scuba_dive", "scuba_gear", "handover_give", "handoveryouritems", "reply_handover", "handoveryouritems",
            "vial_revive", "vialofrevival", "vial_miss", "vialofrevival"
    );

    public static final List<String> ALL_TRIGGERS = List.of(
            "hand", "hunger", "eat", "eat_bad", "drink", "drink_rain", "thirst",
            "hurt", "fall", "fire", "scuba_dive", "explosion", "magic",
            "low_hp", "attack", "attack_passive", "reply_attack_passive", "sniper_hit", "victory", "boss_kill",
            "totem_used", "totem_last", "item_broken",
            "darkness", "warden_darkness", "poison",
            "freeze", "warm_up", "heat", "cool_down",
            "weather_rain", "weather_thunder", "stuck",
            "fishing", "loot_chest", "rare_ore", "tame",
            "dimension_overworld", "reply_dimension_overworld", "dimension_nether", "dimension_end",
            "raid_start", "raid_victory", "raid_defeat", "raid_start_solo", "raid_victory_solo", "raid_defeat_solo",
            "reply_raid_start", "reply_raid_victory",
            "ally_death", "ally_kill", "idle_chat", "solo_idle",
            "call_help", "reply_help",
            "friendly_fire_attack", "friendly_fire_hurt",
            "handover_give", "reply_handover",
            "reply_hurt", "reply_low_hp", "reply_rare_ore", "reply_boss_kill", "reply_totem",
            "vial_revive", "vial_miss"
    );

    public static final List<String> PERSONALITY_KEYS = List.of(
            "idle_chat_optimist", "idle_chat_cynic", "idle_chat_cautious", "idle_chat_reckless",
            "solo_idle_optimist", "solo_idle_cynic", "solo_idle_cautious", "solo_idle_reckless",
            "hurt_optimist", "hurt_cynic", "hurt_cautious", "hurt_reckless",
            "victory_optimist", "victory_cynic", "victory_cautious", "victory_reckless",
            "reply_hurt_optimist", "reply_hurt_cynic", "reply_hurt_cautious", "reply_hurt_reckless", "banter_step_4_optimist", "banter_step_4_cynic", "banter_step_4_cautious", "banter_step_4_reckless", "reply_low_hp_optimist", "reply_low_hp_cynic", "reply_low_hp_cautious", "reply_low_hp_reckless", "reply_help_optimist", "reply_help_cynic", "reply_help_cautious", "reply_help_reckless", "reply_rare_ore_optimist", "reply_rare_ore_cynic", "reply_rare_ore_cautious", "reply_rare_ore_reckless", "reply_boss_kill_optimist", "reply_boss_kill_cynic", "reply_boss_kill_cautious", "reply_boss_kill_reckless", "reply_totem_optimist", "reply_totem_cynic", "reply_totem_cautious", "reply_totem_reckless", "reply_handover_optimist", "reply_handover_cynic", "reply_handover_cautious", "reply_handover_reckless", "reply_attack_passive_optimist", "reply_attack_passive_cynic", "reply_attack_passive_cautious", "reply_attack_passive_reckless", "reply_raid_start_optimist", "reply_raid_start_cynic", "reply_raid_start_cautious", "reply_raid_start_reckless", "reply_raid_victory_optimist", "reply_raid_victory_cynic", "reply_raid_victory_cautious", "reply_raid_victory_reckless", "reply_dimension_overworld_optimist", "reply_dimension_overworld_cynic", "reply_dimension_overworld_cautious", "reply_dimension_overworld_reckless", "banter_step_2_optimist", "banter_step_2_cynic", "banter_step_2_cautious", "banter_step_2_reckless", "banter_step_3_optimist", "banter_step_3_cynic", "banter_step_3_cautious", "banter_step_3_reckless"
    );
    public static final List<String> ACTIVE_TRIGGERS = buildActiveTriggers();

    private static List<String> buildActiveTriggers() {
        List<String> list = new ArrayList<>();
        for (String key : ALL_TRIGGERS) {
            String reqMod = MOD_REQUIRED_TRIGGERS.get(key);
            if (reqMod == null || ModList.get().isLoaded(reqMod)) list.add(key);
        }
        return Collections.unmodifiableList(list);
    }
    public static final Map<String, String> TRIGGER_LABELS = Map.ofEntries(
            Map.entry("hand", "Hand Drinking"), Map.entry("hunger", "Low Hunger"), Map.entry("eat", "Eating Food"),
            Map.entry("eat_bad", "Eating Raw/Rotten Food"), Map.entry("drink", "Drinking"), Map.entry("drink_rain", "Drinking Rain (Cold Sweat)"),
            Map.entry("thirst", "High Thirst (Thirst Mod)"), Map.entry("hurt", "Taking Damage"), Map.entry("fall", "Fall Damage"),
            Map.entry("fire", "Burning / Lava"), Map.entry("scuba_dive", "Diving with Scuba Helmet"), Map.entry("explosion", "Explosion"),
            Map.entry("magic", "Magic / Wither Damage"), Map.entry("low_hp", "Low Health"), Map.entry("attack", "Attacking Enemy"), Map.entry("attack_passive", "Attacking Passive Mob"), Map.entry("reply_attack_passive", "Reply: Ally Hit Passive Mob"),
            Map.entry("sniper_hit", "Long-Range Hit"), Map.entry("victory", "Combat Victory"), Map.entry("boss_kill", "Boss Defeated"),
            Map.entry("totem_used", "Totem Activated"), Map.entry("totem_last", "Last Totem Activated"), Map.entry("item_broken", "Item Broken"),
            Map.entry("darkness", "Darkness Warning"), Map.entry("warden_darkness", "Warden Darkness"), Map.entry("poison", "Poison / Wither"),
            Map.entry("freeze", "Freezing"), Map.entry("warm_up", "Warming Up"), Map.entry("heat", "Overheating (Cold Sweat)"),
            Map.entry("cool_down", "Cooling Down (Cold Sweat)"), Map.entry("weather_rain", "Rain Started"), Map.entry("weather_thunder", "Thunderstorm"),
            Map.entry("stuck", "Stuck in Cobweb/Bush"), Map.entry("fishing", "Caught Fish/Item"), Map.entry("loot_chest", "Loot Chest Opened"),
            Map.entry("rare_ore", "Mined Valuable Ore"), Map.entry("tame", "Tamed Animal"), Map.entry("dimension_overworld", "Returned to Overworld"), Map.entry("reply_dimension_overworld", "Reply: Returned to Overworld"), Map.entry("dimension_nether", "Entered Nether"),
            Map.entry("dimension_end", "Entered End"), Map.entry("raid_start", "Raid Started (Multiplayer)"), Map.entry("raid_victory", "Raid Victory (Multiplayer)"),
            Map.entry("raid_defeat", "Raid Defeat (Multiplayer)"), Map.entry("raid_start_solo", "Raid Started (Solo)"), Map.entry("raid_victory_solo", "Raid Victory (Solo)"), Map.entry("raid_defeat_solo", "Raid Defeat (Solo)"), Map.entry("reply_raid_start", "Reply: Raid Start"), Map.entry("reply_raid_victory", "Reply: Raid Victory"),
            Map.entry("ally_death", "Ally Died"), Map.entry("ally_kill", "Killed Ally"), Map.entry("idle_chat", "Multi-turn Ally Banter"),
            Map.entry("solo_idle", "Solo Idle Thoughts"), Map.entry("call_help", "Call for Help"), Map.entry("reply_help", "Reply: Help"),
            Map.entry("friendly_fire_attack", "Friendly Fire Apology"), Map.entry("friendly_fire_hurt", "Friendly Fire Warning"),
            Map.entry("handover_give", "Handed Item"), Map.entry("reply_handover", "Reply: Received Item"),
            Map.entry("reply_hurt", "Reply: Ally Hurt"), Map.entry("reply_low_hp", "Reply: Ally Low HP"),
            Map.entry("reply_rare_ore", "Reply: Ally Found Ore"), Map.entry("reply_boss_kill", "Reply: Ally Killed Boss"),
            Map.entry("reply_totem", "Reply: Ally Used Totem"), Map.entry("vial_revive", "Vial Revive"), Map.entry("vial_miss", "Vial Miss")
    );

    private static final Map<String, Double> DEFAULT_CHANCES = Map.ofEntries(
            Map.entry("eat", 0.55), Map.entry("drink", 0.55), Map.entry("drink_rain", 0.75), Map.entry("scuba_dive", 0.70),
            Map.entry("attack", 0.45), Map.entry("attack_passive", 0.65), Map.entry("reply_attack_passive", 0.75), Map.entry("reply_dimension_overworld", 0.80), Map.entry("sniper_hit", 0.65), Map.entry("low_hp", 0.50), Map.entry("victory", 0.50),
            Map.entry("rare_ore", 0.45), Map.entry("loot_chest", 0.65), Map.entry("fishing", 0.60), Map.entry("weather_rain", 0.50),
            Map.entry("weather_thunder", 0.50), Map.entry("reply_raid_start", 0.80), Map.entry("reply_raid_victory", 0.85),
            Map.entry("ally_death", 0.85), Map.entry("idle_chat", 0.45), Map.entry("solo_idle", 0.25), Map.entry("call_help", 0.70),
            Map.entry("reply_help", 0.80), Map.entry("friendly_fire_attack", 0.75), Map.entry("friendly_fire_hurt", 0.75),
            Map.entry("handover_give", 0.80), Map.entry("reply_handover", 0.85), Map.entry("reply_hurt", 0.45),
            Map.entry("reply_low_hp", 0.60), Map.entry("reply_rare_ore", 0.65), Map.entry("reply_boss_kill", 0.80),
            Map.entry("reply_totem", 0.75), Map.entry("vial_miss", 0.85)
    );

    private static final Map<String, Integer> DEFAULT_COOLDOWNS_MS = Map.ofEntries(
            Map.entry("hand", 15000), Map.entry("hunger", 180000), Map.entry("eat", 45000), Map.entry("eat_bad", 30000),
            Map.entry("drink", 45000), Map.entry("drink_rain", 35000), Map.entry("thirst", 180000), Map.entry("hurt", 20000),
            Map.entry("fall", 30000), Map.entry("fire", 35000), Map.entry("scuba_dive", 90000), Map.entry("explosion", 30000),
            Map.entry("magic", 35000), Map.entry("low_hp", 90000), Map.entry("attack", 30000), Map.entry("attack_passive", 35000), Map.entry("reply_attack_passive", 35000), Map.entry("dimension_overworld", 180000), Map.entry("reply_dimension_overworld", 180000), Map.entry("sniper_hit", 45000),
            Map.entry("victory", 60000), Map.entry("boss_kill", 60000), Map.entry("totem_used", 0), Map.entry("totem_last", 0),
            Map.entry("item_broken", 30000), Map.entry("darkness", 240000), Map.entry("warden_darkness", 120000),
            Map.entry("poison", 100000), Map.entry("freeze", 120000), Map.entry("warm_up", 120000), Map.entry("heat", 120000),
            Map.entry("cool_down", 120000), Map.entry("weather_rain", 240000), Map.entry("weather_thunder", 240000),
            Map.entry("stuck", 60000), Map.entry("fishing", 45000), Map.entry("loot_chest", 90000), Map.entry("rare_ore", 90000),
            Map.entry("tame", 45000), Map.entry("dimension_nether", 240000), Map.entry("dimension_end", 240000),
            Map.entry("raid_start", 60000), Map.entry("raid_victory", 60000), Map.entry("raid_defeat", 60000),
            Map.entry("reply_raid_start", 60000), Map.entry("reply_raid_victory", 60000), Map.entry("ally_death", 15000),
            Map.entry("ally_kill", 10000), Map.entry("idle_chat", 180000), Map.entry("solo_idle", 240000),
            Map.entry("call_help", 45000), Map.entry("reply_help", 35000), Map.entry("friendly_fire_attack", 20000),
            Map.entry("friendly_fire_hurt", 20000), Map.entry("handover_give", 15000), Map.entry("reply_handover", 15000),
            Map.entry("reply_hurt", 30000), Map.entry("reply_low_hp", 45000), Map.entry("reply_rare_ore", 60000),
            Map.entry("reply_boss_kill", 60000), Map.entry("reply_totem", 30000), Map.entry("vial_revive", 5000), Map.entry("vial_miss", 10000)
    );

    static {
        ForgeConfigSpec.Builder commonBuilder = new ForgeConfigSpec.Builder();
        COMMON = new Common(commonBuilder);
        COMMON_SPEC = commonBuilder.build();

        ForgeConfigSpec.Builder clientBuilder = new ForgeConfigSpec.Builder();
        CLIENT = new Client(clientBuilder);
        CLIENT_SPEC = clientBuilder.build();
    }
    public static class Common {
        public final ForgeConfigSpec.DoubleValue hearRadius;
        public final ForgeConfigSpec.IntValue globalCombatCooldownMs;
        public final ForgeConfigSpec.IntValue globalPeaceCooldownMs;
        public final ForgeConfigSpec.IntValue globalReplyCooldownMs;
        public final ForgeConfigSpec.BooleanValue enableRoseGoldLore;
        public final ForgeConfigSpec.BooleanValue enableMultiplayerReplies;
        public final ForgeConfigSpec.IntValue maxBanterTurns;
        public final ForgeConfigSpec.BooleanValue treatAllPlayersAsAllies;
        public final ForgeConfigSpec.IntValue replyDelayMinMs;
        public final ForgeConfigSpec.IntValue replyDelayMaxMs;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> bossEntities;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> oreBlocks;

        public final Map<String, ForgeConfigSpec.BooleanValue> triggerEnabled = new HashMap<>();
        public final Map<String, ForgeConfigSpec.DoubleValue> triggerChances = new HashMap<>();
        public final Map<String, ForgeConfigSpec.IntValue> triggerCooldowns = new HashMap<>();

        private volatile Set<ResourceLocation> cachedBossIds = Set.of();
        private volatile Set<ResourceLocation> cachedOreIds = Set.of();

        public Common(ForgeConfigSpec.Builder builder) {
            builder.push("general");
            hearRadius = builder.defineInRange("hearRadius", 16.0, 1.0, 64.0);
            globalCombatCooldownMs = builder.defineInRange("globalCombatCooldownMs", 6000, 0, 120000);
            globalPeaceCooldownMs = builder.defineInRange("globalPeaceCooldownMs", 9000, 0, 120000);
            globalReplyCooldownMs = builder.defineInRange("globalReplyCooldownMs", 15000, 0, 120000);
            enableRoseGoldLore = builder.translation("roselogues.config.enable_rosegold_lore").define("enableRoseGoldLore", false);
            enableMultiplayerReplies = builder.define("enableMultiplayerReplies", true);
            maxBanterTurns = builder.defineInRange("maxBanterTurns", 4, 2, 6);
            treatAllPlayersAsAllies = builder.define("treatAllPlayersAsAllies", true);
            replyDelayMinMs = builder.defineInRange("replyDelayMinMs", 1500, 500, 10000);
            replyDelayMaxMs = builder.defineInRange("replyDelayMaxMs", 2500, 500, 15000);
            bossEntities = builder.defineListAllowEmpty(List.of("bossEntities"),
                    () -> List.of("minecraft:ender_dragon", "minecraft:wither", "minecraft:warden", "minecraft:elder_guardian"),
                    obj -> obj instanceof String s && !s.isBlank());
            oreBlocks = builder.defineListAllowEmpty(List.of("oreBlocks"),
                    () -> List.of("minecraft:diamond_ore", "minecraft:deepslate_diamond_ore", "minecraft:ancient_debris", "minecraft:emerald_ore", "minecraft:deepslate_emerald_ore"),
                    obj -> obj instanceof String s && !s.isBlank());
            builder.pop();

            builder.push("trigger_enabled");
            for (String key : ACTIVE_TRIGGERS) {
                triggerEnabled.put(key, builder.comment(TRIGGER_LABELS.getOrDefault(key, key)).translation("roselogues.config.trigger." + key).define(key, true));
            }
            builder.pop();

            builder.push("trigger_chances");
            for (String key : ACTIVE_TRIGGERS) {
                triggerChances.put(key, builder.comment(TRIGGER_LABELS.getOrDefault(key, key)).translation("roselogues.config.trigger." + key).defineInRange(key, DEFAULT_CHANCES.getOrDefault(key, 1.0), 0.0, 1.0));
            }
            builder.pop();

            builder.push("trigger_cooldowns");
            for (String key : ACTIVE_TRIGGERS) {
                triggerCooldowns.put(key, builder.comment(TRIGGER_LABELS.getOrDefault(key, key)).translation("roselogues.config.trigger." + key).defineInRange(key, DEFAULT_COOLDOWNS_MS.getOrDefault(key, 30000), 0, 600000));
            }
            builder.pop();
        }

        public void refreshCaches() {
            cachedBossIds = parseRlSet(bossEntities.get());
            cachedOreIds = parseRlSet(oreBlocks.get());
        }

        private static Set<ResourceLocation> parseRlSet(List<? extends String> rawList) {
            Set<ResourceLocation> next = new HashSet<>();
            for (String raw : rawList) {
                if (raw != null && !raw.isBlank()) {
                    ResourceLocation rl = ResourceLocation.tryParse(raw.trim().toLowerCase(Locale.ROOT));
                    if (rl != null) next.add(rl);
                }
            }
            return Set.copyOf(next);
        }

        public boolean isBossEntity(ResourceLocation id) { return id != null && cachedBossIds.contains(id); }
        public boolean isValuableOre(ResourceLocation id) { return id != null && cachedOreIds.contains(id); }
        public boolean isTriggerEnabled(String key) { ForgeConfigSpec.BooleanValue v = triggerEnabled.get(key); return v != null && v.get(); }
        public double getChance(String key) { if (!isTriggerEnabled(key)) return 0.0; ForgeConfigSpec.DoubleValue v = triggerChances.get(key); return v != null ? v.get() : 1.0; }
        public long getCooldownMs(String key) { ForgeConfigSpec.IntValue v = triggerCooldowns.get(key); return v != null ? v.get().longValue() : 30000L; }
    }

    public static class Client {
        public final ForgeConfigSpec.BooleanValue enableInSingleplayer;
        public final ForgeConfigSpec.BooleanValue enableInMultiplayer;
        public final ForgeConfigSpec.EnumValue<Personality> personality;
        public final ForgeConfigSpec.EnumValue<LanguageMode> languageMode;
        public final ForgeConfigSpec.EnumValue<VoiceType> voiceType;
        public final ForgeConfigSpec.DoubleValue voicePitch;
        public final ForgeConfigSpec.DoubleValue voiceVolume;
        public final ForgeConfigSpec.IntValue typingSpeedTicks;
        public final ForgeConfigSpec.IntValue soundEveryNChars;
        public final ForgeConfigSpec.IntValue stayDurationTicks;
        public final ForgeConfigSpec.IntValue ownSubtitleOffsetY;
        public final ForgeConfigSpec.ConfigValue<String> subtitleColor;
        public final ForgeConfigSpec.EnumValue<TextAnimationType> textAnimation;
        public final ForgeConfigSpec.BooleanValue enableWorldSubtitles;
        public final ForgeConfigSpec.DoubleValue worldSubtitleHeight;
        public final ForgeConfigSpec.DoubleValue worldSubtitleScale;
        public final ForgeConfigSpec.IntValue worldSubtitleDistance;

        public final ForgeConfigSpec.ConfigValue<List<? extends String>> customOrePhrases;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> customKillPhrases;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> customHurtByPhrases;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> customPassiveAttackPhrases;

        public final Map<String, ForgeConfigSpec.ConfigValue<List<? extends String>>> phrasesEn = new HashMap<>();
        public final Map<String, ForgeConfigSpec.ConfigValue<List<? extends String>>> phrasesRu = new HashMap<>();

        private volatile int cachedRgb = 0xFFFFFF;
        private volatile Map<ResourceLocation, List<String>> cachedOreMap = Map.of();
        private volatile Map<ResourceLocation, List<String>> cachedKillMap = Map.of();
        private volatile Map<ResourceLocation, List<String>> cachedHurtByMap = Map.of();
        private volatile Map<ResourceLocation, List<String>> cachedPassiveAttackMap = Map.of();

        public Client(ForgeConfigSpec.Builder builder) {
            builder.push("general");
            enableInSingleplayer = builder.define("enableInSingleplayer", true);
            enableInMultiplayer = builder.define("enableInMultiplayer", true);
            languageMode = builder.defineEnum("languageMode", LanguageMode.AUTO);
            personality = builder.defineEnum("personality", Personality.DEFAULT);
            builder.pop();

            builder.push("voice");
            voiceType = builder.defineEnum("voiceType", VoiceType.AUTO);
            voicePitch = builder.defineInRange("voicePitch", 0.0, 0.0, 1.5);
            voiceVolume = builder.defineInRange("voiceVolume", 0.65, 0.0, 2.0);
            typingSpeedTicks = builder.defineInRange("typingSpeedTicks", 1, 1, 10);
            soundEveryNChars = builder.defineInRange("soundEveryNChars", 2, 1, 10);
            builder.pop();

            builder.push("subtitles");
            subtitleColor = builder.define("subtitleColor", "#FFFFFF", o -> o instanceof String s && Client.isValidHex(s));
            stayDurationTicks = builder.defineInRange("stayDurationTicks", 50, 5, 200);
            ownSubtitleOffsetY = builder.defineInRange("ownSubtitleOffsetY", 0, -50, 100);
            enableWorldSubtitles = builder.define("enableWorldSubtitles", true);
            worldSubtitleDistance = builder.defineInRange("worldSubtitleDistance", 16, 4, 64);
            worldSubtitleHeight = builder.defineInRange("worldSubtitleHeight", 0.72, 0.0, 1.5);
            worldSubtitleScale = builder.defineInRange("worldSubtitleScale", 1.0, 0.5, 2.0);
            textAnimation = net.minecraftforge.fml.ModList.get().isLoaded("textanimator") ? builder.defineEnum("textAnimation", TextAnimationType.NONE) : null;
            builder.pop();

            builder.push("custom_id_reactions");
            customOrePhrases = builder.defineListAllowEmpty(List.of("customOrePhrases"),
                    () -> List.of("minecraft:ancient_debris | Netherite scrap! Jackpot!"),
                    obj -> obj instanceof String s && s.contains("|"));
            customKillPhrases = builder.defineListAllowEmpty(List.of("customKillPhrases"),
                    () -> List.of("minecraft:creeper | Not exploding today!"),
                    obj -> obj instanceof String s && s.contains("|"));
            customHurtByPhrases = builder.defineListAllowEmpty(List.of("customHurtByPhrases"),
                    () -> List.of("minecraft:skeleton | Stop shooting at me!"),
                    obj -> obj instanceof String s && s.contains("|"));
            customPassiveAttackPhrases = builder.defineListAllowEmpty(List.of("customPassiveAttackPhrases"),
                    () -> List.of("minecraft:villager | Sorry! Didn't mean to hit you!", "minecraft:iron_golem | Uh oh, that was a mistake..."),
                    obj -> obj instanceof String s && s.contains("|"));
            builder.pop();

            builder.push("phrases_en");
            builder.push("events");
            for (String key : ACTIVE_TRIGGERS) {
                phrasesEn.put(key, builder.translation("roselogues.config.trigger." + key).defineListAllowEmpty(List.of(key), () -> PhraseManager.getDefaultList("en", key), obj -> obj instanceof String));
            }
            builder.pop();
            builder.push("personalities");
            for (String pKey : PERSONALITY_KEYS) {
                phrasesEn.put(pKey, builder.defineListAllowEmpty(List.of(pKey), () -> PhraseManager.getDefaultList("en", pKey), obj -> obj instanceof String));
            }
            builder.pop();
            builder.pop();

            builder.push("phrases_ru");
            builder.push("events");
            for (String key : ACTIVE_TRIGGERS) {
                phrasesRu.put(key, builder.translation("roselogues.config.trigger." + key).defineListAllowEmpty(List.of(key), () -> PhraseManager.getDefaultList("ru", key), obj -> obj instanceof String));
            }
            builder.pop();
            builder.push("personalities");
            for (String pKey : PERSONALITY_KEYS) {
                phrasesRu.put(pKey, builder.defineListAllowEmpty(List.of(pKey), () -> PhraseManager.getDefaultList("ru", pKey), obj -> obj instanceof String));
            }
            builder.pop();
            builder.pop();
        }

        public void refreshCaches() {
            cachedRgb = computeSubtitleRgb();
            cachedOreMap = parseCustomMap(customOrePhrases.get());
            cachedKillMap = parseCustomMap(customKillPhrases.get());
            cachedHurtByMap = parseCustomMap(customHurtByPhrases.get());
            cachedPassiveAttackMap = parseCustomMap(customPassiveAttackPhrases.get());
        }

        private static Map<ResourceLocation, List<String>> parseCustomMap(List<? extends String> entries) {
            Map<ResourceLocation, List<String>> temp = new HashMap<>();
            for (String entry : entries) {
                if (entry == null) continue;
                int sep = entry.indexOf('|');
                if (sep <= 0 || sep >= entry.length() - 1) continue;
                ResourceLocation rl = ResourceLocation.tryParse(entry.substring(0, sep).trim().toLowerCase(Locale.ROOT));
                String phrase = entry.substring(sep + 1).trim();
                if (rl != null && !phrase.isEmpty()) temp.computeIfAbsent(rl, k -> new ArrayList<>()).add(phrase);
            }
            Map<ResourceLocation, List<String>> res = new HashMap<>(temp.size());
            temp.forEach((k, v) -> res.put(k, List.copyOf(v)));
            return Collections.unmodifiableMap(res);
        }

        public List<String> getCustomOrePhrases(ResourceLocation id) { return id != null ? cachedOreMap.get(id) : null; }
        public List<String> getCustomKillPhrases(ResourceLocation id) { return id != null ? cachedKillMap.get(id) : null; }
        public List<String> getCustomHurtByPhrases(ResourceLocation id) { return id != null ? cachedHurtByMap.get(id) : null; }
        public List<String> getCustomPassiveAttackPhrases(ResourceLocation id) { return id != null ? cachedPassiveAttackMap.get(id) : null; }

        public static boolean isValidHex(String raw) {
            if (raw == null) return false;
            String clean = raw.trim();
            if (clean.startsWith("#")) clean = clean.substring(1);
            if (clean.length() != 6) return false;
            for (int i = 0; i < 6; i++) {
                char c = clean.charAt(i);
                if (!((c >= '0' && c <= '9') || (c >= 'A' && c <= 'F') || (c >= 'a' && c <= 'f'))) return false;
            }
            return true;
        }

        private int computeSubtitleRgb() {
            String raw = subtitleColor.get();
            if (!isValidHex(raw)) return 0xFFFFFF;
            String clean = raw.trim();
            if (clean.startsWith("#")) clean = clean.substring(1);
            try { return Integer.parseInt(clean, 16) & 0xFFFFFF; } catch (NumberFormatException e) { return 0xFFFFFF; }
        }

        public int getSubtitleRgb() { return cachedRgb; }
    }
}