package com.sam.videoplayer;

import android.app.Application;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.Map;
import java.util.Set;

public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        sanitizePrefs();
        installCrashLogger();
        Diag.crumb(this, "app.onCreate");
    }

    /**
     * v1.10: self-heal wrong-typed preference values.
     * The settings export/import feature (v1.6-v1.9) saved the "favs" string-set
     * as plain text; importing such a backup wrote a String under "favs", and
     * every getStringSet("favs") after that threw ClassCastException, killing the
     * app right at launch. Removing the bad value lets the app open again
     * without the user losing the rest of the settings.
     */
    private void sanitizePrefs() {
        try {
            SharedPreferences sp = getSharedPreferences("settings", MODE_PRIVATE);
            Map<String, ?> all = sp.getAll();
            SharedPreferences.Editor ed = null;
            StringBuilder dump = new StringBuilder();
            for (Map.Entry<String, ?> e : all.entrySet()) {
                String k = e.getKey();
                Object v = e.getValue();
                if (k == null || v == null) continue;
                if (k.equals("favs")) continue; // handled below
                if (k.equals("settings_legacy_dump") || k.equals("favs_legacy_raw")) continue;
                String exp = expectedType(k);
                if (exp == null) continue; // unknown key: never read by this app, leave it alone
                if (!exp.equals(typeOf(v))) {
                    if (ed == null) ed = sp.edit();
                    ed.remove(k); // reset just this key to its default
                    if (dump.length() < 1500) {
                        if (dump.length() > 0) dump.append("; ");
                        dump.append(k).append('=').append(typeOf(v)); // type names only, never values
                    }
                }
            }
            Object favs = all.get("favs");
            if (favs != null && !(favs instanceof Set)) {
                if (ed == null) ed = sp.edit();
                // v1.10: keep the original malformed value privately for recovery,
                // then rebuild the favorites set from it best-effort.
                String raw = String.valueOf(favs);
                ed.putString("favs_legacy_raw", raw);
                java.util.HashSet<String> recovered = recoverFavs(raw);
                if (!recovered.isEmpty()) ed.putStringSet("favs", recovered);
                else ed.remove("favs");
            }
            if (dump.length() > 0) {
                if (ed == null) ed = sp.edit();
                ed.putString("settings_legacy_dump", dump.toString());
            }
            if (ed != null) ed.apply();
        } catch (Throwable ignored) {
        }
    }

    private static String typeOf(Object v) {
        if (v instanceof Boolean) return "b";
        if (v instanceof Integer) return "i";
        if (v instanceof Long) return "l";
        if (v instanceof Float) return "f";
        if (v instanceof Set) return "ss";
        return "s";
    }

    /** Expected stored type for every preference key this app reads; null = unknown key. */
    private static String expectedType(String k) {
        // v1.13 additions (must precede the opt_ prefix rule, which covers boolean chip toggles)
        if (k.equals("opt_order")) return "s";
        if (k.equals("top_order")) return "s";
        if (k.equals("diag_banner_at")) return "l";
        if (k.equals("home_mode")) return "i";
        if (k.equals("home_sort")) return "i";
        if (k.equals("date_filter")) return "i";
        if (k.equals("resize_mode")) return "i"; // v1.23
        if (k.equals("seek_step")) return "i"; // v1.23
        if (k.equals("vlc_scale_custom")) return "i"; // v1.25
        if (k.equals("groq_key")) return "s"; // v1.30 translation key (value never logged)
        if (k.equals("vlc_sw_decode")) return "b"; // v1.31 software decoding preference
        if (k.equals("scale_fit_reset_v131")) return "b"; // v1.31 one-time picture-size reset
        if (k.equals("pip_auto")) return "b"; // v1.36 floating window on leaving the app
        if (k.startsWith("vlcfile_")) return "b"; // v1.26 per-file engine choice
        if (k.equals("picker_show_hidden")) return "b";
        if (k.equals("excluded_dirs")) return "ss";
        if (k.startsWith("adl_")) return "i";
        if (k.equals("shot_hint_seen")) return "b";
        if (k.equals("opt_spacing")) return "i";
        if (k.equals("nav_order")) return "i";
        if (k.startsWith("opt_")) return "b";
        if (k.startsWith("pos_")) return "l";
        if (k.startsWith("bm_")) return "s";
        switch (k) {
            case "resume": case "max_formats": case "use_vlc": case "vlc_all": case "ffmpeg_video":
            case "folder_view": case "show_nav": case "delete_btn": case "delete_confirm":
            case "remember_brightness": case "bg_play": case "shot_btn":
                return "b";
            case "play_pos": case "play_size": case "rot_mode":
                return "i";
            case "brightness":
                return "f";
            case "os_token_at":
                return "l";
            case "os_key": case "os_user": case "os_pass": case "os_token":
                return "s";
            case "favs":
                return "ss";
            default:
                return null;
        }
    }

    /** Best-effort rebuild of favorites from the text a pre-1.10 backup wrote (Java Set.toString form). */
    private static java.util.HashSet<String> recoverFavs(String raw) {
        java.util.HashSet<String> out = new java.util.HashSet<>();
        try {
            String s = raw.trim();
            if (s.startsWith("[") && s.endsWith("]")) s = s.substring(1, s.length() - 1);
            if (s.trim().isEmpty()) return out;
            for (String part : s.split(", ")) {
                String p = part.trim();
                if (p.startsWith("f_")) out.add(p);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /**
     * v1.10: on any uncaught crash, write a plain-text report to
     * files/crash.log so the user can send it back from the main screen.
     * The previous handler still runs, so system behavior is unchanged.
     */
    private void installCrashLogger() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                String vname = "?";
                long vcode = 0;
                try {
                    PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                    vname = pi.versionName;
                    vcode = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
                } catch (Throwable ignored) {
                }
                File f = new File(getFilesDir(), "crash.log");
                PrintWriter pw = new PrintWriter(new FileWriter(f, false));
                pw.println("Video Player " + vname + " (" + vcode + ")");
                pw.println("Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ") "
                        + Build.MANUFACTURER + " " + Build.MODEL);
                pw.println(new java.util.Date().toString());
                pw.println("thread: " + t.getName());
                e.printStackTrace(pw);
                Throwable c = e.getCause();
                while (c != null) {
                    c.printStackTrace(pw);
                    c = c.getCause();
                }
                pw.close();
            } catch (Throwable ignored) {
            }
            if (prev != null) prev.uncaughtException(t, e);
            else {
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        });
    }
}
