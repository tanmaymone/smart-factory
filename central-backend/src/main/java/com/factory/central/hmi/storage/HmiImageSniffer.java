package com.factory.central.hmi.storage;

import org.springframework.http.MediaType;

public final class HmiImageSniffer {

    private static final byte[] PNG_MAGIC = {
        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    private HmiImageSniffer() {}

    public enum Format {
        JPEG(MediaType.IMAGE_JPEG_VALUE),
        PNG(MediaType.IMAGE_PNG_VALUE),
        WEBP("image/webp");

        private final String mediaType;

        Format(String mediaType) {
            this.mediaType = mediaType;
        }

        public String mediaType() {
            return mediaType;
        }
    }

    public static Format sniff(byte[] header) {
        if (header == null || header.length < 3) {
            return null;
        }
        if (header[0] == (byte) 0xFF && header[1] == (byte) 0xD8 && header[2] == (byte) 0xFF) {
            return Format.JPEG;
        }
        if (header.length >= 8 && matches(header, PNG_MAGIC)) {
            return Format.PNG;
        }
        if (header.length >= 12
                && header[0] == 'R'
                && header[1] == 'I'
                && header[2] == 'F'
                && header[3] == 'F'
                && header[8] == 'W'
                && header[9] == 'E'
                && header[10] == 'B'
                && header[11] == 'P') {
            return Format.WEBP;
        }
        return null;
    }

    private static boolean matches(byte[] data, byte[] prefix) {
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}