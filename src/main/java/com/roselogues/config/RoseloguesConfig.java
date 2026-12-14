
            builder.push("subtitles");
            stayDurationTicks = builder.defineInRange("stayDurationTicks", 50, 5, 200);
            subtitleColor = builder.define("subtitleColor", "#FFFFFF", Client::isValidHex);
            textAnimation = TEXT_ANIMATOR_LOADED ? builder.defineEnum("textAnimation", TextAnimationType.NONE) : null;
            enableWorldSubtitles = builder.define("enableWorldSubtitles", true);
            worldSubtitleHeight = builder.defineInRange("worldSubtitleHeight", 0.55, 0.0, 1.5);
            worldSubtitleScale = builder.defineInRange("worldSubtitleScale", 1.0, 0.5, 2.0);
            worldSubtitleDistance = builder.defineInRange("worldSubtitleDistance", 24, 4, 64);
            ownSubtitleOffsetY = builder.defineInRange("ownSubtitleOffsetY", 0, -50, 100);
            builder.pop();

            builder.push("custom_reactions");
            customOrePhrases = builder.defineListAllowEmpty("customOrePhrases", List.of(), o -> o instanceof String);
            customKillPhrases = builder.defineListAllowEmpty("customKillPhrases", List.of(), o -> o instanceof String);
            customHurtByPhrases = builder.defineListAllowEmpty("customHurtByPhrases", List.of(), o -> o instanceof String);
            customPassiveAttackPhrases = builder.defineListAllowEmpty("customPassiveAttackPhrases", List.of(), o -> o instanceof String);
            builder.pop();

            Set<String> allKeys = new TreeSet<>(PhraseManager.defaultPhrases.getOrDefault("en", Map.of()).keySet());
            allKeys.addAll(PhraseManager.defaultPhrases.getOrDefault("ru", Map.of()).keySet());
            allKeys.removeIf(Client::isFilteredOutByMissingMod);

            builder.push("phrases_en");
            for (String key : allKeys) {
                var b = ALL_TRIGGERS.contains(key) ? builder.translation("roselogues.config.trigger." + key) : builder;
                phrasesEn.put(key, b.defineListAllowEmpty(key, PhraseManager.getDefaultList("en", key), o -> o instanceof String));
            }
            builder.pop();

            builder.push("phrases_ru");
            for (String key : allKeys) {
                var b = ALL_TRIGGERS.contains(key) ? builder.translation("roselogues.config.trigger." + key) : builder;
                phrasesRu.put(key, b.defineListAllowEmpty(key, PhraseManager.getDefaultList("ru", key), o -> o instanceof String));
            }
            builder.pop();
        }

        private static boolean isFilteredOutByMissingMod(String key) {
            if ("drink_rain".equals(key) || "drown".equals(key)) return true;
            for (var entry : MOD_REQUIRED_TRIGGERS.entrySet()) {
                String prefix = entry.getKey();
                if (key.equals(prefix) || key.startsWith(prefix + "_")) {
                    if (!ModList.get().isLoaded(entry.getValue())) return true;
                }
            }
            return false;
        }

        public static boolean isValidHex(Object obj) {
            if (!(obj instanceof String s)) return false;
            String clean = s.trim();
            if (clean.startsWith("#")) clean = clean.substring(1);
            if (clean.length() != 6) return false;
            for (int i = 0; i < 6; i++) {
                char c = clean.charAt(i);
                boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
                if (!ok) return false;
            }
            return true;
        }

        public void refreshCaches() {
            String hex = subtitleColor.get();
            if (isValidHex(hex)) {
                String clean = hex.trim();
                if (clean.startsWith("#")) clean = clean.substring(1);
                cachedRgb = Integer.parseInt(clean, 16) & 0xFFFFFF;
            } else {
                cachedRgb = 0xFFFFFF;
            }
            cachedOreMap = parseCustomMap(customOrePhrases.get());
            cachedKillMap = parseCustomMap(customKillPhrases.get());
            cachedHurtByMap = parseCustomMap(customHurtByPhrases.get());
            cachedPassiveMap = parseCustomMap(customPassiveAttackPhrases.get());
            PhraseManager.syncFromConfig();
        }

        private static Map<String, List<String>> parseCustomMap(List<? extends String> rawList) {
            if (rawList == null || rawList.isEmpty()) return Map.of();
            Map<String, List<String>> map = new HashMap<>();
            int totalAdded = 0;
            for (String entry : rawList) {
                if (entry == null || totalAdded >= 256) continue;
                int sep = entry.indexOf('|');
                if (sep <= 0 || sep >= entry.length() - 1) continue;
                String id = entry.substring(0, sep).trim().toLowerCase(Locale.ROOT);
                if (ResourceLocation.tryParse(id) == null || !id.contains(":")) continue;
                String phrase = entry.substring(sep + 1).trim();
                if (phrase.isEmpty()) continue;
                if (phrase.length() > 256) phrase = phrase.substring(0, 256);
                List<String> list = map.computeIfAbsent(id, k -> new ArrayList<>());
                if (list.size() < 32) {
                    list.add(phrase);
                    totalAdded++;
                }
            }
            return Collections.unmodifiableMap(map);
        }

        public int getSubtitleRgb() { return cachedRgb; }
        public TextAnimationType getTextAnimation() { return (!TEXT_ANIMATOR_LOADED || textAnimation == null) ? TextAnimationType.NONE : textAnimation.get(); }
        public List<String> getCustomOrePhrases(ResourceLocation id) { return id == null ? List.of() : cachedOreMap.getOrDefault(id.toString().toLowerCase(Locale.ROOT), List.of()); }
        public List<String> getCustomKillPhrases(ResourceLocation id) { return id == null ? List.of() : cachedKillMap.getOrDefault(id.toString().toLowerCase(Locale.ROOT), List.of()); }
        public List<String> getCustomHurtByPhrases(ResourceLocation id) { return id == null ? List.of() : cachedHurtByMap.getOrDefault(id.toString().toLowerCase(Locale.ROOT), List.of()); }
        public List<String> getCustomPassiveAttackPhrases(ResourceLocation id) { return id == null ? List.of() : cachedPassiveMap.getOrDefault(id.toString().toLowerCase(Locale.ROOT), List.of()); }
    }
}