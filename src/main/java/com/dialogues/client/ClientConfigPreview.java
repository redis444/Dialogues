package com.dialogues.client;

import com.dialogues.DialoguesMod;
import com.dialogues.config.DialoguesConfig;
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
import net.minecraftforge.event.TickEvent;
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
import java.util.Random;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = DialoguesMod.MOD_ID, value = Dist.CLIENT)
public class ClientConfigPreview {

    private static final boolean CONFIGURED_LOADED = ModList.get().isLoaded("configured");
    private static final UUID FALLBACK_UUID = UUID.randomUUID();
    private static final Random RNG = new Random();

    private record TrackedOverlay(Object holder, GuiEventListener parentItem, AbstractWidget anchor, AbstractWidget overlay, int rightMargin, int targetWidth, int listTop, int listBottom) {}
    private record NumRange(double min, double max, double step, boolean isInt) {}

    private static boolean initDone = false;
    private static Class<?> configScreenClass = null;
    private static Class<?> configItemClass = null;
    private static Class<?> editListScreenClass = null;
    private static Field stringEntryHolderField = null;
    private static Method stringHolderGetMethod = null;
    private static Field itemHolderField = null;
    private static Method holderGetMethod = null;
    private static Method holderSetMethod = null;

    private static final Map<Object, NumRange> KNOWN_RANGES = new IdentityHashMap<>();
    private static final List<TrackedOverlay> overlays = new ArrayList<>();
    private static java.lang.ref.WeakReference<Screen> trackedScreenRef = null; private static ContainerEventHandler activeListHandler = null;
    private static Button activeColorButton = null;
    private static String lastCachedHex = null;
    private static int lastCachedHexRgb = 0xFFFFFF;
    private static Button activeFolderButton = null;
    private static AbstractWidget activeVoiceSlider = null;
    private static Object activeVoiceHolder = null;
    private static String committedOgg = "";
    private static String draftOgg = "";
    private static boolean draftChanged = false;
    private static Object activeVoiceTypeHolder = null;
    private static Object activeCustomVoiceHolder = null;
    private static List<String> cachedVoiceOggs = List.of();
    private static DialoguesConfig.VoiceType lastWrittenVt = null;
    private static String initialCustomOnOpen = "";
    private static AbstractWidget activeColorWidget = null;
    private static Object activeColorHolder = null;
    private static long voiceCooldownMs = 0L;

    private static SoundEvent previewSound = null;
    private static float previewBasePitch = 1.0f;
    private static float previewVolume = 0.65f;
    private static int previewStepTicks = 2;
    private static int previewNotesLeft = 0;
    private static int previewTickCounter = 0;

