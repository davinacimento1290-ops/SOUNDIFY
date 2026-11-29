package com.soundify.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Atomic secondary journal for the compact music-library index and preferences. */
final class MusicStateJournal {
    private static final String[] STRING_KEYS = {
        "playlist", "trash", "metadata", "playlists", "favorites", "lyrics",
        "lyrics_lookup", "music_sort_mode", "history", "playback_queue",
        "session_uri", "session_queue"
    };

    private MusicStateJournal() { }

    static void save(Context context, SharedPreferences preferences) throws IOException {
        JSONObject snapshot = new JSONObject();
        try {
            for (String key : STRING_KEYS) {
                if (preferences.contains(key)) snapshot.put(key, preferences.getString(key, ""));
            }
            snapshot.put("shuffle", preferences.getBoolean("shuffle", false));
            snapshot.put("repeat_mode", preferences.getInt("repeat_mode", 0));
            if (preferences.contains("session_position")) snapshot.put("session_position", preferences.getInt("session_position", 0));
            if (preferences.contains("session_playing")) snapshot.put("session_playing", preferences.getBoolean("session_playing", false));
            if (preferences.contains("resume_last_track")) snapshot.put("resume_last_track", preferences.getBoolean("resume_last_track", true));
            if (preferences.contains("save_playback_position")) snapshot.put("save_playback_position", preferences.getBoolean("save_playback_position", true));
            if (preferences.contains("playback_speed")) snapshot.put("playback_speed", preferences.getFloat("playback_speed", 1.0f));
            if (preferences.contains("player_volume")) snapshot.put("player_volume", preferences.getInt("player_volume", 80));
            if (preferences.contains("sleep_timer_deadline")) snapshot.put("sleep_timer_deadline", preferences.getLong("sleep_timer_deadline", 0L));
            snapshot.put("saved_at", System.currentTimeMillis());
        } catch (Exception error) {
            throw new IOException("Não foi possível montar o diário de segurança da biblioteca.", error);
        }

        File directory = new File(context.getFilesDir(), "music-vault");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Não foi possível criar o diário local.");
        }
        AtomicFile atomic = new AtomicFile(new File(directory, "library-state.json"));
        FileOutputStream output = null;
        try {
            output = atomic.startWrite();
            output.write(snapshot.toString().getBytes(StandardCharsets.UTF_8));
            output.flush();
            output.getFD().sync();
            atomic.finishWrite(output);
        } catch (IOException error) {
            if (output != null) atomic.failWrite(output);
            throw error;
        }
    }

    static boolean restoreIfPreferencesDamaged(Context context, SharedPreferences preferences) {
        boolean valid = true;
        JSONObject snapshot = read(context);
        try {
            if (!preferences.contains("playlist")) valid = false;
            else new JSONArray(preferences.getString("playlist", "[]"));
            if (!preferences.contains("trash")) valid = false;
            else new JSONArray(preferences.getString("trash", "[]"));
            if (!preferences.contains("metadata")) valid = false;
            else new JSONObject(preferences.getString("metadata", "{}"));
            if (!preferences.contains("playlists")) valid = false;
            else new JSONObject(preferences.getString("playlists", "{}"));
            if (!preferences.contains("favorites")) valid = false;
            else new JSONArray(preferences.getString("favorites", "[]"));
            if (!preferences.contains("lyrics")) valid = false;
            else new JSONObject(preferences.getString("lyrics", "{}"));
            if (!preferences.contains("history")) valid = false;
            else new JSONArray(preferences.getString("history", "[]"));
            if (!preferences.contains("playback_queue")) valid = false;
            else new JSONArray(preferences.getString("playback_queue", "[]"));
        } catch (Exception ignored) { valid = false; }

        if (valid) return false;
        if (snapshot == null || !snapshot.has("playlist")) return false;
        try {
            SharedPreferences.Editor editor = preferences.edit();
            for (String key : STRING_KEYS) {
                if (snapshot.has(key)) editor.putString(key, snapshot.optString(key, ""));
            }
            editor.putBoolean("shuffle", snapshot.optBoolean("shuffle", false));
            editor.putInt("repeat_mode", snapshot.optInt("repeat_mode", 0));
            if (snapshot.has("session_position")) editor.putInt("session_position", snapshot.optInt("session_position", 0));
            if (snapshot.has("session_playing")) editor.putBoolean("session_playing", snapshot.optBoolean("session_playing", false));
            if (snapshot.has("resume_last_track")) editor.putBoolean("resume_last_track", snapshot.optBoolean("resume_last_track", true));
            if (snapshot.has("save_playback_position")) editor.putBoolean("save_playback_position", snapshot.optBoolean("save_playback_position", true));
            if (snapshot.has("playback_speed")) editor.putFloat("playback_speed", (float) snapshot.optDouble("playback_speed", 1.0d));
            if (snapshot.has("player_volume")) editor.putInt("player_volume", snapshot.optInt("player_volume", 80));
            if (snapshot.has("sleep_timer_deadline")) editor.putLong("sleep_timer_deadline", snapshot.optLong("sleep_timer_deadline", 0L));
            return editor.commit();
        } catch (Exception ignored) {
            return false;
        }
    }

    private static JSONObject read(Context context) {
        File file = new File(new File(context.getFilesDir(), "music-vault"), "library-state.json");
        if (!file.isFile() || file.length() <= 0L || file.length() > 8L * 1024L * 1024L) return null;
        try (FileInputStream input = new FileInputStream(file);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return new JSONObject(output.toString("UTF-8"));
        } catch (Exception ignored) {
            return null;
        }
    }
}
