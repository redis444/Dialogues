package com.roselogues.client;

import com.roselogues.RoseloguesMod;
import com.roselogues.config.RoseloguesConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.gui.widget.ForgeSlider;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.awt.Color;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(modid = RoseloguesMod.MOD_ID, value = Dist.CLIENT)
public class ClientConfigPreview {

    private static final boolean CONFIGURED_LOADED = ModList.get().isLoaded("configured");
    private static final UUID FALLBACK_UUID = UUID.randomUUID();

    private static boolean reflectionChecked = false;
    private static Class<?> configScreenClass = null;
    private static Class<?> configItemClass = null;
    private static Class<?> iConfigValueClass = null;
    private static Field valueHolderField = null;
    private static Method holderGetMethod = null;
    private static Method holderSetMethod = null;

    private static Button activeColorButton = null;

    private static void ensureReflection() {
        if (reflectionChecked) return;
        reflectionChecked = true;
        try {
            configScreenClass = Class.forName("com.mrcrayfish.configured.client.screen.ConfigScreen");
            configItemClass = Class.forName("com.mrcrayfish.configured.client.screen.ConfigScreen$ConfigItem");
            iConfigValueClass = Class.forName("com.mrcrayfish.configured.api.IConfigValue");
            Class<?> cls = configItemClass;
            while (cls != null && cls != Object.class) {
                for (Field f : cls.getDeclaredFields()) {
                    if (iConfigValueClass.isAssignableFrom(f.getType())) { f.setAccessible(true); valueHolderField = f; break; }
                }
                if (valueHolderField != null) break;
                cls = cls.getSuperclass();
            }
            holderGetMethod = iConfigValueClass.getMethod("get");
            for (Method m : iConfigValueClass.getMethods()) {
                if (m.getName().equals("set") && m.getParameterCount() == 1) { holderSetMethod = m; break; }
            }
        } catch (Exception ignored) {}
    }