    private static void setup() {
        if (KNOWN_RANGES.isEmpty()) {
            KNOWN_RANGES.put(DialoguesConfig.CLIENT.voicePitch, new NumRange(0.0, 1.5, 0.05, false));
            KNOWN_RANGES.put(DialoguesConfig.CLIENT.voiceVolume, new NumRange(0.0, 2.0, 0.05, false));
            KNOWN_RANGES.put(DialoguesConfig.CLIENT.typingSpeedTicks, new NumRange(1, 10, 1, true));
            KNOWN_RANGES.put(DialoguesConfig.CLIENT.soundEveryNChars, new NumRange(1, 10, 1, true));
            KNOWN_RANGES.put(DialoguesConfig.CLIENT.stayDurationTicks, new NumRange(5, 200, 1, true));
            KNOWN_RANGES.put(DialoguesConfig.CLIENT.ownSubtitleOffsetY, new NumRange(-50, 100, 1, true));
            KNOWN_RANGES.put(DialoguesConfig.CLIENT.worldSubtitleHeight, new NumRange(0.0, 1.5, 0.02, false));
            KNOWN_RANGES.put(DialoguesConfig.CLIENT.worldSubtitleScale, new NumRange(0.5, 2.0, 0.05, false));
            KNOWN_RANGES.put(DialoguesConfig.CLIENT.worldSubtitleDistance, new NumRange(4, 64, 1, true));
            KNOWN_RANGES.put(DialoguesConfig.COMMON.hearRadius, new NumRange(1.0, 64.0, 1.0, false));
            KNOWN_RANGES.put(DialoguesConfig.COMMON.globalCombatCooldownMs, new NumRange(0, 30000, 500, true));
            KNOWN_RANGES.put(DialoguesConfig.COMMON.globalPeaceCooldownMs, new NumRange(0, 30000, 500, true));
            KNOWN_RANGES.put(DialoguesConfig.COMMON.globalReplyCooldownMs, new NumRange(0, 30000, 500, true));
            KNOWN_RANGES.put(DialoguesConfig.COMMON.maxBanterTurns, new NumRange(2, 4, 1, true));
            KNOWN_RANGES.put(DialoguesConfig.COMMON.replyDelayMinMs, new NumRange(500, 6000, 100, true));
            KNOWN_RANGES.put(DialoguesConfig.COMMON.replyDelayMaxMs, new NumRange(500, 10000, 100, true));
            for (var v : DialoguesConfig.COMMON.triggerChances.values()) KNOWN_RANGES.put(v, new NumRange(0.0, 1.0, 0.05, false));
            for (var e : DialoguesConfig.COMMON.triggerCooldowns.entrySet()) KNOWN_RANGES.put(e.getValue(), new NumRange(0, "solo_idle".equals(e.getKey()) ? 90000 : 60000, 1000, true));
        }
        if (initDone) return;
        initDone = true;
        try {
            configScreenClass = Class.forName("com.mrcrayfish.configured.client.screen.ConfigScreen");
            configItemClass = Class.forName("com.mrcrayfish.configured.client.screen.ConfigScreen$ConfigItem");
            editListScreenClass = Class.forName("com.mrcrayfish.configured.client.screen.EditListScreen");
            Class<?> entryCls = Class.forName("com.mrcrayfish.configured.client.screen.EditListScreen$StringEntry");
            for (Field f : entryCls.getDeclaredFields()) {
                if (f.getType().getName().endsWith("StringHolder")) { f.setAccessible(true); stringEntryHolderField = f; break; }
            }
            Class<?> holderCls = Class.forName("com.mrcrayfish.configured.client.screen.EditListScreen$StringHolder");
            for (Method m : holderCls.getDeclaredMethods()) {
                if (m.getReturnType() == String.class && m.getParameterCount() == 0) { m.setAccessible(true); stringHolderGetMethod = m; break; }
            }
            Class<?> iVal = Class.forName("com.mrcrayfish.configured.api.IConfigValue");
            for (Field f : configItemClass.getDeclaredFields()) {
                if (iVal.isAssignableFrom(f.getType())) { f.setAccessible(true); itemHolderField = f; break; }
            }
            holderGetMethod = iVal.getMethod("get");
            for (Method m : iVal.getMethods()) {
                if (m.getName().equals("set") && m.getParameterCount() == 1) { holderSetMethod = m; break; }
            }
        } catch (Exception ignored) {}
    }

    private static Object getSpecValue(Object holder) {
        if (holder == null) return null;
        for (Field f : holder.getClass().getDeclaredFields()) {
            if (ForgeConfigSpec.ConfigValue.class.isAssignableFrom(f.getType())) {
                try { f.setAccessible(true); return f.get(holder); } catch (Exception ignored) {}
            }
        }
        return null;
    }

    private static AbstractWidget findMainWidget(Object item) {
        if (item instanceof ContainerEventHandler handler) {
            for (GuiEventListener child : handler.children()) {
                if (child instanceof AbstractWidget w && w.getWidth() >= 30) return w;
            }
        }
        return null;
    }

    private static Component buildColorIcon(int rgb) {
        return Component.literal("\u25a0").withStyle(Style.EMPTY.withColor(rgb));
    }

    private static int parseHexOrDefault(String raw, int fallback) {
        if (!DialoguesConfig.Client.isValidHex(raw)) return fallback;
        String clean = raw.trim();
        if (clean.startsWith("#")) clean = clean.substring(1);
        try { return Integer.parseInt(clean, 16) & 0xFFFFFF; } catch (NumberFormatException e) { return fallback; }
    }

