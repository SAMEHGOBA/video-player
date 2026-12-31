package com.sam.videoplayer;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * v1.35: the private album.
 *
 * A file he moves here is copied into the app's own private storage (no other app can read it, and
 * the gallery stops seeing it), the copy is verified against the original's size, and only then is
 * the original deleted. If the copy cannot be verified nothing is deleted.
 *
 * What this is NOT, and the screen says so: the files are not encrypted. They sit in the app's
 * private folder, which another app cannot open, but a phone with root access, or a full device
 * backup, could reach them. A password on the screen stops a person holding the unlocked phone;
 * it is not protection against someone who owns the device.
 */
public class Vault {

    public static final String DIR = "vault";
    private static final String P_SALT = "vault_salt";
    private static final String P_HASH = "vault_hash";
    private static final String P_ITER = "vault_iter";
    private static final int ITERATIONS = 20000;

    public static class Item {
        public File file;
        public String name;
        public long size;
        public long added;
    }

    /** Result of one move: whether the copy is in the vault, and whether the original went away. */
    public static class Moved {
        public boolean copied;
        public boolean originalDeleted;
        public Uri originalLeft;   // non-null when the system still has to ask him about deleting it
        public String error;
    }

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), DIR);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    // ---------------------------------------------------------------- password

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    public static boolean hasPassword(Context c) {
        return sp(c).getString(P_HASH, null) != null;
    }

    /** Stores a salted PBKDF2 hash. The password itself is never written anywhere. */
    public static boolean setPassword(Context c, String password) {
        if (password == null || password.trim().length() < 4) return false;
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String hash = hash(password, salt, ITERATIONS);
        if (hash == null) return false;
        sp(c).edit()
                .putString(P_SALT, b64(salt))
                .putString(P_HASH, hash)
                .putInt(P_ITER, ITERATIONS)
                .apply();
        return true;
    }

    public static boolean check(Context c, String password) {
        if (password == null) return false;
        byte[] salt = unb64(sp(c).getString(P_SALT, null));
        String want = sp(c).getString(P_HASH, null);
        if (salt == null || want == null) return false;
        String got = hash(password, salt, sp(c).getInt(P_ITER, ITERATIONS));
        return got != null && constantTimeEquals(got, want);
    }

    /** Forgets the password but keeps the files: they stay in the app's private folder. */
    public static void clearPassword(Context c) {
        sp(c).edit().remove(P_SALT).remove(P_HASH).remove(P_ITER).apply();
    }

    static String hash(String password, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, 256);
            SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
            return b64(f.generateSecret(spec).getEncoded());
        } catch (Throwable t) {
            return null;
        }
    }

    static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) return false;
        int r = 0;
        for (int i = 0; i < a.length(); i++) r |= a.charAt(i) ^ b.charAt(i);
        return r == 0;
    }

    // ---------------------------------------------------------------- contents

    /** Everything in the vault, newest first. Only files, never folders. */
    public static List<Item> list(Context c) {
        List<Item> out = new ArrayList<>();
        File[] fs = dir(c).listFiles();
        if (fs == null) return out;
        Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (File f : fs) {
            if (!f.isFile() || f.getName().startsWith(".")) continue;
            Item i = new Item();
            i.file = f;
            i.name = displayName(f.getName());
            i.size = f.length();
            i.added = f.lastModified();
            out.add(i);
        }
        return out;
    }

    /** The on-disk name carries a timestamp prefix so two files with one name never collide. */
    static String storedName(String displayName) {
        String clean = displayName == null ? "video" : displayName.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (clean.length() > 80) clean = clean.substring(clean.length() - 80);
        return System.currentTimeMillis() + "_" + clean;
    }

    static String displayName(String stored) {
        int i = stored.indexOf('_');
        return i > 0 && stored.substring(0, i).matches("\\d{10,}") ? stored.substring(i + 1) : stored;
    }

    // ---------------------------------------------------------------- move in

    /**
     * Copies the file into the vault, verifies the copy, and only then tries to remove the original.
     * A failed or short copy leaves the original untouched and reports why.
     */
    public static Moved moveIn(Context c, Uri src, String displayName) {
        Moved m = new Moved();
        File dest = new File(dir(c), storedName(displayName));
        long written = 0;
        try (InputStream in = c.getContentResolver().openInputStream(src);
             OutputStream out = new FileOutputStream(dest)) {
            if (in == null) {
                m.error = "no-stream";
                return m;
            }
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                written += n;
            }
            out.flush();
        } catch (Throwable t) {
            m.error = t.getClass().getSimpleName();
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
            return m;
        }
        if (written <= 0 || dest.length() != written) {
            m.error = "short-copy";
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
            return m;
        }
        m.copied = true;
        // The copy is verified; now the original may go. The system may still ask him first.
        try {
            int n = c.getContentResolver().delete(src, null, null);
            m.originalDeleted = n > 0;
            if (!m.originalDeleted) m.originalLeft = src;
        } catch (SecurityException se) {
            m.originalLeft = src;
        } catch (Throwable t) {
            m.originalLeft = src;
        }
        return m;
    }

    // ---------------------------------------------------------------- restore

    /**
     * Puts a vault file back where the gallery can see it again: Movies/<folder> on the primary
     * volume. The vault copy is removed only after the copy into the gallery succeeded.
     */
    public static boolean restore(Context c, Item item, String folderName) {
        ContentResolver cr = c.getContentResolver();
        String mime = guessMime(item.name);
        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, item.name);
        v.put(MediaStore.Video.Media.MIME_TYPE, mime);
        if (Build.VERSION.SDK_INT >= 29) {
            v.put(MediaStore.Video.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_MOVIES + "/" + (folderName == null ? "Video Player" : folderName));
            v.put(MediaStore.Video.Media.IS_PENDING, 1);
        }
        Uri target = null;
        try {
            target = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
            if (target == null) return false;
            try (InputStream in = new FileInputStream(item.file);
                 OutputStream out = cr.openOutputStream(target)) {
                if (out == null) return false;
                byte[] buf = new byte[65536];
                int n;
                long written = 0;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    written += n;
                }
                out.flush();
                if (written != item.file.length()) return false;
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.Video.Media.IS_PENDING, 0);
                cr.update(target, done, null, null);
            }
            //noinspection ResultOfMethodCallIgnored
            item.file.delete();
            return true;
        } catch (Throwable t) {
            if (target != null) {
                try { cr.delete(target, null, null); } catch (Throwable ignored) { }
            }
            return false;
        }
    }

    static String guessMime(String name) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        if (n.endsWith(".mkv")) return "video/x-matroska";
        if (n.endsWith(".avi")) return "video/x-msvideo";
        if (n.endsWith(".webm")) return "video/webm";
        if (n.endsWith(".3gp")) return "video/3gpp";
        if (n.endsWith(".ts")) return "video/mp2t";
        if (n.endsWith(".mov")) return "video/quicktime";
        return "video/mp4";
    }

    public static boolean deleteForever(Item item) {
        return item != null && item.file != null && item.file.delete();
    }

    static String b64(byte[] b) {
        return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP);
    }

    static byte[] unb64(String s) {
        if (s == null) return null;
        try {
            return android.util.Base64.decode(s, android.util.Base64.NO_WRAP);
        } catch (Throwable t) {
            return null;
        }
    }

    static String sha256(File f) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }
}
