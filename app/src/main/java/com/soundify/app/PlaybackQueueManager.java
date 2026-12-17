package com.soundify.app;

import java.util.List;

/** Pure queue navigation rules, independent from Android UI and playback engine. */
final class PlaybackQueueManager {
    private PlaybackQueueManager() { }

    static int nextLibraryIndex(List<String> queue, List<String> library,
                                String currentUri, boolean repeatQueue) {
        if (queue == null || library == null || queue.isEmpty() || currentUri == null) return -1;
        int position = queue.indexOf(currentUri);
        if (position < 0) return -1;
        for (int step = 1; step <= queue.size(); step++) {
            int candidatePosition = position + step;
            if (candidatePosition >= queue.size()) {
                if (!repeatQueue) return -1;
                candidatePosition %= queue.size();
            }
            String candidate = queue.get(candidatePosition);
            int libraryIndex = candidate == null ? -1 : library.indexOf(candidate);
            if (libraryIndex >= 0) return libraryIndex;
        }
        return -1;
    }

    static int previousLibraryIndex(List<String> queue, List<String> library,
                                    String currentUri, boolean repeatQueue) {
        if (queue == null || library == null || queue.isEmpty() || currentUri == null) return -1;
        int position = queue.indexOf(currentUri);
        if (position < 0) return -1;
        for (int step = 1; step <= queue.size(); step++) {
            int candidatePosition = position - step;
            if (candidatePosition < 0) {
                if (!repeatQueue) return -1;
                candidatePosition = ((candidatePosition % queue.size()) + queue.size()) % queue.size();
            }
            String candidate = queue.get(candidatePosition);
            int libraryIndex = candidate == null ? -1 : library.indexOf(candidate);
            if (libraryIndex >= 0) return libraryIndex;
        }
        return -1;
    }

    static int firstAvailableLibraryIndex(List<String> queue, List<String> library) {
        if (queue == null || library == null) return -1;
        for (String candidate : queue) {
            int index = candidate == null ? -1 : library.indexOf(candidate);
            if (index >= 0) return index;
        }
        return -1;
    }
}
