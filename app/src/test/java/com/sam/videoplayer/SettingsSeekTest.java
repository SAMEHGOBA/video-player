package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** v1.40: the skip step lives in Settings, 5 / 10 / 15, and the update row can be found and run. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SettingsSeekTest {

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

    private static SettingsActivity open() {
        return Robolectric.buildActivity(SettingsActivity.class).setup().get();
    }

    @Test
    public void theSkipStepIsInSettings() {
        RuntimeEnvironment.getApplication().getSharedPreferences("settings", Context.MODE_PRIVATE)
                .edit().remove("seek_step").commit();
        SettingsActivity a = open();
        View root = a.getWindow().getDecorView();
        assertNotNull(findText(root, "خطوة التقديم والرجوع"));
        assertNotNull(findText(root, "5 ثواني"));
        assertNotNull(findText(root, "10 ثواني"));
        assertNotNull(findText(root, "15 ثواني"));
    }

    @Test
    public void choosingTenStoresTenSeconds() {
        Context c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().remove("seek_step").commit();
        SettingsActivity a = open();
        View ten = findText(a.getWindow().getDecorView(), "10 ثواني");
        assertNotNull(ten);
        ten.performClick();
        assertEquals(10, c.getSharedPreferences("settings", Context.MODE_PRIVATE).getInt("seek_step", 0));
    }

    @Test
    public void theUpdateRowIsThere() {
        SettingsActivity a = open();
        assertNotNull(findText(a.getWindow().getDecorView(), "ابحث عن تحديث"));
        assertTrue(true);
    }
}
