package com.sam.videoplayer;

import static org.junit.Assert.assertNotNull;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** v1.34: the full-copy row has to be on the settings screen, and the screen has to build. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SettingsExportUiTest {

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
    public void fullCopyRowIsOnTheSettingsScreen() {
        SettingsActivity a = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        View root = a.getWindow().getDecorView();
        assertNotNull("the settings screen did not build", findText(root, "الإعدادات"));
        assertNotNull("the full-copy row is missing", findText(root, "احفظ نسخة كاملة"));
        assertNotNull("the full-copy section header is missing", findText(root, "النسخة الكاملة"));
    }
}
