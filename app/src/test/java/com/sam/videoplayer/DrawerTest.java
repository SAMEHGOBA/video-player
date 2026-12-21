package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * v1.22: the new side drawer - it opens, it carries the library shortcuts, the sort block and the
 * date filters, and choosing a date filter is saved.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DrawerTest {

    private static void collect(View v, List<String> out) {
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            if (t != null) out.add(t.toString());
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
        }
    }

    private static TextView findByText(View v, String contains) {
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            if (t != null && t.toString().contains(contains)) return (TextView) v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView hit = findByText(g.getChildAt(i), contains);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    @Test
    public void drawerOpensWithLibrarySortAndDateChoices() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        a.openDrawer();
        assertTrue(a.testDrawerOpen());
        List<String> texts = new ArrayList<>();
        collect(a.testDrawerCol(), texts);
        String all = texts.toString();
        for (String need : new String[]{"الفيديوهات", "المجلدات", "المفضلة", "الأحدث", "الأقدم", "بالاسم",
                "بالحجم (الأكبر أولاً)", "بالمدة (الأطول أولاً)", "كل الفيديوهات", "اليوم", "آخر أسبوع",
                "آخر شهر", "الإعدادات", "تقرير الحالة"}) {
            assertTrue("drawer is missing " + need, all.contains(need));
        }
    }

    @Test
    public void choosingADateFilterIsSaved() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        a.openDrawer();
        TextView week = findByText(a.testDrawerCol(), "آخر أسبوع");
        assertNotNull(week);
        week.performClick();
        assertEquals(2, Prefs.integer(a, "date_filter", 0));
    }

    @Test
    public void dateWindow() {
        long now = 1764720000000L;
        long day = 24L * 60L * 60L * 1000L;
        assertTrue(MainActivity.inDateWindow(0, 3, now));                                  // no date: never hidden
        assertTrue(MainActivity.inDateWindow(now / 1000, 0, now));                         // "all"
        assertTrue(MainActivity.inDateWindow(now / 1000, 1, now));                         // today
        assertTrue(!MainActivity.inDateWindow((now - 3 * day) / 1000, 1, now));            // 3 days ago is not today
        assertTrue(MainActivity.inDateWindow((now - 3 * day) / 1000, 2, now));             // inside a week
        assertTrue(!MainActivity.inDateWindow((now - 40 * day) / 1000, 3, now));           // older than a month
        assertTrue(MainActivity.inDateWindow((now - 20 * day) / 1000, 3, now));            // inside a month
    }
}
