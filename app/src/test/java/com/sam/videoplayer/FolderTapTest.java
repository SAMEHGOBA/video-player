package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.provider.MediaStore;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.HashSet;
import java.util.Set;

/**
 * v1.39: pressing a folder opens it and never offers to exclude it. Excluding is a Settings job now.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FolderTapTest {

    /** Two folders, so position 0 in the list is a folder row. */
    public static class MediaProvider extends android.content.ContentProvider {
        private static final String[] COLS = {"_id", "_display_name", "_size", "duration", "_data", "date_added"};

        @Override public boolean onCreate() { return true; }

        @Override public android.database.Cursor query(Uri uri, String[] p, String s, String[] a, String o) {
            android.database.MatrixCursor c = new android.database.MatrixCursor(COLS);
            c.addRow(new Object[]{11L, "a.mp4", 1000L, 1000L, "/storage/emulated/0/Movies/a.mp4", 1766000000L});
            c.addRow(new Object[]{12L, "b.mp4", 1000L, 1000L, "/storage/emulated/0/Download/b.mp4", 1765900000L});
            return c;
        }

        @Override public String getType(Uri uri) { return "video/mp4"; }
        @Override public Uri insert(Uri uri, android.content.ContentValues v) { return null; }
        @Override public int delete(Uri uri, String s, String[] a) { return 0; }
        @Override public int update(Uri uri, android.content.ContentValues v, String s, String[] a) { return 0; }
    }

    private static MainActivity open(Context c) {
        Robolectric.setupContentProvider(MediaProvider.class, "media");
        Shadows.shadowOf((android.app.Application) c).grantPermissions(
                android.Manifest.permission.READ_MEDIA_VIDEO,
                android.Manifest.permission.READ_EXTERNAL_STORAGE);
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
                .remove("excluded_dirs").putBoolean("folder_view", true).putInt("home_mode", 0).commit();
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        for (int i = 0; i < 40; i++) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            try { Thread.sleep(25); } catch (InterruptedException ignored) { }
            if (a.testList() != null && a.testList().getAdapter() != null && a.testList().getAdapter().getCount() > 0) break;
        }
        return a;
    }

    private static Set<String> excluded(Context c) {
        return new HashSet<>(c.getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getStringSet("excluded_dirs", new HashSet<String>()));
    }

    @Test
    public void longPressingAFolderExcludesNothing() {
        Context c = RuntimeEnvironment.getApplication();
        MainActivity a = open(c);
        assertTrue("no rows to press", a.testList().getAdapter().getCount() > 0);

        android.widget.ListAdapter ad = a.testList().getAdapter();
        android.widget.AbsListView.OnItemLongClickListener l = a.testList().getOnItemLongClickListener();
        assertTrue("the list lost its long-press listener", l != null);
        boolean consumed = l.onItemLongClick(null, null, 0, 0);

        assertFalse("the folder press was consumed by an exclude prompt", consumed);
        assertEquals("a folder was excluded from the list", 0, excluded(c).size());
    }

    @Test
    public void theSettingsScreenStillOwnsExclusion() {
        SettingsActivity s = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        android.view.View root = s.getWindow().getDecorView();
        assertTrue("the excluded-folders section is gone from Settings", hasText(root, "المجلدات المستبعدة"));
        assertTrue("the add button is gone", hasText(root, "إضافة مجلد"));
    }

    private static boolean hasText(android.view.View v, String text) {
        if (v instanceof android.widget.TextView
                && String.valueOf(((android.widget.TextView) v).getText()).contains(text)) return true;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (hasText(g.getChildAt(i), text)) return true;
        }
        return false;
    }
}
