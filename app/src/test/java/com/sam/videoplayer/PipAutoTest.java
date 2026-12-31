package com.sam.videoplayer;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** v1.36: the floating window appears only for a video that is actually playing, and only if he left it on. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PipAutoTest {

    private static PlayerActivity open(Context c) {
        Intent i = new Intent(c, PlayerActivity.class);
        i.putExtra("uris", new String[]{"content://media/external/video/media/11"});
        i.putExtra("index", 0);
        return Robolectric.buildActivity(PlayerActivity.class, i).setup().get();
    }

    private static View findText(View v, String text) {
        if (v instanceof TextView && String.valueOf(((TextView) v).getText()).contains(text)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = findText(g.getChildAt(i), text);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    @Test
    public void aPausedVideoNeverFloats() {
        Context c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("pip_auto", true).commit();
        PlayerActivity p = open(c);
        assertFalse("a video that is not playing was set to float on leave", p.pipAutoWanted());
    }

    @Test
    public void theToggleTurnsItOff() {
        Context c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("pip_auto", false).commit();
        PlayerActivity p = open(c);
        assertFalse(p.pipAutoWanted());
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().remove("pip_auto").commit();
    }

    @Test
    public void theToggleIsOnTheSettingsScreen() {
        SettingsActivity a = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertNotNull("the floating-window row is missing",
                findText(a.getWindow().getDecorView(), "نافذة عائمة لما أخرج"));
    }

    @Test
    public void leavingTheAppDoesNotThrow() {
        Context c = RuntimeEnvironment.getApplication();
        PlayerActivity p = open(c);
        p.onUserLeaveHint();
        assertTrue(true);
    }
}
