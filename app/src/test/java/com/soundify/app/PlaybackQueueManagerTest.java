package com.soundify.app;

import org.junit.Test;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.assertEquals;

public class PlaybackQueueManagerTest {
    private final List<String> library = Arrays.asList("a", "b", "c");
    private final List<String> queue = Arrays.asList("b", "c", "a");

    @Test public void nextUsesQueueOrderNotLibraryOrder() {
        assertEquals(2, PlaybackQueueManager.nextLibraryIndex(queue, library, "b", false));
    }

    @Test public void nextStopsAtEndWhenRepeatQueueIsDisabled() {
        assertEquals(-1, PlaybackQueueManager.nextLibraryIndex(queue, library, "a", false));
    }

    @Test public void nextWrapsAtEndWhenRepeatQueueIsEnabled() {
        assertEquals(1, PlaybackQueueManager.nextLibraryIndex(queue, library, "a", true));
    }

    @Test public void missingCurrentTrackDoesNotInventNextIndex() {
        assertEquals(-1, PlaybackQueueManager.nextLibraryIndex(queue, library, "missing", true));
    }

    @Test public void previousWrapsOnlyWhenRepeatQueueIsEnabled() {
        assertEquals(-1, PlaybackQueueManager.previousLibraryIndex(queue, library, "b", false));
        assertEquals(0, PlaybackQueueManager.previousLibraryIndex(queue, library, "b", true));
    }

    @Test public void nextSkipsTracksRemovedFromLibrary() {
        assertEquals(2, PlaybackQueueManager.nextLibraryIndex(
            Arrays.asList("b", "missing", "c", "a"), library, "b", false));
    }

    @Test public void previousSkipsTracksRemovedFromLibrary() {
        assertEquals(2, PlaybackQueueManager.previousLibraryIndex(
            Arrays.asList("a", "missing", "c", "b"), library, "b", false));
    }

    @Test public void firstAvailableQueueEntrySkipsStaleReferences() {
        assertEquals(1, PlaybackQueueManager.firstAvailableLibraryIndex(
            Arrays.asList("gone", "b", "c"), library));
        assertEquals(-1, PlaybackQueueManager.firstAvailableLibraryIndex(
            Arrays.asList("gone"), library));
    }
}
