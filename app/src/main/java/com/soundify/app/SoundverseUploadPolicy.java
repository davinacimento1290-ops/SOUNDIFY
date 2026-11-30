package com.soundify.app;

/**
 * Central policy for audio files submitted to Soundverse.
 *
 * Soundverse documents a maximum upload size of 60 MiB per file.
 * Keep this check at the file-selection boundary and revalidate immediately
 * before any network upload.
 */
public final class SoundverseUploadPolicy {
    public static final long MAX_FILE_BYTES = 60L * 1024L * 1024L;

    private SoundverseUploadPolicy() {
        // Utility class.
    }

    public static boolean supportedExtension(String extension) {\n        if (extension == null) return false;\n        switch (extension.toLowerCase(java.util.Locale.ROOT)) {\n            case ".mp3": case ".m4a": case ".mp4": case ".wav": case ".aac":\n            case ".flac": case ".ogg": case ".opus": case ".webm": case ".3gp":\n                return true;\n            default: return false;\n        }\n    }\n\n    public static boolean isAllowed(long fileSizeBytes) {
        return fileSizeBytes > 0L && fileSizeBytes <= MAX_FILE_BYTES;
    }

    public static String rejectionMessage(long fileSizeBytes) {
        if (fileSizeBytes <= 0L) {
            return "Não foi possível identificar o tamanho do arquivo.";
        }
        return "Arquivo acima do limite do Soundverse. O máximo permitido é 60 MiB (62.914.560 bytes).";
    }
}
