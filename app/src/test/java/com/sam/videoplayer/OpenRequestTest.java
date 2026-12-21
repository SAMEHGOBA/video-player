package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * v1.21: the "open another video" request must be readable in every shape the app sends it,
 * and an intent with nothing to play (the background-playback notification) must not count
 * as a new video.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class OpenRequestTest {

    private Intent base() {
        Context c = RuntimeEnvironment.getApplication();
        return new Intent(c, PlayerActivity.class);
    }

    @Test
    public void readsListAndIndex() {
        Intent i = base().putExtra("uris", new String[]{"file:///sdcard/a.mp4", "file:///sdcard/b.mp4"})
                .putExtra("index", 1);
        OpenRequest r = OpenRequest.from(i);
        assertFalse(r.isEmpty());
        assertEquals(2, r.items.size());
        assertEquals(Uri.parse("file:///sdcard/b.mp4"), r.items.get(1));
        assertEquals(1, r.index);
        assertFalse(r.external);
    }

    @Test
    public void readsSingleDataUri() {
        Intent i = base().setData(Uri.parse("content://media/external/video/media/42"));
        OpenRequest r = OpenRequest.from(i);
        assertEquals(1, r.items.size());
        assertTrue(r.external);
        assertEquals(0, r.index);
    }

    @Test
    public void notificationIntentHasNothingToPlay() {
        // the background-playback notification only brings the player back to the front
        assertTrue(OpenRequest.from(base()).isEmpty());
        assertTrue(OpenRequest.from(null).isEmpty());
    }

    @Test
    public void indexIsClampedToTheList() {
        Intent i = base().putExtra("uris", new String[]{"file:///sdcard/a.mp4"}).putExtra("index", 9);
        assertEquals(0, OpenRequest.from(i).index);
        Intent j = base().putExtra("uris", new String[]{"file:///sdcard/a.mp4", "file:///sdcard/b.mp4"})
                .putExtra("index", -4);
        assertEquals(0, OpenRequest.from(j).index);
    }

    @Test
    public void keyDistinguishesRequests() {
        OpenRequest a = OpenRequest.from(base().putExtra("uris", new String[]{"file:///sdcard/a.mp4"}));
        OpenRequest same = OpenRequest.from(base().putExtra("uris", new String[]{"file:///sdcard/a.mp4"}));
        OpenRequest other = OpenRequest.from(base().putExtra("uris", new String[]{"file:///sdcard/b.mp4"}));
        assertEquals(a.key(), same.key());
        assertFalse(a.key().equals(other.key()));
    }
}
