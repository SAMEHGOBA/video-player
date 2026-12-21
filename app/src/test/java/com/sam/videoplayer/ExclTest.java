package com.sam.videoplayer;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.HashSet;

/** v1.18: excluded folders hide their videos, including anything in their subfolders. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ExclTest {

    @Test
    public void exactAndSubfolderMatch() {
        HashSet<String> ex = new HashSet<>();
        ex.add("/storage/emulated/0/WhatsApp/Media");
        assertTrue(Util.isExcluded(ex, "/storage/emulated/0/WhatsApp/Media"));
        assertTrue(Util.isExcluded(ex, "/storage/emulated/0/WhatsApp/Media/WhatsApp Video"));
        assertFalse(Util.isExcluded(ex, "/storage/emulated/0/WhatsApp"));
        assertFalse(Util.isExcluded(ex, "/storage/emulated/0/WhatsApp/MediaExtra"));
        assertFalse(Util.isExcluded(ex, "/storage/emulated/0/Movies"));
    }

    @Test
    public void nullAndEmptyAreSafe() {
        HashSet<String> ex = new HashSet<>();
        assertFalse(Util.isExcluded(null, "/a"));
        assertFalse(Util.isExcluded(ex, "/a"));
        assertFalse(Util.isExcluded(ex, ""));
        assertFalse(Util.isExcluded(ex, null));
        ex.add("");
        ex.add(null);
        assertFalse(Util.isExcluded(ex, "/a"));
    }
}
