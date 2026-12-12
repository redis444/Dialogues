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
import java.util.ArrayList;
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

    private record TrackedOverlay(AbstractWidget anchor, AbstractWidget overlay, int offsetX, int listTop, int listBottom) {}

    private static boolean reflectionChecked = false;
    private static Class<?> configScreenClass = null;
    private static Class<?> configItemClass = null;
    private static Class<?> iConfigValueClass = null;
    private static Method holderGetMethod = null;
    private static Method holderSetMethod = null;

    private static final List<TrackedOverlay> overlays = new ArrayList<>();
    private static Button activeColorButton = null;
    private static EditBox activeColorBox = null;

    private static void ensureReflection() {
        if (reflectionChecked) return;
        reflectionChecked = true;
        try {
            configScreenClass = Class.forName("com.mrcrayfish.configured.client.screen.ConfigScreen");
            configItemClass = Class.forName("com.mrcrayfish.configured.client.screen.ConfigScreen$ConfigItem");
            iConfigValueClass = Class.forName("com.mrcrayfish.configured.api.IConfigValue");
            holderGetMethod = iConfigValueClass.getMethod("get");
            for (Method m : iConfigValueClass.getMethods()) {
                if (m.getName().equals("set") && m.getParameterCount() == 1) { holderSetMethod = m; break; }
            }
        } catch (Exception ignored) {}
    }

    private static Object getValueHolder(Object item) {
        if (item == null || iConfigValueClass == null) return null;
        Class<?> cls = item.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                if (iConfigValueClass.isAssignableFrom(f.getType())) {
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

    private static Button findMainButton(Object item) {
        Class<?> cls = item.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                if (Button.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Button b = (Button) f.get(item);
                        if (b != null && b.getWidth() > 25) return b;
                    } catch (Exception ignored) {}
                }
            }
            cls = cls.getSuperclass();
        }
        return null;
    }
    private static EditBox findEditBox(Object item) {
        Class<?> cls = item.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                if (EditBox.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        EditBox box = (EditBox) f.get(item);
                        if (box != null) return box;
                    } catch (Exception ignored) {}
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
        overlays.clear();
        activeColorButton = null;
        activeColorBox = null;
        if (!CONFIGURED_LOADED) return;
        ensureReflection();

        Screen screen = event.getScreen();
        if (configScreenClass == null || !configScreenClass.isInstance(screen)) return;
        if (!screen.getTitle().getString().toLowerCase(Locale.ROOT).contains("roselogues")) return;
        if (configItemClass == null || holderGetMethod == null || holderSetMethod == null) return;

        int listTop = 50;
        int listBottom = screen.height - 36;

        try {
            for (GuiEventListener child : screen.children()) {
                if (!(child instanceof ContainerEventHandler listHandler)) continue;
                for (GuiEventListener item : listHandler.children()) {
                    if (!configItemClass.isInstance(item)) continue;
                    Object holder = getValueHolder(item);
                    if (holder == null) continue;

                    Object current = holderGetMethod.invoke(holder);
                    Object specVal = getSpecValue(holder);

                    if (current instanceof Enum<?> currentEnum) {
                        Enum<?>[] constants = currentEnum.getDeclaringClass().getEnumConstants();
                        Button oldBtn = findMainButton(item);
                        if (constants != null && constants.length >= 2 && oldBtn != null) {
                            oldBtn.visible = false;
                            oldBtn.active = false;

                            ForgeSlider slider = new ForgeSlider(
                                    oldBtn.getX(), oldBtn.getY(), oldBtn.getWidth(), oldBtn.getHeight(),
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
                            event.addListener(slider);
                            overlays.add(new TrackedOverlay(oldBtn, slider, 0, listTop, listBottom));

                            if (specVal == RoseloguesConfig.CLIENT.voiceType) {
                                Button playBtn = Button.builder(Component.literal("\u25b6"), btn -> triggerPreview(screen))
                                        .bounds(oldBtn.getX() - 24, oldBtn.getY(), 20, oldBtn.getHeight()).build();
                                event.addListener(playBtn);
                                overlays.add(new TrackedOverlay(oldBtn, playBtn, -24, listTop, listBottom));
                            }
                        }
                    }
                    if (specVal == RoseloguesConfig.CLIENT.subtitleColor) {
                        EditBox box = findEditBox(item);
                        if (box != null) {
                            int initRgb = parseHexOrDefault(box.getValue(), RoseloguesConfig.CLIENT.getSubtitleRgb());
                            Button colorBtn = Button.builder(buildColorIcon(initRgb), btn -> {
                                        int rgb = randomizeColor(screen);
                                        btn.setMessage(buildColorIcon(rgb));
                                    })
                                    .bounds(box.getX() - 24, box.getY(), 20, box.getHeight()).build();
                            activeColorButton = colorBtn;
                            activeColorBox = box;
                            event.addListener(colorBtn);
                            overlays.add(new TrackedOverlay(box, colorBtn, -24, listTop, listBottom));
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    @SubscribeEvent
    public static void onScreenRenderPre(ScreenEvent.Render.Pre event) {
        if (overlays.isEmpty()) return;
        for (TrackedOverlay t : overlays) {
            int y = t.anchor.getY();
            boolean inBounds = y >= t.listTop && (y + t.anchor.getHeight()) <= t.listBottom;
            t.overlay.setX(t.anchor.getX() + t.offsetX);
            t.overlay.setY(y);
            t.overlay.visible = inBounds;
            t.overlay.active = inBounds;
        }
        if (activeColorButton != null && activeColorBox != null && activeColorButton.visible) {
            int rgb = parseHexOrDefault(activeColorBox.getValue(), RoseloguesConfig.CLIENT.getSubtitleRgb());
            activeColorButton.setMessage(buildColorIcon(rgb));
        }
    }

    private static int randomizeColor(Screen screen) {
        float hue = ThreadLocalRandom.current().nextFloat();
        float sat = 0.45f + ThreadLocalRandom.current().nextFloat() * 0.50f;
        float bri = 0.88f + ThreadLocalRandom.current().nextFloat() * 0.12f;
        int rgb = Color.HSBtoRGB(hue, sat, bri) & 0xFFFFFF;
        String hex = String.format(Locale.ROOT, "#%06X", rgb);

        if (activeColorBox != null) activeColorBox.setValue(hex);
        if (configItemClass != null && holderSetMethod != null) {
            try {
                for (GuiEventListener child : screen.children()) {
                    if (child instanceof ContainerEventHandler listHandler) {
                        for (GuiEventListener item : listHandler.children()) {
                            if (!configItemClass.isInstance(item)) continue;
                            Object holder = getValueHolder(item);
                            if (getSpecValue(holder) == RoseloguesConfig.CLIENT.subtitleColor) {
                                holderSetMethod.invoke(holder, hex);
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