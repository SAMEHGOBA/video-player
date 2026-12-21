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
import org.robolectric.shadows.ShadowLooper;

/**
 * v1.21: the two bugs Sam reported on the phone, exercised at the JVM level.
 * 1) a second "open video" request while one is playing has to replace it;
 * 2) the brightness he chose has to sit on the player window, and has to be put back after a
 *    window change (the small window / returning to full screen).
 * Robolectric cannot render video or reproduce the phone's own window handling, so this proves
 * the app side of both paths, not the phone side.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PlayerSwitchTest {

    private static Intent open(Context c, String... uris) {
        Intent i = new Intent(c, PlayerActivity.class);
        i.putExtra("uris", uris);
        i.putExtra("index", 0);
        return i;
    }

    @Test
    public void secondOpenReplacesThePlayingVideo() {
        Context app = RuntimeEnvironment.getApplication();
        PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class,
                open(app, "file:///sdcard/Movies/a.mp4", "file:///sdcard/Movies/b.mp4")).setup().get();
        assertEquals(2, p.testItemCount());

        p.onNewIntent(open(app, "file:///sdcard/Movies/c.mp4"));
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();

        assertEquals(1, p.testItemCount());
        assertEquals("file:///sdcard/Movies/c.mp4", p.testItemUri(0));
    }

    /** v1.24: no VLC engine - an avi file is opened by the app's own player, not handed off. */
    /** A container the native engine really opens is played in the app's own screen, no hand-off. */
    @Test
    public void commonContainersOpenInTheMainPlayer() {
        Context app = RuntimeEnvironment.getApplication();
        PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class,
                open(app, "file:///sdcard/Movies/a.mkv")).setup().get();
        assertFalse("the player gave up on the file", p.isFinishing());
        assertEquals(1, p.testItemCount());
        assertEquals("file:///sdcard/Movies/a.mkv", p.testItemUri(0));
    }

    /** v1.26: the per-file choice in the sheet sends one file to VLC and leaves the others alone. */
    @Test
    public void perFileVlcChoiceAppliesToOneFile() {
        Context app = RuntimeEnvironment.getApplication();
        PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class,
                open(app, "file:///sdcard/Movies/a.mp4", "file:///sdcard/Movies/b.mp4")).setup().get();
        android.net.Uri a = android.net.Uri.parse("file:///sdcard/Movies/a.mp4");
        android.net.Uri b = android.net.Uri.parse("file:///sdcard/Movies/b.mp4");
        assertFalse(p.testShouldUseVlc(a));
        p.testSetPerFileVlc(a, true);
        assertTrue("the per-file choice did not stick", p.testShouldUseVlc(a));
        assertFalse("it leaked onto another file", p.testShouldUseVlc(b));
        p.testSetPerFileVlc(a, false);
        assertFalse("the choice could not be turned off", p.testShouldUseVlc(a));
    }

    @Test
    public void notificationIntentDoesNotSwitchAnything() {
        Context app = RuntimeEnvironment.getApplication();
        PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class,
                open(app, "file:///sdcard/Movies/a.mp4")).setup().get();
        p.onNewIntent(new Intent(app, PlayerActivity.class)); // no video in it
        assertEquals(1, p.testItemCount());
        assertEquals("file:///sdcard/Movies/a.mp4", p.testItemUri(0));
        // and the video stays the activity's intent, otherwise a later restart has nothing to play
        assertEquals(1, p.getIntent().getStringArrayExtra("uris").length);
    }

    @Test
    public void openingAnotherVideoStopsThePreviousPlayer() {
        Context app = RuntimeEnvironment.getApplication();
        PlayerActivity first = Robolectric.buildActivity(PlayerActivity.class,
                open(app, "file:///sdcard/Movies/a.mp4")).setup().get();
        Robolectric.buildActivity(PlayerActivity.class,
                open(app, "file:///sdcard/Movies/z.mp4")).setup().get();
        assertTrue(first.isFinishing());
    }

    @Test
    public void chosenBrightnessIsOnTheWindowAndComesBackAfterAWindowChange() {
        Context app = RuntimeEnvironment.getApplication();
        Prefs.sp(app).edit().putBoolean("remember_brightness", true).putFloat("brightness", 0.2f).apply();
        PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class,
                open(app, "file:///sdcard/Movies/a.mp4")).setup().get();
        assertEquals(0.2f, p.getWindow().getAttributes().screenBrightness, 0.01f);

        // pretend the system dropped it, as it does on the small-window transition
        android.view.WindowManager.LayoutParams lp = p.getWindow().getAttributes();
        lp.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        p.getWindow().setAttributes(lp);

        p.onPictureInPictureModeChanged(false, app.getResources().getConfiguration());
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();

        assertEquals(0.2f, p.getWindow().getAttributes().screenBrightness, 0.01f);
    }

    @Test
    public void smallWindowOverlayMatchesTheChosenBrightness() {
        // the small window cannot set the display brightness, so the picture is dimmed instead
        assertEquals(0f, PlayerActivity.scrimAlphaFor(-1f), 0.001f);   // nothing chosen yet
        assertEquals(0f, PlayerActivity.scrimAlphaFor(1f), 0.001f);    // full brightness, no overlay
        assertEquals(0.8f, PlayerActivity.scrimAlphaFor(0.2f), 0.001f);
        assertEquals(0.95f, PlayerActivity.scrimAlphaFor(0.01f), 0.001f);
    }
}
