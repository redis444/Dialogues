package com.roselume.server;

import com.roselume.RoselumeMod;
import com.roselume.config.RoselumeConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(modid = RoselumeMod.MOD_ID)
public class DarknessTorchHandler {

    private static volatile int serverSessionId = 0;
    private static volatile int lastObservedTick = -1;
    private static volatile long lastTickAdvanceMs = 0L;

    private static final Map<UUID, Long> MANUAL_UNEQUIP_UNTIL_MS = new ConcurrentHashMap<>();
    private static final Set<UUID> AUTO_EQUIPPED_PLAYERS = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> INTERNAL_SWAP_IN_PROGRESS = ConcurrentHashMap.newKeySet();

    private static boolean isServerPaused(MinecraftServer server) {
        if (server == null || !server.isRunning()) return true;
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

    public static void evaluatePlayer(ServerPlayer player) {
        if (player == null || player.level().isClientSide()) return;
        if (!RoselumeConfig.COMMON.enabled.get()) return;
        if (!player.isAlive() || player.isDeadOrDying()) return;

        if (RoselumeConfig.COMMON.onlySurvivalOrAdventure.get() && (player.isCreative() || player.isSpectator())) {
            AUTO_EQUIPPED_PLAYERS.remove(player.getUUID());
            return;
        }

        UUID uuid = player.getUUID();
        ItemStack offhand = player.getOffhandItem();

        if (!offhand.isEmpty()) {
            if (RoselumeConfig.COMMON.autoReturnOnLight.get()
                    && AUTO_EQUIPPED_PLAYERS.contains(uuid)
                    && RoselumeConfig.COMMON.isAllowedTorch(offhand.getItem())
                    && !isPlayerInDarkness(player)) {
                tryReturnTorchToInventory(player);
            }
            return;
        }

        AUTO_EQUIPPED_PLAYERS.remove(uuid);

        long now = System.currentTimeMillis();
        if (now < MANUAL_UNEQUIP_UNTIL_MS.getOrDefault(uuid, 0L)) {
            return;
        }

        if (!isPlayerInDarkness(player)) {
            return;
        }

        tryEquipTorchFromInventory(player);
    }

    private static boolean isPlayerInDarkness(ServerPlayer player) {
        if (RoselumeConfig.COMMON.ignoreWithNightVision.get() && player.hasEffect(MobEffects.NIGHT_VISION)) {
            return false;
        }

        ServerLevel level = player.serverLevel();
        BlockPos eyePos = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
        int threshold = RoselumeConfig.COMMON.lightThreshold.get();

        if (RoselumeConfig.COMMON.onlyIndoorsOrUnderground.get()) {
            boolean canBeDark = !level.dimensionType().hasCeiling() && !level.dimensionType().hasFixedTime();
            if (!canBeDark) return false;
            return level.getBrightness(LightLayer.BLOCK, eyePos) <= threshold
                    && level.getBrightness(LightLayer.SKY, eyePos) <= threshold;
        }

        if (level.getMaxLocalRawBrightness(eyePos) <= threshold) {
            return true;
        }
        return level.isNight() && level.getBrightness(LightLayer.BLOCK, eyePos) <= threshold;
    }

    private static void tryEquipTorchFromInventory(ServerPlayer player) {
        Inventory inv = player.getInventory();
        int foundSlot = -1;

        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack stack = inv.items.get(i);
            if (!stack.isEmpty() && RoselumeConfig.COMMON.isAllowedTorch(stack.getItem())) {
                foundSlot = i;
                break;
            }
        }

        if (foundSlot < 0) return;

        ItemStack sourceStack = inv.items.get(foundSlot);
        if (sourceStack.isEmpty()) return;

        UUID uuid = player.getUUID();
        INTERNAL_SWAP_IN_PROGRESS.add(uuid);
        try {
            ItemStack toEquip;
            if (RoselumeConfig.COMMON.moveWholeStack.get() || sourceStack.getCount() == 1) {
                toEquip = sourceStack.copy();
                inv.items.set(foundSlot, ItemStack.EMPTY);
            } else {
                toEquip = sourceStack.split(1);
            }

            player.setItemInHand(InteractionHand.OFF_HAND, toEquip);
            inv.setChanged();
            player.inventoryMenu.broadcastChanges();
            AUTO_EQUIPPED_PLAYERS.add(uuid);

            if (RoselumeConfig.COMMON.playEquipSound.get()) {
                player.serverLevel().playSound(
                        null,
                        player.getX(), player.getY(), player.getZ(),
                        SoundEvents.ARMOR_EQUIP_GENERIC,
                        SoundSource.PLAYERS,
                        0.45f,
                        1.15f
                );
            }
        } finally {
            INTERNAL_SWAP_IN_PROGRESS.remove(uuid);
        }
    }

