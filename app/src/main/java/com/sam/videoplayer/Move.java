package com.sam.videoplayer;

import android.content.Context;
import android.media.MediaScannerConnection;
import android.provider.MediaStore;

import java.io.File;

/**
 * v1.15: shared "move video to another folder" logic used by the home list (selection mode)
 * and the player menu. Moves are real filesystem renames (same volume = instant), never
 * overwrite an existing file, and both endpoints are re-scanned so the gallery stays correct.
 * Without all-files access, Android may refuse the rename - callers report that honestly.
 */
public class Move {

    public interface Done {
        void done(int ok, int fail);
    }

    /** Existing folders that contain videos, newest content first, capped at 200. */
    public static java.util.ArrayList<File> videoFolders(Context c) {
        java.util.LinkedHashSet<String> dirs = new java.util.LinkedHashSet<>();
        try (android.database.Cursor cur = c.getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Video.Media.DATA}, null, null, MediaStore.Video.Media.DATE_ADDED + " DESC")) {
            while (cur != null && cur.moveToNext() && dirs.size() < 200) {
                String p = cur.getString(0);
                if (p == null) continue;
                File parent = new File(p).getParentFile();
                if (parent != null) dirs.add(parent.getAbsolutePath());
            }
        } catch (Throwable ignored) {
        }
        java.util.ArrayList<File> out = new java.util.ArrayList<>();
        for (String d : dirs) out.add(new File(d));
        return out;
    }

    /** v1.16: copy files into destDir (originals stay). Never overwrites; counts ok/fail. */
    public static void copy(Context c, java.util.List<File> sources, File destDir, Done cb) {
        int ok = 0, fail = 0;
        byte[] buf = new byte[64 * 1024];
        for (File src : sources) {
            File dest = new File(destDir, src.getName());
            try {
                if (src.getAbsolutePath().equals(dest.getAbsolutePath()) || dest.exists() || !src.exists()) {
                    fail++;
                    continue;
                }
                boolean complete = false;
                try (java.io.FileInputStream in = new java.io.FileInputStream(src);
                     java.io.FileOutputStream out = new java.io.FileOutputStream(dest)) {
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    out.flush();
                    complete = true;
                }
                if (complete && dest.length() == src.length()) {
                    MediaScannerConnection.scanFile(c, new String[]{dest.getAbsolutePath()}, null, null);
                    ok++;
                } else {
                    fail++;
                    try { dest.delete(); } catch (Throwable ignored) {}
                }
            } catch (Throwable t) {
                fail++;
                try { dest.delete(); } catch (Throwable ignored) {}
            }
        }
        cb.done(ok, fail);
    }

    /** Move files into destDir. Skips (never overwrites) name clashes; counts ok/fail. */
    public static void perform(Context c, java.util.List<File> sources, File destDir, Done cb) {
        int ok = 0, fail = 0;
        for (File src : sources) {
            try {
                File dest = new File(destDir, src.getName());
                if (src.getAbsolutePath().equals(dest.getAbsolutePath())) { ok++; continue; } // already there
                if (dest.exists() || !src.exists()) { fail++; continue; }
                if (src.renameTo(dest)) {
                    MediaScannerConnection.scanFile(c, new String[]{src.getAbsolutePath(), dest.getAbsolutePath()}, null, null);
                    ok++;
                } else {
                    fail++;
                }
            } catch (Throwable t) {
                fail++;
            }
        }
        cb.done(ok, fail);
    }
}
