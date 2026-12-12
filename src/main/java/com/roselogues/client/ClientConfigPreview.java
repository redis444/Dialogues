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
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(modid = RoseloguesMod.MOD_ID, value = Dist.CLIENT)
public class ClientConfigPreview {

    private static final boolean CONFIGURED_LOADED = ModList.get().isLoaded("configured");
    private static final UUID FALLBACK_UUID = UUID.randomUUID();

    private record TrackedOverlay(GuiEventListener parentItem, AbstractWidget anchor, AbstractWidget overlay, int rightMargin, int targetWidth, int listTop, int listBottom) {}
    private record NumRange(double min, double max, double step, boolean isInt) {}

    private static boolean reflectionChecked = false;
    private static Class<?> configScreenClass = null;
    private static Class<?> configItemClass = null;
    private static Class<?> editListScreenClass = null;
    private static Class<?> iConfigValueClass = null;
    private static Method holderGetMethod = null;
    private static Method holderSetMethod = null;

    private static final Map<Object, NumRange> KNOWN_RANGES = new IdentityHashMap<>();
    private static final List<TrackedOverlay> overlays = new ArrayList<>();
    private static final java.util.Map<Object, String> ORIGINAL_LIST_STRINGS = new IdentityHashMap<>();
    private static ContainerEventHandler activeListHandler = null;
    private static Button activeColorButton = null;
    private static AbstractWidget activeColorWidget = null;
    private static Object activeColorHolder = null;
    private static long voicePreviewCooldownUntil = 0L;

