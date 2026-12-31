package com.sam.videoplayer;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.Map;

/** v1.11: builds a plain-text diagnostics report the user can share. No preference VALUES are ever included,
 *  key names that can embed media paths or secrets are redacted, and file paths/URIs in crash traces are masked. */
public class Diag {

    /** Masks file paths and content/file URIs anywhere in a text line. */
    public static String redact(String s) {
        if (s == null) return null;
        return s.replaceAll("(/storage|/sdcard|/mnt/|/data/|content://|file://)[^\\s)\\]\\\"',>]*", "<path>");
    }

    /** A redacted, value-free description of one preference entry. */
    private static String describeKey(String k, Object v) {
        String t = v instanceof Boolean ? "boolean" : v instanceof Integer ? "int"
                : v instanceof Long ? "long" : v instanceof Float ? "float"
                : v instanceof java.util.Set ? "stringset" : "string";
        if (k == null) return "? : " + t;
        if (k.startsWith("pos_") || k.startsWith("bm_")) return k.substring(0, 3) + "<redacted> : " + t;
        if (k.startsWith("os_")) return "os_<redacted> : " + t;
        if (k.equals("favs")) return "favs : " + t + (v instanceof java.util.Set ? " (" + ((java.util.Set<?>) v).size() + " items)" : "");
        if (k.equals("excluded_dirs")) return "excluded_dirs : " + t + (v instanceof java.util.Set ? " (" + ((java.util.Set<?>) v).size() + " items)" : "");
        if (k.equals("favs_legacy_raw") || k.equals("settings_legacy_dump")) return k + " : " + t + " (value withheld)";
        if (isKnownKey(k)) return k + " : " + t;
        boolean pathy = k.contains("/") || k.contains("://");
        return "unknown_key(len=" + k.length() + (pathy ? ", path-like" : "") + ") : " + t;
    }

    private static boolean isKnownKey(String k) {
        switch (k) {
            case "resume": case "max_formats": case "use_vlc": case "vlc_all": case "ffmpeg_video":
            case "folder_view": case "show_nav": case "delete_btn": case "delete_confirm":
            case "remember_brightness": case "bg_play": case "play_pos": case "play_size":
            case "brightness": case "os_token_at": case "shot_btn": case "rot_mode":
            case "opt_spacing": case "nav_order": case "top_order": case "diag_banner_at":
            case "home_mode": case "shot_hint_seen": case "home_sort": case "picker_show_hidden":
            case "date_filter": case "resize_mode": case "seek_step": case "vlc_scale_custom": // v1.23
            case "groq_key": // v1.30
            case "vlc_sw_decode": case "scale_fit_reset_v131": // v1.31
                return true;
            default:
                return k.startsWith("opt_") || k.startsWith("adl_") || k.startsWith("vlcfile_"); // toggles and per-file choices carry no user data
        }
    }

