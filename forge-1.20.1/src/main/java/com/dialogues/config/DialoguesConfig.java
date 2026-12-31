package com.dialogues.config;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModList;
import java.util.*;

public class DialoguesConfig {
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Common COMMON;
    public static final ForgeConfigSpec CLIENT_SPEC;
    public static final Client CLIENT;

    public enum VoiceType { AUTO, HARP, FLUTE, GUITAR, XYLOPHONE, BANJO, BASS }

    public enum TextAnimationType {
        NONE("", ""), WAVE("wave", "WaveEffect"), SHAKE("shake", "ShakeEffect"),
        WIGGLE("wiggle", "WiggleEffect"), BOUNCE("bounce", "BounceEffect"),
        RAINBOW("rainb", "RainbowEffect"), GLITCH("glitch", "GlitchEffect"),
        NEON("neon", "NeonEffect"), SWING("swing", "SwingEffect"), TURBULENCE("turb", "TurbulenceEffect");

        public final String tag;
        public final String className;
        TextAnimationType(String tag, String className) { this.tag = tag; this.className = className; }
        public String wrap(String text) { return (text == null || text.isEmpty() || tag.isEmpty()) ? text : "<" + tag + ">" + text + "</" + tag + ">"; }
    }

    public static final Map<String, String> MOD_REQUIRED_TRIGGERS = Map.of("thirst", "thirst", "drink", "thirst", "heat", "cold_sweat", "cool_down", "cold_sweat", "scuba_dive", "scuba_gear", "handover_give", "handoveryouritems", "reply_handover", "handoveryouritems", "vial_revive", "vialofrevival", "vial_miss", "vialofrevival");

    public static final List<String> ALL_TRIGGERS = List.of(
        "discover_item", "discover_mob", "discover_structure", "discover_biome", "totem_last", "totem_used", "low_hp", "call_help", "hurt", "fall", "fire",
        "explosion", "magic", "attack", "attack_passive", "sniper_hit",
        "friendly_fire_attack", "friendly_fire_hurt", "victory", "boss_kill",
        "item_broken", "ally_death", "ally_kill", "vial_revive", "vial_miss", "rare_ore", "loot_chest", "eat", "eat_bad", "drink",
        "thirst", "hunger", "darkness", "warden_darkness", "poison",
        "freeze", "warm_up", "heat", "cool_down", "stuck", "scuba_dive", "fishing", "tame", "weather_rain", "weather_thunder",
        "dimension_nether", "dimension_end", "dimension_overworld",
        "raid_start", "raid_start_solo", "raid_victory", "raid_victory_solo",
        "raid_defeat", "raid_defeat_solo", "handover_give",
        "biome_enter", "equip_item", "craft_item", "anvil_use", "reply_equip_item",
        "idle_chat", "solo_idle",
        "reply_attack_passive", "reply_boss_kill", "reply_dimension_overworld",
        "reply_handover", "reply_help", "reply_hurt", "reply_low_hp",
        "reply_raid_start", "reply_raid_victory", "reply_rare_ore", "reply_totem", "reply_totem_last"
    );

    public static final List<String> ACTIVE_TRIGGERS = buildActiveTriggers();
    public static List<String> getActiveTriggers() { return buildActiveTriggers(); }

    private static List<String> buildActiveTriggers() {
        List<String> list = new ArrayList<>();
        for (String key : ALL_TRIGGERS) {
            String reqMod = MOD_REQUIRED_TRIGGERS.get(key);
            if (reqMod == null || ModList.get().isLoaded(reqMod)) list.add(key);
        }
        return Collections.unmodifiableList(list);
    }

    public static int safeInt(ForgeConfigSpec.ConfigValue<?> v, int def) { if (v == null) return def; try { Object r = v.get(); if (r instanceof Number n) return n.intValue(); } catch (ClassCastException e) { try { var f = ForgeConfigSpec.ConfigValue.class.getDeclaredField("cachedValue"); f.setAccessible(true); if (f.get(v) instanceof Number n) return n.intValue(); } catch (Throwable ignored) {} } catch (Throwable ignored) {} return def; }
    public static double safeDouble(ForgeConfigSpec.ConfigValue<?> v, double def) { if (v == null) return def; try { Object r = v.get(); if (r instanceof Number n) return n.doubleValue(); } catch (ClassCastException e) { try { var f = ForgeConfigSpec.ConfigValue.class.getDeclaredField("cachedValue"); f.setAccessible(true); if (f.get(v) instanceof Number n) return n.doubleValue(); } catch (Throwable ignored) {} } catch (Throwable ignored) {} return def; }

