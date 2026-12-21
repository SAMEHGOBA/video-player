package com.sam.videoplayer;

import android.content.Context;
import android.content.SharedPreferences;

public class Prefs {
    public static SharedPreferences sp(Context c) { return c.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    // v1.11: type-safe reads. A wrong-typed stored value (from an old/cross-app
    // settings restore) returns the default instead of throwing ClassCastException.
    public static boolean bool(Context c, String k, boolean d) {
        try { return sp(c).getBoolean(k, d); } catch (Throwable t) { return d; }
    }
    public static int integer(Context c, String k, int d) {
        try { return sp(c).getInt(k, d); } catch (Throwable t) { return d; }
    }
    public static long lng(Context c, String k, long d) {
        try { return sp(c).getLong(k, d); } catch (Throwable t) { return d; }
    }
    public static float flt(Context c, String k, float d) {
        try { return sp(c).getFloat(k, d); } catch (Throwable t) { return d; }
    }
    public static String str(Context c, String k, String d) {
        try { return sp(c).getString(k, d); } catch (Throwable t) { return d; }
    }

    public static boolean deleteButton(Context c) { return bool(c, "delete_btn", true); }
    public static boolean deleteConfirm(Context c) { return bool(c, "delete_confirm", false); }
    public static boolean rememberBrightness(Context c) { return bool(c, "remember_brightness", true); }
    public static float savedBrightness(Context c) { return flt(c, "brightness", -1f); }
    public static void saveBrightness(Context c, float b) { sp(c).edit().putFloat("brightness", b).apply(); }
    /** 0 = bottom bar (small), 1 = center of the screen */
    public static int playPos(Context c) { return integer(c, "play_pos", 0); }
    /** 0 small, 1 medium, 2 large */
    public static int playSize(Context c) { return integer(c, "play_size", 1); }
    public static boolean showNav(Context c) { return bool(c, "show_nav", true); }
    public static boolean resume(Context c) { return bool(c, "resume", true); }
    public static boolean maxFormats(Context c) { return bool(c, "max_formats", true); }
}
