package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.ui.AspectRatioFrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * v1.23: السرعة and ملاءمة الصورة may never leave the transport row, the picture size is remembered,
 * and closing the small window has to stop the sound.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TransportTest {

    private static Intent open(Context c, String... uris) {
        Intent i = new Intent(c, PlayerActivity.class);
        i.putExtra("uris", uris);
        i.putExtra("index", 0);
        return i;
    }

    private static PlayerActivity player(Context app) {
        return Robolectric.buildActivity(PlayerActivity.class,
                open(app, "file:///sdcard/Movies/a.mp4", "file:///sdcard/Movies/b.mp4")).setup().get();
    }

    private static View byTag(View v, String tag) {
        if (v == null) return null;
        if (tag.equals(v.getTag())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = byTag(g.getChildAt(i), tag);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static View byText(View v, String text) {
        if (v instanceof TextView && text.equals(String.valueOf(((TextView) v).getText()))) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = byText(g.getChildAt(i), text);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static void assertRowKeeps(LinearLayout panel, String what) {
        assertNotNull(what + ": السرعة is not on the row", byTag(panel, "speed"));
        assertNotNull(what + ": ملاءمة الصورة is not on the row", byTag(panel, "resize"));
    }

    @Test
    @Config(qualifiers = "w393dp-h851dp")
    public void portraitKeepsSpeedAndFit() {
        PlayerActivity p = player(RuntimeEnvironment.getApplication());
        LinearLayout panel = p.testBottomPanel();
        assertRowKeeps(panel, "portrait");
    }

    @Test
    @Config(qualifiers = "w851dp-h393dp-land")
    public void landscapeKeepsSpeedAndFit() {
        PlayerActivity p = player(RuntimeEnvironment.getApplication());
        LinearLayout panel = p.testBottomPanel();
        assertRowKeeps(panel, "landscape");
    }

    /** A narrow phone adds a second row instead of dropping the two controls Sam uses. */
    @Test
    @Config(qualifiers = "w320dp-h480dp")
    public void narrowScreenAddsASecondRow() {
        PlayerActivity p = player(RuntimeEnvironment.getApplication());
        LinearLayout panel = p.testBottomPanel();
        assertTrue("expected a second row, panel has " + panel.getChildCount() + " children", panel.getChildCount() >= 3);
        assertRowKeeps(panel, "narrow");
    }

    @Test
    @Config(qualifiers = "w393dp-h851dp")
    public void savedPictureSizeIsAppliedOnOpen() {
        Context app = RuntimeEnvironment.getApplication();
        Prefs.sp(app).edit().putInt("resize_mode", 1).apply(); // ملء الشاشة (قص الحواف)
        PlayerActivity p = player(app);
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_ZOOM, p.testResizeMode());
    }

    /** v1.27: Sam wants the old one-tap cycle back on the picture-size button. */
    @Test
    @Config(qualifiers = "w393dp-h851dp")
    public void pictureSizeButtonCyclesOnOneTap() {
        PlayerActivity p = player(RuntimeEnvironment.getApplication());
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, p.testResizeMode());
        View b = byTag(p.testBottomPanel(), "resize");
        assertNotNull("the picture-size button is missing", b);
        b.performClick();
        assertEquals("first tap did not move to crop fill", AspectRatioFrameLayout.RESIZE_MODE_ZOOM, p.testResizeMode());
        b.performClick();
        assertEquals("second tap did not move to stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL, p.testResizeMode());
        b.performClick();
        assertEquals("third tap did not wrap back to fit", AspectRatioFrameLayout.RESIZE_MODE_FIT, p.testResizeMode());
    }

    /** Sam: the skip size is his choice (5, 10, 15 or 20) and the buttons show it. */
    @Test
    @Config(qualifiers = "w393dp-h851dp")
    public void seekStepIsSavedAndShownOnTheButton() {
        Context app = RuntimeEnvironment.getApplication();
        Prefs.sp(app).edit().putInt("seek_step", 15).apply();
        PlayerActivity p = player(app);
        assertEquals(15, p.testSeekStep());
        assertNotNull("the 5-second label did not follow the setting", byText(p.testBottomPanel(), "15"));
    }

    /** Sam: closing the small window must stop the sound, not leave it playing behind the app. */
    @Test
    public void closingTheSmallWindowStopsPlayback() {
        PlayerActivity p = player(RuntimeEnvironment.getApplication());
        p.testClosePip();
        assertTrue("the player was not released", p.testPlayerReleased());
        assertTrue("the player screen was left open", p.isFinishing());
    }
}
