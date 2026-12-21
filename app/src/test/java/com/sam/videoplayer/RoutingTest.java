package com.sam.videoplayer;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** v1.31: which containers go straight to the VLC engine. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RoutingTest {

    @Test
    public void containersMedia3CannotOpenGoToVlc() {
        String[] must = {".wmv", ".asf", ".rm", ".rmvb", ".mxf", ".avi", ".divx", ".xvid", ".vob",
                ".mpg", ".mpeg", ".dat", ".mts", ".m2ts", ".flv", ".ogv", ".oga", ".mka", ".ra",
                ".ram", ".m1v", ".m2p", ".mpv", ".nut", ".nsv", ".rec", ".trp", ".tp", ".tod",
                ".mod", ".vro", ".ifo", ".smk", ".bik", ".pva", ".wtv", ".dvr-ms",
                ".264", ".h264", ".265", ".hevc", ".av1", ".ivf",
                ".ape", ".wv", ".tta", ".dts", ".ac3", ".eac3", ".mp2", ".amr"};
        for (String e : must)
            assertTrue("should go to VLC: " + e, PlayerActivity.needsVlcFor("movie" + e));
    }

    @Test
    public void containersMedia3HandlesStayOnTheNativeEngine() {
        String[] must = {".mp4", ".mkv", ".webm", ".mov", ".ts", ".m4v", ".3gp", ".m4a", ".mp3",
                ".aac", ".ogg", ".flac", ".wav", ".m3u8"};
        for (String e : must)
            assertFalse("should stay native: " + e, PlayerActivity.needsVlcFor("movie" + e));
    }

    @Test
    public void matchingIsCaseInsensitiveAndHandlesNull() {
        assertTrue(PlayerActivity.needsVlcFor("FILM.WMV"));
        assertTrue(PlayerActivity.needsVlcFor("film.Mkv".replace(".Mkv", ".AVI")));
        assertFalse(PlayerActivity.needsVlcFor(null));
    }

    @Test
    public void largeFilePositionsSurviveAsLongs() {
        long fiveGb = 5L * 1024 * 1024 * 1024;      // a file past the 4 GB mark
        long deepPosition = 3000000000L;            // a position past Integer.MAX_VALUE ms
        assertTrue(fiveGb > Integer.MAX_VALUE);
        assertTrue(deepPosition > Integer.MAX_VALUE);
        assertTrue(Util.formatTime(4L * 60 * 60 * 1000 + 12345).equals("4:00:12"));
        // the resume store keeps a long, and reads it back unchanged
        android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication();
        Prefs.sp(c).edit().putLong("pos_test_key", deepPosition).apply();
        org.junit.Assert.assertEquals(deepPosition, Prefs.lng(c, "pos_test_key", 0));
        assertTrue(Util.formatTime(deepPosition).startsWith("833:20:00"));
    }
}
