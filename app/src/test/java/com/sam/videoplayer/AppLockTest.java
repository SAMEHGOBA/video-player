package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** v1.41: the app lock opens for the right PIN, slows down guessing, and never locks him out. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AppLockTest {

    private static void reset(Context c) {
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
                .remove("lock_on").remove("lock_salt").remove("lock_hash").remove("lock_iter")
                .remove("lock_fails").remove("lock_until").commit();
        AppLock.relock();
    }

    private static View findText(View v, String text) {
        if (v instanceof TextView && String.valueOf(((TextView) v).getText()).contains(text)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = findText(g.getChildAt(i), text);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static List<EditText> fields(View v) {
        List<EditText> out = new ArrayList<>();
        collect(v, out);
        return out;
    }

    private static void collect(View v, List<EditText> out) {
        if (v instanceof EditText) out.add((EditText) v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
        }
    }

    @Test
    public void onlyFourToSixDigitsAreAccepted() {
        assertFalse(AppLock.validPin("123"));
        assertFalse(AppLock.validPin("1234567"));
        assertFalse(AppLock.validPin("12a4"));
        assertFalse(AppLock.validPin(null));
        assertTrue(AppLock.validPin("1234"));
        assertTrue(AppLock.validPin("123456"));
    }

    @Test
    public void thePinIsHashedAndChecked() {
        Context c = RuntimeEnvironment.getApplication();
        reset(c);
        assertTrue(AppLock.setPin(c, "4821"));
        assertTrue(AppLock.hasPin(c));
        String stored = c.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("lock_hash", "");
        assertFalse("the PIN itself was stored", "4821".equals(stored));
        assertTrue(AppLock.checkPin(c, "4821"));
        reset(c);
        AppLock.setPin(c, "4821");
        assertFalse(AppLock.checkPin(c, "0000"));
    }

    @Test
    public void guessingIsSlowedDownAfterFiveTries() {
        assertEquals(0, AppLock.waitFor(1));
        assertEquals(0, AppLock.waitFor(5));
        assertEquals(30000L, AppLock.waitFor(6));
        assertEquals(60000L, AppLock.waitFor(7));
        assertEquals(120000L, AppLock.waitFor(8));
        assertEquals(300000L, AppLock.waitFor(20)); // capped at five minutes
    }

    @Test
    public void aWrongPinPutsThePadOnAWwait() {
        Context c = RuntimeEnvironment.getApplication();
        reset(c);
        AppLock.setPin(c, "1111");
        AppLock.setEnabled(c, true);
        for (int i = 0; i < 5; i++) AppLock.checkPin(c, "0000");
        assertEquals(0, AppLock.waitSeconds(c));       // five free tries
        AppLock.checkPin(c, "0000");
        assertTrue("the sixth wrong try did not start a wait", AppLock.waitSeconds(c) > 0);
        assertFalse("a right PIN got in during the wait", AppLock.checkPin(c, "1111"));
        reset(c);
    }

    @Test
    public void theAppNeverLocksItselfOut() {
        Context c = RuntimeEnvironment.getApplication();
        reset(c);
        assertFalse("locked with no PIN set", AppLock.shouldLock(c));
        AppLock.setEnabled(c, true);          // switched on, but no PIN was ever stored
        assertFalse("a lock with no PIN would have bricked the app", AppLock.enabled(c));
        assertFalse(AppLock.shouldLock(c));
    }

    @Test
    public void unlockingLastsForTheSessionOnly() {
        Context c = RuntimeEnvironment.getApplication();
        reset(c);
        AppLock.setPin(c, "2468");
        AppLock.setEnabled(c, true);
        assertTrue(AppLock.shouldLock(c));
        AppLock.unlockForSession();
        assertFalse(AppLock.shouldLock(c));
        AppLock.relock();
        assertTrue(AppLock.shouldLock(c));
        reset(c);
    }

    @Test
    public void theLockScreenOpensForTheRightPin() {
        Context c = RuntimeEnvironment.getApplication();
        reset(c);
        AppLock.setPin(c, "1357");
        AppLock.setEnabled(c, true);
        LockActivity a = Robolectric.buildActivity(LockActivity.class).setup().get();
        View root = a.getWindow().getDecorView();
        assertNotNull("the lock screen did not build", findText(root, "البرنامج مقفول"));

        List<EditText> f = fields(root);
        f.get(0).setText("9999");
        findText(root, "افتح").performClick();
        assertTrue("a wrong PIN opened it", AppLock.shouldLock(c));

        f.get(0).setText("1357");
        findText(root, "افتح").performClick();
        assertFalse("the right PIN did not open it", AppLock.shouldLock(c));
        reset(c);
    }

    @Test
    public void theSettingsScreenCarriesTheLock() {
        Context c = RuntimeEnvironment.getApplication();
        reset(c);
        SettingsActivity s = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        View root = s.getWindow().getDecorView();
        assertNotNull(findText(root, "قفل البرنامج برقم سري"));
        assertNotNull(findText(root, "فعّل القفل"));
    }
}
