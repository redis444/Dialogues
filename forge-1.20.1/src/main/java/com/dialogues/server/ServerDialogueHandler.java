package com.dialogues.server;

import com.dialogues.DialoguesMod;
import com.dialogues.config.DialoguesConfig;
import com.dialogues.network.ModNetwork;
import com.dialogues.network.ServerBroadcastPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.AnimalTameEvent;
import net.minecraftforge.event.entity.living.LivingBreatheEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingUseTotemEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.ItemFishedEvent;
import net.minecraftforge.event.entity.player.AnvilRepairEvent;
import net.minecraftforge.event.entity.player.PlayerDestroyItemEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(modid = DialoguesMod.MOD_ID)
public class ServerDialogueHandler {
    private static volatile int lastObservedTick = -1;
    private static volatile long lastTickAdvanceMs = 0L;
    private static volatile boolean wasPublished = false;
    private static volatile long lanGraceUntilMs = 0L;
    private static final Map<UUID, Long> LAST_CHECKED_POS = new ConcurrentHashMap<>();
    private static final Map<UUID, java.util.Deque<ResourceLocation>> RECENT_BIOMES = new ConcurrentHashMap<>();

    private static boolean isServerPaused(MinecraftServer server) {
        if (server == null || !server.isRunning()) return true;
        if (server.isPublished() && !wasPublished) {
            wasPublished = true;
            lanGraceUntilMs = System.currentTimeMillis() + 20000L;
        }
        if (server.isDedicatedServer() || server.isPublished()) return false;
        int curTick = server.getTickCount();
        long now = System.currentTimeMillis();
        if (curTick != lastObservedTick) {
            lastObservedTick = curTick;
            lastTickAdvanceMs = now;
            return false;
        }
        return (now - lastTickAdvanceMs) > 150L;
    }

    private static volatile int serverSessionId = 0;

    private record PlayerProfile(String voiceType, float voicePitch, String lang) {}

    private static class VialImpact {
        final UUID throwerUuid;
        final ResourceLocation dim;
        final double x, y, z;
        final long expiresAtMs;
        volatile boolean revivedSomeone = false;

        VialImpact(UUID throwerUuid, ResourceLocation dim, double x, double y, double z, long expiresAtMs) {
            this.throwerUuid = throwerUuid; this.dim = dim; this.x = x; this.y = y; this.z = z; this.expiresAtMs = expiresAtMs;
        }
    }
    private static final boolean COLD_SWEAT_LOADED = ModList.get().isLoaded("cold_sweat");
    private static final boolean THIRST_MOD_LOADED = ModList.get().isLoaded("thirst");
    private static final boolean VIAL_MOD_LOADED = ModList.get().isLoaded("vialofrevival");
    private static final boolean HANDOVER_MOD_LOADED = ModList.get().isLoaded("handoveryouritems");
    private static final boolean SCUBA_MOD_LOADED = ModList.get().isLoaded("scuba_gear");

    private static volatile Item cachedScubaHelmet = null;
    private static boolean scubaItemChecked = false;

    private static final PlayerProfile DEFAULT_PROFILE = new PlayerProfile("auto", 0.0f, "en");
    private static final Map<UUID, PlayerProfile> playerProfiles = new ConcurrentHashMap<>();
    private static final Map<UUID, byte[]> playerCustomSounds = new ConcurrentHashMap<>();
    private static final Map<UUID, Map<String, Long>> playerCooldowns = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, String> weatherStateByDim = new ConcurrentHashMap<>();
    private static final Map<String, String> raidStateById = new ConcurrentHashMap<>();
    private static final List<VialImpact> recentVialImpacts = new ArrayList<>();

    private static final Map<UUID, Long> GROUP_BANTER_CD = new ConcurrentHashMap<>(); private static final Map<ResourceLocation, Long> WORLD_BANTER_LOCK_UNTIL = new ConcurrentHashMap<>();
    public static final ResourceLocation BANTER_MARKER = new ResourceLocation(DialoguesMod.MOD_ID, "banter");
    private static volatile int LAST_BANTER_TOPIC = -1;
    private static final Map<UUID, Integer> ACTIVE_BANTER_TOPIC = new ConcurrentHashMap<>();
    private record BanterSession(int id, net.minecraft.resources.ResourceKey<Level> dim, List<UUID> participants, UUID expectedSpeaker, int topicIdx, int nextTurn, int maxTurns, double maxDistSq, long expiresAtMs) {}
    private static final Map<UUID, BanterSession> ACTIVE_BANTERS = new ConcurrentHashMap<>();
    private static int banterSeq = 0;
    private static final Set<UUID> WAS_IN_DARKNESS = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> WAS_STUCK = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> IGNORE_EQUIP_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> IGNORE_ENV_UNTIL = new ConcurrentHashMap<>();

