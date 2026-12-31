package com.sam.videoplayer;

import java.io.File;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import exportkit.BundleZip;
import exportkit.Counts;
import exportkit.ExportPolicy;
import exportkit.SettingsBundle;

/**
 * v1.34: the full copy — one ZIP holding the app itself, the settings that are allowed to travel,
 * and the playback positions Sam created.
 *
 * The rules are the export kit's, not this app's own invention: an explicit allow-list decides what
 * travels (a key nobody named never leaves, including keys added by a future version), a blocked
 * list is refused in both directions, and no value that is a path or looks like a credential is
 * carried whatever its key is called.
 *
 * Deliberately left out, and why:
 *   groq_key / os_*          credentials. Blocked.
 *   favs / excluded_dirs     sets of local paths. Useless on another phone, and they name his folders.
 *   adl_* / vlcfile_* / bm_  per-file choices keyed by a file path. Same reason.
 *   diagnostics logs         they hold the shape of his files, not his settings.
 */
public class FullExport {

    public static final String APP_ID = "com.sam.videoplayer";
    public static final int REQUEST_CREATE = 93;

    /** The only settings that may travel. A new setting must be typed here on purpose. */
    static final Set<String> ALLOWED = new LinkedHashSet<>(Arrays.asList(
            "resume", "max_formats", "use_vlc", "vlc_all", "ffmpeg_video",
            "folder_view", "show_nav", "delete_btn", "delete_confirm",
            "remember_brightness", "bg_play", "play_pos", "play_size", "brightness",
            "shot_btn", "rot_mode", "opt_spacing", "nav_order", "top_order",
            "home_mode", "home_sort", "picker_show_hidden", "date_filter",
            "resize_mode", "seek_step", "vlc_scale_custom", "vlc_sw_decode", "scale_fit_reset_v131",
            "shot_hint_seen", "pip_auto"));

    /** Never written and never applied, even if an older file still carries them. */
    static final Set<String> BLOCKED = new LinkedHashSet<>(Arrays.asList(
            "groq_key", "os_key", "os_pass", "os_token", "os_user", "os_token_at",
            "settings_legacy_dump", "favs_legacy_raw", "favs", "excluded_dirs", "diag_banner_at"));

    static ExportPolicy policy() {
        return new ExportPolicy(ALLOWED, BLOCKED, "opt_");
    }

    /** What the export did, for the screen and for one diagnostics line. */
    public static class Result {
        public Counts counts = new Counts();
        public int positions;
        public long bytes;
        public String apkSha;
        public boolean apkIncluded;
    }

    /**
     * Builds the ZIP. No Android calls in here on purpose, so the rules are testable off-device.
     *
     * @param out         where to write (the caller copies it to the place the user picked)
     * @param prefs       the app's own preferences
     * @param apk         the app's own APK bytes, or null to leave it out
     * @param versionName shown in the README inside the ZIP
     */
    public static Result build(File out, Map<String, ?> prefs, byte[] apk, String versionName) throws Exception {
        Map<String, Object> settingsIn = new LinkedHashMap<>();
        Map<String, Object> positions = new LinkedHashMap<>();
        for (Map.Entry<String, ?> e : prefs.entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            if (k == null) continue;
            if (k.startsWith("pos_")) {
                if (v instanceof Number) positions.put(k.substring(4), ((Number) v).longValue());
                continue;
            }
            if (k.startsWith("adl_") || k.startsWith("vlcfile_") || k.startsWith("bm_")) continue;
            settingsIn.put(k, v);
        }

        // A backup without the app itself is worse than no backup: refuse instead of writing a
        // half copy that looks complete. Checked here, not in the screen, so it is covered by tests.
        if (apk == null || apk.length < 4 || apk[0] != 'P' || apk[1] != 'K' || apk[2] != 3 || apk[3] != 4)
            throw new IllegalStateException("the app's own apk is missing or is not an apk");

        Result r = new Result();
        String settings = SettingsBundle.write(APP_ID, settingsIn, policy(), r.counts);

        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("data/positions.json", positionsJson(positions).getBytes("UTF-8"));
        entries.put("app/video-player.apk", apk);
        r.apkIncluded = true;
        r.apkSha = sha256(apk);
        String readme = BundleZip.readme("مشغل الفيديو", versionName, r.apkSha);
        BundleZip.write(out, readme, settings, entries);
        r.positions = positions.size();
        r.bytes = out.length();
        return r;
    }

    /** {"<media id>": <position in ms>, ...} — numbers only, no names and no paths. */
    static String positionsJson(Map<String, Object> positions) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : positions.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(e.getKey().replace("\"", "")).append("\":").append(e.getValue());
        }
        return sb.append('}').toString();
    }

    static String sha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }
}
