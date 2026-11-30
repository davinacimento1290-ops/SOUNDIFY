package com.soundify.app;

import android.content.Context;
import android.net.Uri;
import android.provider.OpenableColumns;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** HTTPS client for the SOUNDIFY FastAPI backend. All calls run on a worker thread. */
final class SoundifyApiClient {
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 120000;
    private static final long MAX_OUTPUT_BYTES = 120L * 1024L * 1024L;

    private SoundifyApiClient() { }

    static String baseUrl() {
        String value = BuildConfig.SOUNDIFY_API_BASE_URL == null ? "" : BuildConfig.SOUNDIFY_API_BASE_URL.trim();
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        return value;
    }

    static boolean isConfigured() {
        String base = baseUrl();
        return base.startsWith("https://") && base.length() > 12;
    }

    static JSONObject login(String email, String password) throws Exception {
        JSONObject body = new JSONObject();
        body.put("email", email);
        body.put("password", password);
        return jsonRequest("POST", "/auth/login", body, null);
    }

    static JSONObject register(String email, String password) throws Exception {
        JSONObject body = new JSONObject();
        body.put("email", email);
        body.put("password", password);
        return jsonRequest("POST", "/auth/register", body, null);
    }

    static JSONObject createTranslation(File audio, String filename, String language,
                                         String style, String token) throws Exception {
        if (audio == null || !audio.isFile()) throw new IOException("Arquivo de áudio não encontrado.");
        if (!SoundverseUploadPolicy.isAllowed(audio.length())) {
            throw new IOException(SoundverseUploadPolicy.rejectionMessage(audio.length()));
        }
        if (token == null || token.isEmpty()) throw new IOException("Entre na sua conta SOUNDIFY primeiro.");
        String base = requireBase();
        String boundary = "----SoundifyBoundary" + System.nanoTime();
        HttpURLConnection connection = (HttpURLConnection) new URL(base + "/v1/translations").openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setDoOutput(true);
        connection.setChunkedStreamingMode(64 * 1024);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        try {
            OutputStream raw = new BufferedOutputStream(connection.getOutputStream());
            writeField(raw, boundary, "target_language", language);
            writeField(raw, boundary, "syllable_matched", "true");
            writeField(raw, boundary, "song_style", style);
            String mime = mimeFor(filename);
            writeAscii(raw, "--" + boundary + "\r\n");
            writeAscii(raw, "Content-Disposition: form-data; name=\"audio\"; filename=\"" + safeFilename(filename) + "\"\r\n");
            writeAscii(raw, "Content-Type: " + mime + "\r\n\r\n");
            try (InputStream input = new BufferedInputStream(new java.io.FileInputStream(audio))) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                long sent = 0;
                while ((read = input.read(buffer)) != -1) {
                    sent += read;
                    if (sent > SoundverseUploadPolicy.MAX_FILE_BYTES) throw new IOException("O arquivo ultrapassou o limite de 60 MiB.");
                    raw.write(buffer, 0, read);
                }
            }
            writeAscii(raw, "\r\n--" + boundary + "--\r\n");
            raw.flush();
            raw.close();
            return readJsonResponse(connection);
        } finally {
            connection.disconnect();
        }
    }

    static JSONObject createVoiceConversion(File referenceAudio, String referenceFilename,
                                              File sourceAudio, String sourceFilename,
                                              String token) throws Exception {
        if (referenceAudio == null || !referenceAudio.isFile()
                || sourceAudio == null || !sourceAudio.isFile()) {
            throw new IOException("Selecione o áudio de referência e a música de origem.");
        }
        if (!SoundverseUploadPolicy.isAllowed(referenceAudio.length())
                || !SoundverseUploadPolicy.isAllowed(sourceAudio.length())) {
            throw new IOException("Cada arquivo deve ter até 60 MiB.");
        }
        if (token == null || token.isEmpty()) throw new IOException("Entre na sua conta SOUNDIFY primeiro.");

        String boundary = "----SoundifySoulXBoundary" + System.nanoTime();
        HttpURLConnection connection = (HttpURLConnection) new URL(requireBase() + "/v1/voice-conversions").openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setDoOutput(true);
        connection.setChunkedStreamingMode(64 * 1024);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        try {
            OutputStream raw = new BufferedOutputStream(connection.getOutputStream());
            writeAudioPart(raw, boundary, "reference_audio", referenceAudio, referenceFilename);
            writeAudioPart(raw, boundary, "audio", sourceAudio, sourceFilename);
            writeAscii(raw, "--" + boundary + "--\\r\\n");
            raw.flush();
            raw.close();
            return readJsonResponse(connection);
        } finally {
            connection.disconnect();
        }
    }

    private static void writeAudioPart(OutputStream output, String boundary, String field,
                                       File audio, String filename) throws IOException {
        writeAscii(output, "--" + boundary + "\\r\\n");
        writeAscii(output, "Content-Disposition: form-data; name=\\"" + field
                + "\\"; filename=\\"" + safeFilename(filename) + "\\"\\r\\n");
        writeAscii(output, "Content-Type: " + mimeFor(filename) + "\\r\\n\\r\\n");
        try (InputStream input = new BufferedInputStream(new java.io.FileInputStream(audio))) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            long sent = 0;
            while ((read = input.read(buffer)) != -1) {
                sent += read;
                if (sent > SoundverseUploadPolicy.MAX_FILE_BYTES) {
                    throw new IOException("O arquivo ultrapassou o limite de 60 MiB.");
                }
                output.write(buffer, 0, read);
            }
        }
        writeAscii(output, "\\r\\n");
    }

    static JSONObject getVoiceConversion(String taskId, String token) throws Exception {
        String encoded = URLEncoder.encode(taskId, "UTF-8").replace("+", "%20");
        return authenticatedGet("/v1/voice-conversions/" + encoded, token);
    }

    static File downloadVoiceConversion(String taskId, String token, File destination) throws Exception {
        String encoded = URLEncoder.encode(taskId, "UTF-8").replace("+", "%20");
        HttpURLConnection connection = (HttpURLConnection) new URL(
                requireBase() + "/v1/voice-conversions/" + encoded + "/audio").openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("Accept", "audio/wav");
        File temp = new File(destination.getParentFile(), destination.getName() + ".part");
        long total = 0;
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                InputStream error = connection.getErrorStream();
                StringBuilder detail = new StringBuilder();
                if (error != null) {
                    try (InputStream input = error) {
                        byte[] buffer = new byte[4096];
                        int read;
                        while ((read = input.read(buffer)) != -1) detail.append(new String(buffer, 0, read, StandardCharsets.UTF_8));
                    }
                }
                throw new IOException("Download SoulX falhou (HTTP " + code + "): " + detail);
            }
            try (InputStream input = new BufferedInputStream(connection.getInputStream());
                 OutputStream output = new BufferedOutputStream(new FileOutputStream(temp))) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_OUTPUT_BYTES) throw new IOException("O áudio gerado excedeu o limite de armazenamento.");
                    output.write(buffer, 0, read);
                }
            }
            if (total == 0) throw new IOException("O áudio SoulX recebido está vazio.");
            if (destination.exists() && !destination.delete()) throw new IOException("Não foi possível substituir o áudio anterior.");
            if (!temp.renameTo(destination)) throw new IOException("Não foi possível finalizar o áudio SoulX.");
            return destination;
        } catch (Exception error) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            throw error;
        } finally {
            connection.disconnect();
        }
    }

    static JSONObject getJob(String taskId, String token) throws Exception {
        String encoded = URLEncoder.encode(taskId, "UTF-8").replace("+", "%20");
        return authenticatedGet("/v1/jobs/" + encoded, token);
    }

    static File downloadOutput(String audioUrl, File destination) throws Exception {
        if (audioUrl == null || !audioUrl.startsWith("https://")) {
            throw new IOException("O provedor não retornou um endereço HTTPS válido para o áudio.");
        }
        HttpURLConnection connection = (HttpURLConnection) new URL(audioUrl).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setInstanceFollowRedirects(true);
        File temp = new File(destination.getParentFile(), destination.getName() + ".part");
        long total = 0;
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("Não foi possível baixar o áudio gerado (HTTP " + code + ").");
            try (InputStream input = new BufferedInputStream(connection.getInputStream());
                 OutputStream output = new BufferedOutputStream(new FileOutputStream(temp))) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_OUTPUT_BYTES) throw new IOException("O áudio gerado excedeu o limite de armazenamento.");
                    output.write(buffer, 0, read);
                }
            }
            if (total == 0) throw new IOException("O arquivo de áudio recebido está vazio.");
            if (destination.exists() && !destination.delete()) throw new IOException("Não foi possível substituir o áudio anterior.");
            if (!temp.renameTo(destination)) throw new IOException("Não foi possível finalizar o arquivo de áudio.");
            return destination;
        } catch (Exception error) {
            // Never leave a partial audio file that could be mistaken for a completed result.
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            throw error;
        } finally {
            connection.disconnect();
        }
    }

    static File copySelectedAudio(Context context, Uri uri) throws Exception {
        String name = queryName(context, uri);
        String extension = extension(name);
        if (!SoundverseUploadPolicy.supportedExtension(extension)) {
            throw new IOException("Formato não suportado. Selecione um áudio MP3, M4A, WAV, AAC, FLAC, OGG, OPUS ou MP4.");
        }
        File staged = File.createTempFile("soundify-upload-", extension, context.getCacheDir());
        long total = 0;
        InputStream opened = context.getContentResolver().openInputStream(uri);
        if (opened == null) {
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            throw new IOException("Não foi possível abrir o arquivo selecionado.");
        }
        try (InputStream input = new BufferedInputStream(opened);
             OutputStream output = new BufferedOutputStream(new FileOutputStream(staged))) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > SoundverseUploadPolicy.MAX_FILE_BYTES) {
                    throw new IOException(SoundverseUploadPolicy.rejectionMessage(total));
                }
                output.write(buffer, 0, read);
            }
        } catch (Exception error) {
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            throw error;
        }
        if (!SoundverseUploadPolicy.isAllowed(total)) {
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            throw new IOException(SoundverseUploadPolicy.rejectionMessage(total));
        }
        return staged;
    }

    static String queryName(Context context, Uri uri) {
        String name = null;
        try (android.database.Cursor cursor = context.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
        } catch (Exception ignored) { }
        if (name == null || name.trim().isEmpty()) name = "audio.mp3";
        return safeFilename(name);
    }

    private static String extension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot).toLowerCase(java.util.Locale.ROOT);
    }

    private static String mimeFor(String filename) {
        String ext = extension(filename);
        switch (ext) {
            case ".mp3": return "audio/mpeg";
            case ".m4a": return "audio/x-m4a";
            case ".mp4": return "audio/mp4";
            case ".wav": return "audio/wav";
            case ".aac": return "audio/aac";
            case ".flac": return "audio/flac";
            case ".ogg": return "audio/ogg";
            case ".opus": return "audio/opus";
            case ".webm": return "audio/webm";
            case ".3gp": return "audio/3gpp";
            default: return "application/octet-stream";
        }
    }

    private static String safeFilename(String value) {
        String safe = new File(value == null ? "audio.mp3" : value).getName().replace("\"", "_").replace("\r", "_").replace("\n", "_");
        return safe.isEmpty() ? "audio.mp3" : safe;
    }

    private static void writeField(OutputStream output, String boundary, String name, String value) throws IOException {
        writeAscii(output, "--" + boundary + "\r\n");
        writeAscii(output, "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n");
        output.write((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
        writeAscii(output, "\r\n");
    }

    private static void writeAscii(OutputStream output, String value) throws IOException {
        output.write(value.getBytes(StandardCharsets.UTF_8));
    }

    private static JSONObject jsonRequest(String method, String path, JSONObject body, String token) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(requireBase() + path).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("Accept", "application/json");
        if (token != null && !token.isEmpty()) connection.setRequestProperty("Authorization", "Bearer " + token);
        if (body != null) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
        }
        try {
            return readJsonResponse(connection);
        } finally {
            connection.disconnect();
        }
    }

    private static JSONObject authenticatedGet(String path, String token) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(requireBase() + path).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        try {
            return readJsonResponse(connection);
        } finally {
            connection.disconnect();
        }
    }

    private static JSONObject readJsonResponse(HttpURLConnection connection) throws Exception {
        int code = connection.getResponseCode();
        InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
        StringBuilder text = new StringBuilder();
        if (stream != null) {
            try (InputStream input = new BufferedInputStream(stream)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) text.append(new String(buffer, 0, read, StandardCharsets.UTF_8));
            }
        }
        JSONObject response = text.length() == 0 ? new JSONObject() : new JSONObject(text.toString());
        if (code < 200 || code >= 300) {
            String detail = response.optString("detail", "O servidor respondeu HTTP " + code + ".");
            throw new IOException(detail);
        }
        return response;
    }

    private static String requireBase() throws IOException {
        String base = baseUrl();
        if (!isConfigured()) throw new IOException("O endereço HTTPS do backend ainda não foi configurado nesta versão do aplicativo.");
        return base;
    }
}