    private static void scheduleOnServerThread(MinecraftServer server, long delayMs, Runnable task) {
        if (server == null || !server.isRunning()) return;
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            if (server.isRunning()) task.run();
        }, java.util.concurrent.CompletableFuture.delayedExecutor(delayMs, TimeUnit.MILLISECONDS, server));
    }


    private static final Set<String> VALID_VOICES = Set.of("auto", "harp", "flute", "guitar", "xylophone", "banjo", "bass");
    private static final Set<String> VALID_LANGS = Set.of("en", "ru", "es");

    private static final Set<String> COMBAT_KEYS = Set.of(
            "totem_last", "totem_used", "low_hp", "call_help", "hurt", "fall", "fire",
            "explosion", "magic", "attack", "attack_passive", "sniper_hit", "friendly_fire_attack", "friendly_fire_hurt",
            "victory", "boss_kill", "item_broken", "ally_death", "ally_kill", "vial_revive",
            "raid_start", "raid_start_solo", "raid_victory", "raid_victory_solo", "raid_defeat", "raid_defeat_solo"
    );

    public static final Set<String> URGENT_KEYS = Set.of("hurt", "fall", "fire", "explosion", "magic", "poison", "friendly_fire_hurt", "warden_darkness"), CRITICAL_KEYS = Set.of(
            "totem_last", "totem_used", "low_hp", "call_help", "ally_death", "ally_kill",
            "vial_revive", "raid_start", "raid_start_solo", "raid_victory", "raid_victory_solo", "raid_defeat", "raid_defeat_solo"
    );

    private static final Map<String, String> REPLY_TRIGGERS = Map.ofEntries(
            Map.entry("hurt", "reply_hurt"), Map.entry("low_hp", "reply_low_hp"), Map.entry("call_help", "reply_help"),
            Map.entry("rare_ore", "reply_rare_ore"), Map.entry("boss_kill", "reply_boss_kill"),
            Map.entry("totem_used", "reply_totem"), Map.entry("totem_last", "reply_totem_last"),
            Map.entry("handover_give", "reply_handover"), Map.entry("attack_passive", "reply_attack_passive"),
            Map.entry("dimension_overworld", "reply_dimension_overworld"), Map.entry("raid_start", "reply_raid_start"),
            Map.entry("raid_victory", "reply_raid_victory"), Map.entry("equip_item", "reply_equip_item")
    );

    private static final Set<String> BAD_FOOD_IDS = Set.of(
            "minecraft:rotten_flesh", "minecraft:spider_eye", "minecraft:poisonous_potato", "minecraft:pufferfish",
            "minecraft:chicken", "minecraft:beef", "minecraft:porkchop", "minecraft:mutton", "minecraft:rabbit", "minecraft:cod", "minecraft:salmon"
    );
    public static boolean hasScubaHelmetEquipped(Player player) {
        if (!SCUBA_MOD_LOADED || player == null) return false;
        if (!scubaItemChecked) {
            scubaItemChecked = true;
            cachedScubaHelmet = ForgeRegistries.ITEMS.getValue(new ResourceLocation("scuba_gear", "scuba_helmet"));
        }
        if (cachedScubaHelmet == null || cachedScubaHelmet == Items.AIR) return false;
        return player.getItemBySlot(EquipmentSlot.HEAD).is(cachedScubaHelmet);
    }

    public static boolean canSpeakUnderwater(Player player) {
        if (!player.isEyeInFluidType(ForgeMod.WATER_TYPE.get())) return true;
        if (DialoguesConfig.COMMON.allowUnderwaterSpeechWithoutScuba.get()) return true;
        return hasScubaHelmetEquipped(player);
    }

    private static boolean areAllies(Player a, Player b) {
        if (a == null || b == null || a.getUUID().equals(b.getUUID())) return false;
        if (a.isAlliedTo(b)) return true;
        return DialoguesConfig.COMMON.treatAllPlayersAsAllies.get() && a.getTeam() == null && b.getTeam() == null;
    }

    private static boolean hasAnyNearbyPlayer(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        double radius = DialoguesConfig.safeDouble(DialoguesConfig.COMMON.hearRadius, 24.0) * 1.5;
        double radiusSq = radius * radius;
        for (ServerPlayer other : level.players()) {
            if (other != player && other.isAlive() && !other.isSpectator() && player.distanceToSqr(other) <= radiusSq) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasNearbyAlly(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        double radius = DialoguesConfig.safeDouble(DialoguesConfig.COMMON.hearRadius, 24.0);
        double radiusSq = radius * radius;
        for (ServerPlayer other : level.players()) {
            if (other != player && other.isAlive() && !other.isCreative() && !other.isSpectator()
                    && canSpeakUnderwater(other) && areAllies(player, other) && player.distanceToSqr(other) <= radiusSq) {
                return true;
            }
        }
        return false;
    }

    private static void tryTriggerHelpOrSelf(ServerPlayer player, String fallbackKey) {
        if (player == null || !player.isAlive()) return;
        if (hasNearbyAlly(player) && DialoguesConfig.COMMON.isTriggerEnabled("call_help")
                && isOffCooldown(player, "call_help", DialoguesConfig.COMMON.getCooldownMs("call_help"))) {
            tryTriggerDialogue(player, "call_help");
            return;
        }
        tryTriggerDialogue(player, fallbackKey);
    }

    private static volatile Boolean lastBroadcastChatMode = null; public static void clearAllCustomSounds() { playerCustomSounds.clear(); } public static void syncChatSpeechMode(MinecraftServer srv) { boolean on = DialoguesConfig.COMMON.chatSpeechMode.get(); lastBroadcastChatMode = on; if (on) { ACTIVE_BANTERS.clear(); ACTIVE_BANTER_TOPIC.clear(); WORLD_BANTER_LOCK_UNTIL.clear(); } if (srv != null) { for (ServerPlayer sp : srv.getPlayerList().getPlayers()) ModNetwork.sendToPlayer(sp, new ServerBroadcastPacket("__chat_mode__", sp.getUUID(), "auto", 1.0f, on ? "1" : "0", null, 0)); } }
    public static void updatePlayerCustomSound(ServerPlayer sender, byte[] oggData) {
        if (sender == null || !DialoguesConfig.COMMON.allowCustomVoicesOnServer.get() || !canTrigger(sender, "custom_sound_sync", 5000L)) return;
        UUID id = sender.getUUID();
        boolean valid = com.dialogues.util.OggValidation.isValidOggHeader(oggData);
        if (valid ? java.util.Arrays.equals(oggData, playerCustomSounds.get(id)) : !playerCustomSounds.containsKey(id)) return;
        byte[] payload = valid ? oggData : new byte[0];
        if (valid) playerCustomSounds.put(id, payload);
        else playerCustomSounds.remove(id);
        if (sender.getServer() != null) {
            var pkt = new com.dialogues.network.ServerCustomSoundPacket(id, payload);
            for (ServerPlayer other : sender.getServer().getPlayerList().getPlayers()) {
                if (!other.getUUID().equals(id)) ModNetwork.sendToPlayer(other, pkt);
            }
        }
    }

    private static void syncQuietEnvironment(ServerPlayer p, long graceMs) {
        if (p == null) return;
        UUID id = p.getUUID(); long now = System.currentTimeMillis();
        IGNORE_EQUIP_UNTIL.put(id, now + graceMs); IGNORE_ENV_UNTIL.put(id, now + graceMs);
        LAST_CHECKED_POS.put(id, p.blockPosition().asLong()); LAST_PLAYER_HUNGER.put(id, p.getFoodData().getFoodLevel());
        p.level().getBiome(p.blockPosition()).unwrapKey().ifPresent(bk -> {
            java.util.Deque<ResourceLocation> h = RECENT_BIOMES.computeIfAbsent(id, k -> new java.util.ArrayDeque<>(4));
            if (!h.contains(bk.location())) { if (h.size() >= 4) h.removeFirst(); h.addLast(bk.location()); }
        });
        ServerLevel sl = p.serverLevel(); BlockState st = sl.getBlockState(p.blockPosition());
        if (st.is(Blocks.COBWEB) || st.is(Blocks.SWEET_BERRY_BUSH)) WAS_STUCK.add(id); else WAS_STUCK.remove(id);
        boolean canBeDark = !sl.dimensionType().hasCeiling() && !sl.dimensionType().hasFixedTime();
        if (canBeDark && !p.hasEffect(MobEffects.NIGHT_VISION) && sl.getBrightness(LightLayer.BLOCK, p.blockPosition()) <= 4 && sl.getBrightness(LightLayer.SKY, p.blockPosition()) <= 4) WAS_IN_DARKNESS.add(id); else WAS_IN_DARKNESS.remove(id);
    }

    private static void tryMatchVialRevive(ServerPlayer revived) {
        if (!VIAL_MOD_LOADED || revived == null) return;
        long now = System.currentTimeMillis(); ResourceLocation dim = revived.level().dimension().location(); UUID reviverUuid = null;
        synchronized (recentVialImpacts) {
            recentVialImpacts.removeIf(v -> now >= v.expiresAtMs);
            VialImpact best = null; double bestDistSq = 400.0;
            for (VialImpact impact : recentVialImpacts) {
                if (impact.revivedSomeone || !impact.dim.equals(dim) || impact.throwerUuid.equals(revived.getUUID())) continue;
                double dx = revived.getX() - impact.x, dy = revived.getY() - impact.y, dz = revived.getZ() - impact.z;
                double dSq = dx * dx + dy * dy + dz * dz;
                if (dSq <= bestDistSq) { bestDistSq = dSq; best = impact; }
            }
            if (best != null) { best.revivedSomeone = true; reviverUuid = best.throwerUuid; recentVialImpacts.remove(best); }
        }
        if (reviverUuid != null && revived.getServer() != null) {
            ServerPlayer reviver = revived.getServer().getPlayerList().getPlayer(reviverUuid);
            if (reviver != null && reviver.isAlive() && reviver.level() == revived.level()) tryTriggerDialogue(reviver, "vial_revive");
        }
    }
    @SubscribeEvent
    public static void onPlayerLoginSyncSounds(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer joined)) return;
        syncQuietEnvironment(joined, 3500L); ModNetwork.sendToPlayer(joined, new ServerBroadcastPacket("__chat_mode__", joined.getUUID(), "auto", 1.0f, DialoguesConfig.COMMON.chatSpeechMode.get() ? "1" : "0", null, 0));
        commitCooldown(joined, "solo_idle", 45000L);
        commitCooldown(joined, "idle_chat", 30000L);
        if (joined.getServer() != null) {
            for (ServerPlayer sp : joined.getServer().getPlayerList().getPlayers()) {
                commitCooldown(sp, "solo_idle", 30000L);
            }
        }
        for (var entry : playerCustomSounds.entrySet()) {
            if (!entry.getKey().equals(joined.getUUID())) {
                ModNetwork.sendToPlayer(joined, new com.dialogues.network.ServerCustomSoundPacket(entry.getKey(), entry.getValue()));
            }
        }
    }
    public static void updatePlayerProfile(ServerPlayer sender, String voiceType, float voicePitch, String lang) {
        if (sender == null || !canTrigger(sender, "voice_sync", 500L)) return;
        String cleanType = (voiceType != null) ? voiceType.toLowerCase(Locale.ROOT).trim() : "auto";
        if (!VALID_VOICES.contains(cleanType)) cleanType = "auto";
        float cleanPitch = (Float.isNaN(voicePitch) || Float.isInfinite(voicePitch)) ? 0.0f : Math.max(0.0f, Math.min(1.5f, voicePitch));
        String cleanLang = (lang != null) ? lang.toLowerCase(Locale.ROOT).trim() : "en";
        if (!VALID_LANGS.contains(cleanLang)) cleanLang = "en";
        playerProfiles.put(sender.getUUID(), new PlayerProfile(cleanType, cleanPitch, cleanLang));
        if (DialoguesConfig.COMMON.allowCustomVoicesOnServer.get() && canTrigger(sender, "pull_remote_sounds", 3000L)) {
            for (var entry : playerCustomSounds.entrySet()) {
                if (!entry.getKey().equals(sender.getUUID())) {
                    ModNetwork.sendToPlayer(sender, new com.dialogues.network.ServerCustomSoundPacket(entry.getKey(), entry.getValue()));
                }
            }
        }
    }

    private static boolean hasUnopenedLootTable(RandomizableContainerBlockEntity container) {
        return container.saveWithoutMetadata().contains("LootTable");
    }

    public static boolean isOffCooldown(Player player, String category, long cooldownMs) {
        if (cooldownMs <= 0) return true;
        Map<String, Long> map = playerCooldowns.get(player.getUUID());
        if (map == null) return true;
        Long until = map.get(category);
        return until == null || System.currentTimeMillis() >= until;
    }

    public static void commitCooldown(Player player, String category, long cooldownMs) {
        if (cooldownMs <= 0) return;
        playerCooldowns.computeIfAbsent(player.getUUID(), k -> new ConcurrentHashMap<>()).put(category, System.currentTimeMillis() + cooldownMs);
    }

    public static boolean canTrigger(Player player, String category, long cooldownMs) {
        if (isOffCooldown(player, category, cooldownMs)) { commitCooldown(player, category, cooldownMs); return true; }
        return false;
    }
    private static final Set<String> THOUGHT_KEYS = Set.of(
            "thought_hostile", "thought_passive", "thought_boss", "thought_ally",
            "thought_weapon", "thought_armor", "thought_food", "thought_tool", "thought_item"
    );

    public static void handleThoughtRequest(ServerPlayer sender, String category, ResourceLocation targetId, UUID allyUuid) {
        if ("__banter_done__".equals(category) && sender != null) {
            BanterSession bs = ACTIVE_BANTERS.get(sender.getUUID());
            if (bs != null && bs.expectedSpeaker().equals(sender.getUUID()) && System.currentTimeMillis() <= bs.expiresAtMs()) {
                ACTIVE_BANTERS.remove(sender.getUUID());
                scheduleBanterTurn(sender.getServer(), bs.dim(), bs.participants(), sender.getUUID(), bs.topicIdx(), bs.nextTurn(), bs.maxTurns(), bs.maxDistSq(), 500L);
            }
            return;
        }
        if (DialoguesConfig.COMMON.chatSpeechMode.get()) return; if (sender == null || sender.isCreative() || sender.isSpectator() || !sender.isAlive() || !canSpeakUnderwater(sender) || DialogueMute.isMuted(sender)) return;
        if (!THOUGHT_KEYS.contains(category)) return;
        if (!canTrigger(sender, "thought_manual", 5000L)) return;

        PlayerProfile profile = playerProfiles.getOrDefault(sender.getUUID(), DEFAULT_PROFILE);
        int phraseIndex = ThreadLocalRandom.current().nextInt(10000);
        String text = com.dialogues.config.PhraseManager.pickPhrase(profile.lang, category, "default", targetId, phraseIndex);
        if (text == null || text.isBlank()) return;
        if ("thought_ally".equals(category)) WORLD_BANTER_LOCK_UNTIL.put(sender.serverLevel().dimension().location(), System.currentTimeMillis() + 5000L);
        ModNetwork.sendToPlayer(sender, new ServerBroadcastPacket("__raw__", sender.getUUID(), profile.voiceType, profile.voicePitch, text, null, 0));
    }
    public static boolean forceTriggerDialogue(ServerPlayer sender, String key, ResourceLocation targetId) {
        if (sender == null || key == null || key.isBlank()) return false;
        ServerLevel level = sender.serverLevel();
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) return false;
        double radius = DialoguesConfig.safeDouble(DialoguesConfig.COMMON.hearRadius, 24.0);
        double radiusSq = radius * radius;
        PlayerProfile profile = playerProfiles.getOrDefault(sender.getUUID(), DEFAULT_PROFILE);
        int phraseIndex = ThreadLocalRandom.current().nextInt(10000);
        boolean isBanterTurn = "idle_chat".equals(key) || "banter_step_2".equals(key) || "banter_step_3".equals(key) || "banter_step_4".equals(key);
        ResourceLocation marker = isBanterTurn ? BANTER_MARKER : null;
        final int finalPhraseIndex = phraseIndex;
        Map<String, ServerBroadcastPacket> byLang = new java.util.HashMap<>(2);
        for (ServerPlayer p : players) {
            if (Math.abs(p.getX() - sender.getX()) <= radius && Math.abs(p.getZ() - sender.getZ()) <= radius && p.distanceToSqr(sender) <= radiusSq) {
                if (p.getTags().contains("dialogues_mute")) continue; String rLang = playerProfiles.getOrDefault(p.getUUID(), DEFAULT_PROFILE).lang;
                ServerBroadcastPacket pkt = byLang.computeIfAbsent(rLang, l -> { String txt = com.dialogues.config.PhraseManager.pickPhrase(l, key.trim(), "default", targetId, phraseIndex); return (txt == null || txt.isBlank()) ? null : new ServerBroadcastPacket("__raw__", sender.getUUID(), profile.voiceType, profile.voicePitch, txt, marker, CRITICAL_KEYS.contains(key.trim()) ? 3 : URGENT_KEYS.contains(key.trim()) ? 2 : 1); });
                if (pkt != null) ModNetwork.sendToPlayer(p, pkt);
            }
        }
        return true;
    }

    public static boolean forceTriggerCustomText(ServerPlayer sender, String rawText) {
        if (sender == null || rawText == null || rawText.isBlank()) return false;
        String clean = rawText.trim();
        if (clean.length() > 240) clean = clean.substring(0, 240);
        ServerLevel level = sender.serverLevel();
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) return false;
        double radius = DialoguesConfig.safeDouble(DialoguesConfig.COMMON.hearRadius, 24.0);
        double radiusSq = radius * radius;
        PlayerProfile profile = playerProfiles.getOrDefault(sender.getUUID(), DEFAULT_PROFILE);
        ServerBroadcastPacket packet = new ServerBroadcastPacket("__raw__", sender.getUUID(), profile.voiceType, profile.voicePitch, clean, null, 0);
        for (ServerPlayer p : players) {
            if (Math.abs(p.getX() - sender.getX()) <= radius && Math.abs(p.getZ() - sender.getZ()) <= radius && p.distanceToSqr(sender) <= radiusSq) {
                ModNetwork.sendToPlayer(p, packet);
            }
        }
        return true;
    }

    @SubscribeEvent
    public static void onTargetBlockHit(net.minecraftforge.event.entity.ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow) || arrow.level().isClientSide()) return;
        if (!(arrow.getOwner() instanceof ServerPlayer shooter)) return;
        if (!(event.getRayTraceResult() instanceof net.minecraft.world.phys.BlockHitResult hit)) return;
        if (!arrow.level().getBlockState(hit.getBlockPos()).is(net.minecraft.world.level.block.Blocks.TARGET)) return;
        if (shooter.distanceToSqr(hit.getLocation()) < 256.0) return;
        tryTriggerDialogue(shooter, "sniper_hit");
    }

    static boolean canEnter(ServerPlayer p, String key) {
        return !DialoguesConfig.COMMON.isTriggerEnabled(key) || isOffCooldown(p, key, DialoguesConfig.COMMON.getCooldownMs(key)) && isOffCooldown(p, "global_peace", DialoguesConfig.safeInt(DialoguesConfig.COMMON.globalPeaceCooldownMs, 28) * 1000L);
    }

    static boolean firstReady(ServerPlayer p) {
        if (!canSpeakUnderwater(p) || !isOffCooldown(p, "first_time", 5000L)) return false;
        commitCooldown(p, "first_time", 5000L);
        return true;
    }

    public static void tryTriggerDialogue(ServerPlayer sender, String key) {
        tryTriggerDialogue(sender, key, null);
    }

    public static void tryTriggerDialogue(ServerPlayer sender, String key, ResourceLocation targetId) {
        if (DialoguesConfig.COMMON.chatSpeechMode.get()) return; if (sender == null || sender.isCreative() || sender.isSpectator() || !canSpeakUnderwater(sender) || DialogueMute.isMuted(sender)) return;
        boolean isTotem = "totem_used".equals(key) || "totem_last".equals(key);
        if (!isTotem && (!sender.isAlive() || sender.isDeadOrDying())) return;

        boolean isBanterStep = key.startsWith("banter_step_");
        if (!isBanterStep && !DialoguesConfig.COMMON.isTriggerEnabled(key)) return;
        if ("solo_idle".equals(key) && hasAnyNearbyPlayer(sender)) return;
        if ("idle_chat".equals(key) && (System.currentTimeMillis() < GROUP_BANTER_CD.getOrDefault(sender.getUUID(), 0L) || System.currentTimeMillis() < WORLD_BANTER_LOCK_UNTIL.getOrDefault(sender.serverLevel().dimension().location(), 0L))) {
            return;
        }
        String baseConfigKey = isBanterStep ? "idle_chat" : key;

        if (!isBanterStep) {
            long personalCd = DialoguesConfig.COMMON.getCooldownMs(baseConfigKey);
            if (!isOffCooldown(sender, baseConfigKey, personalCd)) return;

            boolean isReply = baseConfigKey.startsWith("reply_");
            long globalReplyCd = (DialoguesConfig.safeInt(DialoguesConfig.COMMON.globalReplyCooldownMs, 3) * 1000);
            if (isReply && !isOffCooldown(sender, "global_reply", globalReplyCd)) return;

            double chance = DialoguesConfig.COMMON.getChance(baseConfigKey);
            if (chance <= 0.0 || (chance < 1.0 && ThreadLocalRandom.current().nextDouble() >= chance)) return;

            boolean isCombat = COMBAT_KEYS.contains(baseConfigKey);
            String globalChannel = isCombat ? "global_combat" : "global_peace";
            long globalCd = isCombat ? (DialoguesConfig.safeInt(DialoguesConfig.COMMON.globalCombatCooldownMs, 12) * 1000) : (DialoguesConfig.safeInt(DialoguesConfig.COMMON.globalPeaceCooldownMs, 28) * 1000);
            boolean isCritical = CRITICAL_KEYS.contains(baseConfigKey);

            if (!isCritical && !isOffCooldown(sender, globalChannel, globalCd)) return;

            commitCooldown(sender, baseConfigKey, personalCd);
            if (isCritical || isCombat) playerCooldowns.computeIfAbsent(sender.getUUID(), k -> new ConcurrentHashMap<>()).merge("solo_idle", System.currentTimeMillis() + 30000L, Math::max);
            if (isReply) commitCooldown(sender, "global_reply", globalReplyCd);
            if (!isCritical) commitCooldown(sender, globalChannel, globalCd);
            if (isCombat) {
                commitCooldown(sender, "idle_chat", 45000L);
                long untilB = System.currentTimeMillis() + 45000L;
                double rSq = DialoguesConfig.safeDouble(DialoguesConfig.COMMON.hearRadius, 24.0) * DialoguesConfig.safeDouble(DialoguesConfig.COMMON.hearRadius, 24.0);
                for (ServerPlayer sp : sender.serverLevel().players()) {
                    if (areAllies(sender, sp) && sp.distanceToSqr(sender) <= rSq) {
                        GROUP_BANTER_CD.put(sp.getUUID(), untilB);
                    }
                }
            }
        }

        ServerLevel level = sender.serverLevel();
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) return;

        double radius = DialoguesConfig.safeDouble(DialoguesConfig.COMMON.hearRadius, 24.0);
        double radiusSq = radius * radius;
        PlayerProfile profile = playerProfiles.getOrDefault(sender.getUUID(), DEFAULT_PROFILE);
        int phraseIndex = isBanterStep ? ACTIVE_BANTER_TOPIC.getOrDefault(sender.getUUID(), ThreadLocalRandom.current().nextInt(10000)) : ThreadLocalRandom.current().nextInt(10000);
        if ("idle_chat".equals(key)) {
            int alliesNear = 0;
            for (ServerPlayer p : players) if (p != sender && p.isAlive() && !p.isCreative() && !p.isSpectator() && canSpeakUnderwater(p) && areAllies(sender, p) && p.distanceToSqr(sender) <= radiusSq) alliesNear++;
            int groupSize = Math.max(2, Math.min(4, alliesNear + 1));
            var matching = com.dialogues.config.PhraseManager.getBanterIndicesForTurns("en", groupSize);
            if (matching.isEmpty()) matching = com.dialogues.config.PhraseManager.getBanterIndicesForTurns("en", 4);
            int topicIdx = matching.isEmpty() ? 0 : matching.get(Math.floorMod(phraseIndex, matching.size()));
            if (matching.size() > 1 && topicIdx == LAST_BANTER_TOPIC) {
                topicIdx = matching.get((matching.indexOf(topicIdx) + 1) % matching.size());
            }
            LAST_BANTER_TOPIC = topicIdx;
            phraseIndex = topicIdx;
            ACTIVE_BANTER_TOPIC.put(sender.getUUID(), topicIdx);
            GROUP_BANTER_CD.put(sender.getUUID(), System.currentTimeMillis() + 45000L);
        }

        boolean isBanterTurn = "idle_chat".equals(key) || "banter_step_2".equals(key) || "banter_step_3".equals(key) || "banter_step_4".equals(key);
        ResourceLocation marker = isBanterTurn ? BANTER_MARKER : null;
        final int finalPhraseIndex = phraseIndex;
        Map<String, ServerBroadcastPacket> byLang = new java.util.HashMap<>(2);
        List<ServerPlayer> nearbyAllies = null;
        String replyKey = DialoguesConfig.COMMON.enableMultiplayerReplies.get() ? REPLY_TRIGGERS.get(key) : null;

        for (ServerPlayer p : players) {
            if (Math.abs(p.getX() - sender.getX()) > radius || Math.abs(p.getZ() - sender.getZ()) > radius) continue;
            if (radiusSq >= p.distanceToSqr(sender)) {
                if (p.getTags().contains("dialogues_mute")) continue; String rLang = playerProfiles.getOrDefault(p.getUUID(), DEFAULT_PROFILE).lang;
                ServerBroadcastPacket pkt = byLang.computeIfAbsent(rLang, l -> { String txt = com.dialogues.config.PhraseManager.pickPhrase(l, key, "default", targetId, finalPhraseIndex); return (txt == null || txt.isBlank()) ? null : new ServerBroadcastPacket("__raw__", sender.getUUID(), profile.voiceType, profile.voicePitch, txt, marker, CRITICAL_KEYS.contains(key) ? 3 : URGENT_KEYS.contains(key) ? 2 : 1); });
                if (pkt != null) ModNetwork.sendToPlayer(p, pkt);
                if (p != sender && p.isAlive() && !p.isCreative() && !p.isSpectator() && canSpeakUnderwater(p) && areAllies(sender, p)) {
                    if (nearbyAllies == null) nearbyAllies = new ArrayList<>();
                    nearbyAllies.add(p);
                }
            }
        }

        if (!DialoguesConfig.COMMON.enableMultiplayerReplies.get() || nearbyAllies == null || nearbyAllies.isEmpty()) return;

        if ("idle_chat".equals(key)) {
            int topicTurns = com.dialogues.config.PhraseManager.getBanterTurnCount("en", phraseIndex);
            int seats = com.dialogues.config.PhraseManager.getBanterPlayers("en", phraseIndex);
            int group = Math.min(nearbyAllies.size() + 1, seats);
            int maxTurns = group < seats ? Math.min(group, topicTurns) : topicTurns;
            if (maxTurns >= 2) {
                List<UUID> participants = new ArrayList<>();
                participants.add(sender.getUUID());
                long untilBanter = System.currentTimeMillis() + 45000L;
                for (ServerPlayer ally : nearbyAllies) {
                    if (participants.size() >= group) break;
                    participants.add(ally.getUUID());
                    ACTIVE_BANTER_TOPIC.put(ally.getUUID(), phraseIndex);
                    GROUP_BANTER_CD.put(ally.getUUID(), untilBanter); commitCooldown(ally, "idle_chat", DialoguesConfig.COMMON.getCooldownMs("idle_chat"));
                }
                long banterDurationMs = (maxTurns * (long) Math.max(1500, DialoguesConfig.safeInt(DialoguesConfig.COMMON.replyDelayMaxMs, 3500))) + 30000L; WORLD_BANTER_LOCK_UNTIL.put(level.dimension().location(), System.currentTimeMillis() + banterDurationMs); long nowB = System.currentTimeMillis(); ACTIVE_BANTERS.values().removeIf(s -> nowB > s.expiresAtMs() || s.participants().contains(sender.getUUID())); ACTIVE_BANTERS.put(sender.getUUID(), new BanterSession(++banterSeq, level.dimension(), participants, sender.getUUID(), phraseIndex, 2, maxTurns, radiusSq, nowB + 35000L));
            }
        } else if (replyKey != null) {
            ServerPlayer responder = nearbyAllies.get(ThreadLocalRandom.current().nextInt(nearbyAllies.size()));
            scheduleDelayedDialogue(sender.getServer(), level.dimension(), responder.getUUID(), sender.getUUID(), replyKey, targetId, radiusSq);
        }
    }
    private static ServerPlayer pickTurn(List<ServerPlayer> candidates, List<UUID> participants, int turnNumber) {
        for (int offset = 0; offset < participants.size(); offset++) {
            UUID wanted = participants.get((turnNumber - 1 + offset) % participants.size());
            for (ServerPlayer candidate : candidates) if (candidate.getUUID().equals(wanted)) return candidate;
        }
        return candidates.get(0);
    }

    private static void scheduleBanterTurn(MinecraftServer server, net.minecraft.resources.ResourceKey<Level> dimKey, List<UUID> participants,
                                           UUID lastSpeakerUuid, int topicIdx, int turnNumber, int maxTurns, double maxDistSq, long delayMs) {
        if (server == null || turnNumber > maxTurns || participants.size() < 2) return;

        scheduleOnServerThread(server, delayMs, () -> {
            ServerLevel level = server.getLevel(dimKey); if (level == null || !DialoguesConfig.COMMON.isTriggerEnabled("idle_chat")) return;
            ServerPlayer prevSpeaker = level.getServer().getPlayerList().getPlayer(lastSpeakerUuid);
            if (prevSpeaker == null || !prevSpeaker.isAlive() || prevSpeaker.level() != level) return;

            List<ServerPlayer> candidates = new ArrayList<>();
            for (UUID id : participants) {
                if (id.equals(lastSpeakerUuid)) continue;
                ServerPlayer candidate = level.getServer().getPlayerList().getPlayer(id);
                if (candidate != null && candidate.isAlive() && !candidate.isDeadOrDying() && !candidate.isCreative() && !candidate.isSpectator()
                        && candidate.level() == level && canSpeakUnderwater(candidate) && candidate.distanceToSqr(prevSpeaker) <= maxDistSq) {
                    candidates.add(candidate);
                }
            }
            if (candidates.isEmpty()) return;

            ServerPlayer nextSpeaker = pickTurn(candidates, participants, turnNumber);
            AABB box = new AABB(nextSpeaker.getX() - 10, nextSpeaker.getY() - 5, nextSpeaker.getZ() - 10,
                    nextSpeaker.getX() + 10, nextSpeaker.getY() + 5, nextSpeaker.getZ() + 10);
            Monster threat = level.getNearestEntity(Monster.class, TargetingConditions.forNonCombat().ignoreLineOfSight(),
                    nextSpeaker, nextSpeaker.getX(), nextSpeaker.getY(), nextSpeaker.getZ(), box);
            if (threat != null) return;

            ACTIVE_BANTER_TOPIC.put(nextSpeaker.getUUID(), topicIdx);
            tryTriggerDialogue(nextSpeaker, "banter_step_" + turnNumber, null);
            if (turnNumber < maxTurns) ACTIVE_BANTERS.put(nextSpeaker.getUUID(), new BanterSession(++banterSeq, dimKey, participants, nextSpeaker.getUUID(), topicIdx, turnNumber + 1, maxTurns, maxDistSq, System.currentTimeMillis() + 35000L));
        });
    }

    private static void scheduleDelayedDialogue(MinecraftServer server, net.minecraft.resources.ResourceKey<Level> dimKey, UUID responderUuid,
                                                UUID targetUuid, String key, ResourceLocation targetId, double maxDistSq) {
        if (server == null) return;
        int minDelay = Math.max(0, DialoguesConfig.safeInt(DialoguesConfig.COMMON.replyDelayMinMs, 1500));
        int maxDelay = Math.max(minDelay, DialoguesConfig.safeInt(DialoguesConfig.COMMON.replyDelayMaxMs, 3500));
        long delayMs = (minDelay == maxDelay) ? minDelay : ThreadLocalRandom.current().nextLong(minDelay, maxDelay + 1L);

        scheduleOnServerThread(server, delayMs, () -> {
            ServerLevel level = server.getLevel(dimKey); if (level == null) return; ServerPlayer responder = server.getPlayerList().getPlayer(responderUuid);
            if (responder == null || !responder.isAlive() || responder.isDeadOrDying() || responder.level() != level) return;
            if (targetUuid != null) {
                ServerPlayer target = level.getServer().getPlayerList().getPlayer(targetUuid);
                if (target == null || !target.isAlive() || target.isDeadOrDying() || target.level() != level || responder.distanceToSqr(target) > maxDistSq) return;
            }
            tryTriggerDialogue(responder, key, targetId);
        });
    }

    private enum ReflectState { UNINITIALIZED, READY, FAILED }
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    private static volatile ReflectState thirstReflectState = ReflectState.UNINITIALIZED;
    private static Capability<?> serverThirstCap = null;
    private static Method serverGetThirstMethod = null;
    private static final Map<UUID, Integer> LAST_PLAYER_THIRST = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> LAST_PLAYER_HUNGER = new ConcurrentHashMap<>();

    private static volatile ReflectState coldSweatReflectState = ReflectState.UNINITIALIZED;
    private static Method csGetTempMethod = null;
    private static Object csBodyTrait = null;
    private static final Map<UUID, Double> LAST_PLAYER_TEMP = new ConcurrentHashMap<>();

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Double getColdSweatBodyTemp(ServerPlayer player) {
        if (!COLD_SWEAT_LOADED || player == null || coldSweatReflectState == ReflectState.FAILED) return null;
        try {
            if (coldSweatReflectState == ReflectState.UNINITIALIZED) {
                Class<?> tempUtilClass = Class.forName("com.momosoftworks.coldsweat.api.util.Temperature");
                Class<?> traitClass = Class.forName("com.momosoftworks.coldsweat.api.util.Temperature$Trait");
                try {
                    csBodyTrait = Enum.valueOf((Class<Enum>) traitClass, "BODY");
                } catch (IllegalArgumentException e) {
                    csBodyTrait = Enum.valueOf((Class<Enum>) traitClass, "CORE");
                }
                csGetTempMethod = tempUtilClass.getMethod("get", LivingEntity.class, traitClass);
                coldSweatReflectState = ReflectState.READY;
            }
            Object val = csGetTempMethod.invoke(null, player, csBodyTrait);
            return (val instanceof Number n) ? n.doubleValue() : null;
        } catch (Throwable t) {
            coldSweatReflectState = ReflectState.FAILED;
            LOGGER.warn("Dialogues!: Cold Sweat temperature API unavailable, disabling temperature triggers.", t);
            return null;
        }
    }

    private static Integer getServerThirstLevel(ServerPlayer player) {
        if (!THIRST_MOD_LOADED || player == null || thirstReflectState == ReflectState.FAILED) return null;
        try {
            if (thirstReflectState == ReflectState.UNINITIALIZED) {
                Class<?> capsClass = Class.forName("cn.mlus.thirst.foundation.common.capability.ModCapabilities");
                serverThirstCap = (Capability<?>) capsClass.getField("PLAYER_THIRST").get(null);
                if (serverThirstCap == null) throw new IllegalStateException("PLAYER_THIRST capability is null");
                thirstReflectState = ReflectState.READY;
            }
            final Integer[] result = {null};
            player.getCapability(serverThirstCap).ifPresent(cap -> {
                try {
                    if (serverGetThirstMethod == null) {
                        serverGetThirstMethod = cap.getClass().getMethod("getThirst");
                    }
                    Object val = serverGetThirstMethod.invoke(cap);
                    if (val instanceof Number n) result[0] = n.intValue();
                } catch (Throwable t) {
                    thirstReflectState = ReflectState.FAILED;
                    LOGGER.warn("Dialogues!: Thirst capability read failed, disabling thirst triggers.", t);
                }
            });
            return result[0];
        } catch (Throwable t) {
            thirstReflectState = ReflectState.FAILED;
            LOGGER.warn("Dialogues!: Thirst Was Reclaimed API unavailable, disabling thirst triggers.", t);
            return null;
        }
    }
    private static int countServerTotems(Player player) {
        int total = 0;
        for (int i = 0; player.getInventory().getContainerSize() > i; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(Items.TOTEM_OF_UNDYING)) total += stack.getCount();
        }
        return total;
    }

    private static int countItemInInventory(Player player, Item item) {
        int total = 0;
        for (int i = 0; player.getInventory().getContainerSize() > i; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.getItem() == item) total += stack.getCount();
        }
        return total;
    }

    private static boolean isBadFood(ItemStack stack, Player player) {
        if (stack.isEmpty()) return false;
        ResourceLocation regName = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (regName != null) {
            String id = regName.toString();
            if (BAD_FOOD_IDS.contains(id) || id.contains("raw_") || id.contains("rotten")) return true;
        }
        try {
            FoodProperties props = stack.getFoodProperties(player);
            if (props != null) {
                for (var pair : props.getEffects()) {
                    MobEffectInstance inst = pair.getFirst();
                    if (inst != null && !inst.getEffect().isBeneficial()) return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void onServerChat(ServerChatEvent e) { if (e.isCanceled() || !DialoguesConfig.COMMON.chatSpeechMode.get()) return; ServerPlayer s = e.getPlayer(); if (s == null) return; String r = e.getRawText(); if (r == null) return; String t = r.trim(); if (t.isEmpty() || t.startsWith("/")) return; e.setCanceled(true); if (!canTrigger(s, "chat_anti_spam", 300L)) return; String msg = t.length() > 128 ? t.substring(0, 128) : t; double rad = DialoguesConfig.safeDouble(DialoguesConfig.COMMON.hearRadius, 24.0); double rSq = rad * rad; PlayerProfile pr = playerProfiles.getOrDefault(s.getUUID(), DEFAULT_PROFILE); var pkt = new ServerBroadcastPacket("__raw__", s.getUUID(), pr.voiceType, pr.voicePitch, msg, null, 0); for (ServerPlayer p : s.serverLevel().players()) { if (Math.abs(p.getX() - s.getX()) <= rad && Math.abs(p.getZ() - s.getZ()) <= rad && p.distanceToSqr(s) <= rSq) ModNetwork.sendToPlayer(p, pkt); } }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerHandOverInteract(PlayerInteractEvent.EntityInteract event) {
        if (!HANDOVER_MOD_LOADED || event.getLevel().isClientSide()) return;
        if (!(event.getEntity() instanceof ServerPlayer giver) || !(event.getTarget() instanceof ServerPlayer receiver)) return;
        if (giver.getUUID().equals(receiver.getUUID()) || giver.isCreative() || giver.isSpectator() || receiver.isSpectator()) return;

        InteractionHand hand = event.getHand();
        ItemStack beforeStack = giver.getItemInHand(hand);
        if (beforeStack.isEmpty()) return;

        Item itemType = beforeStack.getItem();
        int beforeGiverCount = beforeStack.getCount();
        int beforeReceiverCount = countItemInInventory(receiver, itemType);

        MinecraftServer server = giver.getServer();
        if (server != null) {
            UUID giverId = giver.getUUID();
            UUID receiverId = receiver.getUUID();
            server.execute(() -> {
                ServerPlayer g = server.getPlayerList().getPlayer(giverId);
                ServerPlayer r = server.getPlayerList().getPlayer(receiverId);
                if (g == null || r == null || !g.isAlive() || !r.isAlive()) return;
                ItemStack afterStack = g.getItemInHand(hand);
                int afterGiverCount = (afterStack.getItem() == itemType) ? afterStack.getCount() : 0;
                int afterReceiverCount = countItemInInventory(r, itemType);
                if (afterGiverCount < beforeGiverCount && afterReceiverCount > beforeReceiverCount) {
                    tryTriggerDialogue(g, "handover_give");
                }
            });
        }
    }

    @SubscribeEvent
    public static void onVialProjectileImpact(ProjectileImpactEvent event) {
        if (!VIAL_MOD_LOADED || event.getProjectile().level().isClientSide()) return;
        Projectile proj = event.getProjectile();
        if (!(proj.getOwner() instanceof ServerPlayer thrower)) return;

        ResourceLocation entityId = ForgeRegistries.ENTITY_TYPES.getKey(proj.getType());
        if (entityId != null && "vialofrevival".equals(entityId.getNamespace())) {
            long now = System.currentTimeMillis();
            VialImpact impact = new VialImpact(thrower.getUUID(), proj.level().dimension().location(), proj.getX(), proj.getY(), proj.getZ(), now + 2500L);
            synchronized (recentVialImpacts) {
                recentVialImpacts.removeIf(v -> now >= v.expiresAtMs);
                recentVialImpacts.add(impact);
            }
            MinecraftServer server = thrower.getServer();
            if (server != null) {
                scheduleOnServerThread(server, 2600L, () -> {
                    boolean shouldTriggerMiss;
                    synchronized (recentVialImpacts) {
                        recentVialImpacts.remove(impact);
                        shouldTriggerMiss = !impact.revivedSomeone;
                    }
                    if (shouldTriggerMiss) {
                        ServerPlayer p = server.getPlayerList().getPlayer(impact.throwerUuid);
                        if (p != null && p.isAlive()) tryTriggerDialogue(p, "vial_miss");
                    }
                });
            }
        }
    }
    @SubscribeEvent
    public static void onPlayerGameModeChange(PlayerEvent.PlayerChangeGameModeEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        GameType prev = event.getCurrentGameMode(), next = event.getNewGameMode();
        if ((prev == GameType.CREATIVE || prev == GameType.SPECTATOR) && (next == GameType.SURVIVAL || next == GameType.ADVENTURE)) syncQuietEnvironment(player, 3500L);
        if (prev == GameType.SPECTATOR && (next == GameType.SURVIVAL || next == GameType.ADVENTURE)) tryMatchVialRevive(player);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) { syncQuietEnvironment(player, 3500L); tryMatchVialRevive(player); }
    }
    @SubscribeEvent
    public static void onFoodEaten(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative()) return;
        if (event.getItem().getItem().isEdible()) {
            tryTriggerDialogue(player, isBadFood(event.getItem(), player) ? "eat_bad" : "eat");
        } else if (event.getItem().getUseAnimation() == UseAnim.DRINK) {
            tryTriggerDialogue(player, "drink");
        }
    }

    @SubscribeEvent
    public static void onItemBroken(PlayerDestroyItemEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.isCreative() && event.getOriginal().isDamageableItem()) {
            tryTriggerDialogue(player, "item_broken");
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockBroken(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getPlayer() instanceof ServerPlayer player) || player.isCreative()) return;
        if (!player.hasCorrectToolForDrops(event.getState())) return;
        ResourceLocation blockId = ForgeRegistries.BLOCKS.getKey(event.getState().getBlock());
        if (DialoguesConfig.COMMON.isValuableOre(blockId)) tryTriggerDialogue(player, "rare_ore", blockId);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getUseBlock() == net.minecraftforge.eventbus.api.Event.Result.DENY) return;
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative() || player.isSpectator()) return;
        if (!player.isSecondaryUseActive() && event.getLevel().getBlockEntity(event.getPos()) instanceof RandomizableContainerBlockEntity container && hasUnopenedLootTable(container)) {
            if (event.getLevel().getBlockState(event.getPos()).getBlock() instanceof net.minecraft.world.level.block.ChestBlock && net.minecraft.world.level.block.ChestBlock.isChestBlockedAt(event.getLevel(), event.getPos())) return;
            tryTriggerDialogue(player, "loot_chest");
        }
    }

    @SubscribeEvent
    public static void onItemFished(ItemFishedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.isCreative() && !player.isSpectator() && !event.getDrops().isEmpty()) {
            tryTriggerDialogue(player, "fishing");
        }
    }

    @SubscribeEvent
    public static void onAnimalTame(AnimalTameEvent event) {
        if (event.getTamer() instanceof ServerPlayer player && !player.isCreative()) tryTriggerDialogue(player, "tame");
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        UUID uuid = player.getUUID();
        LAST_PLAYER_TEMP.remove(uuid);
        LAST_PLAYER_THIRST.remove(uuid);
        LAST_PLAYER_HUNGER.remove(uuid);
        RECENT_BIOMES.remove(uuid);
        WAS_IN_DARKNESS.remove(uuid); LAST_CHECKED_POS.remove(uuid);
        WAS_STUCK.remove(uuid); IGNORE_EQUIP_UNTIL.remove(uuid); IGNORE_ENV_UNTIL.remove(uuid);
        IGNORE_EQUIP_UNTIL.put(uuid, System.currentTimeMillis() + 3000L);
        if (player.isCreative() || player.isSpectator()) return;
        ResourceLocation fromDim = event.getFrom().location();
        ResourceLocation toDim = event.getTo().location();
        if (toDim.equals(Level.OVERWORLD.location()) && (fromDim.equals(Level.NETHER.location()) || fromDim.equals(Level.END.location()))) tryTriggerDialogue(player, "dimension_overworld");
        else if (toDim.equals(Level.NETHER.location())) tryTriggerDialogue(player, "dimension_nether");
        else if (toDim.equals(Level.END.location())) tryTriggerDialogue(player, "dimension_end");
    }

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Vec3 pos = event.getExplosion().getPosition();
        for (ServerPlayer p : level.players()) {
            if (!p.isCreative() && !p.isSpectator() && p.isAlive() && 196.0 >= p.distanceToSqr(pos)) tryTriggerDialogue(p, "explosion");
        }
    }
    @SubscribeEvent
    public static void onServerStarted(net.minecraftforge.event.server.ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        int session = ++serverSessionId;
        scheduleStatusLoop(server, session);
        scheduleWorldLoop(server, session);
        scheduleBanterLoop(server, session);
    }

    private static void scheduleStatusLoop(MinecraftServer server, int session) {
        if (server == null || !server.isRunning() || serverSessionId != session) return;
        scheduleOnServerThread(server, 1000L, () -> {
            if (!server.isRunning() || serverSessionId != session) return;
            if (isServerPaused(server) || server.getPlayerCount() == 0) { scheduleStatusLoop(server, session); return; }
            for (ServerLevel level : server.getAllLevels()) {
                if (level.players().isEmpty()) continue;
                boolean canBeDark = !level.dimensionType().hasCeiling() && !level.dimensionType().hasFixedTime();
                for (ServerPlayer p : level.players()) {
                    if (p.isCreative() || p.isSpectator() || !p.isAlive()) continue;
                    UUID pid = p.getUUID();

                    int curFood = p.getFoodData().getFoodLevel();
                    long curPosLong = p.blockPosition().asLong();
                    Long prevPosLong = LAST_CHECKED_POS.put(pid, curPosLong);
                    if (System.currentTimeMillis() < IGNORE_ENV_UNTIL.getOrDefault(pid, 0L)) { LAST_PLAYER_HUNGER.put(pid, curFood); continue; }
                    boolean movedBlock = (prevPosLong == null || prevPosLong != curPosLong);
                    if (movedBlock && DialoguesConfig.COMMON.isTriggerEnabled("biome_enter")) p.level().getBiome(p.blockPosition()).unwrapKey().ifPresent(bKey -> {
                        ResourceLocation curBiome = bKey.location();
                        java.util.Deque<ResourceLocation> hist = RECENT_BIOMES.computeIfAbsent(pid, k -> new java.util.ArrayDeque<>(4));
                        if (hist.isEmpty()) {
                            hist.addLast(curBiome);
                        } else if (!hist.contains(curBiome) && canEnter(p, "biome_enter")) {
                            if (hist.size() >= 4) hist.removeFirst();
                            hist.addLast(curBiome);
                            tryTriggerDialogue(p, "biome_enter", curBiome);
                        }
                    });
                    Integer prevFood = LAST_PLAYER_HUNGER.put(pid, curFood);
                    if (prevFood != null && prevFood > 6 && curFood <= 6) {
                        tryTriggerDialogue(p, "hunger");
                    }

                    BlockState state = (movedBlock || WAS_STUCK.contains(pid)) && DialoguesConfig.COMMON.isTriggerEnabled("stuck") ? level.getBlockState(p.blockPosition()) : Blocks.AIR.defaultBlockState();
                    boolean isStuckNow = state.is(Blocks.COBWEB) || state.is(Blocks.SWEET_BERRY_BUSH);
                    if (isStuckNow) {
                        if (WAS_STUCK.add(pid)) tryTriggerDialogue(p, "stuck");
                    } else {
                        WAS_STUCK.remove(pid);
                    }

                    boolean isDarkNow = movedBlock && canBeDark && DialoguesConfig.COMMON.isTriggerEnabled("darkness") && !p.hasEffect(MobEffects.NIGHT_VISION)
                            && level.getBrightness(LightLayer.BLOCK, p.blockPosition()) <= 4
                            && level.getBrightness(LightLayer.SKY, p.blockPosition()) <= 4;
                    if (isDarkNow) {
                        if (WAS_IN_DARKNESS.add(pid)) tryTriggerDialogue(p, "darkness");
                    } else {
                        WAS_IN_DARKNESS.remove(pid);
                    }

                    if (COLD_SWEAT_LOADED && coldSweatReflectState != ReflectState.FAILED) {
                        Double curT = getColdSweatBodyTemp(p);
                        if (curT != null) {
                            Double prevT = LAST_PLAYER_TEMP.put(pid, curT);
                            if (prevT != null) {
                                if (curT >= 100.0 && prevT < 100.0) tryTriggerDialogue(p, "heat");
                                else if (curT <= -100.0 && prevT > -100.0) tryTriggerDialogue(p, "freeze");
                                else if (prevT >= 80.0 && curT <= 35.0) tryTriggerDialogue(p, "cool_down");
                                else if (prevT <= -80.0 && curT >= -35.0) tryTriggerDialogue(p, "warm_up");
                            }
                        }
                    }

                    if (THIRST_MOD_LOADED && thirstReflectState != ReflectState.FAILED) {
                        Integer curThirst = getServerThirstLevel(p);
                        if (curThirst != null) {
                            Integer prevThirst = LAST_PLAYER_THIRST.put(pid, curThirst);
                            if (prevThirst != null && prevThirst > 6 && curThirst <= 6) { tryTriggerDialogue(p, "thirst"); }
                        }
                    }
                }
            }
            scheduleStatusLoop(server, session);
        });
    }
    private static void scheduleWorldLoop(MinecraftServer server, int session) {
        if (server == null || !server.isRunning() || serverSessionId != session) return;
        scheduleOnServerThread(server, 1000L, () -> {
            if (!server.isRunning() || serverSessionId != session) return;
            if (isServerPaused(server) || server.getPlayerCount() == 0) { scheduleWorldLoop(server, session); return; } boolean curChatMode = DialoguesConfig.COMMON.chatSpeechMode.get(); if (lastBroadcastChatMode == null || lastBroadcastChatMode != curChatMode) syncChatSpeechMode(server);
            for (ServerLevel level : server.getAllLevels()) {
                for (ServerPlayer dp : level.players()) DiscoveryTracker.scan(dp);
                if (level.dimension().equals(Level.OVERWORLD)) {
                    String state = level.isThundering() ? "thunder" : (level.isRaining() && !level.getLevelData().isThundering() ? "rain" : "clear");
                    String prev = weatherStateByDim.put(level.dimension().location(), state);
                    if (prev != null && !prev.equals(state) && !state.equals("clear")) {
                        String key = state.equals("thunder") ? "weather_thunder" : "weather_rain";
                        for (ServerPlayer p : level.players()) {
                            if (!p.isCreative() && !p.isSpectator() && p.isAlive() && level.canSeeSky(p.blockPosition())) tryTriggerDialogue(p, key);
                        }
                    }
                }

                String dimPrefix = level.dimension().location().toString() + ":";
                Set<String> activeRaidKeys = new HashSet<>();
                for (ServerPlayer p : level.players()) {
                    if (p.isCreative() || p.isSpectator() || !p.isAlive()) continue;
                    Raid raid = (DialoguesConfig.COMMON.isTriggerEnabled("raid_start") || DialoguesConfig.COMMON.isTriggerEnabled("raid_victory")) ? level.getRaidAt(p.blockPosition()) : null;
                    if (raid == null) continue;
                    String rKey = dimPrefix + raid.getId();
                    activeRaidKeys.add(rKey);
                    String currentRaidState = raid.isVictory() ? "victory" : (raid.isLoss() ? "defeat" : (raid.isActive() ? "active" : null));
                    if (currentRaidState == null) continue;
                    String prevRaidState = raidStateById.put(rKey, currentRaidState);
                    if (!currentRaidState.equals(prevRaidState)) {
                        boolean solo = !hasNearbyAlly(p);
                        String triggerKey = switch (currentRaidState) {
                            case "victory" -> solo ? "raid_victory_solo" : "raid_victory";
                            case "defeat" -> solo ? "raid_defeat_solo" : "raid_defeat";
                            default -> solo ? "raid_start_solo" : "raid_start";
                        };
                        for (ServerPlayer participant : level.players()) {
                            if (!participant.isCreative() && !participant.isSpectator() && participant.isAlive() && level.getRaidAt(participant.blockPosition()) == raid) {
                                tryTriggerDialogue(participant, triggerKey);
                            }
                        }
                    }
                }
                raidStateById.keySet().removeIf(k -> k.startsWith(dimPrefix) && !activeRaidKeys.contains(k));
            }
            scheduleWorldLoop(server, session);
        });
    }

    private static void scheduleBanterLoop(MinecraftServer server, int session) {
        if (server == null || !server.isRunning() || serverSessionId != session) return;
        scheduleOnServerThread(server, 1000L, () -> {
            if (!server.isRunning() || serverSessionId != session) return;
            if (isServerPaused(server) || System.currentTimeMillis() < lanGraceUntilMs) { scheduleBanterLoop(server, session); return; }
            for (ServerLevel level : server.getAllLevels()) {
                List<ServerPlayer> players = level.players();
                if (players.isEmpty()) continue;
                ServerPlayer speaker = players.get(ThreadLocalRandom.current().nextInt(players.size()));
                if (speaker.isCreative() || speaker.isSpectator() || !canSpeakUnderwater(speaker) || !speaker.isAlive()) continue;

                AABB box = new AABB(speaker.getX() - 12, speaker.getY() - 6, speaker.getZ() - 12, speaker.getX() + 12, speaker.getY() + 6, speaker.getZ() + 12);
                Monster threat = level.getNearestEntity(Monster.class, TargetingConditions.forNonCombat().ignoreLineOfSight(), speaker, speaker.getX(), speaker.getY(), speaker.getZ(), box);
                if (threat != null) continue;

                if (players.size() >= 2 && DialoguesConfig.COMMON.isTriggerEnabled("idle_chat") && hasNearbyAlly(speaker)) {
                    tryTriggerDialogue(speaker, "idle_chat");
                } else if (DialoguesConfig.COMMON.isTriggerEnabled("solo_idle") && !hasAnyNearbyPlayer(speaker)) {
                    tryTriggerDialogue(speaker, "solo_idle");
                }
            }
            scheduleBanterLoop(server, session);
        });
    }
    @SubscribeEvent
    public static void onTotemUsed(LivingUseTotemEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.isCreative()) {
            if (!canTrigger(player, "totem_anti_dup", 200L)) return;
            int remainingAfterUse = Math.max(0, countServerTotems(player) - 1);
            tryTriggerDialogue(player, (remainingAfterUse == 0) ? "totem_last" : "totem_used");
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onInventoryTotemSaved(LivingDeathEvent event) {
        if (!event.isCanceled()) return;
        if (event.getEntity() instanceof ServerPlayer player && !player.isCreative()) {
            if (!canTrigger(player, "totem_anti_dup", 200L)) return;
            int remaining = countServerTotems(player);
            tryTriggerDialogue(player, (remaining == 0) ? "totem_last" : "totem_used");
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.isCanceled()) return;
        LivingEntity target = event.getEntity();
        DamageSource source = event.getSource();
        String dmgType = source.getMsgId();

        ServerPlayer attackerPlayer = (source.getEntity() instanceof ServerPlayer sp) ? sp : null;
        boolean isFriendlyFire = (target instanceof ServerPlayer tp && attackerPlayer != null && !attackerPlayer.getUUID().equals(tp.getUUID()) && areAllies(attackerPlayer, tp));
        ResourceLocation attackerEntityId = (source.getEntity() != null) ? ForgeRegistries.ENTITY_TYPES.getKey(source.getEntity().getType()) : null;

        if (target instanceof ServerPlayer player && !player.isCreative() && player.isAlive()) {
            float remHp = player.getHealth() - event.getAmount();
            if (remHp <= 0.0f) return;

            if (isFriendlyFire && event.getAmount() >= 1.0f) {
                tryTriggerDialogue(player, "friendly_fire_hurt");
            } else if (!dmgType.contains("explosion") && !dmgType.equals("fireworks")) {
                boolean isEnv = dmgType.equals("fall") || dmgType.equals("inFire") || dmgType.equals("onFire") || dmgType.equals("lava") || dmgType.equals("inWall") || dmgType.contains("cold") || dmgType.contains("hot");
                if (isEnv || !player.isBlocking()) {
                    boolean isCombatOrFall = source.getEntity() != null || dmgType.equals("arrow") || dmgType.equals("trident") || dmgType.equals("fireball") || dmgType.equals("mob_projectile") || dmgType.equals("fall");
                    if (6.0f >= remHp && isCombatOrFall) tryTriggerHelpOrSelf(player, "low_hp");
                    else if (dmgType.contains("cold") || dmgType.equals("freeze")) tryTriggerDialogue(player, "freeze");
                    else if (dmgType.contains("hot")) tryTriggerDialogue(player, "heat");
                    else if ((dmgType.equals("fall") || dmgType.equals("stalagmite") || dmgType.equals("flyIntoWall")) && event.getAmount() >= 1.5f) tryTriggerDialogue(player, "fall");
                    else if (dmgType.equals("inFire") || dmgType.equals("onFire") || dmgType.equals("lava") || dmgType.equals("hotFloor")) tryTriggerDialogue(player, "fire");
                    else if ((dmgType.equals("magic") || dmgType.equals("indirectMagic") || dmgType.equals("wither") || dmgType.equals("thorns")) && event.getAmount() >= 2.0f) tryTriggerDialogue(player, "magic");
                    else if ((source.getEntity() != null || dmgType.equals("arrow") || dmgType.equals("trident") || dmgType.equals("fireball") || dmgType.equals("mob_projectile")) && event.getAmount() >= 2.0f) tryTriggerDialogue(player, "hurt", attackerEntityId);
                }
            }
        }
        if (attackerPlayer != null && !attackerPlayer.isCreative() && attackerPlayer.isAlive() && event.getAmount() >= 1.0f) {
            if (attackerPlayer.getUUID().equals(target.getUUID())) return;
            if (isFriendlyFire) {
                if (target.getHealth() - event.getAmount() > 0.0f) tryTriggerDialogue(attackerPlayer, "friendly_fire_attack");
                return;
            }
            if (event.getAmount() < 2.0f || target.getHealth() - event.getAmount() <= 0.0f) return;
            ResourceLocation targetEntityId = ForgeRegistries.ENTITY_TYPES.getKey(target.getType());
            double distSq = attackerPlayer.distanceToSqr(target);
            boolean isRanged = dmgType.equals("arrow") || dmgType.equals("trident") || source.getDirectEntity() != attackerPlayer;
            if (isRanged && distSq >= 256.0) { tryTriggerDialogue(attackerPlayer, "sniper_hit", targetEntityId); return; }
            boolean isEnemy = target instanceof Monster || target instanceof Player;
            boolean isAggro = target instanceof Monster m && m.getTarget() != null && m.getTarget().getUUID().equals(attackerPlayer.getUUID());
            if (isEnemy || isAggro) tryTriggerDialogue(attackerPlayer, "attack", targetEntityId);
            else if (target instanceof net.minecraft.world.entity.AgeableMob || target instanceof net.minecraft.world.entity.animal.AbstractGolem || target instanceof net.minecraft.world.entity.ambient.AmbientCreature || target instanceof net.minecraft.world.entity.animal.WaterAnimal) tryTriggerDialogue(attackerPlayer, "attack_passive", targetEntityId);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        LivingEntity victim = event.getEntity();
        ServerPlayer killer = (event.getSource().getEntity() instanceof ServerPlayer sp) ? sp : null;

        if (victim instanceof ServerPlayer deadPlayer && deadPlayer.level() instanceof ServerLevel level) {
            UUID deadId = deadPlayer.getUUID();
            ACTIVE_BANTER_TOPIC.remove(deadId); ACTIVE_BANTERS.remove(deadId);
            WAS_IN_DARKNESS.remove(deadId);
            WAS_STUCK.remove(deadId);
            double radius = DialoguesConfig.safeDouble(DialoguesConfig.COMMON.hearRadius, 24.0);
            double radiusSq = radius * radius;
            ServerPlayer closestAlly = null;
            double bestDistSq = radiusSq;
            for (ServerPlayer p : level.players()) {
                if (p != deadPlayer && p != killer && p.isAlive() && !p.isCreative() && !p.isSpectator() && canSpeakUnderwater(p) && areAllies(deadPlayer, p)) {
                    double dSq = p.distanceToSqr(deadPlayer);
                    if (dSq <= bestDistSq) { bestDistSq = dSq; closestAlly = p; }
                }
            }
            if (closestAlly != null) scheduleDelayedDialogue(level.getServer(), level.dimension(), closestAlly.getUUID(), null, "ally_death", null, radiusSq);
        }

        if (killer == null || killer.isCreative() || !killer.isAlive() || killer.getUUID().equals(victim.getUUID())) return;
        ResourceLocation victimId = ForgeRegistries.ENTITY_TYPES.getKey(victim.getType());
        if (DialoguesConfig.COMMON.isBossEntity(victimId) || (victim.getMaxHealth() >= 100.0f && victim instanceof Monster)) {
            tryTriggerDialogue(killer, "boss_kill", victimId); return;
        }
        if (victim instanceof Player deadTarget) {
            tryTriggerDialogue(killer, areAllies(killer, deadTarget) ? "ally_kill" : "victory", victimId); return;
        }
        if (!(victim instanceof Monster)) return;

        UUID vUuid = victim.getUUID(), kUuid = killer.getUUID();
        AABB box = new AABB(killer.getX() - 12, killer.getY() - 6, killer.getZ() - 12, killer.getX() + 12, killer.getY() + 6, killer.getZ() + 12);
        for (Monster m : killer.level().getEntitiesOfClass(Monster.class, box)) {
            if (m.isAlive() && !m.getUUID().equals(vUuid) && m.getTarget() != null && m.getTarget().getUUID().equals(kUuid)) return;
        }
        tryTriggerDialogue(killer, "victory", victimId);
    }

    @SubscribeEvent
    public static void onEquipmentChange(LivingEquipmentChangeEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative() || player.isSpectator() || !player.isAlive()) return;
        if (SCUBA_MOD_LOADED && event.getSlot() == EquipmentSlot.HEAD && hasScubaHelmetEquipped(player) && player.isEyeInFluidType(ForgeMod.WATER_TYPE.get())) {
            tryTriggerDialogue(player, "scuba_dive");
            return;
        }
        if (!event.getTo().isEmpty() && event.getFrom().getItem() != event.getTo().getItem() && event.getSlot().getType() == EquipmentSlot.Type.ARMOR && System.currentTimeMillis() >= IGNORE_EQUIP_UNTIL.getOrDefault(player.getUUID(), 0L)) {
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(event.getTo().getItem());
            tryTriggerDialogue(player, "equip_item", itemId);
        }
    }
    @SubscribeEvent
    public static void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().isClientSide || player.isCreative() || player.isSpectator() || !player.isAlive()) return;
        if (!event.getCrafting().isEmpty()) {
            tryTriggerDialogue(player, "craft_item", ForgeRegistries.ITEMS.getKey(event.getCrafting().getItem()));
        }
    }

    @SubscribeEvent
    public static void onAnvilRepair(AnvilRepairEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().isClientSide || player.isCreative() || player.isSpectator() || !player.isAlive()) return;
        if (!event.getOutput().isEmpty()) {
            tryTriggerDialogue(player, "anvil_use", ForgeRegistries.ITEMS.getKey(event.getOutput().getItem()));
        }
    }

    @SubscribeEvent
    public static void onLivingBreathe(LivingBreatheEvent event) {
        if (!SCUBA_MOD_LOADED) return;
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative() || player.isSpectator() || !player.isAlive()) return;
        if (player.isEyeInFluidType(ForgeMod.WATER_TYPE.get()) && hasScubaHelmetEquipped(player)) {
            tryTriggerDialogue(player, "scuba_dive");
        }
    }

    @SubscribeEvent
    public static void onEffectAdded(MobEffectEvent.Added event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative() || player.isSpectator() || !player.isAlive()) return;
        var effect = event.getEffectInstance().getEffect();
        if (effect == MobEffects.POISON || effect == MobEffects.WITHER) {
            tryTriggerDialogue(player, "poison");
        } else if (effect == MobEffects.DARKNESS) {
            tryTriggerDialogue(player, "warden_darkness");
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        playerCooldowns.remove(uuid);
        playerProfiles.remove(uuid);
        if (playerCustomSounds.remove(uuid) != null && event.getEntity().getServer() != null) {
            var clearPkt = new com.dialogues.network.ServerCustomSoundPacket(uuid, new byte[0]);
            for (ServerPlayer other : event.getEntity().getServer().getPlayerList().getPlayers()) {
                if (!other.getUUID().equals(uuid)) ModNetwork.sendToPlayer(other, clearPkt);
            }
        }
        LAST_PLAYER_THIRST.remove(uuid);
        LAST_PLAYER_HUNGER.remove(uuid);
        RECENT_BIOMES.remove(uuid);
        LAST_PLAYER_TEMP.remove(uuid);
        GROUP_BANTER_CD.remove(uuid);
        ACTIVE_BANTER_TOPIC.remove(uuid); ACTIVE_BANTERS.remove(uuid); ACTIVE_BANTERS.values().removeIf(s -> s.participants().contains(uuid));
        WAS_IN_DARKNESS.remove(uuid); LAST_CHECKED_POS.remove(uuid);
        WAS_STUCK.remove(uuid); IGNORE_EQUIP_UNTIL.remove(uuid); IGNORE_ENV_UNTIL.remove(uuid);
    }

    @SubscribeEvent
    public static void onLevelUnload(net.minecraftforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            ResourceLocation dimLoc = sl.dimension().location();
            weatherStateByDim.remove(dimLoc); WORLD_BANTER_LOCK_UNTIL.remove(dimLoc);
            String prefix = dimLoc.toString() + ":";
            raidStateById.keySet().removeIf(k -> k.startsWith(prefix));
            synchronized (recentVialImpacts) { recentVialImpacts.removeIf(v -> v.dim.equals(dimLoc)); }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) { serverSessionId++; wasPublished = false; lanGraceUntilMs = 0L;
        playerCooldowns.clear();
        playerProfiles.clear();
        playerCustomSounds.clear();
        LAST_PLAYER_THIRST.clear();
        LAST_PLAYER_HUNGER.clear();
        RECENT_BIOMES.clear();
        LAST_PLAYER_TEMP.clear();
        weatherStateByDim.clear();
        raidStateById.clear();
        GROUP_BANTER_CD.clear(); WORLD_BANTER_LOCK_UNTIL.clear();
        ACTIVE_BANTER_TOPIC.clear(); ACTIVE_BANTERS.clear();
        WAS_IN_DARKNESS.clear(); LAST_CHECKED_POS.clear();
        WAS_STUCK.clear(); IGNORE_EQUIP_UNTIL.clear(); IGNORE_ENV_UNTIL.clear();
        LAST_BANTER_TOPIC = -1; lastBroadcastChatMode = null;
        synchronized (recentVialImpacts) { recentVialImpacts.clear(); }
    }
}