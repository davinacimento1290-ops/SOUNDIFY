package com.soundify.app;

import java.util.List;

/** Pure queue navigation rules, independent from Android UI and playback engine. */
final class PlaybackQueueManager {
    private PlaybackQueueManager() { }

    static int nextLibraryIndex(List<String> queue, List<String> library,
                                String currentUri, boolean repeatQueue) {
        if (queue == null || library == null || queue.isEmpty()) return -1;
        int position = currentUri == null ? -1 : queue.indexOf(currentUri);
        if (position < 0) return -1;
        if (position == queue.size() - 1) {
            if (!repeatQueue) return -1;
            position = -1;
        }
        int nextPosition = (position + 1) % queue.size();
        return library.indexOf(queue.get(nextPosition));
    }

    static int previousLibraryIndex(List<String> queue, List<String> library,
                                    String currentUri, boolean repeatQueue) {
        if (queue == null || library == null || queue.isEmpty()) return -1;
        int position = currentUri == null ? -1 : queue.indexOf(currentUri);
        if (position < 0) return -1;
        if (position == 0) {
            if (!repeatQueue) return -1;
            position = queue.size();
        }
        int previousPosition = position - 1;
        return library.indexOf(queue.get(previousPosition));
    }
}
