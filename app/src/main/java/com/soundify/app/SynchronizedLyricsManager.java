package com.soundify.app;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses LRC timestamps and resolves the active line with binary search. */
final class SynchronizedLyricsManager {
    private static final Pattern TIMESTAMP = Pattern.compile(
        "\\[(\\d{1,3}):(\\d{2})(?:[.,:](\\d{1,3}))?\\]");

    private static final Pattern OFFSET = Pattern.compile(\n        "\\\\[offset\\\\s*:\\\\s*([+-]?\\\\d+)\\\\]", Pattern.CASE_INSENSITIVE);\n\n    static final class Timeline {
        private final long[] timestamps;
        private final int[] lineIndices;

        Timeline(long[] timestamps, int[] lineIndices) {
            this.timestamps = timestamps;
            this.lineIndices = lineIndices;
        }

        int findActiveLine(long positionMs) {
            int low = 0;
            int high = timestamps.length - 1;
            int active = -1;
            while (low <= high) {
                int middle = (low + high) >>> 1;
                if (timestamps[middle] <= positionMs) {
                    active = lineIndices[middle];
                    low = middle + 1;
                } else {
                    high = middle - 1;
                }
            }
            return active;
        }

        int size() { return timestamps.length; }
    }

    private static final class Entry {
        final long time;
        final int line;
        Entry(long time, int line) { this.time = time; this.line = line; }
    }

    private SynchronizedLyricsManager() { }

    static Timeline parse(String lyrics) {
        if (lyrics == null || lyrics.isEmpty()) return new Timeline(new long[0], new int[0]);
        String[] lines = lyrics.split("\\r?\\n");
        long offsetMs = 0L;\n        Matcher offsetMatcher = OFFSET.matcher(lyrics);\n        if (offsetMatcher.find()) {\n            try { offsetMs = Long.parseLong(offsetMatcher.group(1)); }\n            catch (NumberFormatException ignored) { offsetMs = 0L; }\n        }\n        ArrayList<Entry> entries = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            Matcher matcher = TIMESTAMP.matcher(lines[i]);
            while (matcher.find()) {
                try {
                    long minutes = Long.parseLong(matcher.group(1));
                    long seconds = Long.parseLong(matcher.group(2));
                    if (seconds > 59L) continue;
                    String fraction = matcher.group(3);
                    long millis = fraction == null ? 0L
                        : Long.parseLong(fraction.length() == 1 ? fraction + "00"
                            : fraction.length() == 2 ? fraction + "0" : fraction);
                    long timestamp = (minutes * 60L + seconds) * 1000L + millis;\n                    timestamp = Math.max(0L, timestamp + offsetMs);\n                    entries.add(new Entry(timestamp, i));
                } catch (NumberFormatException ignored) { }
            }
        }
        entries.sort(Comparator.comparingLong(entry -> entry.time));
        long[] times = new long[entries.size()];
        int[] indices = new int[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            times[i] = entries.get(i).time;
            indices[i] = entries.get(i).line;
        }
        return new Timeline(times, indices);
    }
}