    private static Object getValueHolder(Object item) {
        if (item == null) return null;
        if (valueHolderField != null) {
            try { return valueHolderField.get(item); } catch (Exception ignored) {}
        }
        Class<?> cls = item.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                if (iConfigValueClass != null && iConfigValueClass.isAssignableFrom(f.getType())) {
                    try { f.setAccessible(true); return f.get(item); } catch (Exception ignored) {}
                }
            }
            cls = cls.getSuperclass();
        }
        return null;
    }

    private static Object getSpecValue(Object holder) {
        if (holder == null) return null;
        Class<?> cls = holder.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                if (ForgeConfigSpec.ConfigValue.class.isAssignableFrom(f.getType())) {
                    try { f.setAccessible(true); return f.get(holder); } catch (Exception ignored) {}
                }
            }
            cls = cls.getSuperclass();
        }
        return null;
    }
    private static Component buildColorIcon(int rgb) {
        return Component.literal("\u25a0").withStyle(Style.EMPTY.withColor(rgb));
    }

    private static int parseHexOrDefault(String raw, int fallback) {
        if (!RoseloguesConfig.Client.isValidHex(raw)) return fallback;
        String clean = raw.trim();
        if (clean.startsWith("#")) clean = clean.substring(1);
        try { return Integer.parseInt(clean, 16) & 0xFFFFFF; } catch (NumberFormatException e) { return fallback; }
    }

    @SubscribeEvent
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        activeColorButton = null;
        if (!CONFIGURED_LOADED) return;
        ensureReflection();

        Screen screen = event.getScreen();
        if (configScreenClass == null || !configScreenClass.isInstance(screen)) return;
        if (!screen.getTitle().getString().toLowerCase(Locale.ROOT).contains("roselogues")) return;
        if (configItemClass == null || holderGetMethod == null || holderSetMethod == null) return;

        try {
            for (GuiEventListener child : screen.children()) {
                if (!(child instanceof ContainerEventHandler listHandler)) continue;
                for (GuiEventListener item : listHandler.children()) {
                    if (!configItemClass.isInstance(item) || !(item instanceof ContainerEventHandler itemHandler)) continue;
                    Object holder = getValueHolder(item);
                    if (holder == null) continue;

                    Object current = holderGetMethod.invoke(holder);
                    Object specVal = getSpecValue(holder);
                    List<GuiEventListener> subChildren = (List<GuiEventListener>) itemHandler.children();

                    if (current instanceof Enum<?> currentEnum) {
                        Enum<?>[] constants = currentEnum.getDeclaringClass().getEnumConstants();
                        if (constants != null && constants.length >= 2) {
                            for (int i = 0; i < subChildren.size(); i++) {
                                if (subChildren.get(i) instanceof AbstractWidget w && w.getWidth() >= 36) {
                                    int sliderX = w.getX();
                                    int sliderW = w.getWidth();
                                    if (specVal == RoseloguesConfig.CLIENT.voiceType) {
                                        subChildren.add(Button.builder(Component.literal("\u25b6"), btn -> triggerPreview(screen))
                                                .bounds(sliderX - 24, w.getY(), 20, w.getHeight()).build());
                                    }
                                    ForgeSlider slider = new ForgeSlider(
                                            sliderX, w.getY(), sliderW, w.getHeight(),
                                            Component.empty(), Component.empty(),
                                            0, constants.length - 1, currentEnum.ordinal(), 1, 0, false
                                    ) {
                                        @Override
                                        protected void updateMessage() {
                                            int idx = Math.max(0, Math.min(constants.length - 1, this.getValueInt()));
                                            setMessage(Component.literal(constants[idx].name()));
                                        }
                                        @Override
                                        protected void applyValue() {
                                            int idx = Math.max(0, Math.min(constants.length - 1, this.getValueInt()));
                                            try { holderSetMethod.invoke(holder, constants[idx]); } catch (Exception ignored) {}
                                        }
                                    };
                                    subChildren.set(i, slider);
                                    break;
                                }
                            }
                        }
                    }

                    if (specVal == RoseloguesConfig.CLIENT.subtitleColor) {
                        for (GuiEventListener sub : subChildren) {
                            if (sub instanceof EditBox box) {
                                int initRgb = parseHexOrDefault(box.getValue(), RoseloguesConfig.CLIENT.getSubtitleRgb());
                                Button colorBtn = Button.builder(buildColorIcon(initRgb), btn -> {
                                            int rgb = randomizeColor(screen);
                                            btn.setMessage(buildColorIcon(rgb));
                                        })
                                        .bounds(box.getX() - 24, box.getY(), 20, box.getHeight()).build();
                                activeColorButton = colorBtn;
                                subChildren.add(colorBtn);
                                break;
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    @SubscribeEvent
    public static void onMouseReleased(ScreenEvent.MouseButtonReleased.Post event) {
        if (activeColorButton != null) syncColorButtonFromScreen(event.getScreen());
    }

    @SubscribeEvent
    public static void onKeyReleased(ScreenEvent.KeyReleased.Post event) {
        if (activeColorButton != null) syncColorButtonFromScreen(event.getScreen());
    }

    private static void syncColorButtonFromScreen(Screen screen) {
        if (activeColorButton == null || configItemClass == null) return;
        try {
            for (GuiEventListener child : screen.children()) {
                if (child instanceof ContainerEventHandler listHandler) {
                    for (GuiEventListener item : listHandler.children()) {
                        if (!configItemClass.isInstance(item)) continue;
                        Object holder = getValueHolder(item);
                        if (getSpecValue(holder) == RoseloguesConfig.CLIENT.subtitleColor) {
                            String currentHex = null;
                            if (item instanceof ContainerEventHandler itemHandler) {
                                for (GuiEventListener sub : itemHandler.children()) {
                                    if (sub instanceof EditBox box) { currentHex = box.getValue(); break; }
                                }
                            }
                            if ((currentHex == null || currentHex.isEmpty()) && holderGetMethod != null) {
                                Object val = holderGetMethod.invoke(holder);
                                if (val != null) currentHex = val.toString();
                            }
                            int rgb = parseHexOrDefault(currentHex, RoseloguesConfig.CLIENT.getSubtitleRgb());
                            activeColorButton.setMessage(buildColorIcon(rgb));
                            return;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    private static int randomizeColor(Screen screen) {
        float hue = ThreadLocalRandom.current().nextFloat();
        float sat = 0.45f + ThreadLocalRandom.current().nextFloat() * 0.50f;
        float bri = 0.88f + ThreadLocalRandom.current().nextFloat() * 0.12f;
        int rgb = Color.HSBtoRGB(hue, sat, bri) & 0xFFFFFF;
        String hex = String.format(Locale.ROOT, "#%06X", rgb);

        if (configItemClass != null && holderSetMethod != null) {
            try {
                for (GuiEventListener child : screen.children()) {
                    if (child instanceof ContainerEventHandler listHandler) {
                        for (GuiEventListener item : listHandler.children()) {
                            if (!configItemClass.isInstance(item)) continue;
                            Object holder = getValueHolder(item);
                            if (getSpecValue(holder) == RoseloguesConfig.CLIENT.subtitleColor) {
                                holderSetMethod.invoke(holder, hex);
                                if (item instanceof ContainerEventHandler itemHandler) {
                                    for (GuiEventListener sub : itemHandler.children()) {
                                        if (sub instanceof EditBox box) box.setValue(hex);
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}
        }
        return rgb;
    }

    private static void triggerPreview(Screen screen) {
        String voiceType = RoseloguesConfig.CLIENT.voiceType.get().name().toLowerCase(Locale.ROOT);
        float voicePitch = RoseloguesConfig.CLIENT.voicePitch.get().floatValue();
        float voiceVol = RoseloguesConfig.CLIENT.voiceVolume.get().floatValue();
        int typingSpeed = RoseloguesConfig.CLIENT.typingSpeedTicks.get();
        int everyN = RoseloguesConfig.CLIENT.soundEveryNChars.get();

        if (configItemClass != null && holderGetMethod != null) {
            try {
                for (GuiEventListener child : screen.children()) {
                    if (child instanceof ContainerEventHandler listHandler) {
                        for (GuiEventListener item : listHandler.children()) {
                            if (!configItemClass.isInstance(item)) continue;
                            Object holder = getValueHolder(item);
                            Object specVal = getSpecValue(holder);
                            Object liveVal = holderGetMethod.invoke(holder);
                            if (liveVal == null) continue;

                            if (specVal == RoseloguesConfig.CLIENT.voiceType) voiceType = liveVal.toString().toLowerCase(Locale.ROOT);
                            else if (specVal == RoseloguesConfig.CLIENT.voicePitch && liveVal instanceof Number n) voicePitch = n.floatValue();
                            else if (specVal == RoseloguesConfig.CLIENT.voiceVolume && liveVal instanceof Number n) voiceVol = n.floatValue();
                            else if (specVal == RoseloguesConfig.CLIENT.typingSpeedTicks && liveVal instanceof Number n) typingSpeed = n.intValue();
                            else if (specVal == RoseloguesConfig.CLIENT.soundEveryNChars && liveVal instanceof Number n) everyN = n.intValue();
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        Minecraft mc = Minecraft.getInstance();
        UUID uuid = mc.player != null ? mc.player.getUUID() : FALLBACK_UUID;
        SoundEvent sound = ClientDialogueHandler.getPreviewSound(uuid, voiceType);

        float cleanPitch = (Float.isNaN(voicePitch) || Float.isInfinite(voicePitch)) ? 0.0f : voicePitch;
        float basePitch = cleanPitch > 0.0f ? Math.max(0.5f, Math.min(1.5f, cleanPitch)) : ClientDialogueHandler.getPreviewDefaultPitch(uuid, voiceType);
        float volume = Math.max(0.15f, Math.min(1.0f, voiceVol));
        long stepMs = Math.max(1, typingSpeed * everyN) * 50L;

        SoundManager soundManager = mc.getSoundManager();
        soundManager.stop(sound.getLocation(), SoundSource.MASTER);

        for (int i = 0; i < 5; i++) {
            float pitch = basePitch + ThreadLocalRandom.current().nextFloat() * 0.12f;
            long delayMs = i * stepMs;
            if (delayMs == 0L) soundManager.play(SimpleSoundInstance.forUI(sound, pitch, volume));
            else {
                Executor delayed = CompletableFuture.delayedExecutor(delayMs, TimeUnit.MILLISECONDS, mc);
                CompletableFuture.runAsync(() -> soundManager.play(SimpleSoundInstance.forUI(sound, pitch, volume)), delayed);
            }
        }
    }
}