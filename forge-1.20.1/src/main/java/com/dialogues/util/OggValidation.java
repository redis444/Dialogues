package com.dialogues.util;

public final class OggValidation {
    public static final int MAX_FILE_BYTES = 131072;

    private OggValidation() {}

    public static boolean isValidOggHeader(byte[] data) {
        return data != null
                && data.length >= 32
                && data.length <= MAX_FILE_BYTES
                && data[0] == 'O'
                && data[1] == 'g'
                && data[2] == 'g'
                && data[3] == 'S' && hasVorbisId(data);
    }
    private static boolean hasVorbisId(byte[] d) {
        for (int i = 24, lim = Math.min(d.length - 7, 64); i <= lim; i++) {
            if (d[i] == 1 && d[i+1] == 'v' && d[i+2] == 'o' && d[i+3] == 'r' && d[i+4] == 'b' && d[i+5] == 'i' && d[i+6] == 's') return true;
        }
        return false;
    }
}