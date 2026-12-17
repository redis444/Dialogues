package com.roselogues.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.roselogues.RoseloguesMod;
import com.roselogues.config.RoseloguesConfig;
import com.roselogues.network.ModNetwork;
import com.roselogues.network.ThoughtRequestPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = RoseloguesMod.MOD_ID, value = Dist.CLIENT)
public class ClientThoughtsHandler {

    public static final KeyMapping THOUGHT_KEY = new KeyMapping(
            "key.roselogues.thought",
            KeyConflictContext.GUI,
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_MIDDLE,
            "key.categories.roselogues"
    );

    private static long lastCombatActionMs = 0L;
    private static long lastRequestMs = 0L;

    @Mod.EventBusSubscriber(modid = RoseloguesMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class ModBusEvents {
        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
            event.register(THOUGHT_KEY);
        }
    }

    public static void markCombat() {
        lastCombatActionMs = System.currentTimeMillis();
    }

    public static boolean canUseThoughts(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) return false;
        if (mc.player.isCreative() || mc.player.isSpectator() || !mc.player.isAlive()) return false;
        ClientDialogueHandler.pumpDialogues(mc);
        if (!ClientDialogueHandler.activeDialogues.isEmpty()) return false;
        long now = System.currentTimeMillis();
        if (mc.player.hurtTime > 0 || (now - lastCombatActionMs) < 5000L) return false;
        AABB box = mc.player.getBoundingBox().inflate(7.0, 4.0, 7.0);
        for (Monster m : mc.level.getEntitiesOfClass(Monster.class, box)) {
            if (m.isAlive()) return false;
        }
        return true;
    }

    public static Entity getLookedAtEntity(Minecraft mc) {
        if (mc == null || mc.player == null || !(mc.hitResult instanceof EntityHitResult ehr)) return null;
        Entity target = ehr.getEntity();
        if (target == null || !target.isAlive() || target == mc.player) return null;
        if (target.distanceToSqr(mc.player) > 25.0) return null;
        return target;
    }

    public static boolean requiresShiftForEntity(Entity target) {
        return target instanceof Player || target instanceof AbstractVillager || target instanceof TamableAnimal
                || target instanceof Boat || target instanceof AbstractMinecart;
    }

    public static String classifyEntity(Entity target) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(target.getType());
        if (RoseloguesConfig.COMMON.isBossEntity(id) || (target instanceof LivingEntity le && le.getMaxHealth() >= 100.0f && target instanceof Monster)) {
            return "thought_boss";
        }
        return (target instanceof Monster) ? "thought_hostile" : "thought_passive";
    }

    public static String classifyItem(ItemStack stack) {
        if (stack.isEmpty()) return "thought_item";
        var item = stack.getItem();
        if (item instanceof SwordItem || item instanceof BowItem || item instanceof CrossbowItem || item instanceof TridentItem) {
            return "thought_weapon";
        }
        if (item instanceof ArmorItem || item instanceof ShieldItem) {
            return "thought_armor";
        }
        if (stack.isEdible() || item.getUseAnimation(stack) == UseAnim.DRINK) {
            return "thought_food";
        }
        if (item instanceof DiggerItem) {
            return "thought_tool";
        }
        return "thought_item";
    }

    private static void sendThought(String category, ResourceLocation id) {
        long now = System.currentTimeMillis();
        if (now - lastRequestMs < 1500L) return;
        lastRequestMs = now;
        ModNetwork.sendToServer(new ThoughtRequestPacket(category, id));
    }

    @SubscribeEvent
    public static void onClientAttack(AttackEntityEvent event) {
        if (event.getEntity() == Minecraft.getInstance().player) markCombat();
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) return;
        Minecraft mc = Minecraft.getInstance();
        if (event.getEntity() != mc.player) return;
        Entity target = event.getTarget();
        if (requiresShiftForEntity(target) && !mc.player.isShiftKeyDown()) return;
        if (!canUseThoughts(mc)) return;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(target.getType());
        sendThought(classifyEntity(target), id);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || event.getEntity() != mc.player || event.getItemStack().isEmpty()) return;
        if (!(mc.screen instanceof AbstractContainerScreen<?>)) return;
        boolean ok = canUseThoughts(mc);
        Component keyName = THOUGHT_KEY.getTranslatedKeyMessage();
        Component prompt = Component.translatable("roselogues.thoughts.prompt", keyName);
        if (ok) {
            event.getToolTip().add(Component.literal("[").append(keyName).append("] ")
                    .append(Component.translatable("roselogues.thoughts.label")).withStyle(ChatFormatting.GRAY));
        } else {
            event.getToolTip().add(Component.literal("\u2716 [").append(keyName).append("] ")
                    .append(Component.translatable("roselogues.thoughts.label")).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    @SubscribeEvent
    public static void onScreenMousePre(ScreenEvent.MouseButtonPressed.Pre event) {
        if (THOUGHT_KEY.matchesMouse(event.getButton()) && tryInspectHoveredSlot(event.getScreen())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onScreenKeyPre(ScreenEvent.KeyPressed.Pre event) {
        if (THOUGHT_KEY.matches(event.getKeyCode(), event.getScanCode()) && tryInspectHoveredSlot(event.getScreen())) {
            event.setCanceled(true);
        }
    }

    private static boolean tryInspectHoveredSlot(net.minecraft.client.gui.screens.Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> container)) return false;
        Minecraft mc = Minecraft.getInstance();
        if (!container.getMenu().getCarried().isEmpty()) return false;
        Slot slot = container.getSlotUnderMouse();
        if (slot == null || !slot.hasItem() || !canUseThoughts(mc)) return false;
        ItemStack stack = slot.getItem();
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        sendThought(classifyItem(stack), id);
        return true;
    }
}