package com.sam.videoplayer;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.security.SecureRandom;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * v1.41: the app lock — a PIN, and a fingerprint where the phone has one.
 *
 * Rules that matter more than the lock itself:
 *   - A PIN is 4 to 6 digits, stored only as a salted PBKDF2 hash.
 *   - Guessing is slowed down: after 5 wrong tries the pad waits 30 seconds, then a minute, and the
 *     wait keeps doubling to a 5 minute ceiling. A 4-digit PIN alone is guessable in minutes.
 *   - The lock never closes the app on itself. If it is switched on but no PIN was ever stored, or
 *     the settings are unreadable, the app opens. A lock that cannot be opened is a brick.
 *   - The fingerprint is a shortcut, never the only way in: the PIN pad is always on the screen.
 *   - Unlocked lasts for this run of the app only; a cold start asks again.
 */
public class AppLock {

    private static final String K_ON = "lock_on";
    private static final String K_SALT = "lock_salt";
    private static final String K_HASH = "lock_hash";
    private static final String K_ITER = "lock_iter";
    private static final String K_FAILS = "lock_fails";
    private static final String K_UNTIL = "lock_until";
    private static final int ITERATIONS = 20000;

    /** Unlocked for this process only. Not persisted on purpose. */
    private static boolean sessionUnlocked = false;

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- state

    public static boolean enabled(Context c) {
        try {
            return sp(c).getBoolean(K_ON, false) && sp(c).getString(K_HASH, null) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean hasPin(Context c) {
        return sp(c).getString(K_HASH, null) != null;
    }

    public static void setEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean(K_ON, on).apply();
        if (!on) sessionUnlocked = true;
    }

    /** Should this launch show the lock screen? */
    public static boolean shouldLock(Context c) {
        return enabled(c) && !sessionUnlocked;
    }

    public static void unlockForSession() {
        sessionUnlocked = true;
    }

    public static void relock() {
        sessionUnlocked = false;
    }

    /** A lock screen with nothing behind it: used when the app opens straight into a video. */
    public static void gate(Activity a) {
        if (!shouldLock(a)) return;
        try {
            a.startActivity(new android.content.Intent(a, LockActivity.class));
            a.finish();
        } catch (Throwable ignored) {
        }
    }

    // ---------------------------------------------------------------- pin

    public static boolean setPin(Context c, String pin) {
        if (!validPin(pin)) return false;
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String h = hash(pin, salt, ITERATIONS);
        if (h == null) return false;
        sp(c).edit()
                .putString(K_SALT, Vault.b64(salt))
                .putString(K_HASH, h)
                .putInt(K_ITER, ITERATIONS)
                .putInt(K_FAILS, 0)
                .putLong(K_UNTIL, 0L)
                .apply();
        return true;
    }

    public static boolean validPin(String pin) {
        if (pin == null) return false;
        String p = pin.trim();
        if (p.length() < 4 || p.length() > 6) return false;
        for (int i = 0; i < p.length(); i++) if (!Character.isDigit(p.charAt(i))) return false;
        return true;
    }

    /** Seconds left before another try is allowed. 0 means he can try now. */
    public static long waitSeconds(Context c) {
        long until = sp(c).getLong(K_UNTIL, 0L);
        long left = until - System.currentTimeMillis();
        return left <= 0 ? 0 : (left + 999) / 1000;
    }

    /**
     * One attempt. Wrong tries are counted and, past five, the pad is put on a wait that doubles.
     * A correct PIN clears both.
     */
    public static boolean checkPin(Context c, String pin) {
        if (waitSeconds(c) > 0) return false;
        byte[] salt = Vault.unb64(sp(c).getString(K_SALT, null));
        String want = sp(c).getString(K_HASH, null);
        if (salt == null || want == null) return false;
        String got = hash(pin, salt, sp(c).getInt(K_ITER, ITERATIONS));
        if (got != null && Vault.constantTimeEquals(got, want)) {
            sp(c).edit().putInt(K_FAILS, 0).putLong(K_UNTIL, 0L).apply();
            unlockForSession();
            return true;
        }
        int fails = sp(c).getInt(K_FAILS, 0) + 1;
        long waitMs = waitFor(fails);
        sp(c).edit().putInt(K_FAILS, fails)
                .putLong(K_UNTIL, waitMs > 0 ? System.currentTimeMillis() + waitMs : 0L)
                .apply();
        return false;
    }

    /** 0 for the first five tries, then 30s, 60s, 120s ... capped at 5 minutes. */
    static long waitFor(int fails) {
        if (fails <= 5) return 0;
        int step = fails - 6;                 // 6th fail -> 30s, 7th -> 60s ...
        if (step > 4) step = 4;               // 30,60,120,240,300
        long ms = 30000L * (1L << step);
        return Math.min(ms, 300000L);
    }

    public static int fails(Context c) {
        return sp(c).getInt(K_FAILS, 0);
    }

    static String hash(String pin, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, iterations, 256);
            SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
            return Vault.b64(f.generateSecret(spec).getEncoded());
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------------------------------------------------------- fingerprint

    /**
     * True when the phone has a fingerprint sensor with at least one finger enrolled.
     * FingerprintManager is deprecated but it is the one check that answers this on API 28 through
     * 34 without pulling in androidx.biometric. A phone with only face unlock says false, and the
     * PIN pad is then the way in — which is the safe answer, not a broken one.
     */
    @SuppressWarnings("deprecation")
    public static boolean fingerprintReady(Context c) {
        try {
            if (Build.VERSION.SDK_INT < 28) return false;
            android.hardware.fingerprint.FingerprintManager fm =
                    (android.hardware.fingerprint.FingerprintManager) c.getSystemService(Context.FINGERPRINT_SERVICE);
            return fm != null && fm.isHardwareDetected() && fm.hasEnrolledFingerprints();
        } catch (Throwable t) {
            return false;
        }
    }
}
