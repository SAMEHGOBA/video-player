package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;

/** v1.19: the manual audio-delay processor pads silence (sound later) and drops samples (sound earlier). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AudioDelayProcessorTest {

    // 8000 Hz mono 16-bit => 16 bytes per millisecond, 2 bytes per frame.
    private static AudioProcessor.AudioFormat format() {
        return new AudioProcessor.AudioFormat(8000, 1, C.ENCODING_PCM_16BIT);
    }

    private static ByteBuffer input(int bytes) {
        ByteBuffer b = ByteBuffer.allocateDirect(bytes);
        for (int i = 0; i < bytes; i++) b.put((byte) 0x5A);
        b.flip();
        return b;
    }

    private static int drain(AudioProcessor p) {
        int total = 0;
        ByteBuffer out = p.getOutput();
        while (out.hasRemaining()) {
            total += out.remaining();
            out.position(out.limit());
            out = p.getOutput();
        }
        return total;
    }

    @Test
    public void positiveDelayInsertsSilenceBeforeContent() {
        AtomicInteger delay = new AtomicInteger(100); // +100 ms = 1600 bytes
        AudioDelayProcessor p = new AudioDelayProcessor(delay);
        p.configure(format());
        p.flush();
        p.queueInput(input(160));
        ByteBuffer out = p.getOutput();
        assertEquals(1600 + 160, out.remaining());
        byte first = out.get(0);
        byte last = out.get(out.limit() - 1);
        assertEquals(0, first);      // silence first
        assertEquals(0x5A, last);    // content after
        assertEquals(0, drain(p));
    }

    @Test
    public void negativeDelayDropsLeadingSamples() {
        AtomicInteger delay = new AtomicInteger(-50); // -50 ms = 800 bytes
        AudioDelayProcessor p = new AudioDelayProcessor(delay);
        p.configure(format());
        p.flush();
        p.queueInput(input(1600));
        ByteBuffer out = p.getOutput();
        assertEquals(800, out.remaining());
    }

    @Test
    public void liveChangeAppliesOnlyTheDelta() {
        AtomicInteger delay = new AtomicInteger(0);
        AudioDelayProcessor p = new AudioDelayProcessor(delay);
        p.configure(format());
        p.flush();
        p.queueInput(input(160));
        assertEquals(160, p.getOutput().remaining()); // passthrough at 0
        delay.set(100); // user taps +50 twice mid-playback
        p.queueInput(input(160));
        ByteBuffer out = p.getOutput();
        assertEquals(1600 + 160, out.remaining());
        delay.set(40); // user taps -50 three times: delta -60ms = 960 bytes dropped
        p.queueInput(input(1600));
        assertEquals(1600 - 960, p.getOutput().remaining());
    }

    @Test
    public void flushReappliesTheFullDelay() {
        AtomicInteger delay = new AtomicInteger(100);
        AudioDelayProcessor p = new AudioDelayProcessor(delay);
        p.configure(format());
        p.flush();
        p.queueInput(input(160));
        p.getOutput();
        p.flush(); // simulate a seek
        p.queueInput(input(160));
        assertEquals(1600 + 160, p.getOutput().remaining());
    }

    @Test
    public void zeroDelayIsPassthrough() {
        AtomicInteger delay = new AtomicInteger(0);
        AudioDelayProcessor p = new AudioDelayProcessor(delay);
        p.configure(format());
        p.flush();
        p.queueInput(input(320));
        ByteBuffer out = p.getOutput();
        assertEquals(320, out.remaining());
        assertTrue(out.get(0) == 0x5A);
    }
}
