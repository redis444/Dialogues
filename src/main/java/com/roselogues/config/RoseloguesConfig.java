package com.roselogues.config;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class RoseloguesConfig {
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Common COMMON;

    public static final ForgeConfigSpec CLIENT_SPEC;
    public static final Client CLIENT;

    public enum LanguageMode { AUTO, EN, RU }
    public enum VoiceType { AUTO, HARP, FLUTE, GUITAR, XYLOPHONE, BANJO, BASS }
    public enum Personality { DEFAULT, OPTIMIST, CYNIC, CAUTIOUS, RECKLESS }