    private static void initKnownRanges() {
        if (!KNOWN_RANGES.isEmpty()) return;
        KNOWN_RANGES.put(RoseloguesConfig.CLIENT.voicePitch, new NumRange(0.0, 1.5, 0.05, false));
        KNOWN_RANGES.put(RoseloguesConfig.CLIENT.voiceVolume, new NumRange(0.0, 2.0, 0.05, false));
        KNOWN_RANGES.put(RoseloguesConfig.CLIENT.typingSpeedTicks, new NumRange(1, 10, 1, true));
        KNOWN_RANGES.put(RoseloguesConfig.CLIENT.soundEveryNChars, new NumRange(1, 10, 1, true));
        KNOWN_RANGES.put(RoseloguesConfig.CLIENT.stayDurationTicks, new NumRange(5, 200, 1, true));
        KNOWN_RANGES.put(RoseloguesConfig.CLIENT.ownSubtitleOffsetY, new NumRange(-50, 100, 1, true));
        KNOWN_RANGES.put(RoseloguesConfig.CLIENT.worldSubtitleHeight, new NumRange(0.0, 1.5, 0.02, false));
        KNOWN_RANGES.put(RoseloguesConfig.CLIENT.worldSubtitleScale, new NumRange(0.5, 2.0, 0.05, false));
        KNOWN_RANGES.put(RoseloguesConfig.CLIENT.worldSubtitleDistance, new NumRange(4, 64, 1, true));
        KNOWN_RANGES.put(RoseloguesConfig.COMMON.hearRadius, new NumRange(1.0, 64.0, 1.0, false));
        KNOWN_RANGES.put(RoseloguesConfig.COMMON.globalCombatCooldownMs, new NumRange(0, 120000, 500, true));
        KNOWN_RANGES.put(RoseloguesConfig.COMMON.globalPeaceCooldownMs, new NumRange(0, 120000, 500, true));
        KNOWN_RANGES.put(RoseloguesConfig.COMMON.globalReplyCooldownMs, new NumRange(0, 120000, 500, true));
        KNOWN_RANGES.put(RoseloguesConfig.COMMON.maxBanterTurns, new NumRange(2, 6, 1, true));
        KNOWN_RANGES.put(RoseloguesConfig.COMMON.replyDelayMinMs, new NumRange(500, 10000, 100, true));
        KNOWN_RANGES.put(RoseloguesConfig.COMMON.replyDelayMaxMs, new NumRange(500, 15000, 100, true));
        for (var v : RoseloguesConfig.COMMON.triggerChances.values()) KNOWN_RANGES.put(v, new NumRange(0.0, 1.0, 0.05, false));
        for (var v : RoseloguesConfig.COMMON.triggerCooldowns.values()) KNOWN_RANGES.put(v, new NumRange(0, 600000, 1000, true));
    }
    private static void ensureReflection() {
        initKnownRanges();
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

    private static AbstractWidget findMainWidgetInItem(Object item) {
        if (item instanceof ContainerEventHandler handler) {
            for (GuiEventListener child : handler.children()) {
                if (child instanceof AbstractWidget w && w.getWidth() >= 30) return w;
            }
        }
        Class<?> cls = item.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                if (AbstractWidget.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        AbstractWidget w = (AbstractWidget) f.get(item);
                        if (w != null && w.getWidth() >= 30) return w;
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
        overlays.clear(); ORIGINAL_LIST_STRINGS.clear();
        activeListHandler = null;
        activeColorButton = null;
        activeColorWidget = null;
        activeColorHolder = null;
        if (!CONFIGURED_LOADED) return;
        ensureReflection();

        Screen screen = event.getScreen();
        String titleLower = screen.getTitle().getString().toLowerCase(Locale.ROOT);
        if (configScreenClass == null || !configScreenClass.isInstance(screen)) return;
        if (!titleLower.contains("roselogues")) return;
        if (configItemClass == null || holderGetMethod == null || holderSetMethod == null) return;

        if (titleLower.endsWith("voice") || titleLower.contains("> voice")) {
            EditBox searchBox = null;
            for (GuiEventListener child : screen.children()) {
                if (child instanceof EditBox eb && eb.getY() < 45) { searchBox = eb; break; }
            }
            if (searchBox != null) {
                int btnW = 58;
                int newSearchW = Math.max(80, searchBox.getWidth() - btnW - 4);
                searchBox.setWidth(newSearchW);
                event.addListener(Button.builder(Component.literal("\u25b6 Voice"), btn -> triggerPreview(screen))
                        .bounds(searchBox.getX() + newSearchW + 4, searchBox.getY() - 1, btnW, 20)
                        .build());
            }
        }
        int listTop = 50;
        int listBottom = screen.height - 34;
        int sliderWidth = 115;

        try {
            for (GuiEventListener child : screen.children()) {
                if (!(child instanceof ContainerEventHandler listHandler)) continue;
                activeListHandler = listHandler;
                for (GuiEventListener item : listHandler.children()) {
                    if (!configItemClass.isInstance(item)) continue;
                    Object holder = getValueHolder(item);
                    if (holder == null) continue;

                    Object current = holderGetMethod.invoke(holder);
                    Object specVal = getSpecValue(holder);
                    AbstractWidget mainW = findMainWidgetInItem(item);
                    if (mainW == null) continue;

                    if (current instanceof Enum<?> currentEnum) {
                        Enum<?>[] constants = currentEnum.getDeclaringClass().getEnumConstants();
                        if (constants != null && constants.length >= 2) {
                            mainW.visible = false;
                            mainW.active = false;
                            int rightEdge = mainW.getX() + mainW.getWidth();

                            ForgeSlider slider = new ForgeSlider(
                                    rightEdge - sliderWidth, mainW.getY(), sliderWidth, mainW.getHeight(),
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
                            overlays.add(new TrackedOverlay(item, mainW, slider, 0, sliderWidth, listTop, listBottom));
                        }
                    } else if (current instanceof Number currentNum && specVal != null && KNOWN_RANGES.containsKey(specVal)) {
                        NumRange r = KNOWN_RANGES.get(specVal);
                        int precision = r.isInt ? 0 : 2;
                        mainW.visible = false;
                        mainW.active = false;
                        int rightEdge = mainW.getX() + mainW.getWidth();

                        ForgeSlider slider = new ForgeSlider(
                                rightEdge - sliderWidth, mainW.getY(), sliderWidth, mainW.getHeight(),
                                Component.empty(), Component.empty(),
                                r.min, r.max, currentNum.doubleValue(), r.step, precision, true
                        ) {
                            @Override
                            protected void applyValue() {
                                try {
                                    if (r.isInt) {
                                        int val = (int) Math.round(this.getValue());
                                        holderSetMethod.invoke(holder, val);
                                        if (mainW instanceof EditBox eb) eb.setValue(Integer.toString(val));
                                    } else {
                                        double val = Math.round(this.getValue() * 100.0) / 100.0;
                                        holderSetMethod.invoke(holder, val);
                                        if (mainW instanceof EditBox eb) eb.setValue(String.format(Locale.ROOT, "%.2f", val));
                                    }
                                } catch (Exception ignored) {}
                            }
                        };
                        event.addListener(slider);
                        overlays.add(new TrackedOverlay(item, mainW, slider, 0, sliderWidth, listTop, listBottom));
                    } else if (specVal == RoseloguesConfig.CLIENT.subtitleColor) {
                        String initVal = (mainW instanceof EditBox eb) ? eb.getValue() : String.valueOf(current);
                        int initRgb = parseHexOrDefault(initVal, RoseloguesConfig.CLIENT.getSubtitleRgb());
                        Button colorBtn = Button.builder(buildColorIcon(initRgb), btn -> {
                                    int rgb = randomizeColor(screen);
                                    btn.setMessage(buildColorIcon(rgb));
                                })
                                .bounds(mainW.getX() - 24, mainW.getY(), 20, mainW.getHeight()).build();
                        activeColorButton = colorBtn;
                        activeColorWidget = mainW;
                        activeColorHolder = holder;
                        event.addListener(colorBtn);
                        overlays.add(new TrackedOverlay(item, mainW, colorBtn, mainW.getWidth() + 4, 20, listTop, listBottom));
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    @SubscribeEvent
    public static void onScreenRenderPre(ScreenEvent.Render.Pre event) {
        Screen screen = event.getScreen();
        if (editListScreenClass != null && editListScreenClass.isInstance(screen)) {
            truncateLongListEntries(screen);
            return;
        }
        if (overlays.isEmpty()) return;
        List<? extends GuiEventListener> currentListChildren = (activeListHandler != null) ? activeListHandler.children() : List.of();
        for (int i = 0; i < overlays.size(); i++) {
            TrackedOverlay t = overlays.get(i);
            int y = t.anchor.getY();
            boolean presentInList = currentListChildren.contains(t.parentItem);
            boolean uniqueY = true;
            for (int j = 0; j < i; j++) {
                if (overlays.get(j).overlay.visible && Math.abs(overlays.get(j).anchor.getY() - y) < 10) {
                    uniqueY = false;
                    break;
                }
            }
            boolean inBounds = presentInList && uniqueY && y >= t.listTop && (y + t.anchor.getHeight()) <= t.listBottom;
            int rightEdge = t.anchor.getX() + t.anchor.getWidth();
            t.overlay.setX(rightEdge - t.rightMargin - t.targetWidth);
            t.overlay.setY(y);
            t.overlay.visible = inBounds;
            t.overlay.active = inBounds;
        }
        if (activeColorButton != null && activeColorWidget != null && activeColorButton.visible) {
            String curHex = null;
            if (activeColorWidget instanceof EditBox eb) curHex = eb.getValue();
            else if (activeColorHolder != null && holderGetMethod != null) {
                try { Object v = holderGetMethod.invoke(activeColorHolder); if (v != null) curHex = v.toString(); } catch (Exception ignored) {}
            }
            int rgb = parseHexOrDefault(curHex, RoseloguesConfig.CLIENT.getSubtitleRgb());
            activeColorButton.setMessage(buildColorIcon(rgb));
        }
    }

    private static void truncateLongListEntries(Screen screen) {
        try {
            var font = Minecraft.getInstance().font;
            for (GuiEventListener child : screen.children()) {
                if (!(child instanceof ContainerEventHandler listHandler)) continue;
                for (GuiEventListener entry : listHandler.children()) {
                    int minBtnX = Integer.MAX_VALUE;
                    if (entry instanceof ContainerEventHandler eh) {
                        for (GuiEventListener sub : eh.children()) {
                            if (sub instanceof AbstractWidget w && w.getX() > 0 && w.getX() < minBtnX) minBtnX = w.getX();
                        }
                    }
                    int listLeft = (screen.width / 2) - 145;
                    int maxTextWidth = (minBtnX != Integer.MAX_VALUE && minBtnX > listLeft + 40)
                            ? (minBtnX - listLeft - 14)
                            : Math.min(200, Math.max(80, screen.width - 180));

                    truncateStringFieldsRecursive(entry, font, maxTextWidth, 0);
                }
            }
        } catch (Exception ignored) {}
    }

    private static void truncateStringFieldsRecursive(Object obj, net.minecraft.client.gui.Font font, int maxW, int depth) {
        if (obj == null || depth > 2) return;
        Class<?> cls = obj.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(obj);
                    if (val instanceof String s) {
                        ORIGINAL_LIST_STRINGS.putIfAbsent(obj, s);
                        String full = ORIGINAL_LIST_STRINGS.getOrDefault(obj, s);
                        if (font.width(full) > maxW) {
                            String cut = font.plainSubstrByWidth(full, Math.max(20, maxW - 10)) + "...";
                            if (!cut.equals(s)) f.set(obj, cut);
                        }
                    } else if (val != null && depth < 2 && val.getClass().getName().contains("configured")) {
                        truncateStringFieldsRecursive(val, font, maxW, depth + 1);
                    }
                } catch (Exception ignored) {}
            }
            cls = cls.getSuperclass();
        }
    }

    private static int randomizeColor(Screen screen) {
        float hue = ThreadLocalRandom.current().nextFloat();
        float sat = 0.45f + ThreadLocalRandom.current().nextFloat() * 0.50f;
        float bri = 0.88f + ThreadLocalRandom.current().nextFloat() * 0.12f;
        int rgb = Color.HSBtoRGB(hue, sat, bri) & 0xFFFFFF;
        String hex = String.format(Locale.ROOT, "#%06X", rgb);

        if (activeColorWidget instanceof EditBox eb) eb.setValue(hex);
        if (activeColorHolder != null && holderSetMethod != null) {
            try { holderSetMethod.invoke(activeColorHolder, hex); } catch (Exception ignored) {}
        }
        return rgb;
    }

    private static void triggerPreview(Screen screen) {
        long now = System.currentTimeMillis();
        if (now < voicePreviewCooldownUntil) return;
        voicePreviewCooldownUntil = now + 1500L;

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