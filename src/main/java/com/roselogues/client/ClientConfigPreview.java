
    @SubscribeEvent
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        clearTrackedState();
        if (!CONFIGURED_LOADED) return;
        setup();

        Screen screen = event.getScreen();
        String titleLower = screen.getTitle().getString().toLowerCase(Locale.ROOT);
        if (configScreenClass == null || !configScreenClass.isInstance(screen)) return;
        if (!titleLower.contains("roselogues")) return;
        if (configItemClass == null || itemHolderField == null || holderGetMethod == null || holderSetMethod == null) return;

        if (titleLower.contains("voice")) {
            EditBox searchBox = null;
            for (GuiEventListener child : screen.children()) {
                if (child instanceof EditBox eb && eb.getY() < 45) { searchBox = eb; break; }
            }
            if (searchBox != null) {
                int btnW = 58;
                int newSearchW = Math.max(80, searchBox.getWidth() - btnW - 4);
                searchBox.setWidth(newSearchW);
                event.addListener(Button.builder(Component.literal("\u25b6 Voice"), btn -> startPreview(screen))
                        .bounds(searchBox.getX() + newSearchW + 4, searchBox.getY() - 1, btnW, 20)
                        .build());
            }
        }

        int listTop = 50;
        int listBottom = screen.height - 34;

        try {
            for (GuiEventListener child : screen.children()) {
                if (!(child instanceof ContainerEventHandler listHandler)) continue;
                activeListHandler = listHandler;
                for (GuiEventListener item : listHandler.children()) {
                    if (!configItemClass.isInstance(item)) continue;
                    Object holder = itemHolderField.get(item);
                    if (holder == null) continue;

                    Object current = holderGetMethod.invoke(holder);
                    Object specVal = getSpecValue(holder);
                    AbstractWidget mainW = findMainWidget(item);
                    if (mainW == null) continue;

                    if (current instanceof Enum<?> currentEnum) {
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
                                    try { holderSetMethod.invoke(holder, constants[idx]); } catch (Exception ignored) {}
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
                        overlays.add(new TrackedOverlay(holder, item, mainW, slider, 0, sliderWidth, listTop, listBottom));
                    } else if (specVal == RoseloguesConfig.CLIENT.subtitleColor) {
                        String initVal = (mainW instanceof EditBox eb) ? eb.getValue() : String.valueOf(current);
                        int initRgb = parseHexOrDefault(initVal, RoseloguesConfig.CLIENT.getSubtitleRgb());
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
            boolean inBounds = presentInList && uniqueY && (y + 6) >= t.listTop && (y + 14) <= t.listBottom;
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

        String voiceType = RoseloguesConfig.CLIENT.voiceType.get().name().toLowerCase(Locale.ROOT);
        float voicePitch = RoseloguesConfig.CLIENT.voicePitch.get().floatValue();
        float voiceVol = RoseloguesConfig.CLIENT.voiceVolume.get().floatValue();
        int typingSpeed = RoseloguesConfig.CLIENT.typingSpeedTicks.get();
        int everyN = RoseloguesConfig.CLIENT.soundEveryNChars.get();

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

                            if (liveVal instanceof RoseloguesConfig.VoiceType vt) voiceType = vt.name().toLowerCase(Locale.ROOT);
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
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!overlays.isEmpty() && ++syncSliderTicks >= 5) {
            syncSliderTicks = 0;
            boolean mouseDown = org.lwjgl.glfw.GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().getWindow(), 0) == 1;
            if (!mouseDown && holderGetMethod != null) {
                for (TrackedOverlay ov : overlays) {
                    if (ov.overlay() instanceof ForgeSlider fs) {
                        try {
                            Object val = holderGetMethod.invoke(ov.holder());
                            if (val instanceof Enum<?> e && fs.getValueInt() != e.ordinal()) fs.setValue(e.ordinal());
                            else if (val instanceof Number n && Math.abs(fs.getValue() - n.doubleValue()) > 0.0001) fs.setValue(n.doubleValue());
                        } catch (Exception ignored) {}
                    }
                }
            }
        }
        if (previewNotesLeft <= 0 || previewSound == null) return;
        if (previewVolume <= 0.001f) { previewNotesLeft = 0; return; }
        if (previewTickCounter <= 0) {
            float pitch = previewBasePitch + RNG.nextFloat() * 0.12f;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(previewSound, pitch, previewVolume));
            previewNotesLeft--;
            previewTickCounter = previewStepTicks;
        } else {
            previewTickCounter--;
        }
    }
}