    static {
        PhraseManager.loadDefaults();
        ForgeConfigSpec.Builder commonBuilder = new ForgeConfigSpec.Builder();
        COMMON = new Common(commonBuilder);
        COMMON_SPEC = commonBuilder.build();

        ForgeConfigSpec.Builder clientBuilder = new ForgeConfigSpec.Builder();
        CLIENT = new Client(clientBuilder);
        CLIENT_SPEC = clientBuilder.build();
    }

    public static class Common {
        public final ForgeConfigSpec.BooleanValue firstDiscovery;
        public final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> mutedDimensions, mutedNearbyEntities;
        public final ForgeConfigSpec.IntValue hearRadius, globalCombatCooldownMs, globalPeaceCooldownMs, globalReplyCooldownMs, replyDelayMinMs, replyDelayMaxMs;
        public final ForgeConfigSpec.BooleanValue treatAllPlayersAsAllies, enableMultiplayerReplies, allowCustomVoicesOnServer, chatSpeechMode;
        public final ForgeConfigSpec.BooleanValue allowUnderwaterSpeechWithoutScuba;
        public final Map<String, ForgeConfigSpec.BooleanValue> triggerEnabled = new HashMap<>();
        public final Map<String, ForgeConfigSpec.DoubleValue> triggerChances = new HashMap<>();
        public final Map<String, ForgeConfigSpec.IntValue> triggerCooldowns = new HashMap<>();

        public Common(ForgeConfigSpec.Builder builder) {
            builder.translation("dialogues.config.category.general").push("general");
            firstDiscovery = builder.translation("dialogues.config.firstDiscovery").define("firstDiscovery", true);
            mutedDimensions = builder.translation("dialogues.config.mutedDimensions").defineListAllowEmpty("mutedDimensions", java.util.List.of(), o -> o instanceof String);
            mutedNearbyEntities = builder.translation("dialogues.config.mutedNearbyEntities").defineListAllowEmpty("mutedNearbyEntities", java.util.List.of(), o -> o instanceof String);
            hearRadius = builder.translation("dialogues.config.hearRadius").defineInRange("hearRadius", 24, 1, 64);
            globalCombatCooldownMs = builder.translation("dialogues.config.globalCombatCooldownMs").defineInRange("globalCombatCooldownMs", 12000, 0, 120000);
            globalPeaceCooldownMs = builder.translation("dialogues.config.globalPeaceCooldownMs").defineInRange("globalPeaceCooldownMs", 28000, 0, 120000);
            globalReplyCooldownMs = builder.translation("dialogues.config.globalReplyCooldownMs").defineInRange("globalReplyCooldownMs", 3000, 0, 120000);
            treatAllPlayersAsAllies = builder.translation("dialogues.config.treatAllPlayersAsAllies").define("treatAllPlayersAsAllies", true);
            enableMultiplayerReplies = builder.translation("dialogues.config.enableMultiplayerReplies").define("enableMultiplayerReplies", true);
            replyDelayMinMs = builder.translation("dialogues.config.replyDelayMinMs").defineInRange("replyDelayMinMs", 1500, 500, 10000);
            replyDelayMaxMs = builder.translation("dialogues.config.replyDelayMaxMs").defineInRange("replyDelayMaxMs", 3500, 500, 15000);
            allowUnderwaterSpeechWithoutScuba = builder.translation("dialogues.config.general.allowUnderwaterSpeechWithoutScuba").define("allowUnderwaterSpeechWithoutScuba", false);
            allowCustomVoicesOnServer = builder.translation("dialogues.config.general.allowCustomVoicesOnServer").define("allowCustomVoicesOnServer", false); chatSpeechMode = builder.translation("dialogues.config.general.chatSpeechMode").define("chatSpeechMode", false);
            builder.pop();
            builder.translation("dialogues.config.category.trigger_enabled").push("trigger_enabled");
            for (String key : getActiveTriggers()) triggerEnabled.put(key, builder.translation("dialogues.config.trigger." + key).define(key, true));
            builder.pop();

            builder.translation("dialogues.config.category.trigger_chances").push("trigger_chances");
            for (String key : getActiveTriggers()) {
                double def = switch (key) {
                    case "discover_item", "discover_mob", "discover_structure", "discover_biome" -> 1.0; case "solo_idle" -> 0.06; case "idle_chat" -> 0.12; case "eat" -> 0.45;
                    case "drink", "fall", "biome_enter", "craft_item", "equip_item", "anvil_use" -> 0.28;
                    case "hurt", "attack", "attack_passive", "victory" -> 0.22;
                    case "loot_chest", "rare_ore", "fishing", "tame" -> 0.35; default -> 0.55;
                };
                triggerChances.put(key, builder.translation("dialogues.config.trigger." + key).defineInRange(key, def, 0.0, 1.0));
            }
            builder.pop();

            builder.translation("dialogues.config.category.trigger_cooldowns").push("trigger_cooldowns");
            for (String key : getActiveTriggers()) {
                int def = switch (key) {
                    case "solo_idle" -> 180000; case "idle_chat" -> 150000;
                    case "totem_last", "totem_used", "ally_death", "ally_kill", "boss_kill" -> 5000;
                    case "low_hp", "call_help", "warden_darkness", "fall" -> 30000; default -> 60000;
                };
                triggerCooldowns.put(key, builder.translation("dialogues.config.trigger." + key).defineInRange(key, def, 0, 300000));
            }
            builder.pop();
        }

