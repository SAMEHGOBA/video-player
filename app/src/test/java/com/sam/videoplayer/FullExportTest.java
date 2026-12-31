package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;

import exportkit.BundleZip;

/**
 * v1.34: the full copy carries the app, the allow-listed settings and the playback positions, and
 * nothing else. These run off-device: the builder takes a plain map, the way the kit intends.
 */
public class FullExportTest {

    private static Map<String, Object> prefs() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("resume", Boolean.TRUE);
        m.put("vlc_sw_decode", Boolean.FALSE);
        m.put("resize_mode", 1);
        m.put("opt_chip", Boolean.TRUE);
        m.put("pos_11", 42000L);
        m.put("pos_12", 7000L);
        m.put("groq_key", "gsk-not-a-real-key");
        m.put("os_token", "abc123");
        m.put("favs", new LinkedHashSet<>(java.util.Arrays.asList("content://media/external/video/media/11")));
        m.put("excluded_dirs", new LinkedHashSet<>(java.util.Arrays.asList("/storage/emulated/0/Private")));
        m.put("adl_content://media/external/video/media/11", 250);
        m.put("something_new", "x");
        return m;
    }

    /** A blob that starts like an APK (a ZIP header), which is what the builder insists on. */
    private static byte[] apk() {
        return new byte[]{'P', 'K', 3, 4, 'f', 'a', 'k', 'e'};
    }

    private static File build(byte[] apk) throws Exception {
        File out = File.createTempFile("full-export", ".zip");
        out.deleteOnExit();
        FullExport.build(out, prefs(), apk, "1.34");
        return out;
    }

    @Test
    public void zipHoldsAppSettingsAndPositions() throws Exception {
        byte[] apk = apk();
        Map<String, byte[]> entries = BundleZip.read(build(apk));
        assertTrue(entries.containsKey("README.txt"));
        assertTrue(entries.containsKey("settings.json"));
        assertTrue(entries.containsKey("data/positions.json"));
        assertTrue(entries.containsKey("app/video-player.apk"));
        assertTrue(java.util.Arrays.equals(apk(), entries.get("app/video-player.apk")));
    }

    @Test
    public void settingsCarryAllowedKeysOnly() throws Exception {
        String settings = new String(BundleZip.read(build(apk())).get("settings.json"), "UTF-8");
        assertTrue(settings.contains("\"resume\""));
        assertTrue(settings.contains("\"vlc_sw_decode\""));
        assertTrue(settings.contains("\"resize_mode\""));
        assertTrue(settings.contains("\"opt_chip\""));
        assertFalse("a credential travelled", settings.contains("groq_key"));
        assertFalse(settings.contains("gsk-not-a-real-key"));
        assertFalse(settings.contains("os_token"));
        assertFalse("a path set travelled", settings.contains("excluded_dirs"));
        assertFalse("a path set travelled", settings.contains("favs"));
        assertFalse("an unknown key travelled", settings.contains("something_new"));
        assertFalse("a per-file path key travelled", settings.contains("adl_"));
        assertFalse("positions belong in their own file", settings.contains("pos_"));
    }

    @Test
    public void positionsFileHoldsNumbersOnly() throws Exception {
        String pos = new String(BundleZip.read(build(apk())).get("data/positions.json"), "UTF-8");
        assertTrue(pos, pos.contains("\"11\":42000"));
        assertTrue(pos, pos.contains("\"12\":7000"));
        assertFalse(pos, pos.contains("/"));
    }

    @Test
    public void refusedCountIsReported() throws Exception {
        File out = File.createTempFile("full-export", ".zip");
        out.deleteOnExit();
        FullExport.Result r = FullExport.build(out, prefs(), apk(), "1.34");
        assertEquals(4, r.counts.applied);           // resume, vlc_sw_decode, resize_mode, opt_chip
        assertEquals(2, r.positions);
        assertTrue("refusals were not counted", r.counts.refused() >= 5);
        assertEquals(0, r.counts.refusedValue);      // nothing reached the value check; names did the work
        assertTrue(r.apkIncluded);
        assertNotNull(r.apkSha);
        assertEquals(64, r.apkSha.length());
    }

    @Test
    public void refusesToWriteABackupWithoutTheApp() throws Exception {
        File out = File.createTempFile("full-export", ".zip");
        out.deleteOnExit();
        out.delete();
        try {
            FullExport.build(out, prefs(), null, "1.34");
            org.junit.Assert.fail("a backup without the app was written");
        } catch (IllegalStateException expected) {
            // the point of the change: loud, not a half copy that looks complete
        }
        try {
            FullExport.build(out, prefs(), new byte[]{'n', 'o', 't', 'a', 'n', 'a', 'p', 'k'}, "1.34");
            org.junit.Assert.fail("a backup with a non-apk blob was written");
        } catch (IllegalStateException expected) {
        }
        assertFalse("a file was left behind", out.exists());
    }

    @Test
    public void readmeSaysWhatItIsNot() throws Exception {
        String readme = new String(BundleZip.read(build(apk())).get("README.txt"), "UTF-8");
        assertTrue(readme.contains("مشغل الفيديو"));
        assertTrue(readme.contains("1.34"));
        assertTrue(readme.contains("مفيش فيه كلمات سر"));
    }
}
