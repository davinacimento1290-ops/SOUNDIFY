package com.soundify.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** Configurable horizontal/vertical gestures for the now-playing surface. */
final class PlayerGestureController implements View.OnTouchListener {
    interface Actions {
        void previous();
        void next();
        void togglePlayback();
        void minimize();
    }

    private final Context context;
    private final Actions actions;
    private final int touchSlop;
    private float downX;
    private float downY;
    private long lastTapAt;

    PlayerGestureController(Context context, Actions actions) {
        this.context = context.getApplicationContext();
        this.actions = actions;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    @Override public boolean onTouch(View view, MotionEvent event) {
        SharedPreferences prefs = context.getSharedPreferences("soundify_music", Context.MODE_PRIVATE);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                return true;
            case MotionEvent.ACTION_UP:
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                float threshold = Math.max(touchSlop * 3f, 48f * context.getResources().getDisplayMetrics().density);
                if (Math.abs(dx) >= threshold && Math.abs(dx) > Math.abs(dy) * 1.25f
                        && prefs.getBoolean("gesture_swipe_tracks", true)) {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    if (dx < 0) actions.next(); else actions.previous();
                    lastTapAt = 0L;
                } else if (dy >= threshold && dy > Math.abs(dx) * 1.25f
                        && prefs.getBoolean("gesture_swipe_down_minimize", true)) {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    actions.minimize();
                    lastTapAt = 0L;
                } else if (Math.abs(dx) < touchSlop && Math.abs(dy) < touchSlop
                        && prefs.getBoolean("gesture_double_tap_playback", true)) {
                    long now = event.getEventTime();
                    if (lastTapAt > 0L && now - lastTapAt <= 320L) {
                        lastTapAt = 0L;
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        actions.togglePlayback();
                    } else {
                        lastTapAt = now;
                    }
                } else {
                    lastTapAt = 0L;
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                lastTapAt = 0L;
                return true;
            default:
                return true;
        }
    }
}