    private static void syncVoiceSliderFromHolders() {
        if (!(activeVoiceSlider instanceof net.minecraft.client.gui.components.AbstractSliderButton sl) || activeVoiceTypeHolder == null || holderGetMethod == null) return;
        try {
            Object vObj = holderGetMethod.invoke(activeVoiceTypeHolder);
            if (!(vObj instanceof DialoguesConfig.VoiceType vt)) return;
            if (vt != lastWrittenVt) {
                lastWrittenVt = vt;
                String targetCustom = (vt == DialoguesConfig.VoiceType.CUSTOM) ? initialCustomOnOpen : "";
                if (activeCustomVoiceHolder != null) holderSetMethod.invoke(activeCustomVoiceHolder, targetCustom);
            }
            DialoguesConfig.VoiceType[] constants = new DialoguesConfig.VoiceType[]{
                DialoguesConfig.VoiceType.AUTO, DialoguesConfig.VoiceType.HARP, DialoguesConfig.VoiceType.FLUTE,
                DialoguesConfig.VoiceType.GUITAR, DialoguesConfig.VoiceType.XYLOPHONE, DialoguesConfig.VoiceType.BANJO, DialoguesConfig.VoiceType.BASS
            };
            String customStr = "";
            if (activeCustomVoiceHolder != null) {
                Object cObj = holderGetMethod.invoke(activeCustomVoiceHolder);
                if (cObj instanceof String s) customStr = CustomVoiceSoundManager.sanitizeFileName(s);
            }
            int total = constants.length + cachedVoiceOggs.size();
            int idx = vt.ordinal();
            if (vt == DialoguesConfig.VoiceType.CUSTOM && !customStr.isEmpty()) {
                int found = cachedVoiceOggs.indexOf(customStr);
                if (found >= 0) idx = constants.length + found;
            }
            double targetNorm = total <= 1 ? 0.0 : (double) Math.min(idx, total - 1) / (double) (total - 1);
            java.lang.reflect.Field vf = net.minecraft.client.gui.components.AbstractSliderButton.class.getDeclaredField("value");
            vf.setAccessible(true);
            if (Math.abs(vf.getDouble(sl) - targetNorm) > 1e-4) {
                vf.setDouble(sl, targetNorm);
                java.lang.reflect.Method um = net.minecraft.client.gui.components.AbstractSliderButton.class.getDeclaredMethod("updateMessage");
                um.setAccessible(true);
                um.invoke(sl);
            }
            CustomVoiceSoundManager.setPreviewCustomFile(customStr.isEmpty() ? null : customStr);
        } catch (Throwable ignored) {}
    }

    private static void clearTrackedState() {
        overlays.clear();
        trackedScreenRef = null; activeListHandler = null;
        activeColorButton = null; activeFolderButton = null; activeVoiceSlider = null;
        activeColorWidget = null;
        activeColorHolder = null;
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) { if (!overlays.isEmpty() || activeListHandler != null) clearTrackedState(); }
    @SubscribeEvent public static void onScreenClosing(ScreenEvent.Closing event) {
        if (configScreenClass != null && configScreenClass.isInstance(event.getScreen()) && draftChanged) {
            CustomVoiceSoundManager.setSelectedCustomFile(committedOgg);
            draftChanged = false;
        }
        if (configScreenClass != null && configScreenClass.isInstance(event.getScreen())) {
            clearTrackedState();
        }
    }
    @SubscribeEvent
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        clearTrackedState();
        if (!CONFIGURED_LOADED) return;
        setup();

        Screen screen = event.getScreen();
        String titleLower = screen.getTitle().getString().toLowerCase(Locale.ROOT);
        if (configScreenClass == null || !configScreenClass.isInstance(screen)) return;
        if (!titleLower.contains("dialogues")) return;
        if (configItemClass == null || itemHolderField == null || holderGetMethod == null || holderSetMethod == null) return;

