package com.soundify.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class SoundverseUploadPolicyTest {
    @Test public void acceptsPositiveFilesUpToSixtyMebibytes() {
        assertTrue(SoundverseUploadPolicy.isAllowed(1L));
        assertTrue(SoundverseUploadPolicy.isAllowed(SoundverseUploadPolicy.MAX_FILE_BYTES));
    }

    @Test public void rejectsEmptyAndOversizedFiles() {
        assertFalse(SoundverseUploadPolicy.isAllowed(0L));
        assertFalse(SoundverseUploadPolicy.isAllowed(-1L));
        assertFalse(SoundverseUploadPolicy.isAllowed(SoundverseUploadPolicy.MAX_FILE_BYTES + 1L));
    }

    @Test public void acceptsOnlyDocumentedAudioExtensions() {
        assertTrue(SoundverseUploadPolicy.supportedExtension(".mp3"));
        assertTrue(SoundverseUploadPolicy.supportedExtension(".m4a"));
        assertTrue(SoundverseUploadPolicy.supportedExtension(".wav"));
        assertTrue(SoundverseUploadPolicy.supportedExtension(".flac"));
        assertFalse(SoundverseUploadPolicy.supportedExtension(".exe"));
        assertFalse(SoundverseUploadPolicy.supportedExtension(null));
    }
}
