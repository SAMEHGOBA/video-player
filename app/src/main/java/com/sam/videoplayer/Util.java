package com.sam.videoplayer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.database.Cursor;

import java.io.File;
import java.util.Locale;

public class Util {
    // v1.29: Material 3 Expressive colour roles (see Ui for the full token set)
    public static final int ACCENT = Color.parseColor("#4F378B"); // primary container
    public static final int TEAL = Color.parseColor("#7FF8E3");   // tertiary
    public static final int BG = Color.parseColor("#0F1115");     // surface
    public static final int CARD = Color.parseColor("#24242E");   // surface container high

    public static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    public static GradientDrawable circle(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    /** v1.18: a folder is excluded when it matches an excluded path exactly or lives under one. */
    public static boolean isExcluded(java.util.Set<String> excluded, String dir) {
        if (excluded == null || dir == null || dir.isEmpty()) return false;
        for (String d : excluded) {
            if (d == null || d.isEmpty()) continue;
            if (dir.equals(d) || dir.startsWith(d + "/")) return true;
        }
        return false;
    }

    public static String formatSize(long b) {
        if (b <= 0) return "غير معروف";
        double kb = b / 1024.0, mb = kb / 1024.0, gb = mb / 1024.0;
        if (gb >= 1) return String.format(Locale.US, "%.2f GB", gb);
        if (mb >= 1) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.0f KB", kb);
    }

    public static String formatTime(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, sec);
        return String.format(Locale.US, "%02d:%02d", m, sec);
    }

    public static String qualityLabel(int w, int h) {
        int side = Math.max(w, h) >= Math.min(w, h) ? Math.min(w, h) : h;
        int longSide = Math.max(w, h);
        if (longSide >= 3800 || side >= 2100) return "4K";
        if (longSide >= 2500 || side >= 1400) return "2K";
        if (longSide >= 1900 || side >= 1000) return "Full HD 1080p";
        if (longSide >= 1200 || side >= 700) return "HD 720p";
        if (longSide >= 800 || side >= 450) return "SD 480p";
        return "جودة منخفضة";
    }

    public static String aspectLabel(int w, int h) {
        if (w <= 0 || h <= 0) return "";
        double r = (double) Math.max(w, h) / Math.min(w, h);
        String[] names = {"1:1", "5:4", "4:3", "3:2", "16:10", "16:9", "19.5:9", "20:9", "21:9"};
        double[] vals = {1.0, 1.25, 1.3333, 1.5, 1.6, 1.7778, 2.1667, 2.2222, 2.3333};
        int best = 0;
        for (int i = 1; i < vals.length; i++)
            if (Math.abs(vals[i] - r) < Math.abs(vals[best] - r)) best = i;
        return names[best];
    }

    /** Looks up display name, size and file path for any URI (best effort). */
    public static Vid describe(Context c, Uri uri) {
        Vid v = new Vid();
        v.uri = uri;
        if ("file".equals(uri.getScheme())) {
            File f = new File(uri.getPath());
            v.name = f.getName();
            v.path = f.getAbsolutePath();
            v.size = f.length();
            return v;
        }
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(uri, null, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) v.name = cur.getString(i);
                i = cur.getColumnIndex(OpenableColumns.SIZE);
                if (i >= 0 && !cur.isNull(i)) v.size = cur.getLong(i);
                i = cur.getColumnIndex(MediaStore.MediaColumns.DATA);
                if (i >= 0) v.path = cur.getString(i);
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        if (v.name == null) v.name = uri.getLastPathSegment();
        if (v.path != null && !new File(v.path).exists()) v.path = null;
        return v;
    }
}
