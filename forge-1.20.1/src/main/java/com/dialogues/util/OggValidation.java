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
                && data[3] == 'S';
    }
}