        boolean isVoiceTab = titleLower.contains("voice") || titleLower.contains("\u0433\u043e\u043b\u043e\u0441"); if (!isVoiceTab) { try { for (GuiEventListener child : screen.children()) { if (child instanceof ContainerEventHandler lh) { for (GuiEventListener item : lh.children()) { if (configItemClass.isInstance(item) && getSpecValue(itemHolderField.get(item)) == DialoguesConfig.CLIENT.voiceType) { isVoiceTab = true; break; } } } if (isVoiceTab) break; } } catch (Exception ignored) {} } if (isVoiceTab) {
            EditBox searchBox = null;
            for (GuiEventListener child : screen.children()) {
                if (child instanceof EditBox eb && eb.getY() < 45) { searchBox = eb; break; }
            }
            if (searchBox != null) {
                int btnW = 58;
                int newSearchW = Math.max(80, searchBox.getWidth() - btnW - 4);
                searchBox.setWidth(newSearchW);
                event.addListener(Button.builder(Component.translatable("dialogues.gui.preview_voice"), btn -> startPreview(screen))
                        .bounds(searchBox.getX() + newSearchW + 4, searchBox.getY() - 1, btnW, 20)
                        .build());
            }
        }

        int listTop = 56;
        int listBottom = screen.height - 36;

