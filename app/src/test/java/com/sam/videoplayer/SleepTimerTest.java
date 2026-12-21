package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;


import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SleepTimerTest {

    private SleepTimer t;
    private final List<String> fired = new ArrayList<>();

    @Before
    public void setUp() {
        t = SleepTimer.get(RuntimeEnvironment.getApplication());
        t.cancel();
        t.clearListener();
        fired.clear();
        t.setListener(fired::add);
    }

    @Test
    public void startsIdle() {
        assertFalse(t.armed());
        assertEquals(SleepTimer.NONE, t.kind());
        assertEquals(0, t.remainingMs());
    }

    @Test
    public void fixedDurationArmsWithRemainingTime() {
        t.armClock(30);
        assertTrue(t.armed());
        assertEquals(SleepTimer.CLOCK, t.kind());
        assertEquals(30, t.minutes());
        assertTrue(t.remainingMs() > 29 * 60000L);
        assertTrue(t.remainingMs() <= 30 * 60000L);
    }

    @Test
    public void endOfVideoArmsWithoutCountdown() {
        t.armEndOfVideo();
        assertTrue(t.armed());
        assertEquals(SleepTimer.END_OF_VIDEO, t.kind());
        assertEquals(0, t.remainingMs());
    }

    @Test
    public void cancelClearsEverything() {
        t.armClock(15);
        t.cancel();
        assertFalse(t.armed());
        assertEquals(0, t.minutes());
    }

    @Test
    public void armingOneKindReplacesTheOther() {
        t.armClock(15);
        t.armEndOfVideo();
        assertEquals(SleepTimer.END_OF_VIDEO, t.kind());
        t.armClock(45);
        assertEquals(SleepTimer.CLOCK, t.kind());
        assertEquals(45, t.minutes());
    }

    @Test
    public void firingCallsTheListenerOnceAndDisarms() {
        t.armClock(10);
        t.fireNow("المؤقت خلص");
        assertEquals(1, fired.size());
        assertFalse(t.armed());
        t.fireNow("مرة تانية");
        assertEquals(1, fired.size());
    }

    @Test
    public void firingWhenIdleDoesNothing() {
        t.fireNow("مفيش مؤقت");
        assertTrue(fired.isEmpty());
    }

    @Test
    public void clearedListenerIsNotCalled() {
        t.clearListener();
        t.armClock(5);
        t.fireNow("المؤقت خلص");
        assertTrue(fired.isEmpty());
    }
}
