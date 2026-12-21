package com.sam.videoplayer;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * v1.22: Sam's "ليه لازقين ف بعض" - no two controls may touch and every control has to be a
 * comfortable touch target. This walks the real player rows and checks the layout numbers.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SpacingTest {

    private static Intent open(Context c, String... uris) {
        Intent i = new Intent(c, PlayerActivity.class);
        i.putExtra("uris", uris);
        i.putExtra("index", 0);
        return i;
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** Every real control: at least 4dp of margin on each side and at least a 44dp target. */
    private static void assertAiry(ViewGroup row, Context c, String what) {
        int minGap = dp(c, 4);
        int minTouch = dp(c, 44);
        int checked = 0;
        for (int i = 0; i < row.getChildCount(); i++) {
            View ch = row.getChildAt(i);
            if (!(ch.getLayoutParams() instanceof LinearLayout.LayoutParams)) continue;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
            boolean spacer = lp.width == 0 && lp.weight > 0; // the flexible gap, not a control
            if (spacer) continue;
            assertTrue(what + ": item " + i + " has no air around it", lp.leftMargin >= minGap && lp.rightMargin >= minGap);
            if (ch.isClickable()) {
                int w = lp.width > 0 ? lp.width : ch.getMinimumWidth();
                assertTrue(what + ": item " + i + " target is only " + w + "px", w >= minTouch);
            }
            checked++;
        }
        assertTrue(what + ": nothing was checked", checked > 0);
    }

    /** v1.23: every row of the bottom panel (the seek row is child 0 and has its own padding). */
    private static void eachBottomRow(LinearLayout panel, Context c, String what, RowCheck check) {
        assertTrue(what + ": the panel was not built", panel != null && panel.getChildCount() >= 2);
        for (int i = 1; i < panel.getChildCount(); i++) {
            View ch = panel.getChildAt(i);
            if (ch instanceof ViewGroup) check.check((ViewGroup) ch, what + " row " + i);
        }
    }

    private interface RowCheck { void check(ViewGroup row, String what); }

    @Test
    public void mainPlayerRowsAreNotCramped() {
        Context app = RuntimeEnvironment.getApplication();
        PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class,
                open(app, "file:///sdcard/Movies/a.mp4", "file:///sdcard/Movies/b.mp4")).setup().get();
        assertAiry(p.testTopBar(), app, "top bar");
        eachBottomRow(p.testBottomPanel(), app, "bottom", (row, what) -> assertAiry(row, app, what));
    }

    /** Nothing may stick out of the row: what does not fit has to be dropped, not squeezed. */
    private static void assertFits(ViewGroup row, Context c, String what) {
        int avail = c.getResources().getDisplayMetrics().widthPixels - dp(c, 24);
        int used = 0;
        int visible = 0;
        for (int i = 0; i < row.getChildCount(); i++) {
            View ch = row.getChildAt(i);
            if (ch.getVisibility() != View.VISIBLE) continue;
            if (!(ch.getLayoutParams() instanceof LinearLayout.LayoutParams)) continue;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
            if (lp.width == 0 && lp.weight > 0) continue;
            used += Math.max(0, lp.width) + lp.leftMargin + lp.rightMargin;
            visible++;
        }
        assertTrue(what + ": " + visible + " controls need " + used + "px but only " + avail + "px exist", used <= avail);
    }

    @Test
    @Config(qualifiers = "w393dp-h851dp")
    public void phonePortraitRowsFit() {
        Context app = RuntimeEnvironment.getApplication();
        PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class,
                open(app, "file:///sdcard/Movies/a.mp4", "file:///sdcard/Movies/b.mp4")).setup().get();
        eachBottomRow(p.testBottomPanel(), app, "bottom", (row, what) -> { assertFits(row, app, what); assertAiry(row, app, what); });
        assertFits(p.testTopBar(), app, "top bar");
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp")
    public void narrowScreenDropsControlsInsteadOfCramming() {
        Context app = RuntimeEnvironment.getApplication();
        PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class,
                open(app, "file:///sdcard/Movies/a.mp4", "file:///sdcard/Movies/b.mp4")).setup().get();
        eachBottomRow(p.testBottomPanel(), app, "bottom", (row, what) -> { assertFits(row, app, what); assertAiry(row, app, what); });
    }
}
