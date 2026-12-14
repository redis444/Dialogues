package com.roselume.client;

import com.roselume.RoselumeMod;
import com.roselume.config.RoselumeConfig;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.gui.widget.ForgeSlider;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Mod.EventBusSubscriber(modid = RoselumeMod.MOD_ID, value = Dist.CLIENT)
public class ClientConfigPreview {

    private static final boolean CONFIGURED_LOADED = ModList.get().isLoaded("configured");

    private record TrackedOverlay(Object holder, GuiEventListener parentItem, AbstractWidget anchor, AbstractWidget overlay, int targetWidth) {}
    private record NumRange(double min, double max, double step) {}

    private static boolean initDone = false;
    private static Class<?> configScreenClass = null;
    private static Class<?> configItemClass = null;
    private static Field itemHolderField = null;
    private static Method holderGetMethod = null;
    private static Method holderSetMethod = null;

    private static final Map<Object, NumRange> KNOWN_RANGES = new IdentityHashMap<>();
    private static final List<TrackedOverlay> overlays = new ArrayList<>();
    private static WeakReference<Screen> trackedScreenRef = null;
    private static ContainerEventHandler activeListHandler = null;

    private static void setup() {
        if (KNOWN_RANGES.isEmpty()) {
            KNOWN_RANGES.put(RoselumeConfig.COMMON.lightThreshold, new NumRange(0, 15, 1));
            KNOWN_RANGES.put(RoselumeConfig.COMMON.manualUnequipCooldownMs, new NumRange(0, 60000, 500));
            KNOWN_RANGES.put(RoselumeConfig.COMMON.fallbackCheckIntervalMs, new NumRange(0, 10000, 250));
        }
        if (initDone) return;
        initDone = true;
        try {
            configScreenClass = Class.forName("com.mrcrayfish.configured.client.screen.ConfigScreen");
            configItemClass = Class.forName("com.mrcrayfish.configured.client.screen.ConfigScreen$ConfigItem");
            Class<?> iVal = Class.forName("com.mrcrayfish.configured.api.IConfigValue");
            for (Field f : configItemClass.getDeclaredFields()) {
                if (iVal.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    itemHolderField = f;
                    break;
                }
            }
            holderGetMethod = iVal.getMethod("get");
            for (Method m : iVal.getMethods()) {
                if (m.getName().equals("set") && m.getParameterCount() == 1) {
                    holderSetMethod = m;
                    break;
                }
            }
        } catch (Exception ignored) {}
    }

    private static Object getSpecValue(Object holder) {
        if (holder == null) return null;
        for (Field f : holder.getClass().getDeclaredFields()) {
            if (ForgeConfigSpec.ConfigValue.class.isAssignableFrom(f.getType())) {
                try {
                    f.setAccessible(true);
                    return f.get(holder);
                } catch (Exception ignored) {}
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

    private static void clearTrackedState() {
        overlays.clear();
        trackedScreenRef = null;
        activeListHandler = null;
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (!overlays.isEmpty() || activeListHandler != null) clearTrackedState();
    }

    @SubscribeEvent
    public static void onScreenClosing(ScreenEvent.Closing event) {
        if (configScreenClass != null && configScreenClass.isInstance(event.getScreen())) {
            clearTrackedState();
        }
    }
    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        clearTrackedState();
        if (!CONFIGURED_LOADED) return;
        setup();

        Screen screen = event.getScreen();
        String titleLower = screen.getTitle().getString().toLowerCase(Locale.ROOT);
        if (configScreenClass == null || !configScreenClass.isInstance(screen)) return;
        if (!titleLower.contains("roselume")) return;
        if (configItemClass == null || itemHolderField == null || holderGetMethod == null || holderSetMethod == null) return;

        try {
            for (GuiEventListener child : screen.children()) {
                if (!(child instanceof ContainerEventHandler listHandler)) continue;
                trackedScreenRef = new WeakReference<>(screen);
                activeListHandler = listHandler;
                for (GuiEventListener item : listHandler.children()) {
                    if (!configItemClass.isInstance(item)) continue;
                    Object holder = itemHolderField.get(item);
                    if (holder == null) continue;

                    Object current = holderGetMethod.invoke(holder);
                    Object specVal = getSpecValue(holder);
                    AbstractWidget mainW = findMainWidget(item);
                    if (mainW == null) continue;

                    if (current instanceof Number currentNum && specVal != null && KNOWN_RANGES.containsKey(specVal)) {
                        NumRange r = KNOWN_RANGES.get(specVal);
                        mainW.visible = false;
                        mainW.active = false;
                        int sliderWidth = mainW.getWidth();
                        int rightEdge = mainW.getX() + sliderWidth;

                        ForgeSlider slider = new ForgeSlider(
                                rightEdge - sliderWidth, mainW.getY(), sliderWidth, mainW.getHeight(),
                                Component.empty(), Component.empty(),
                                r.min, Math.max(r.max, currentNum.doubleValue()), currentNum.doubleValue(), r.step, 0, true
                        ) {
                            @Override
                            protected void applyValue() {
                                try {
                                    int val = (int) Math.round(this.getValue());
                                    holderSetMethod.invoke(holder, val);
                                    if (mainW instanceof EditBox eb) eb.setValue(Integer.toString(val));
                                } catch (Exception ignored) {}
                            }
                        };
                        event.addListener(slider);
                        overlays.add(new TrackedOverlay(holder, item, mainW, slider, sliderWidth));
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    @SubscribeEvent
    public static void onScreenRenderPre(ScreenEvent.Render.Pre event) {
        if (overlays.isEmpty()) return;
        if (trackedScreenRef == null || trackedScreenRef.get() != event.getScreen()) {
            clearTrackedState();
            return;
        }
        List<? extends GuiEventListener> currentListChildren = (activeListHandler != null) ? activeListHandler.children() : List.of();
        Screen screen = event.getScreen();
        int topBound = 48;
        int botBound = screen.height - 34;

        int lastVisibleY = -1000;
        for (TrackedOverlay t : overlays) {
            int idx = currentListChildren.indexOf(t.parentItem);
            int y = t.anchor.getY();

            boolean strictlyIncreasing = (y - lastVisibleY) >= 18;
            boolean inBounds = idx >= 0 && strictlyIncreasing && y >= topBound && (y + 20) <= botBound;

            int rightEdge = t.anchor.getX() + t.anchor.getWidth();
            t.overlay.setX(rightEdge - t.targetWidth);
            t.overlay.setY(y);
            t.overlay.visible = inBounds;
            t.overlay.active = inBounds;

            if (inBounds) {
                lastVisibleY = y;
            }
        }
    }

    @SubscribeEvent
    public static void onMouseReleased(ScreenEvent.MouseButtonReleased.Post event) {
        if (overlays.isEmpty() || holderGetMethod == null) return;
        if (trackedScreenRef == null || trackedScreenRef.get() != event.getScreen()) {
            clearTrackedState();
            return;
        }
        for (TrackedOverlay ov : overlays) {
            if (ov.overlay().visible && ov.overlay() instanceof ForgeSlider fs) {
                try {
                    Object val = holderGetMethod.invoke(ov.holder());
                    if (val instanceof Number n && Math.abs(fs.getValue() - n.doubleValue()) > 0.0001) {
                        fs.setValue(n.doubleValue());
                    }
                } catch (Exception ignored) {}
            }
        }
    }
}