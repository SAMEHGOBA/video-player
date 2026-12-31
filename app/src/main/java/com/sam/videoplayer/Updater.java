package com.sam.videoplayer;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v1.36: the in-app update card.
 *
 * The only thing that decides "there is a newer version" is the `versionCode:` line in the release
 * body. Everything else is decoration: the name, the notes and the APK link are shown, never trusted
 * for the decision. A release whose body has no parseable versionCode is ignored completely — a
 * wrong update prompt is worse than a missing one.
 *
 * The APK is downloaded into the app's own cache, then handed to the system installer through the
 * existing FileProvider. Nothing is installed silently; the system's own screen asks him.
 */
public class Updater {

    static final String API = "https://api.github.com/repos/SAMEHGOBA/video-player/releases/latest";
    private static final Pattern VC = Pattern.compile("(?im)^\\s*versionCode\\s*[:=]\\s*(\\d{1,9})\\s*$");

    public static class Release {
        public int versionCode;
        public String name;
        public String notes;
        public String apkUrl;
        public long size;
    }

    public interface Cb {
        void onResult(Release newer);   // null when there is nothing to offer
    }

    /** Installed versionCode, or 0 when it cannot be read. */
    public static int installedCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : pi.versionCode;
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * The whole decision, with no network and no Android: given the release JSON and the installed
     * code, return the release only when it is strictly newer and carries a parseable versionCode.
     */
    public static Release decide(String json, int installed) {
        if (json == null) return null;
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            if (o.optBoolean("draft", false) || o.optBoolean("prerelease", false)) return null;
            String body = o.optString("body", "");
            Matcher m = VC.matcher(body);
            if (!m.find()) return null;                       // no line: say nothing
            int code = Integer.parseInt(m.group(1));
            if (code <= installed) return null;               // never offer a downgrade or the same build
            Release r = new Release();
            r.versionCode = code;
            r.name = o.optString("tag_name", o.optString("name", ""));
            r.notes = body;
            org.json.JSONArray assets = o.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    org.json.JSONObject a = assets.optJSONObject(i);
                    if (a == null) continue;
                    String url = a.optString("browser_download_url", "");
                    if (url.endsWith(".apk")) {
                        r.apkUrl = url;
                        r.size = a.optLong("size", 0);
                        break;
                    }
                }
            }
            if (r.apkUrl == null || r.apkUrl.isEmpty()) return null; // nothing to download
            return r;
        } catch (Throwable t) {
            return null;                                      // any parse failure: do nothing
        }
    }

    /** Network check off the main thread; always answers, and answers null rather than guessing. */
    public static void check(final Context c, final Cb cb) {
        final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            Release found = null;
            try {
                found = decide(fetch(API), installedCode(c));
            } catch (Throwable ignored) {
            }
            final Release r = found;
            Diag.crumb(c, "update.check " + (r == null ? "none" : "found=" + r.versionCode));
            ui.post(() -> cb.onResult(r));
        }).start();
    }

    static String fetch(String url) {
        HttpURLConnection cn = null;
        try {
            cn = (HttpURLConnection) new URL(url).openConnection();
            cn.setConnectTimeout(10000);
            cn.setReadTimeout(15000);
            cn.setRequestProperty("Accept", "application/vnd.github+json");
            cn.setRequestProperty("User-Agent", "video-player-updater");
            int code = cn.getResponseCode();
            if (code != 200) return null;
            try (InputStream in = cn.getInputStream()) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                    if (bo.size() > 512 * 1024) return null;
                }
                return bo.toString("UTF-8");
            }
        } catch (Throwable t) {
            return null;
        } finally {
            if (cn != null) try { cn.disconnect(); } catch (Throwable ignored) { }
        }
    }

    /** Downloads the APK into cache and then hands it to the system installer. */
    public static void downloadAndInstall(final Activity a, final Release r, final Cb progress) {
        new Thread(() -> {
            File out = new File(a.getCacheDir(), "update-" + r.versionCode + ".apk");
            boolean ok = false;
            try (InputStream in = open(r.apkUrl);
                 FileOutputStream fo = new FileOutputStream(out)) {
                if (in == null) throw new java.io.IOException("no stream");
                byte[] buf = new byte[65536];
                int n;
                long total = 0;
                while ((n = in.read(buf)) > 0) {
                    fo.write(buf, 0, n);
                    total += n;
                }
                fo.flush();
                ok = total > 1024 * 1024 && (r.size <= 0 || total == r.size);
            } catch (Throwable t) {
                ok = false;
            }
            final boolean done = ok;
            Diag.crumb(a, "update.download " + (done ? "ok" : "fail"));
            new Handler(Looper.getMainLooper()).post(() -> {
                if (!done) {
                    Toast2(a, "التحميل ما كملش. جرّب تاني بعد شوية.");
                    progress.onResult(null);
                    return;
                }
                install(a, out);
                progress.onResult(r);
            });
        }).start();
    }

    private static InputStream open(String url) {
        try {
            HttpURLConnection cn = (HttpURLConnection) new URL(url).openConnection();
            cn.setConnectTimeout(15000);
            cn.setReadTimeout(30000);
            cn.setRequestProperty("User-Agent", "video-player-updater");
            return cn.getInputStream();
        } catch (Throwable t) {
            return null;
        }
    }

    static void install(Context c, File apk) {
        try {
            Uri u = androidx.core.content.FileProvider.getUriForFile(c, "com.sam.videoplayer.fileprovider", apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Throwable t) {
            Toast2(c, "نزّلت التحديث بس مقدرتش أفتح المثبّت. افتحه من مدير الملفات: " + apk.getName());
        }
    }

    private static void Toast2(Context c, String msg) {
        try {
            android.widget.Toast.makeText(c, msg, android.widget.Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
        }
    }
}
