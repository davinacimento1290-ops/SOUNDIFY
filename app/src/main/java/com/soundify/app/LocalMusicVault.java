package com.soundify.app;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.UUID;

import android.database.Cursor;
import android.provider.OpenableColumns;
/**
 * App-private music vault. Imports are staged, fsynced, verified and atomically renamed.
 * The 10 GB ceiling includes library files, cover artwork and the recycle bin.
 */
final class LocalMusicVault {
    static final long MAX_BYTES = 10L * 1000L * 1000L * 1000L;
    private static final long RESERVED_FREE_BYTES = 32L * 1024L * 1024L;

    static final class ImportResult {
        final File file;
        final long bytes;
        final String sha256;

        ImportResult(File file, long bytes, String sha256) {
            this.file = file;
            this.bytes = bytes;
            this.sha256 = sha256;
        }
    }

    static final class StorageStats {
        final long usedBytes;
        final long freeBytes;
        final int tracks;

        StorageStats(long usedBytes, long freeBytes, int tracks) {
            this.usedBytes = usedBytes;
            this.freeBytes = freeBytes;
            this.tracks = tracks;
        }

        long remainingQuotaBytes() {
            return Math.max(0L, MAX_BYTES - usedBytes);
        }
    }

    private LocalMusicVault() { }

    static File libraryDirectory(Context context) {
        return new File(context.getFilesDir(), "music-library");
    }

    static File trashDirectory(Context context) {
        return new File(context.getFilesDir(), "music-trash");
    }

    static boolean isAudioFile(File file) {
        if (file == null || !file.isFile()) return false;
        String name = file.getName().toLowerCase(Locale.ROOT);
        return name.matches(".*\\.(mp3|m4a|aac|flac|wav|ogg|opus|wma|mp4|3gp|amr)$");
    }

    static StorageStats getStats(Context context) {
        File library = libraryDirectory(context);
        File trash = trashDirectory(context);
        long used = directoryBytes(library) + directoryBytes(trash);
        int tracks = countAudioFiles(library) + countAudioFiles(trash);
        File base = context.getFilesDir();
        return new StorageStats(used, base.getUsableSpace(), tracks);
    }

    static void recoverInterruptedImports(Context context) {
        removePartialFiles(libraryDirectory(context));
        removePartialFiles(trashDirectory(context));
    }

    static ImportResult importFromUri(Context context, Uri source, String originalName) throws Exception {
        if (source == null) throw new IllegalArgumentException("Arquivo de origem inválido.");
        File library = libraryDirectory(context);
        if (!library.exists() && !library.mkdirs()) {
            throw new java.io.IOException("Não foi possível criar a biblioteca local.");
        }
        if (!library.isDirectory()) throw new java.io.IOException("A biblioteca local não é uma pasta válida.");

        String safeName = sanitizeName(originalName);
        long expectedSize = querySize(context, source);
        StorageStats stats = getStats(context);
        if (expectedSize > 0L && expectedSize > stats.remainingQuotaBytes()) {
            throw new java.io.IOException("Limite de 10 GB da biblioteca SOUNDIFY atingido.");
        }
        if (expectedSize > 0L && library.getUsableSpace() < expectedSize + RESERVED_FREE_BYTES) {
            throw new java.io.IOException("Espaço livre insuficiente no celular para importar esta música.");
        }

        String id = UUID.randomUUID().toString().replace("-", "");
        File destination = new File(library, id.substring(0, 12) + "_" + safeName);
        File temporary = new File(library, "." + id + ".part");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        long copied = 0L;
        boolean committed = false;
        try {
            try (InputStream input = context.getContentResolver().openInputStream(source);
                 FileOutputStream output = new FileOutputStream(temporary, false)) {
                if (input == null) throw new java.io.IOException("O Android não conseguiu abrir o arquivo selecionado.");
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    if (read == 0) continue;
                    copied += read;
                    if (copied > MAX_BYTES - stats.usedBytes) {
                        throw new java.io.IOException("A biblioteca atingiria o limite máximo de 10 GB.");
                    }
                    if (library.getUsableSpace() < read + RESERVED_FREE_BYTES) {
                        throw new java.io.IOException("Espaço livre insuficiente durante a importação.");
                    }
                    output.write(buffer, 0, read);
                    digest.update(buffer, 0, read);
                }
                output.flush();
                output.getFD().sync();
            }
            if (copied <= 0L || !temporary.isFile() || temporary.length() != copied) {
                throw new java.io.IOException("A cópia da música ficou incompleta.");
            }
            String hash = toHex(digest.digest());
            if (!temporary.renameTo(destination)) {
                throw new java.io.IOException("Não foi possível finalizar a gravação segura da música.");
            }
            committed = true;
            return new ImportResult(destination, copied, hash);
        } finally {
            if (!committed && temporary.exists()) temporary.delete();
        }
    }

    static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (read > 0) digest.update(buffer, 0, read);
            }
        }
        return toHex(digest.digest());
    }

    private static long querySize(Context context, Uri source) {
        try (Cursor cursor = context.getContentResolver().query(
                source, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (index >= 0 && !cursor.isNull(index)) return Math.max(-1L, cursor.getLong(index));
            }
        } catch (Exception ignored) { }
        return -1L;
    }

    private static long directoryBytes(File directory) {
        if (directory == null || !directory.exists()) return 0L;
        if (directory.isFile()) return directory.length();
        File[] children = directory.listFiles();
        if (children == null) return 0L;
        long total = 0L;
        for (File child : children) {
            long size = directoryBytes(child);
            if (Long.MAX_VALUE - total < size) return Long.MAX_VALUE;
            total += size;
        }
        return total;
    }

    private static int countAudioFiles(File directory) {
        if (directory == null || !directory.exists()) return 0;
        if (directory.isFile()) {
            String name = directory.getName().toLowerCase(Locale.ROOT);
            return name.endsWith(".part") ? 0
                : name.matches(".*\\.(mp3|m4a|aac|flac|wav|ogg|opus|wma|mp4|3gp|amr)$") ? 1 : 0;
        }
        File[] children = directory.listFiles();
        if (children == null) return 0;
        int total = 0;
        for (File child : children) total += countAudioFiles(child);
        return total;
    }

    private static void removePartialFiles(File directory) {
        if (directory == null || !directory.exists()) return;
        File[] children = directory.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) removePartialFiles(child);
            else if (child.getName().endsWith(".part")) child.delete();
        }
    }

    private static String sanitizeName(String value) {
        String name = value == null ? "audio" : value.trim();
        name = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) name = "audio";
        if (name.length() > 150) {
            int dot = name.lastIndexOf('.');
            String extension = dot > 0 && name.length() - dot <= 12 ? name.substring(dot) : "";
            name = name.substring(0, Math.min(130, name.length() - extension.length())) + extension;
        }
        return name;
    }

    private static String toHex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        return result.toString();
    }
}
