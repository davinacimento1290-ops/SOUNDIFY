package com.soundify.app;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class SynchronizedLyricsManagerTest {
    @Test public void resolvesActiveLineAtTimestampBoundaries() {
        String lyrics = "[00:01.00]Primeira linha\n[00:02.50]Segunda linha";
        SynchronizedLyricsManager.Timeline timeline = SynchronizedLyricsManager.parse(lyrics);
        assertEquals(-1, timeline.findActiveLine(999L));
        assertEquals(0, timeline.findActiveLine(1000L));
        assertEquals(0, timeline.findActiveLine(2499L));
        assertEquals(1, timeline.findActiveLine(2500L));
    }

    @Test public void supportsOneAndTwoDigitFractions() {
        SynchronizedLyricsManager.Timeline timeline =
            SynchronizedLyricsManager.parse("[00:01.2]A\n[00:02.34]B");
        assertEquals(0, timeline.findActiveLine(1200L));
        assertEquals(1, timeline.findActiveLine(2340L));
    }

    @Test public void supportsCommaFractionTimestamps() {
        SynchronizedLyricsManager.Timeline timeline =
            SynchronizedLyricsManager.parse("[00:01,50]Linha com vírgula");
        assertEquals(-1, timeline.findActiveLine(1499L));
        assertEquals(0, timeline.findActiveLine(1500L));
    }

    @Test public void supportsMultipleTimestampsOnOneLineAndSortsThem() {
        SynchronizedLyricsManager.Timeline timeline =
            SynchronizedLyricsManager.parse("[00:03.00][00:01.00]Repeated");
        assertEquals(0, timeline.findActiveLine(1000L));
        assertEquals(0, timeline.findActiveLine(3000L));
    }

    @Test public void ignoresMalformedAndOutOfRangeTimestamps() {
        SynchronizedLyricsManager.Timeline timeline =
            SynchronizedLyricsManager.parse("[00:75.00]bad\n[xx:01]bad\n[00:02.00]good");
        assertEquals(-1, timeline.findActiveLine(1000L));
        assertEquals(2, timeline.findActiveLine(2000L));
    }

    @Test public void appliesPositiveLrcOffsetToTimestamps() {
        SynchronizedLyricsManager.Timeline timeline = SynchronizedLyricsManager.parse(
            "[offset:+500]\n[00:01.00]Linha deslocada");
        assertEquals(-1, timeline.findActiveLine(1499L));
        assertEquals(1, timeline.findActiveLine(1500L));
    }

    @Test public void appliesNegativeOffsetWithoutNegativeTimelineValues() {
        SynchronizedLyricsManager.Timeline timeline = SynchronizedLyricsManager.parse(
            "[offset:-1500]\n[00:01,50]Linha ajustada");
        assertEquals(1, timeline.findActiveLine(0L));
    }
}