        private static final Set<String> DEFAULT_ORES = Set.of("minecraft:diamond_ore", "minecraft:deepslate_diamond_ore", "minecraft:emerald_ore", "minecraft:deepslate_emerald_ore", "minecraft:ancient_debris");
        private static final Set<String> DEFAULT_BOSSES = Set.of("minecraft:ender_dragon", "minecraft:wither", "minecraft:warden", "minecraft:elder_guardian");
        public void refreshCaches() {}
        public boolean isTriggerEnabled(String key) { var v = triggerEnabled.get(key); return v != null && v.get(); }
        public double getChance(String key) { var v = triggerChances.get(key); return v != null ? safeDouble(v, 1.0) : 1.0; }
        public long getCooldownMs(String key) { var v = triggerCooldowns.get(key); return v != null ? safeInt(v, 15000) : 15000L; }
        public boolean isValuableOre(ResourceLocation id) { if (id == null) return false; String s = id.toString().toLowerCase(Locale.ROOT); return DEFAULT_ORES.contains(s) || PhraseManager.hasCustomTarget("rare_ore", id); }
        public boolean isBossEntity(ResourceLocation id) { if (id == null) return false; String s = id.toString().toLowerCase(Locale.ROOT); return DEFAULT_BOSSES.contains(s) || PhraseManager.hasCustomTarget("boss_kill", id); }
    }

    public static class Client {
        public final ForgeConfigSpec.BooleanValue muteInCutscenes, subtitlesWithHiddenHud;
        public final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> muteScreens;
        public static final boolean TEXT_ANIMATOR_LOADED = ModList.get().isLoaded("textanimator");
        public final ForgeConfigSpec.BooleanValue enableInSingleplayer, enableInMultiplayer, allowNetworkCustomVoices, enableWorldSubtitles;
        public final ForgeConfigSpec.EnumValue<VoiceType> voiceType;
        public final ForgeConfigSpec.DoubleValue voicePitch, voiceVolume, worldSubtitleHeight, worldSubtitleScale;
        public final ForgeConfigSpec.IntValue typingSpeedTicks, soundEveryNChars, stayDurationTicks, worldSubtitleDistance, ownSubtitleOffsetY;
        public final ForgeConfigSpec.ConfigValue<String> subtitleColor;
        public final ForgeConfigSpec.EnumValue<TextAnimationType> textAnimation;
        private volatile int cachedRgb = 0xFFFFFF;

