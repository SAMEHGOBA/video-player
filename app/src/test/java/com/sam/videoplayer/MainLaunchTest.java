package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.Set;

/**
 * v1.14: launch-path runtime tests (Robolectric, JVM). These execute MainActivity's startup
 * under the scenarios Sam's phone hits: permission denied, permission granted, and corrupted
 * preferences from pre-1.10 settings backups. They cannot reproduce OEM (XOS) behavior.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MainLaunchTest {

    /** Writes wrong-typed values for keys the launch path reads, mimicking a pre-1.10 backup import. */
    private static void writeCorruptPrefs(Context c) {
        SharedPreferences sp = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
        sp.edit()
                .putString("favs", "[f_a_1, f_b_2]")   // StringSet expected (the original v1.9 crash)
                .putString("folder_view", "yes")       // boolean expected
                .putString("rot_mode", "auto")         // int expected
                .putString("opt_spacing", "wide")      // int expected
                .putInt("top_order", 7)                // String expected
                .putString("nav_order", "name")        // int expected
                .putInt("diag_banner_at", 3)           // long expected
                .commit();
    }

    @Test
    public void sanitizeHealsCorruptedPrefs() {
        Context app = RuntimeEnvironment.getApplication();
        writeCorruptPrefs(app);
        ((App) app).onCreate(); // re-run cold-start sanitizing
        SharedPreferences sp = app.getSharedPreferences("settings", Context.MODE_PRIVATE);
        Set<String> favs = sp.getStringSet("favs", null); // must not throw ClassCastException
        assertNotNull(favs);
        assertEquals(2, favs.size()); // recovered best-effort from the legacy string
        assertTrue(sp.getBoolean("folder_view", true)); // bad value removed, default applies
        assertEquals(0, sp.getInt("rot_mode", 0));
        assertEquals(1, sp.getInt("opt_spacing", 1));
        assertEquals("", sp.getString("top_order", ""));
        assertEquals(0, sp.getInt("nav_order", 0));
        assertEquals(0L, sp.getLong("diag_banner_at", 0L));
    }

    @Test
    public void launcherPath_permissionDenied_neverAutoRequests() {
        // Robolectric default: permission denied
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        assertNotNull(a);
        // the v1.14 contract: no automatic permission request on the launch path
        assertNull(Shadows.shadowOf(a).getLastRequestedPermission());
    }

    @Test
    public void launcherPath_permissionGranted_loads() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.READ_MEDIA_VIDEO);
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        try { Thread.sleep(800); } catch (InterruptedException ignored) {}
        ShadowLooper.idleMainLooper();
        assertNotNull(a);
    }

    @Test
    public void launcherPath_survivesCorruptedPrefs() {
        Context app = RuntimeEnvironment.getApplication();
        writeCorruptPrefs(app);
        ((App) app).onCreate(); // what a cold start does
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        assertNotNull(a);
    }

    @Test
    public void logCrashWritesReportAndRedactsPaths() {
        Context app = RuntimeEnvironment.getApplication();
        Diag.logCrash(app, new RuntimeException("boom /storage/emulated/0/Movies/secret.mp4"));
        File f = new File(app.getFilesDir(), "crash.log");
        assertTrue(f.exists());
        assertTrue(f.length() > 0);
        assertEquals("path <path> end", Diag.redact("path /sdcard/Movies end"));
        assertEquals("u <path>", Diag.redact("u content://media/external/video/media/12"));
    }
}
