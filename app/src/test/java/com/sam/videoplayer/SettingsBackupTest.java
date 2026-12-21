package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.HashSet;

/** v1.32: a settings backup may never carry a credential. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SettingsBackupTest {

    // built at runtime so no key-shaped literal lives in the source tree
    private static final String FAKE_KEY = "gsk_" + "test".repeat(10);
    private static final String FAKE_EMAIL = "someone" + "@" + "example.com";

    private Context c;
    private SharedPreferences sp;

    @Before
    public void setUp() {
        c = RuntimeEnvironment.getApplication();
        sp = Prefs.sp(c);
        sp.edit().clear().apply();
    }

    private void seedCredentials() {
        sp.edit()
                .putString("groq_key", FAKE_KEY)
                .putString("os_pass", "hunter2-secret")
                .putString("os_token", "tok_abcdef123456")
                .putString("os_key", "os-key-value")
                .putString("os_user", FAKE_EMAIL)
                .putString("settings_legacy_dump", "resume=true")
                .putString("favs_legacy_raw", "raw stuff")
                .apply();
    }

    private void seedSettings() {
        sp.edit()
                .putBoolean("resume", true)
                .putInt("play_size", 2)
                .putBoolean("opt_night", false)
                .putStringSet("favs", new HashSet<>(Arrays.asList("/sdcard/Movies/a.mp4")))
                .putLong("pos_abc", 123456789L)
                .putString("brand_new_setting", "1")
                .apply();
    }

    @Test
    public void exportNeverCarriesCredentials() throws Exception {
        seedCredentials();
        seedSettings();
        JSONObject o = SettingsBackup.export(c);
        for (String secret : new String[]{"groq_key", "os_pass", "os_token", "os_key", "os_user",
                "settings_legacy_dump", "favs_legacy_raw"})
            assertFalse("must not be exported: " + secret, o.has(secret));
        String text = o.toString();
        assertFalse(text.contains(FAKE_KEY));
        assertFalse(text.contains("hunter2"));
        assertFalse(text.contains(FAKE_EMAIL));
    }

    @Test
    public void exportKeepsRealSettingsAndSkipsUnknownKeys() throws Exception {
        seedSettings();
        JSONObject o = SettingsBackup.export(c);
        assertTrue(o.has("resume"));
        assertTrue(o.has("play_size"));
        assertTrue(o.has("opt_night"));
        assertTrue(o.has("favs"));
        assertFalse("playback positions are not settings", o.has("pos_abc"));
        assertFalse("a new key must be added to the list on purpose", o.has("brand_new_setting"));
    }

    @Test
    public void importRefusesCredentialsEvenWhenHandPlacedInTheFile() {
        sp.edit().putString("groq_key", "").putBoolean("resume", true).apply();
        JSONObject file = new JSONObject();
        try {
            file.put("_app", new JSONObject().put("t", "s").put("v", "videoplayer-settings"));
            file.put("groq_key", new JSONObject().put("t", "s").put("v", "gsk_" + "injected".repeat(5)));
            file.put("os_pass", new JSONObject().put("t", "s").put("v", "letmein"));
            file.put("resume", new JSONObject().put("t", "b").put("v", false));
            file.put("play_size", new JSONObject().put("t", "i").put("v", 0));
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        SettingsBackup.Imported r = SettingsBackup.importFrom(c, file);
        assertEquals(2, r.applied);
        assertEquals(2, r.refused);
        assertEquals("", Prefs.str(c, "groq_key", ""));
        assertEquals("", Prefs.str(c, "os_pass", ""));
        assertFalse(Prefs.bool(c, "resume", true));
        assertEquals(0, Prefs.integer(c, "play_size", 1));
    }

    @Test
    public void tokenLikeValueUnderAnAllowedKeyIsRefused() throws Exception {
        sp.edit().putString("excluded_dirs", "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789abcdef").apply();
        JSONObject o = SettingsBackup.export(c);
        assertFalse(o.has("excluded_dirs"));
    }

    @Test
    public void secretNamesAreRecognised() {
        for (String k : new String[]{"groq_key", "os_pass", "os_token", "apiKey", "user_email",
                "session_id", "settings_legacy_dump", "pos_abc"})
            assertTrue("should be treated as secret: " + k, SettingsBackup.looksSecret(k));
        for (String k : new String[]{"resume", "play_size", "opt_night", "resize_mode", "vlc_scale_custom"})
            assertFalse("should be a normal setting: " + k, SettingsBackup.looksSecret(k));
    }
}