        try {
            for (GuiEventListener child : screen.children()) {
                if (!(child instanceof ContainerEventHandler listHandler)) continue;
                trackedScreenRef = new java.lang.ref.WeakReference<>(screen); activeListHandler = listHandler;
                for (GuiEventListener item : listHandler.children()) {
                    if (!configItemClass.isInstance(item)) continue;
                    Object holder = itemHolderField.get(item);
                    if (holder == null) continue;

                    Object current = holderGetMethod.invoke(holder);
                    Object specVal = getSpecValue(holder);
                    AbstractWidget mainW = findMainWidget(item);
                    if (mainW == null) continue;

                    if (specVal == DialoguesConfig.CLIENT.customVoiceFile) { activeCustomVoiceHolder = holder; continue; }
                    if (current instanceof DialoguesConfig.VoiceType currentEnum) {
                        Enum<?>[] constants = currentEnum.getDeclaringClass().getEnumConstants();
                        CustomVoiceSoundManager.invalidateOggCache();
                        List<String> oggs = CustomVoiceSoundManager.listLocalOggFiles();
                        cachedVoiceOggs = oggs;
                        activeVoiceTypeHolder = holder;
                        initialCustomOnOpen = CustomVoiceSoundManager.sanitizeFileName(DialoguesConfig.CLIENT.customVoiceFile.get());
                        lastWrittenVt = currentEnum;
                        int total = constants.length + oggs.size();
                        String curCustom = CustomVoiceSoundManager.getSelectedCustomFile();
                        int initIdx = currentEnum.ordinal();
                        if (!curCustom.isEmpty()) {
                            int found = oggs.indexOf(curCustom);
                            if (found >= 0) initIdx = constants.length + found;
                        }
                        double normInit = total <= 1 ? 0.0 : (double) Math.min(initIdx, total - 1) / (double) (total - 1);

                        mainW.visible = false;
                        mainW.active = false;
                        int sliderWidth = mainW.getWidth();
                        int rightEdge = mainW.getX() + sliderWidth;

                        net.minecraft.client.gui.components.AbstractSliderButton slider = new net.minecraft.client.gui.components.AbstractSliderButton(
                                rightEdge - sliderWidth, mainW.getY(), sliderWidth, mainW.getHeight(),
                                Component.empty(), normInit
                        ) {
                            private int getIdx() {
                                if (total <= 1) return 0;
                                return Math.max(0, Math.min(total - 1, (int) Math.round(this.value * (total - 1))));
                            }
                            @Override
                            protected void updateMessage() {
                                int idx = getIdx();
                                if (idx < constants.length) setMessage(Component.literal(constants[idx].name()));
                                else {
                                    String name = oggs.get(idx - constants.length);
                                    if (name.endsWith(".ogg")) name = name.substring(0, name.length() - 4);
                                    setMessage(Component.literal("OGG: " + name));
                                }
                            }
                            @Override
                            protected void applyValue() {
                                int idx = getIdx();
                                try {
                                    if (idx < constants.length) {
                                        lastWrittenVt = (DialoguesConfig.VoiceType) constants[idx];
                                        holderSetMethod.invoke(holder, constants[idx]);
                                        if (activeCustomVoiceHolder != null) holderSetMethod.invoke(activeCustomVoiceHolder, "");
                                        CustomVoiceSoundManager.setPreviewCustomFile(null);
                                        if (Minecraft.getInstance().getConnection() != null) {
                                            com.dialogues.network.ModNetwork.sendToServer(new com.dialogues.network.ClientCustomSoundPacket(new byte[0]));
                                        }
                                    } else {
                                        String chosen = oggs.get(idx - constants.length);
                                        lastWrittenVt = DialoguesConfig.VoiceType.CUSTOM;
                                        holderSetMethod.invoke(holder, DialoguesConfig.VoiceType.CUSTOM);
                                        if (activeCustomVoiceHolder != null) holderSetMethod.invoke(activeCustomVoiceHolder, chosen);
                                        CustomVoiceSoundManager.setPreviewCustomFile(chosen);
                                        if (Minecraft.getInstance().getConnection() != null) {
                                            byte[] b = CustomVoiceSoundManager.loadLocalOggBytes(chosen);
                                            com.dialogues.network.ModNetwork.sendToServer(new com.dialogues.network.ClientCustomSoundPacket(b != null ? b : new byte[0]));
                                        }
                                    }
                                } catch (Exception ignored) {}
                            }
                            { updateMessage(); }
                        };
                        event.addListener(slider);
                        overlays.add(new TrackedOverlay(holder, item, mainW, slider, 0, sliderWidth, listTop, listBottom));

                        Button folderBtn = new Button(mainW.getX() - 24, mainW.getY(), 20, mainW.getHeight(), Component.empty(), b -> CustomVoiceSoundManager.openSoundsFolder(), s -> Component.empty()) {
                            @Override
                            public void renderWidget(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float pt) {
                                super.renderWidget(g, mx, my, pt);
                                int ix = this.getX() + 4;
                                int iy = this.getY() + 5;
                                g.fill(ix, iy, ix + 5, iy + 2, 0xFFE6B800);
                                g.fill(ix, iy + 2, ix + 12, iy + 10, 0xFFFFD633);
                                g.fill(ix + 1, iy + 3, ix + 11, iy + 9, 0xFFFFE066);
                            }
                        };
                        activeFolderButton = folderBtn;
                        activeVoiceSlider = slider;
                        activeVoiceHolder = holder;
                        committedOgg = CustomVoiceSoundManager.getSelectedCustomFile();
                        draftOgg = committedOgg;
                        draftChanged = false;
                        event.addListener(folderBtn);
                    } else if (current instanceof Enum<?> currentEnum) {
                        Enum<?>[] constants = currentEnum.getDeclaringClass().getEnumConstants();
                        if (constants != null && constants.length >= 2) {
                            mainW.visible = false;
                            mainW.active = false;
                            int sliderWidth = mainW.getWidth();
                            int rightEdge = mainW.getX() + sliderWidth;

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
                                    try { lastWrittenVt = (DialoguesConfig.VoiceType) constants[idx];
                                        holderSetMethod.invoke(holder, constants[idx]); } catch (Exception ignored) {}
                                }
                            };
                            event.addListener(slider);
                            overlays.add(new TrackedOverlay(holder, item, mainW, slider, 0, sliderWidth, listTop, listBottom));
                        }
                    } else if (current instanceof Number currentNum && specVal != null && KNOWN_RANGES.containsKey(specVal)) {
                        NumRange r = KNOWN_RANGES.get(specVal);
                        int precision = r.isInt ? 0 : 2;
                        mainW.visible = false;
                        mainW.active = false;
                        int sliderWidth = mainW.getWidth();
                        int rightEdge = mainW.getX() + sliderWidth;

                        ForgeSlider slider = new ForgeSlider(
                                rightEdge - sliderWidth, mainW.getY(), sliderWidth, mainW.getHeight(),
                                Component.empty(), Component.empty(),
                                r.min, Math.max(r.max, currentNum.doubleValue()), currentNum.doubleValue(), r.step, precision, true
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
                        overlays.add(new TrackedOverlay(holder, item, mainW, slider, 0, sliderWidth, listTop, listBottom));
                    } else if (specVal == DialoguesConfig.CLIENT.subtitleColor) {
                        String initVal = (mainW instanceof EditBox eb) ? eb.getValue() : String.valueOf(current);
                        int initRgb = parseHexOrDefault(initVal, DialoguesConfig.CLIENT.getSubtitleRgb());
                        Button colorBtn = Button.builder(buildColorIcon(initRgb), btn -> {
                                    int rgb = randomizeColor();
                                    btn.setMessage(buildColorIcon(rgb));
                                })
                                .bounds(mainW.getX() - 24, mainW.getY(), 20, mainW.getHeight()).build();
                        activeColorButton = colorBtn;
                        activeColorWidget = mainW;
                        activeColorHolder = holder;
                        event.addListener(colorBtn);
                        overlays.add(new TrackedOverlay(holder, item, mainW, colorBtn, mainW.getWidth() + 4, 20, listTop, listBottom));
                    }
                }
            }
        } catch (Exception ignored) {}
    }
        @SubscribeEvent
    public static void onScreenRenderPre(ScreenEvent.Render.Pre event) {
        if (overlays.isEmpty()) return; if (trackedScreenRef == null || trackedScreenRef.get() != event.getScreen()) { clearTrackedState(); return; }
        List<? extends GuiEventListener> currentListChildren = (activeListHandler != null) ? activeListHandler.children() : List.of();
        Screen screen = event.getScreen();
        int topBound = 48;
        int botBound = screen.height - 34;

        int lastVisibleY = -1000;
        for (int i = 0; i < overlays.size(); i++) {
            TrackedOverlay t = overlays.get(i);
            int idx = currentListChildren.indexOf(t.parentItem);
            int y = t.anchor.getY();

            boolean strictlyIncreasing = (y - lastVisibleY) >= 18;
            boolean inBounds = idx >= 0 && strictlyIncreasing && y >= topBound && (y + 20) <= botBound;

            int rightEdge = t.anchor.getX() + t.anchor.getWidth();
            t.overlay.setX(rightEdge - t.rightMargin - t.targetWidth);
            t.overlay.setY(y);
            t.overlay.visible = inBounds;
            t.overlay.active = inBounds;

            if (inBounds) {
                lastVisibleY = y;
            }
        }
        if (activeVoiceSlider != null) syncVoiceSliderFromHolders();
        if (activeFolderButton != null && activeVoiceSlider != null) {
            activeFolderButton.setX(activeVoiceSlider.getX() - 24);
            activeFolderButton.setY(activeVoiceSlider.getY());
            activeFolderButton.visible = activeVoiceSlider.visible;
            activeFolderButton.active = activeVoiceSlider.active;
        }
        if (activeColorButton != null && activeColorWidget != null && activeColorButton.visible) {
            String curHex = null;
            if (activeColorWidget instanceof EditBox eb) curHex = eb.getValue();
            else if (activeColorHolder != null && holderGetMethod != null) {
                try { Object v = holderGetMethod.invoke(activeColorHolder); if (v != null) curHex = v.toString(); } catch (Exception ignored) {}
            }
            if (curHex != null && !curHex.equals(lastCachedHex)) {
                lastCachedHex = curHex;
                lastCachedHexRgb = parseHexOrDefault(curHex, DialoguesConfig.CLIENT.getSubtitleRgb());
            }
            activeColorButton.setMessage(buildColorIcon(curHex != null ? lastCachedHexRgb : DialoguesConfig.CLIENT.getSubtitleRgb()));
        }
        if (activeFolderButton != null && activeFolderButton.visible && activeFolderButton.isMouseOver(event.getMouseX(), event.getMouseY())) {
            event.setCanceled(true);
            screen.render(event.getGuiGraphics(), -1000, -1000, event.getPartialTick());
            activeFolderButton.render(event.getGuiGraphics(), event.getMouseX(), event.getMouseY(), event.getPartialTick());
            List<net.minecraft.util.FormattedCharSequence> lines = List.of(
                    Component.translatable("dialogues.gui.custom_sounds").withStyle(net.minecraft.ChatFormatting.GOLD).getVisualOrderText(),
                    Component.translatable("dialogues.gui.custom_sounds.desc").withStyle(net.minecraft.ChatFormatting.GRAY).getVisualOrderText()
            );
            event.getGuiGraphics().renderTooltip(Minecraft.getInstance().font, lines, event.getMouseX(), event.getMouseY());
        }
    }
    private static int randomizeColor() {
        float hue = RNG.nextFloat();
        float sat = 0.45f + RNG.nextFloat() * 0.50f;
        float bri = 0.88f + RNG.nextFloat() * 0.12f;
        int rgb = Color.HSBtoRGB(hue, sat, bri) & 0xFFFFFF;
        String hex = String.format(Locale.ROOT, "#%06X", rgb);

        if (activeColorWidget instanceof EditBox eb) eb.setValue(hex);
        if (activeColorHolder != null && holderSetMethod != null) {
            try { holderSetMethod.invoke(activeColorHolder, hex); } catch (Exception ignored) {}
        }
        return rgb;
    }

    private static void startPreview(Screen screen) {
        long now = System.currentTimeMillis();
        if (now < voiceCooldownMs) return;
        voiceCooldownMs = now + 1500L;

        String voiceType = DialoguesConfig.CLIENT.voiceType.get().name().toLowerCase(Locale.ROOT);
        float voicePitch = DialoguesConfig.CLIENT.voicePitch.get().floatValue();
        float voiceVol = DialoguesConfig.CLIENT.voiceVolume.get().floatValue();
        int typingSpeed = DialoguesConfig.CLIENT.typingSpeedTicks.get();
        int everyN = DialoguesConfig.CLIENT.soundEveryNChars.get();

        if (configItemClass != null && itemHolderField != null && holderGetMethod != null) {
            try {
                for (GuiEventListener child : screen.children()) {
                    if (child instanceof ContainerEventHandler listHandler) {
                        for (GuiEventListener item : listHandler.children()) {
                            if (!configItemClass.isInstance(item)) continue;
                            Object holder = itemHolderField.get(item);
                            Object specVal = getSpecValue(holder);
                            Object liveVal = holderGetMethod.invoke(holder);
                            if (liveVal == null) continue;

                            if (liveVal instanceof DialoguesConfig.VoiceType vt) voiceType = vt.name().toLowerCase(Locale.ROOT);
                            else if (specVal == DialoguesConfig.CLIENT.voicePitch && liveVal instanceof Number n) voicePitch = n.floatValue();
                            else if (specVal == DialoguesConfig.CLIENT.voiceVolume && liveVal instanceof Number n) voiceVol = n.floatValue();
                            else if (specVal == DialoguesConfig.CLIENT.typingSpeedTicks && liveVal instanceof Number n) typingSpeed = n.intValue();
                            else if (specVal == DialoguesConfig.CLIENT.soundEveryNChars && liveVal instanceof Number n) everyN = n.intValue();
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        Minecraft mc = Minecraft.getInstance();
        UUID uuid = mc.player != null ? mc.player.getUUID() : FALLBACK_UUID;
        previewSound = ClientDialogueHandler.getPreviewSound(uuid, voiceType);
        float cleanPitch = (Float.isNaN(voicePitch) || Float.isInfinite(voicePitch)) ? 0.0f : voicePitch;
        previewBasePitch = cleanPitch > 0.0f ? Math.max(0.5f, Math.min(1.5f, cleanPitch)) : ClientDialogueHandler.getPreviewDefaultPitch(uuid, voiceType);
        previewVolume = Math.max(0.0f, Math.min(2.0f, voiceVol));
        previewStepTicks = Math.max(1, typingSpeed * everyN);
        previewNotesLeft = 5;
        previewTickCounter = 0;

        SoundManager soundManager = mc.getSoundManager();
        soundManager.stop(previewSound.getLocation(), SoundSource.MASTER);
    }

        @SubscribeEvent
    public static void onMouseReleased(ScreenEvent.MouseButtonReleased.Post event) {
        if (configScreenClass != null && configScreenClass.isInstance(event.getScreen()) && activeVoiceSlider != null) {
            for (GuiEventListener child : event.getScreen().children()) {
                if (child instanceof Button btn && btn.active && btn.visible && btn.isMouseOver(event.getMouseX(), event.getMouseY())) {
                    String msg = btn.getMessage().getString().toLowerCase(java.util.Locale.ROOT);
                    if (msg.equals("save") || msg.equals("apply") || msg.equals("\u0441\u043e\u0445\u0440\u0430\u043d\u0438\u0442\u044c") || msg.equals("\u043f\u0440\u0438\u043c\u0435\u043d\u0438\u0442\u044c")) {
                        if (draftChanged) {
                            committedOgg = draftOgg;
                            CustomVoiceSoundManager.setSelectedCustomFile(committedOgg);
                            draftChanged = false;
                            if (Minecraft.getInstance().getConnection() != null) {
                                byte[] b = committedOgg.isEmpty() ? null : CustomVoiceSoundManager.loadLocalOggBytes(committedOgg);
                                com.dialogues.network.ModNetwork.sendToServer(new com.dialogues.network.ClientCustomSoundPacket(b != null ? b : new byte[0]));
                            }
                        }
                    } else if (msg.contains("reset") || msg.contains("\u0441\u0431\u0440\u043e\u0441")) {
                        draftOgg = "";
                        draftChanged = !committedOgg.isEmpty();
                        CustomVoiceSoundManager.setSelectedCustomFile("");
                        if (activeVoiceSlider instanceof net.minecraft.client.gui.components.AbstractSliderButton sl) {
                            try {
                                java.lang.reflect.Field vf = net.minecraft.client.gui.components.AbstractSliderButton.class.getDeclaredField("value");
                                vf.setAccessible(true);
                                vf.setDouble(sl, 0.0);
                                java.lang.reflect.Method um = net.minecraft.client.gui.components.AbstractSliderButton.class.getDeclaredMethod("updateMessage");
                                um.setAccessible(true);
                                um.invoke(sl);
                            } catch (Throwable ignored) {}
                        }
                    }
                }
            }
        }
        if (previewNotesLeft <= 0 || previewSound == null) return;
        if (previewVolume <= 0.001f) { previewNotesLeft = 0; return; }
        if (previewTickCounter <= 0) {
            float pitch = previewBasePitch + RNG.nextFloat() * 0.12f;
if (!CustomVoiceSoundManager.tryPlayCustomVoice(Minecraft.getInstance(), Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getUUID() : FALLBACK_UUID, null, pitch, previewVolume)) {
                            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(previewSound, pitch, previewVolume));
            }
            previewNotesLeft--;
            previewTickCounter = previewStepTicks;
        } else {
            previewTickCounter--;
        }
    }
    @SubscribeEvent
    public static void onEditListRenderPost(ScreenEvent.Render.Post event) {
        if (!CONFIGURED_LOADED) return;
        setup();
        Screen screen = event.getScreen();
        if (editListScreenClass == null || !editListScreenClass.isInstance(screen)) return;
        if (stringEntryHolderField == null || stringHolderGetMethod == null) return;
        int mx = event.getMouseX();
        int my = event.getMouseY();
        if (my < 48 || my > screen.height - 34) return;
        Minecraft mc = Minecraft.getInstance();
        for (GuiEventListener child : screen.children()) {
            if (child instanceof ContainerEventHandler listHandler) {
                for (GuiEventListener entry : listHandler.children()) {
                    if (entry instanceof ContainerEventHandler rowHandler) {
                        AbstractWidget firstBtn = null;
                        for (GuiEventListener w : rowHandler.children()) {
                            if (w instanceof AbstractWidget aw) { firstBtn = aw; break; }
                        }
                        if (firstBtn != null && my >= firstBtn.getY() - 2 && my <= firstBtn.getY() + 22) {
                            try {
                                Object holder = stringEntryHolderField.get(entry);
                                if (holder != null && stringHolderGetMethod.invoke(holder) instanceof String full && !full.isEmpty()) {
                                    event.getGuiGraphics().renderTooltip(mc.font, mc.font.split(Component.literal(full), 240), mx, my);
                                    return;
                                }
                            } catch (Exception ignored) {}
                        }
                    }
                }
            }
        }
    }
}