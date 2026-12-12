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

    private record TrackedOverlay(AbstractWidget anchor, AbstractWidget overlay, int rightMargin, int targetWidth, int listTop, int listBottom) {}

    private static boolean reflectionChecked = false;
    private static Class<?> configScreenClass = null;
    private static Class<?> configItemClass = null;
    private static Class<?> editListScreenClass = null;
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
            editListScreenClass = Class.forName("com.mrcrayfish.configured.client.screen.EditListScreen");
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

    private static <T extends AbstractWidget> T findWidgetInItem(Object item, Class<T> widgetType, int minWidth) {
        if (item instanceof ContainerEventHandler handler) {
            for (GuiEventListener child : handler.children()) {
                if (widgetType.isInstance(child)) {
                    T w = widgetType.cast(child);
                    if (w.getWidth() >= minWidth) return w;
                }
            }
        }
        Class<?> cls = item.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                if (widgetType.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        T w = widgetType.cast(f.get(item));
                        if (w != null && w.getWidth() >= minWidth) return w;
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
        String titleLower = screen.getTitle().getString().toLowerCase(Locale.ROOT);
        if (configScreenClass == null || !configScreenClass.isInstance(screen)) return;
        if (!titleLower.contains("roselogues")) return;
        if (configItemClass == null || holderGetMethod == null || holderSetMethod == null) return;

        if (titleLower.contains("audio") && titleLower.contains("display")) {
            event.addListener(Button.builder(Component.literal("\u25b6 Voice"), btn -> triggerPreview(screen))
                    .bounds(screen.width - 66, 6, 58, 18)
                    .build());
        }

        int listTop = 52;
        int listBottom = screen.height - 42;
        int sliderWidth = 115;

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
                        Button oldBtn = findWidgetInItem(item, Button.class, 25);
                        if (constants != null && constants.length >= 2 && oldBtn != null) {
                            oldBtn.visible = false;
                            oldBtn.active = false;
                            int rightEdge = oldBtn.getX() + oldBtn.getWidth();

                            ForgeSlider slider = new ForgeSlider(
                                    rightEdge - sliderWidth, oldBtn.getY(), sliderWidth, oldBtn.getHeight(),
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
                            overlays.add(new TrackedOverlay(oldBtn, slider, 0, sliderWidth, listTop, listBottom));
                        }
                    } else if (current instanceof Number currentNum && specVal instanceof ForgeConfigSpec.ConfigValue<?> cfgVal) {
                        ForgeConfigSpec.ValueSpec vSpec = getValueSpec(cfgVal);
                        EditBox box = findWidgetInItem(item, EditBox.class, 25);
                        if (box != null && vSpec != null && vSpec.getRange() != null) {
                            double min = extractRangeBound(vSpec.getRange(), true);
                            double max = extractRangeBound(vSpec.getRange(), false);
                            if (max > min) {
                                boolean isInt = (currentNum instanceof Integer || currentNum instanceof Long);
                                double step = isInt ? 1.0 : ((max - min) <= 2.0 ? 0.05 : 0.02);
                                int precision = isInt ? 0 : 2;
                                box.visible = false;
                                box.active = false;
                                int rightEdge = box.getX() + box.getWidth();

                                ForgeSlider slider = new ForgeSlider(
                                        rightEdge - sliderWidth, box.getY(), sliderWidth, box.getHeight(),
                                        Component.empty(), Component.empty(),
                                        min, max, currentNum.doubleValue(), step, precision, true
                                ) {
                                    @Override
                                    protected void applyValue() {
                                        try {
                                            if (isInt) {
                                                int val = (int) Math.round(this.getValue());
                                                holderSetMethod.invoke(holder, val);
                                                box.setValue(Integer.toString(val));
                                            } else {
                                                double val = Math.round(this.getValue() * 100.0) / 100.0;
                                                holderSetMethod.invoke(holder, val);
                                                box.setValue(String.format(Locale.ROOT, "%.2f", val));
                                            }
                                        } catch (Exception ignored) {}
                                    }
                                };
                                event.addListener(slider);
                                overlays.add(new TrackedOverlay(box, slider, 0, sliderWidth, listTop, listBottom));
                            }
                        }
                    } else if (specVal == RoseloguesConfig.CLIENT.subtitleColor) {
                        EditBox box = findWidgetInItem(item, EditBox.class, 25);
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
                            overlays.add(new TrackedOverlay(box, colorBtn, box.getWidth() + 4, 20, listTop, listBottom));
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    private static ForgeConfigSpec.ValueSpec getValueSpec(ForgeConfigSpec.ConfigValue<?> cfgVal) {
        try {
            Field f = ForgeConfigSpec.ConfigValue.class.getDeclaredField("spec");
            f.setAccessible(true);
            return (ForgeConfigSpec.ValueSpec) f.get(cfgVal);
        } catch (Exception ignored) { return null; }
    }

    private static double extractRangeBound(Object rangeObj, boolean isMin) {
        try {
            Field f = rangeObj.getClass().getDeclaredField(isMin ? "min" : "max");
            f.setAccessible(true);
            Object val = f.get(rangeObj);
            if (val instanceof Number n) return n.doubleValue();
        } catch (Exception ignored) {}
        return 0.0;
    }

    @SubscribeEvent
    public static void onScreenRenderPre(ScreenEvent.Render.Pre event) {
        Screen screen = event.getScreen();
        if (editListScreenClass != null && editListScreenClass.isInstance(screen)) {
            truncateLongListEntries(screen);
            return;
        }
        if (overlays.isEmpty()) return;
        for (TrackedOverlay t : overlays) {
            int y = t.anchor.getY();
            boolean inBounds = y >= t.listTop && (y + t.anchor.getHeight()) <= t.listBottom;
            int rightEdge = t.anchor.getX() + t.anchor.getWidth();
            t.overlay.setX(rightEdge - t.rightMargin - t.targetWidth);
            t.overlay.setY(y);
            t.overlay.visible = inBounds;
            t.overlay.active = inBounds;
        }
        if (activeColorButton != null && activeColorBox != null && activeColorButton.visible) {
            int rgb = parseHexOrDefault(activeColorBox.getValue(), RoseloguesConfig.CLIENT.getSubtitleRgb());
            activeColorButton.setMessage(buildColorIcon(rgb));
        }
    }

    private static void truncateLongListEntries(Screen screen) {
        try {
            int maxTextWidth = Math.max(80, screen.width - 170);
            var font = Minecraft.getInstance().font;
            for (GuiEventListener child : screen.children()) {
                if (!(child instanceof ContainerEventHandler listHandler)) continue;
                for (GuiEventListener entry : listHandler.children()) {
                    Class<?> cls = entry.getClass();
                    while (cls != null && cls != Object.class) {
                        for (Field f : cls.getDeclaredFields()) {
                            if (f.getType() == String.class) {
                                f.setAccessible(true);
                                String val = (String) f.get(entry);
                                if (val != null && !val.endsWith("...") && font.width(val) > maxTextWidth) {
                                    f.set(entry, font.plainSubstrByWidth(val, maxTextWidth - 12) + "...");
                                }
                            }
                        }
                        cls = cls.getSuperclass();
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