    /** v1.11: tiny progress breadcrumbs (tags only, no data) so a silent failure still leaves a trail. */
    public static synchronized void crumb(Context c, String tag) {
        try {
            File f = new File(c.getFilesDir(), "crumbs.log");
            if (f.exists() && f.length() > 16000) {
                java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "rw");
                raf.setLength(0);
                raf.close();
            }
            java.io.PrintWriter pw = new java.io.PrintWriter(new java.io.FileWriter(f, true));
            pw.println(new java.util.Date().toString() + " " + tag);
            pw.close();
        } catch (Throwable ignored) {
        }
    }

    /** v1.13: write a crash snapshot (version + date + stack) to files/crash.log; safe to call from anywhere. */
    /**
     * v1.31: one line per failed file - extension, engine and error code only.
     * No paths, no names, nothing that identifies the file itself.
     */
    public static synchronized void fail(Context c, String line) {
        try {
            File f = new File(c.getFilesDir(), "failures.log");
            if (f.exists() && f.length() > 8000) {
                java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "rw");
                raf.setLength(0);
                raf.close();
            }
            java.io.PrintWriter pw = new java.io.PrintWriter(new java.io.FileWriter(f, true));
            pw.println(new java.util.Date().toString() + " " + line);
            pw.close();
        } catch (Throwable ignored) {
        }
    }

    /** v1.31: one line per playback session - engine, duration, position, stop reason. No names, no paths. */
    public static synchronized void session(Context c, String line) {
        try {
            File f = new File(c.getFilesDir(), "sessions.log");
            if (f.exists() && f.length() > 8000) {
                java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "rw");
                raf.setLength(0);
                raf.close();
            }
            java.io.PrintWriter pw = new java.io.PrintWriter(new java.io.FileWriter(f, true));
            pw.println(new java.util.Date().toString() + " " + line);
            pw.close();
        } catch (Throwable ignored) {
        }
    }

    public static synchronized void logCrash(Context c, Throwable t) {
        try {
            String vname = "?";
            long vcode = 0;
            try {
                PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
                vname = pi.versionName;
                vcode = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            } catch (Throwable ignored) {
            }
            File f = new File(c.getFilesDir(), "crash.log");
            PrintWriter pw = new PrintWriter(new FileWriter(f, false));
            pw.println("Video Player " + vname + " (" + vcode + ") on Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
            pw.println(new java.util.Date().toString());
            t.printStackTrace(pw);
            pw.close();
        } catch (Throwable ignored) {
        }
    }

    /** v1.33: the newest {@code max} lines of a log file, redacted. Empty when the file is missing or unreadable. */
    static java.util.List<String> tail(File f, int max) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (f == null || max <= 0 || !f.exists() || f.length() == 0) return out;
        java.util.ArrayDeque<String> ring = new java.util.ArrayDeque<>();
        try (java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(f))) {
            String line;
            while ((line = br.readLine()) != null) {
                ring.addLast(redact(line));
                if (ring.size() > max) ring.removeFirst();
            }
        } catch (Throwable t) {
            return out;
        }
        out.addAll(ring);
        return out;
    }

    /** v1.33: one titled section of a log in the report, or a plain "(none recorded)" line. */
    static void section(PrintWriter pw, File dir, String name, String title, int max) {
        java.util.List<String> lines = tail(new File(dir, name), max);
        pw.println(title);
        if (lines.isEmpty()) pw.println("(none recorded)");
        else for (String l : lines) pw.println(l);
    }

    /** v1.33: wipe every diagnostic log and the report file. Settings, favourites and videos are untouched. */
    public static synchronized void clearLogs(Context c) {
        String[] names = {"crumbs.log", "failures.log", "sessions.log", "crash.log", "diag.txt"};
        for (String n : names) {
            try {
                File f = new File(c.getFilesDir(), n);
                if (f.exists()) {
                    java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "rw");
                    raf.setLength(0);
                    raf.close();
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().remove("diag_banner_at").commit();
        } catch (Throwable ignored) {
        }
    }

    public static File write(Context c) {
        try {
            File f = new File(c.getFilesDir(), "diag.txt");
            PrintWriter pw = new PrintWriter(new FileWriter(f, false));
            String vname = "?";
            long vcode = 0;
            try {
                PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
                vname = pi.versionName;
                vcode = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            } catch (Throwable ignored) {
            }
            pw.println("Video Player " + vname + " (" + vcode + ")");
            pw.println("Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ") "
                    + Build.MANUFACTURER + " " + Build.MODEL);
            pw.println(new java.util.Date().toString());
            String perm = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_EXTERNAL_STORAGE;
            pw.println("media permission (" + perm + "): "
                    + (c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED ? "GRANTED" : "DENIED"));
            pw.println("media store video count: " + countVideos(c));
            pw.println("--- preference keys (types only, no values; path/secret-bearing names redacted) ---");
            try {
                SharedPreferences sp = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
                for (Map.Entry<String, ?> e : sp.getAll().entrySet()) {
                    pw.println(describeKey(e.getKey(), e.getValue()));
                }
            } catch (Throwable t) {
                pw.println("prefs unreadable: " + t);
            }
            File crash = new File(c.getFilesDir(), "crash.log");
            if (crash.exists() && crash.length() > 0) {
                pw.println("--- last crash report ---");
                try {
                    java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(crash));
                    String line;
                    int n = 0;
                    while ((line = br.readLine()) != null && n < 200) { pw.println(redact(line)); n++; }
                    br.close();
                } catch (Throwable ignored) {
                }
            } else {
                pw.println("--- no crash report recorded ---");
            }
            // v1.33: the failed-file and session lines are the most useful part of the report,
            // so they go into the file itself and not only the on-screen preview.
            section(pw, c.getFilesDir(), "failures.log", "--- failed files ---", 20);
            section(pw, c.getFilesDir(), "sessions.log", "--- sessions ---", 20);
            File crumbs = new File(c.getFilesDir(), "crumbs.log");
            if (crumbs.exists() && crumbs.length() > 0) {
                pw.println("--- breadcrumbs (screen progress markers) ---");
                try {
                    java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(crumbs));
                    String line;
                    int n = 0;
                    while ((line = br.readLine()) != null && n < 120) { pw.println(redact(line)); n++; }
                    br.close();
                } catch (Throwable ignored) {
                }
            }
            pw.close();
            return f;
        } catch (Throwable t) {
            return null;
        }
    }

    private static int countVideos(Context c) {
        int n = -1;
        try (Cursor cur = c.getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Video.Media._ID}, null, null, null)) {
            if (cur != null) { n = 0; while (cur.moveToNext() && n < 100000) n++; }
        } catch (Throwable t) {
            return -2; // query failed
        }
        return n;
    }

    public static void share(Context c) {
        File f = write(c);
        if (f == null) {
            Toast.makeText(c, "مقدرتش أجهّز التقرير", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Uri u = androidx.core.content.FileProvider.getUriForFile(c, "com.sam.videoplayer.fileprovider", f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_STREAM, u);
            i.putExtra(Intent.EXTRA_SUBJECT, "Video Player diagnostics");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            c.startActivity(Intent.createChooser(i, "إرسال تقرير الحالة"));
        } catch (Throwable t) {
            Toast.makeText(c, "مقدرتش أفتح المشاركة", Toast.LENGTH_LONG).show();
        }
    }
}