    private static void tryReturnTorchToInventory(ServerPlayer player) {
        ItemStack offhand = player.getOffhandItem();
        if (offhand.isEmpty()) {
            AUTO_EQUIPPED_PLAYERS.remove(player.getUUID());
            return;
        }

        UUID uuid = player.getUUID();
        INTERNAL_SWAP_IN_PROGRESS.add(uuid);
        try {
            ItemStack toReturn = offhand.copy();
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.getInventory().placeItemBackInInventory(toReturn);
            player.getInventory().setChanged();
            player.inventoryMenu.broadcastFullState();
            AUTO_EQUIPPED_PLAYERS.remove(uuid);

            if (RoselumeConfig.COMMON.playEquipSound.get()) {
                player.serverLevel().playSound(
                        null,
                        player.getX(), player.getY(), player.getZ(),
                        SoundEvents.ARMOR_EQUIP_GENERIC,
                        SoundSource.PLAYERS,
                        0.35f,
                        0.9f
                );
            }
        } finally {
            INTERNAL_SWAP_IN_PROGRESS.remove(uuid);
        }
    }
    @SubscribeEvent
    public static void onEnteringSection(EntityEvent.EnteringSection event) {
        if (!event.didChunkChange() && event.getOldPos().y() == event.getNewPos().y()) return;
        if (event.getEntity() instanceof ServerPlayer player) {
            evaluatePlayer(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled()) return;
        if (event.getLevel() instanceof ServerLevel level) {
            evaluateNearbyPlayers(level, event.getPos());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled()) return;
        if (event.getLevel() instanceof ServerLevel level) {
            evaluateNearbyPlayers(level, event.getPos());
        }
    }

    private static void evaluateNearbyPlayers(ServerLevel level, BlockPos pos) {
        if (!RoselumeConfig.COMMON.enabled.get()) return;
        double maxDistSq = 100.0;
        for (ServerPlayer player : level.players()) {
            if (!player.getOffhandItem().isEmpty() && !AUTO_EQUIPPED_PLAYERS.contains(player.getUUID())) continue;
            if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= maxDistSq) {
                evaluatePlayer(player);
            }
        }
    }

    @SubscribeEvent
    public static void onEquipmentChange(LivingEquipmentChangeEvent event) {
        if (event.getSlot() != EquipmentSlot.OFFHAND) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        UUID uuid = player.getUUID();
        if (INTERNAL_SWAP_IN_PROGRESS.contains(uuid)) return;

        ItemStack from = event.getFrom();
        ItemStack to = event.getTo();

        if (!from.isEmpty() && to.isEmpty() && RoselumeConfig.COMMON.isAllowedTorch(from.getItem())) {
            AUTO_EQUIPPED_PLAYERS.remove(uuid);
            int cdMs = RoselumeConfig.COMMON.manualUnequipCooldownMs.get();
            if (cdMs > 0) {
                MANUAL_UNEQUIP_UNTIL_MS.put(uuid, System.currentTimeMillis() + cdMs);
            }
            return;
        }

        if (to.isEmpty()) {
            MinecraftServer server = player.getServer();
            if (server != null) {
                server.execute(() -> {
                    ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
                    if (sp != null) evaluatePlayer(sp);
                });
            }
        }
    }

