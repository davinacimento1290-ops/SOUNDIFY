package com.soundify.app;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Coordinates a true two-player equal-power style volume handoff. */
final class CrossfadeController {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable task;
    private int generation;

    void start(Media3PlaybackEngine outgoing, Media3PlaybackEngine incoming,
               float targetVolume, long durationMs, Runnable onComplete) {
        cancel();
        if (outgoing == null || incoming == null) return;
        final int run = generation;
        final float target = Math.max(0f, Math.min(1f, targetVolume));
        final long duration = Math.max(0L, Math.min(10000L, durationMs));
        final long started = SystemClock.uptimeMillis();
        outgoing.setVolume(target);
        incoming.setVolume(0f);
        incoming.play();
        final Runnable[] frame = new Runnable[1];
        frame[0] = () -> {
            if (run != generation) return;
            float p = duration == 0L ? 1f
                : Math.min(1f, (SystemClock.uptimeMillis() - started) / (float) duration);
            // Equal-power curves reduce the perceived dip at the midpoint.
            float outGain = (float) Math.cos(p * Math.PI * 0.5d);
            float inGain = (float) Math.sin(p * Math.PI * 0.5d);
            outgoing.setVolume(target * outGain);
            incoming.setVolume(target * inGain);
            if (p < 1f) {
                task = frame[0];
                handler.postDelayed(frame[0], 40L);
            } else {
                task = null;
                outgoing.setVolume(0f);
                incoming.setVolume(target);
                if (onComplete != null) onComplete.run();
            }
        };
        task = frame[0];
        handler.post(frame[0]);
    }

    void cancel() {
        generation++;
        if (task != null) {
            handler.removeCallbacks(task);
            task = null;
        }
    }
}
