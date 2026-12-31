package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * v1.37: at the end of a file the question appears on the full screen and never in the small
 * window, where the next file starts by itself.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PipEndTest {

    private static PlayerActivity open(Context c, String... uris) {
        Intent i = new Intent(c, PlayerActivity.class);
        i.putExtra("uris", uris);
        i.putExtra("index", 0);
        return Robolectric.buildActivity(PlayerActivity.class, i).setup().get();
    }

    @Test
    public void theNextFileStartsByItself() {
        Context c = RuntimeEnvironment.getApplication();
        PlayerActivity p = open(c, "content://media/external/video/media/11", "content://media/external/video/media/12");
        assertEquals(2, p.testItemCount());
        assertEquals(0, p.testCurrentIndex());
        p.advanceAtEnd();
        assertEquals("the next file did not start", 1, p.testCurrentIndex());
    }

    @Test
    public void theLastFileDoesNothing() {
        Context c = RuntimeEnvironment.getApplication();
        PlayerActivity p = open(c, "content://media/external/video/media/11");
        assertEquals(1, p.testItemCount());
        p.advanceAtEnd();
        assertEquals("it moved past the last file", 0, p.testCurrentIndex());
    }
}