        public Client(ForgeConfigSpec.Builder builder) {
            builder.translation("dialogues.config.category.general").push("general");
            muteInCutscenes = builder.translation("dialogues.config.muteInCutscenes").define("muteInCutscenes", true);
            subtitlesWithHiddenHud = builder.translation("dialogues.config.subtitlesWithHiddenHud").define("subtitlesWithHiddenHud", true);
            muteScreens = builder.translation("dialogues.config.muteScreens").defineListAllowEmpty("muteScreens", java.util.List.of(), o -> o instanceof String);
            enableInSingleplayer = builder.translation("dialogues.config.enableInSingleplayer").define("enableInSingleplayer", true);
            enableInMultiplayer = builder.translation("dialogues.config.enableInMultiplayer").define("enableInMultiplayer", true);
            builder.pop();

            builder.translation("dialogues.config.category.voice").push("voice");
            voiceType = builder.translation("dialogues.config.voiceType").defineEnum("voiceType", VoiceType.AUTO);
            allowNetworkCustomVoices = builder.translation("dialogues.config.allowNetworkCustomVoices").define("allowNetworkCustomVoices", false);
            voicePitch = builder.translation("dialogues.config.voicePitch").defineInRange("voicePitch", 1.0, 0.0, 1.5);
            voiceVolume = builder.translation("dialogues.config.voiceVolume").defineInRange("voiceVolume", 0.8, 0.0, 2.0);
            typingSpeedTicks = builder.translation("dialogues.config.typingSpeedTicks").defineInRange("typingSpeedTicks", 1, 1, 10);
            soundEveryNChars = builder.translation("dialogues.config.soundEveryNChars").defineInRange("soundEveryNChars", 2, 1, 10);
            builder.pop();

            builder.translation("dialogues.config.category.subtitles").push("subtitles");
            stayDurationTicks = builder.translation("dialogues.config.stayDurationTicks").defineInRange("stayDurationTicks", 50, 5, 200);
            subtitleColor = builder.translation("dialogues.config.subtitleColor").define("subtitleColor", "#FFFFFF", Client::isValidHex);
            textAnimation = TEXT_ANIMATOR_LOADED ? builder.translation("dialogues.config.subtitles.textAnimation").defineEnum("textAnimation", TextAnimationType.NONE) : null;
            enableWorldSubtitles = builder.translation("dialogues.config.enableWorldSubtitles").define("enableWorldSubtitles", true);
            worldSubtitleHeight = builder.translation("dialogues.config.worldSubtitleHeight").defineInRange("worldSubtitleHeight", 0.55, 0.0, 1.5);
            worldSubtitleScale = builder.translation("dialogues.config.worldSubtitleScale").defineInRange("worldSubtitleScale", 1.0, 0.5, 2.0);
            worldSubtitleDistance = builder.translation("dialogues.config.worldSubtitleDistance").defineInRange("worldSubtitleDistance", 24, 4, 64);
            ownSubtitleOffsetY = builder.translation("dialogues.config.ownSubtitleOffsetY").defineInRange("ownSubtitleOffsetY", 0, -50, 100);
            builder.pop();
        }

        public static boolean isValidHex(Object obj) {
            if (!(obj instanceof String s)) return false;
            String clean = s.trim();
            if (clean.startsWith("#")) clean = clean.substring(1);
            if (clean.length() != 6) return false;
            for (int i = 0; i < 6; i++) {
                char c = clean.charAt(i);
                if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'))) return false;
            }
            return true;
        }

        public void refreshCaches() {
            String hex = subtitleColor.get();
            if (isValidHex(hex)) {
                String clean = hex.trim();
                if (clean.startsWith("#")) clean = clean.substring(1);
                cachedRgb = Integer.parseInt(clean, 16) & 0xFFFFFF;
            } else cachedRgb = 0xFFFFFF;
        }

        private String cachedHex;
        public int getSubtitleRgb() {
            String hex = subtitleColor.get();
            if (!hex.equals(cachedHex)) { cachedHex = hex; refreshCaches(); }
            return cachedRgb;
        }
        public TextAnimationType getTextAnimation() { return (!TEXT_ANIMATOR_LOADED || textAnimation == null) ? TextAnimationType.NONE : textAnimation.get(); }
    }
}
