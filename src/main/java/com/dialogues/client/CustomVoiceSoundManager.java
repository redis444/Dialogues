package com.dialogues.client;

import com.mojang.blaze3d.audio.OggAudioStream;
import com.mojang.logging.LogUtils;
import com.dialogues.DialoguesMod;
import com.dialogues.config.DialoguesConfig;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraftforge.fml.loading.FMLPaths;
import org.lwjgl.BufferUtils;
import org.slf4j.Logger;

import javax.sound.sampled.AudioFormat;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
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
    public static final int MAX_FILE_BYTES = 131072;
    private static final int MAX_PCM_BYTES = 192000;
    private static final int MAX_CACHE_ENTRIES = 32;
    public static final ResourceLocation CUSTOM_SOUND_LOC = new ResourceLocation(DialoguesMod.MOD_ID, "custom_voice");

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
        Util.getPlatform().openFile(getSoundsDir().toFile());
    }

    public static String sanitizeFileName(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty() || s.contains("/") || s.contains("\\") || s.contains("..")) return "";
        if (!s.toLowerCase(Locale.ROOT).endsWith(".ogg")) return "";
        return s.length() <= 64 ? s : "";
    }

    public static List<String> listLocalOggFiles() {
        Path dir = getSoundsDir();
        List<String> out = new ArrayList<>();
        try (Stream<Path> st = Files.list(dir)) {
            st.filter(Files::isRegularFile).forEach(f -> {
                String name = sanitizeFileName(f.getFileName().toString());
                if (!name.isEmpty()) out.add(name);
            });
        } catch (IOException ignored) {}
        Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    public static boolean isValidOggHeader(byte[] data) {
        return data != null && data.length >= 32 && data.length <= MAX_FILE_BYTES
                && data[0] == 'O' && data[1] == 'g' && data[2] == 'g' && data[3] == 'S';
    }
    public static byte[] loadLocalOggBytes(String fileName) {
        String clean = sanitizeFileName(fileName);
        if (clean.isEmpty()) return null;
        Path file = getSoundsDir().resolve(clean);
        try {
            if (!Files.isRegularFile(file)) return null;
            long size = Files.size(file);
            if (size < 32 || size > MAX_FILE_BYTES) return null;
            long mtime = Files.getLastModifiedTime(file).toMillis();
            if (clean.equals(localCachedName) && mtime == localCachedMtime && localCachedBytes != null) {
                return localCachedBytes;
            }
            byte[] bytes = Files.readAllBytes(file);
            if (!isValidOggHeader(bytes)) return null;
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
        if (oggBytes == null || !isValidOggHeader(oggBytes)) {
            REMOTE_PLAYER_OGG.remove(playerId);
            invalidateKey("remote:" + playerId);
        } else {
            REMOTE_PLAYER_OGG.put(playerId, oggBytes);
            invalidateKey("remote:" + playerId);
        }
    }

    public static synchronized void invalidateKey(String key) {
        BUFFER_CACHE.remove(key);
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
        try (OggAudioStream stream = new OggAudioStream(new ByteArrayInputStream(oggBytes))) {
            AudioFormat fmt = stream.getFormat();
            ByteBuffer pcm = stream.read(MAX_PCM_BYTES);
            if (pcm == null || pcm.remaining() <= 0) return null;
            int len = Math.min(pcm.remaining(), MAX_PCM_BYTES);
            ByteBuffer copy = BufferUtils.createByteBuffer(len);
            int oldLimit = pcm.limit();
            pcm.limit(pcm.position() + len);
            copy.put(pcm);
            pcm.limit(oldLimit);
            copy.flip();
            DecodedAudio sb = new DecodedAudio(copy, fmt);
            BUFFER_CACHE.put(cacheKey, sb);
            return sb;
        } catch (Throwable t) {
            LOGGER.warn("Dialogues!: invalid custom ogg for {}", cacheKey);
            return null;
        }
    }

    public static String getSelectedCustomFile() {
        try {
            Path f = FMLPaths.CONFIGDIR.get().resolve("dialogues").resolve("selected_voice.txt");
            if (Files.isRegularFile(f)) return sanitizeFileName(Files.readString(f, java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
        return "";
    }

    public static void setSelectedCustomFile(String fileName) {
        try {
            Path dir = FMLPaths.CONFIGDIR.get().resolve("dialogues");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("selected_voice.txt"), sanitizeFileName(fileName), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception ignored) {}
    }

    public static boolean tryPlayCustomVoice(Minecraft mc, UUID speakerId, String customFileHint, float pitch, float volume) {
        if (mc == null || speakerId == null || volume <= 0.001f) return false;
        boolean isSelf = mc.player != null && speakerId.equals(mc.player.getUUID());
        byte[] ogg = null;
        String key = null;
        if (isSelf) {
            String cfgFile = sanitizeFileName(customFileHint != null ? customFileHint : getSelectedCustomFile());
            if (cfgFile.isEmpty()) return false;
            ogg = loadLocalOggBytes(cfgFile);
            key = "local:" + cfgFile;
        } else {
            if (!DialoguesConfig.CLIENT.allowNetworkCustomVoices.get()) return false;
            ogg = REMOTE_PLAYER_OGG.get(speakerId);
            key = "remote:" + speakerId;
        }
        if (ogg == null) return false;
        DecodedAudio sb = getOrDecodeBuffer(key, ogg);
        if (sb == null) return false;
        mc.getSoundManager().play(new DirectBufferSoundInstance(sb, pitch, volume));
        return true;
    }

    private static final class DirectBufferSoundInstance extends SimpleSoundInstance {
        private final DecodedAudio buffer;

        DirectBufferSoundInstance(DecodedAudio buffer, float pitch, float volume) {
            super(CUSTOM_SOUND_LOC, SoundSource.MASTER, volume, pitch, SoundInstance.createUnseededRandom(), false, 0, Attenuation.NONE, 0.0, 0.0, 0.0, true);
            this.buffer = buffer;
            this.sound = new Sound(CUSTOM_SOUND_LOC.toString(), ConstantFloat.of(1.0f), ConstantFloat.of(1.0f), 1, Sound.Type.FILE, true, false, 16);
        }

        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean looping) {
            return CompletableFuture.completedFuture(new SoundBufferAudioStream(buffer));
        }
    }

    private static final class SoundBufferAudioStream implements AudioStream {
        private final DecodedAudio buffer;
        private boolean consumed = false;

        SoundBufferAudioStream(DecodedAudio buffer) {
            this.buffer = buffer;
        }

        @Override
        public AudioFormat getFormat() {
            return buffer.format;
        }

        @Override
        public ByteBuffer read(int size) {
            if (consumed || buffer.data == null) return BufferUtils.createByteBuffer(0);
            consumed = true;
            ByteBuffer dup = buffer.data.duplicate();
            dup.rewind();
            int len = Math.min(size, dup.remaining());
            ByteBuffer out = BufferUtils.createByteBuffer(len);
            dup.limit(len);
            out.put(dup);
            out.flip();
            return out;
        }

        @Override
        public void close() {}
    }
}