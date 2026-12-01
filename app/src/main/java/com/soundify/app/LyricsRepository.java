package com.soundify.app;


import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * Retrieves lyric records from the LRCLIB catalog.
 * All calls must run on a background executor. The caller owns caching and throttling.
 */
final class LyricsRepository {
    private static final String BASE_URL = "https://lrclib.net";
    private static final String USER_AGENT =
        "SOUNDIFY-Android/1.0 (https://github.com/davinacimento1290-ops/SOUNDIFY12-lab)";
    private static final int CONNECT_TIMEOUT_MS = 8000;
    private static final int READ_TIMEOUT_MS = 10000;
    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;

    static final class LyricsResult {
        final String text;
        final boolean synchronizedLyrics;
        final String provider;
        final long providerId;

        LyricsResult(String text, boolean synchronizedLyrics, String provider, long providerId) {
            this.text = text;
            this.synchronizedLyrics = synchronizedLyrics;
            this.provider = provider;
            this.providerId = providerId;
        }
    }

    LyricsResult find(String title, String artist, String album, long durationMs) throws Exception {
        if (isBlank(title)) return null;

        long durationSeconds = durationMs > 0L ? Math.round(durationMs / 1000.0d) : 0L;
        if (durationSeconds > 3600L) durationSeconds = 0L;

        if (!isBlank(artist)) {
            String exactPath = "/api/get?track_name=" + enc(title)
                + "&artist_name=" + enc(artist);
            if (!isBlank(album)) exactPath += "&album_name=" + enc(album);
            if (durationSeconds > 0L) exactPath += "&duration=" + durationSeconds;

            HttpResult exact = request(exactPath);
            if (exact.statusCode == 200) {
                LyricsResult match = parseRecord(new JSONObject(exact.body), title, artist, durationSeconds);
                if (match != null) return match;
            } else if (exact.statusCode != 404) {
                throw new java.io.IOException("LRCLIB HTTP " + exact.statusCode);
            }
            Thread.sleep(350L);
        } else if (durationSeconds <= 0L) {
            // Without artist metadata, duration is required to avoid ambiguous title-only matches.
            return null;
        }

        String searchPath = "/api/search?track_name=" + enc(title);
        if (!isBlank(artist)) searchPath += "&artist_name=" + enc(artist);
        if (!isBlank(album)) searchPath += "&album_name=" + enc(album);
        HttpResult search = request(searchPath);
        if (search.statusCode != 200) {
            if (search.statusCode == 404) return null;
            throw new java.io.IOException("LRCLIB HTTP " + search.statusCode);
        }

        JSONArray records = new JSONArray(search.body);
        JSONObject best = null;
        int bestScore = Integer.MIN_VALUE;
        for (int i = 0; i < records.length(); i++) {
            JSONObject candidate = records.optJSONObject(i);
            if (candidate == null) continue;
            int score = score(candidate, title, artist, album, durationSeconds);
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        if (best != null && bestScore >= (isBlank(artist) ? 9 : 7)) {
            LyricsResult matched = parseRecord(best, title, artist, durationSeconds);
            if (matched != null) return matched;
        }

        // Broad title-only fallback: tags from local files are often incomplete or incorrect.
        // Do not apply the local duration as a hard filter in this pass; use title identity
        // and the provider's artist metadata, then parse the returned record safely.
        HttpResult broad = request("/api/search?track_name=" + enc(title));
        if (broad.statusCode == 404) return null;
        if (broad.statusCode != 200) throw new java.io.IOException("LRCLIB HTTP " + broad.statusCode);
        JSONArray broadRecords = new JSONArray(broad.body);
        JSONObject broadBest = null;
        int broadScore = Integer.MIN_VALUE;
        for (int i = 0; i < broadRecords.length(); i++) {
            JSONObject candidate = broadRecords.optJSONObject(i);
            if (candidate == null) continue;
            int candidateScore = score(candidate, title, "", "", 0L);
            if (candidateScore > broadScore) {
                broadScore = candidateScore;
                broadBest = candidate;
            }
        }
        if (broadBest == null || broadScore < 6) return null;
        return parseRecord(broadBest, title, "", 0L);
    }

    private HttpResult request(String path) throws Exception {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(BASE_URL + path);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", USER_AGENT);
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                ? connection.getInputStream() : connection.getErrorStream();
            String body = stream == null ? "" : readBounded(stream);
            if (status == 429) {
                String retryAfter = connection.getHeaderField("Retry-After");
                throw new java.io.IOException("Limite de consultas LRCLIB. Tente novamente em "
                    + (retryAfter == null ? "alguns instantes" : retryAfter + " segundos") + ".");
            }
            return new HttpResult(status, body);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private String readBounded(InputStream input) throws Exception {
        try (InputStream source = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            int total = 0;
            while ((read = source.read(buffer)) != -1) {
                total += read;
                if (total > MAX_RESPONSE_BYTES) {
                    throw new java.io.IOException("Resposta de letras excedeu o limite permitido.");
                }
                output.write(buffer, 0, read);
            }
            return output.toString("UTF-8");
        }
    }

    private LyricsResult parseRecord(JSONObject record, String title, String artist, long durationSeconds) {
        if (record == null) return null;
        int score = score(record, title, artist, "", durationSeconds);
        if (score < 5) return null;
        String synced = record.optString("syncedLyrics", "").trim();
        String plain = record.optString("plainLyrics", "").trim();
        String selected = !synced.isEmpty() ? synced : plain;
        if (selected.isEmpty()) return null;
        return new LyricsResult(selected, !synced.isEmpty(), "LRCLIB", record.optLong("id", -1L));
    }

    private int score(JSONObject item, String title, String artist, String album, long durationSeconds) {
        String candidateTitle = normalize(item.optString("trackName", item.optString("name", "")));
        String candidateArtist = normalize(item.optString("artistName", ""));
        String candidateAlbum = normalize(item.optString("albumName", ""));
        String expectedTitle = normalize(title);
        String expectedArtist = normalize(artist);
        String expectedAlbum = normalize(album);
        if (candidateTitle.isEmpty() || candidateArtist.isEmpty()) return Integer.MIN_VALUE;
        int score = 0;
        if (candidateTitle.equals(expectedTitle)) score += 6;
        else if (candidateTitle.contains(expectedTitle) || expectedTitle.contains(candidateTitle)) score += 2;
        if (!expectedArtist.isEmpty()) {
            if (candidateArtist.equals(expectedArtist)) score += 6;
            else if (candidateArtist.contains(expectedArtist) || expectedArtist.contains(candidateArtist)) score += 2;
        }
        if (!expectedAlbum.isEmpty() && candidateAlbum.equals(expectedAlbum)) score += 2;
        long candidateDuration = item.optLong("duration", 0L);
        if (durationSeconds > 0L && candidateDuration > 0L) {
            long difference = Math.abs(candidateDuration - durationSeconds);
            if (difference > 8L) return Integer.MIN_VALUE;
            if (difference <= 2L) score += 3;
            else score += 1;
        }
        return score;
    }

    private String normalize(String value) {
        if (value == null) return "";
        return value.toLowerCase(java.util.Locale.ROOT)
            .replaceAll("\\([^)]*\\)", " ")
            .replaceAll("\\[[^]]*\\]", " ")
            .replaceAll("[^\\p{L}\\p{N}]+", " ")
            .trim().replaceAll("\\s+", " ");
    }

    private String enc(String value) throws Exception {
        return URLEncoder.encode(value, "UTF-8");
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static final class HttpResult {
        final int statusCode;
        final String body;
        HttpResult(int statusCode, String body) {
            this.statusCode = statusCode;
            this.body = body;
        }
    }
}
