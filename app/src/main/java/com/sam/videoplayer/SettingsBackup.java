package com.sam.videoplayer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * v1.32: what a settings backup may contain.
 *
 * The old exporter wrote every preference except the resume positions, which meant a service key
 * or a password that happened to live in the same store went into a plain-text file that Sam then
 * uploads to his Drive. This class replaces that with an explicit allow-list: only the keys named
 * here can leave the app, anything that looks like a credential is refused even if it is on the
 * list, and an imported file may only set those same keys.
 */
public class SettingsBackup {

    /** The only preferences a backup may carry. New settings must be added here deliberately. */
    static final Set<String> ALLOWED = new LinkedHashSet<>(Arrays.asList(
            "resume", "max_formats", "use_vlc", "vlc_all", "ffmpeg_video",
            "folder_view", "show_nav", "delete_btn", "delete_confirm",
            "remember_brightness", "bg_play", "play_pos", "play_size", "brightness",
            "shot_btn", "rot_mode", "opt_spacing", "opt_order", "nav_order", "top_order",
            "home_mode", "home_sort", "picker_show_hidden", "date_filter",
            "resize_mode", "seek_step", "vlc_scale_custom", "vlc_sw_decode", "scale_fit_reset_v131",
            "excluded_dirs", "shot_hint_seen", "diag_banner_at", "favs"));

    /** Prefixes that are settings by design (the chip on/off toggles). Nothing else is allowed. */
    private static final String[] ALLOWED_PREFIXES = {"opt_"};

    private static final String[] SECRET_WORDS = {
            "key", "token", "pass", "secret", "auth", "cookie", "session", "credential",
            "email", "user", "login", "dump", "legacy", "pin"};

    /** Keys that must never leave the device, whatever else is decided. */
    static boolean looksSecret(String k) {
        if (k == null) return true;
        String s = k.toLowerCase(Locale.US);
        if (s.startsWith("pos_")) return true; // playback positions are not settings
        for (String w : SECRET_WORDS) if (s.contains(w)) return true;
        return false;
    }

    static boolean allowed(String k) {
        if (k == null || k.isEmpty()) return false;
        if (looksSecret(k)) return false;
        for (String p : ALLOWED_PREFIXES) if (k.startsWith(p)) return true;
        return ALLOWED.contains(k);
    }

    /** A value that looks like a token is refused even under an allowed key (defence in depth). */
    static boolean looksLikeToken(Object v) {
        if (!(v instanceof String)) return false;
        String s = ((String) v).trim();
        if (s.length() < 32) return false;
        if (s.startsWith("gsk_") || s.startsWith("sk-") || s.startsWith("Bearer ")) return true;
        return s.matches("[A-Za-z0-9_\\-+/=]{32,}");
    }

    /** Builds the backup file body: allowed keys only, secrets never. */
    static JSONObject export(Context c) throws Exception {
        SharedPreferences sp = Prefs.sp(c);
        JSONObject out = new JSONObject();
        for (Map.Entry<String, ?> e : sp.getAll().entrySet()) {
            String k = e.getKey();
            if (!allowed(k)) continue;
            Object v = e.getValue();
            if (looksLikeToken(v)) continue;
            JSONObject item = new JSONObject();
            if (v instanceof Set) {
                JSONArray arr = new JSONArray();
                for (Object o : (Set<?>) v) arr.put(String.valueOf(o));
                item.put("t", "ss");
                item.put("v", arr);
            } else {
                item.put("t", v instanceof Boolean ? "b" : v instanceof Integer ? "i" : v instanceof Long ? "l" : v instanceof Float ? "f" : "s");
                item.put("v", v instanceof Float ? (double) (Float) v : v);
            }
            out.put(k, item);
        }
        out.put("_app", new JSONObject().put("t", "s").put("v", "videoplayer-settings"));
        return out;
    }

    /** Result of reading a backup file back in. */
    static class Imported {
        int applied;
        int refused;
    }

    /**
     * Applies a backup file. Only allow-listed keys are written; a credential in the file is
     * refused even when someone put it there by hand.
     */
    static Imported importFrom(Context c, JSONObject o) {
        Imported r = new Imported();
        SharedPreferences.Editor ed = Prefs.sp(c).edit();
        Iterator<String> it = o.keys();
        Set<String> keys = new HashSet<>();
        while (it.hasNext()) keys.add(it.next());
        for (String k : keys) {
            if (!allowed(k)) {
                if (!"_app".equals(k)) r.refused++;
                continue;
            }
            try {
                JSONObject item = o.getJSONObject(k);
                String t = item.optString("t", "s");
                if ("b".equals(t)) ed.putBoolean(k, item.optBoolean("v"));
                else if ("i".equals(t)) ed.putInt(k, item.optInt("v"));
                else if ("l".equals(t)) ed.putLong(k, item.optLong("v"));
                else if ("f".equals(t)) ed.putFloat(k, (float) item.optDouble("v"));
                else if ("ss".equals(t)) {
                    JSONArray arr = item.optJSONArray("v");
                    Set<String> set = new HashSet<>();
                    if (arr != null) for (int i = 0; i < arr.length(); i++) set.add(arr.optString(i));
                    ed.putStringSet(k, set);
                } else {
                    String s = item.optString("v", "");
                    if (looksLikeToken(s)) { r.refused++; continue; }
                    ed.putString(k, s);
                }
                r.applied++;
            } catch (Exception ignored) {
                r.refused++;
            }
        }
        ed.apply();
        return r;
    }
}
