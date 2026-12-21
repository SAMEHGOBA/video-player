package com.sam.videoplayer;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * v1.29: one sleep timer for the whole app.
 *
 * KIND_CLOCK counts down a fixed duration and fires even while the player is in the background
 * (the activity keeps the existing background service running while a timer is armed, so the
 * process is not frozen). KIND_END_OF_VIDEO stops when the current video ends.
 *
 * The timer lives outside the activity so it survives the player being rebuilt, and so the
 * countdown keeps running while the screen is locked.
 */
public class SleepTimer {
    public static final int NONE = 0, CLOCK = 1, END_OF_VIDEO = 2;

    public interface Listener {
        /** Called on the main thread when the timer fires. The listener stops playback. */
        void onSleep(String reason);
    }

    private static SleepTimer inst;

    public static synchronized SleepTimer get(Context c) {
        if (inst == null) inst = new SleepTimer(c.getApplicationContext());
        return inst;
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private Listener listener;
    private int kind = NONE;
    private long deadline = 0;
    private int minutes = 0;
    private final Runnable fire = () -> {
        if (kind == CLOCK) doFire("المؤقت خلص");
    };

    private SleepTimer(Context app) {
    }

    public void setListener(Listener l) { listener = l; }

    public void clearListener(Listener l) { if (listener == l) listener = null; }

    public void clearListener() { listener = null; }

    public int kind() { return kind; }

    public boolean armed() { return kind != NONE; }

    public int minutes() { return minutes; }

    public long remainingMs() {
        return kind == CLOCK ? Math.max(0, deadline - SystemClock.elapsedRealtime()) : 0;
    }

    public void armClock(int mins) {
        cancelQuietly();
        kind = CLOCK;
        minutes = mins;
        long ms = mins * 60000L;
        deadline = SystemClock.elapsedRealtime() + ms;
        h.postDelayed(fire, ms);
    }

    public void armEndOfVideo() {
        cancelQuietly();
        kind = END_OF_VIDEO;
    }

    public void cancel() { cancelQuietly(); }

    /** Used by the end-of-video check in the player and by tests. */
    public void fireNow(String reason) {
        if (kind == NONE) return;
        doFire(reason);
    }

    private void doFire(String reason) {
        cancelQuietly();
        Listener l = listener;
        if (l != null) l.onSleep(reason);
    }

    private void cancelQuietly() {
        kind = NONE;
        minutes = 0;
        deadline = 0;
        h.removeCallbacks(fire);
    }
}
