package com.dialogues.client;

import net.minecraft.client.sounds.JOrbisAudioStream;
import com.mojang.logging.LogUtils;
import com.dialogues.DialoguesMod;
import com.dialogues.config.DialoguesConfig;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.neoforged.fml.loading.FMLPaths;
import org.lwjgl.BufferUtils;
import org.slf4j.Logger;

import javax.sound.sampled.AudioFormat;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

public class CustomVoiceSoundManager {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_CACHE_ENTRIES = 32;
    public static final ResourceLocation CUSTOM_SOUND_LOC = ResourceLocation.fromNamespaceAndPath(DialoguesMod.MOD_ID, "custom_voice");

    private static final Map<String, DecodedAudio> BUFFER_CACHE = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, DecodedAudio> eldest) {
            if (size() > MAX_CACHE_ENTRIES) {
                return true;
            }
            return false;
        }
    };

    private static final Map<UUID, byte[]> REMOTE_PLAYER_OGG = new ConcurrentHashMap<>();
    private static volatile byte[] localCachedBytes = null;
    private static volatile String localCachedName = "";
    private static volatile long localCachedMtime = -1L;

    public static Path getSoundsDir() {
        Path dir = FMLPaths.CONFIGDIR.get().resolve("dialogues").resolve("sounds");
        try { Files.createDirectories(dir); } catch (IOException ignored) {}
        return dir;
    }

    public static void openSoundsFolder() {
        invalidateOggCache();
        Util.getPlatform().openFile(getSoundsDir().toFile());
    }

    public static String sanitizeFileName(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty() || s.contains("/") || s.contains("\\") || s.contains("..")) return "";
        if (!s.toLowerCase(Locale.ROOT).endsWith(".ogg")) return "";
        return s.length() <= 64 ? s : "";
    }

    private static volatile List<String> cachedOggList = null;
    private static boolean wasWindowActive = true;

    public static void invalidateOggCache() {
        cachedOggList = null;
    }

    public static List<String> listLocalOggFiles() {
        Minecraft mc = Minecraft.getInstance();
        boolean active = mc != null && mc.isWindowActive();
        if (active && !wasWindowActive) {
            cachedOggList = null;
        }
        wasWindowActive = active;
        if (cachedOggList != null) return cachedOggList;

        Path dir = getSoundsDir();
        java.util.Set<String> set = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Path d : new Path[]{dir, FMLPaths.CONFIGDIR.get().resolve("roselogues").resolve("sounds")}) {
            if (Files.isDirectory(d)) {
                try (Stream<Path> st = Files.list(d)) {
                    st.filter(Files::isRegularFile).forEach(f -> {
                        String name = sanitizeFileName(f.getFileName().toString());
                        if (!name.isEmpty()) set.add(name);
                    });
                } catch (IOException ignored) {}
            }
        }
        cachedOggList = List.copyOf(set);
        return cachedOggList;
    }
    public static boolean isValidOggHeader(byte[] data) {
        return com.dialogues.util.OggValidation.isValidOggHeader(data);
    }
    public static byte[] loadLocalOggBytes(String fileName) {
        String clean = sanitizeFileName(fileName);
        if (clean.isEmpty()) return null;
        Path file = getSoundsDir().resolve(clean);
        try {
            if (!Files.isRegularFile(file)) return null;
            long size = Files.size(file);
            if (size < 32 || size > com.dialogues.util.OggValidation.MAX_FILE_BYTES) return null;
            long mtime = Files.getLastModifiedTime(file).toMillis();
            if (clean.equals(localCachedName) && mtime == localCachedMtime && localCachedBytes != null) {
                return localCachedBytes;
            }
            byte[] bytes = Files.readAllBytes(file);
            if (!isValidOggHeader(bytes)) return null;
            invalidateKey("self:" + clean);
            localCachedName = clean;
            localCachedMtime = mtime;
            localCachedBytes = bytes;
            return bytes;
        } catch (IOException e) {
            return null;
        }
    }

    public static void setRemoteOgg(UUID playerId, byte[] oggBytes) {
        if (playerId == null) return;
        if (!DialoguesConfig.CLIENT.allowNetworkCustomVoices.get() || oggBytes == null || !isValidOggHeader(oggBytes)) {
            REMOTE_PLAYER_OGG.remove(playerId);
            invalidateKey("remote:" + playerId);
        } else {
            if (REMOTE_PLAYER_OGG.size() >= 32 && !REMOTE_PLAYER_OGG.containsKey(playerId)) {
                var first = REMOTE_PLAYER_OGG.keySet().iterator().next();
                REMOTE_PLAYER_OGG.remove(first);
                invalidateKey("remote:" + first);
            }
            REMOTE_PLAYER_OGG.put(playerId, oggBytes);
            invalidateKey("remote:" + playerId);
        }
    }

    public static synchronized void invalidateKey(String key) {
        BUFFER_CACHE.remove(key);
    }

    public static synchronized void clearRemoteVoices() {
        REMOTE_PLAYER_OGG.clear();
        BUFFER_CACHE.keySet().removeIf(k -> k != null && k.startsWith("remote:"));
    }

    public static synchronized void clearAll() {
        REMOTE_PLAYER_OGG.clear();
        BUFFER_CACHE.clear();
        localCachedBytes = null;
        localCachedName = "";
        localCachedMtime = -1L;
    }

    private record DecodedAudio(ByteBuffer data, AudioFormat format) {}

    private static synchronized DecodedAudio getOrDecodeBuffer(String cacheKey, byte[] oggBytes) {
        if (!isValidOggHeader(oggBytes)) return null;
        DecodedAudio existing = BUFFER_CACHE.get(cacheKey);
        if (existing != null) return existing;
        try (JOrbisAudioStream stream = new JOrbisAudioStream(new ByteArrayInputStream(oggBytes))) {
            AudioFormat fmt = stream.getFormat();
            int maxBytes = Math.max(2, (int) (fmt.getSampleRate() * Math.max(2, fmt.getFrameSize()) * 0.22f)); ByteBuffer pcm = stream.read(maxBytes);
            if (pcm == null || pcm.remaining() <= 0) return null;
            int len = Math.min(pcm.remaining(), maxBytes);
            ByteBuffer copy = BufferUtils.createByteBuffer(len).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            int oldLimit = pcm.limit();
            pcm.limit(pcm.position() + len);
            copy.put(pcm);
            pcm.limit(oldLimit);
            copy.flip(); int fw = Math.max(2, len / 6), fs = len - fw; for (int i = 0; i + 1 < len; i += 2) { float g = (i > fs) ? Math.max(0f, 1f - (float)(i - fs) / fw) : 1f; int s = (int)(copy.getShort(i) * g); copy.putShort(i, (short)Math.max(-16384, Math.min(16384, s))); }
            DecodedAudio sb = new DecodedAudio(copy.asReadOnlyBuffer(), fmt);
            BUFFER_CACHE.put(cacheKey, sb);
            return sb;
        } catch (Throwable t) {
            LOGGER.warn("Dialogues!: invalid custom ogg for {}", cacheKey);
            return null;
        }
    }

    private static volatile String selectedCustomOgg = loadSavedSelection();

    private static String loadSavedSelection() {
        try {
            Path p = getSoundsDir().getParent().resolve("selected_voice.txt");
            if (Files.isRegularFile(p)) return sanitizeFileName(Files.readString(p, StandardCharsets.UTF_8));
        } catch (Throwable ignored) {}
        return "";
    }

    public static String getSelectedCustomFile() {
        return sanitizeFileName(selectedCustomOgg);
    }

    public static void setSelectedCustomFile(String fileName) {
        selectedCustomOgg = sanitizeFileName(fileName);
        try {
            Path p = getSoundsDir().getParent().resolve("selected_voice.txt");
            Files.createDirectories(p.getParent());
            Files.writeString(p, selectedCustomOgg, StandardCharsets.UTF_8);
        } catch (Throwable ignored) {}
    }

    public static boolean tryPlayCustomVoice(Minecraft mc, UUID speakerId, String customFileHint, float pitch, float volume) {
        if (mc == null || speakerId == null || volume <= 0.001f) return false;
        boolean isSelf = (mc.player == null) || speakerId.equals(mc.player.getUUID());
        byte[] ogg;
        String cacheKey;
        if (isSelf) {
            String cfgFile = sanitizeFileName(customFileHint != null ? customFileHint : getSelectedCustomFile());
            if (cfgFile.isEmpty()) return false;
            ogg = loadLocalOggBytes(cfgFile);
            cacheKey = "self:" + cfgFile;
        } else {
            if (!DialoguesConfig.CLIENT.allowNetworkCustomVoices.get()) return false;
            ogg = REMOTE_PLAYER_OGG.get(speakerId);
            cacheKey = "remote:" + speakerId;
        }
        if (!isValidOggHeader(ogg)) return false;
        mc.getSoundManager().play(new RawOggSoundInstance(cacheKey, ogg, pitch, volume));
        return true;
    }
    private static final class CachedPcmStream implements AudioStream { private final ByteBuffer d; private final AudioFormat f; CachedPcmStream(ByteBuffer d, AudioFormat f) { this.d = d; this.f = f; } @Override public AudioFormat getFormat() { return f; } @Override public ByteBuffer read(int sz) { int r = d.remaining(); if (r <= 0) return BufferUtils.createByteBuffer(0); int k = Math.min(sz, r); ByteBuffer s = d.slice(); s.limit(k); d.position(d.position() + k); return s; } @Override public void close() {} }
    private static final class RawOggSoundInstance extends net.minecraft.client.resources.sounds.AbstractSoundInstance {
        private final String key; private final byte[] oggBytes;

        RawOggSoundInstance(String key, byte[] oggBytes, float pitch, float volume) {
            super(CUSTOM_SOUND_LOC, SoundSource.MASTER, SoundInstance.createUnseededRandom());
            this.volume = volume;
            this.pitch = pitch;
            this.attenuation = Attenuation.NONE;
            this.relative = true;
            this.looping = false;
            this.delay = 0;
            this.key = key; this.oggBytes = oggBytes;
            this.sound = new Sound(CUSTOM_SOUND_LOC, ConstantFloat.of(1.0f), ConstantFloat.of(1.0f), 1, Sound.Type.FILE, true, false, 16);
        }

        @Override
        public net.minecraft.client.sounds.WeighedSoundEvents resolve(net.minecraft.client.sounds.SoundManager manager) {
            net.minecraft.client.sounds.WeighedSoundEvents weighed = new net.minecraft.client.sounds.WeighedSoundEvents(CUSTOM_SOUND_LOC, null);
            weighed.addSound(this.sound);
            return weighed;
        }

        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean looping) {
            return CompletableFuture.supplyAsync(() -> {
                try {
                    DecodedAudio c = getOrDecodeBuffer(key, oggBytes); return c != null ? new CachedPcmStream(c.data.duplicate(), c.format) : new EmptyAudioStream();
                } catch (Exception e) {
                    LOGGER.warn("Dialogues!: failed to stream custom ogg", e);
                    return new EmptyAudioStream();
                }
            }, Util.backgroundExecutor());
        }
    }

    private static final class EmptyAudioStream implements AudioStream {
        private static final AudioFormat FMT = new AudioFormat(44100f, 16, 1, true, false);
        @Override public AudioFormat getFormat() { return FMT; }
        @Override public ByteBuffer read(int size) { return BufferUtils.createByteBuffer(0); }
        @Override public void close() {}
    }
}