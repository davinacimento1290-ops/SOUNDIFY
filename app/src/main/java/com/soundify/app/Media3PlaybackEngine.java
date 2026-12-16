package com.soundify.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

/**
 * Single owner of the native Media3 playback engine.
 * UI, queue, lyrics and service code consume this adapter instead of touching ExoPlayer.
 */
final class Media3PlaybackEngine {
    interface Listener {
        void onReady(int audioSessionId);
        void onEnded();
        void onError(String message);
    }

    private final ExoPlayer player;
    private final Handler fadeHandler = new Handler(Looper.getMainLooper());
    private Runnable fadeRunnable;
    private int fadeGeneration;
    private Player.Listener listener;
    private boolean readyDelivered;

    Media3PlaybackEngine(Context context) {
        player = new ExoPlayer.Builder(context.getApplicationContext()).build();
        AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build();
        // Audio focus remains controlled by FloatingPlayerService to preserve the
        // user's explicit "mix with other apps" preference.
        player.setAudioAttributes(attributes, false);
    }

    void prepare(Uri uri, Listener callback) {
        if (uri == null) throw new IllegalArgumentException("URI de áudio inválida.");
        if (listener != null) player.removeListener(listener);
        readyDelivered = false;
        listener = new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY && !readyDelivered) {
                    readyDelivered = true;
                    if (callback != null) callback.onReady(player.getAudioSessionId());
                } else if (state == Player.STATE_ENDED) {
                    if (callback != null) callback.onEnded();
                }
            }

            @Override public void onPlayerError(PlaybackException error) {
                if (callback != null) callback.onError(
                    error.getMessage() == null ? "Erro no mecanismo Media3." : error.getMessage());
            }
        };
        player.addListener(listener);
        player.setMediaItem(MediaItem.fromUri(uri));
        player.prepare();
    }

    void play() { player.play(); }
    void pause() { player.pause(); }
    void stop() { player.stop(); }
    boolean isPlaying() { return player.isPlaying(); }
    long getDuration() {
        long duration = player.getDuration();
        return duration == C.TIME_UNSET ? 0L : Math.max(0L, duration);
    }
    long getCurrentPosition() { return Math.max(0L, player.getCurrentPosition()); }
    int getAudioSessionId() { return player.getAudioSessionId(); }
    void seekTo(long positionMs) { player.seekTo(Math.max(0L, positionMs)); }
    void setVolume(float volume) {
        cancelFade();
        player.setVolume(clampVolume(volume));
    }

    void fadeIn(float targetVolume, long durationMs) {
        float target = clampVolume(targetVolume);
        cancelFade();
        player.setVolume(0f);
        player.play();
        animateVolume(0f, target, durationMs, null);
    }

    void fadeOutAndPause(float restoreVolume, long durationMs, Runnable onPaused) {
        float restore = clampVolume(restoreVolume);
        cancelFade();
        animateVolume(player.getVolume(), 0f, durationMs, () -> {
            player.pause();
            player.setVolume(restore);
            if (onPaused != null) onPaused.run();
        });
    }

    private static float clampVolume(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private void cancelFade() {
        fadeGeneration++;
        if (fadeRunnable != null) {
            fadeHandler.removeCallbacks(fadeRunnable);
            fadeRunnable = null;
        }
    }

    private void animateVolume(float from, float to, long durationMs, Runnable completion) {
        cancelFade();
        final int generation = fadeGeneration;
        final long startedAt = SystemClock.uptimeMillis();
        final long duration = Math.max(0L, Math.min(10000L, durationMs));
        final Runnable[] task = new Runnable[1];
        task[0] = () -> {
            if (generation != fadeGeneration) return;
            float fraction = duration == 0L ? 1f
                : Math.min(1f, (SystemClock.uptimeMillis() - startedAt) / (float) duration);
            float eased = fraction * fraction * (3f - 2f * fraction);
            player.setVolume(clampVolume(from + (to - from) * eased));
            if (fraction < 1f) {
                fadeRunnable = task[0];
                fadeHandler.postDelayed(task[0], 40L);
            } else {
                fadeRunnable = null;
                if (completion != null) completion.run();
            }
        };
        fadeRunnable = task[0];
        fadeHandler.post(task[0]);
    }
    void setRepeatOne(boolean enabled) {
        player.setRepeatMode(enabled ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
    }

    void setPlaybackSpeed(float speed) {
        float safe = Math.max(0.5f, Math.min(2.0f, speed));
        player.setPlaybackParameters(new PlaybackParameters(safe, 1f));
    }
    float getPlaybackSpeed() { return player.getPlaybackParameters().speed; }

    void release() {
        cancelFade();
        if (listener != null) {
            player.removeListener(listener);
            listener = null;
        }
        player.release();
    }
}