    @SubscribeEvent
    public static void onItemPickup(EntityItemPickupEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ItemStack picked = event.getItem().getItem();
        if (picked.isEmpty() || !RoselumeConfig.COMMON.isAllowedTorch(picked.getItem())) return;

        MinecraftServer server = player.getServer();
        if (server != null) {
            UUID uuid = player.getUUID();
            server.execute(() -> {
                ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
                if (sp != null) evaluatePlayer(sp);
            });
        }
    }

    @SubscribeEvent
    public static void onEffectRemoved(MobEffectEvent.Remove event) {
        if (event.getEffect() == MobEffects.NIGHT_VISION && event.getEntity() instanceof ServerPlayer player) {
            MinecraftServer server = player.getServer();
            if (server != null) {
                UUID uuid = player.getUUID();
                server.execute(() -> {
                    ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
                    if (sp != null) evaluatePlayer(sp);
                });
            }
        }
    }

    @SubscribeEvent
    public static void onEffectExpired(MobEffectEvent.Expired event) {
        if (event.getEffectInstance() != null
                && event.getEffectInstance().getEffect() == MobEffects.NIGHT_VISION
                && event.getEntity() instanceof ServerPlayer player) {
            evaluatePlayer(player);
        }
    }

    @SubscribeEvent
    public static void onEffectAdded(MobEffectEvent.Added event) {
        if (event.getEffectInstance() != null
                && event.getEffectInstance().getEffect() == MobEffects.NIGHT_VISION
                && event.getEntity() instanceof ServerPlayer player) {
            evaluatePlayer(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            evaluatePlayer(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            AUTO_EQUIPPED_PLAYERS.remove(player.getUUID());
            MANUAL_UNEQUIP_UNTIL_MS.remove(player.getUUID());
            evaluatePlayer(player);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            evaluatePlayer(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        MANUAL_UNEQUIP_UNTIL_MS.remove(uuid);
        AUTO_EQUIPPED_PLAYERS.remove(uuid);
        INTERNAL_SWAP_IN_PROGRESS.remove(uuid);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            for (ServerPlayer player : level.players()) {
                UUID uuid = player.getUUID();
                MANUAL_UNEQUIP_UNTIL_MS.remove(uuid);
                AUTO_EQUIPPED_PLAYERS.remove(uuid);
                INTERNAL_SWAP_IN_PROGRESS.remove(uuid);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        int session = ++serverSessionId;
        scheduleFallbackLoop(server, session);
    }

    private static void scheduleFallbackLoop(MinecraftServer server, int session) {
        if (server == null || !server.isRunning() || serverSessionId != session) return;

        int intervalMs = RoselumeConfig.COMMON.fallbackCheckIntervalMs.get();
        long delayMs = intervalMs > 0 ? intervalMs : 2000L;

        CompletableFuture.runAsync(() -> {
            if (!server.isRunning() || serverSessionId != session) return;
            if (!isServerPaused(server) && RoselumeConfig.COMMON.enabled.get() && RoselumeConfig.COMMON.fallbackCheckIntervalMs.get() > 0) {
                for (ServerLevel level : server.getAllLevels()) {
                    if (level.players().isEmpty()) continue;
                    for (ServerPlayer player : level.players()) {
                        if (player.getOffhandItem().isEmpty() || AUTO_EQUIPPED_PLAYERS.contains(player.getUUID())) {
                            evaluatePlayer(player);
                        }
                    }
                }
            }
            scheduleFallbackLoop(server, session);
        }, CompletableFuture.delayedExecutor(delayMs, TimeUnit.MILLISECONDS, server));
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        serverSessionId++;
        MANUAL_UNEQUIP_UNTIL_MS.clear();
        AUTO_EQUIPPED_PLAYERS.clear();
        INTERNAL_SWAP_IN_PROGRESS.clear();
    }
}