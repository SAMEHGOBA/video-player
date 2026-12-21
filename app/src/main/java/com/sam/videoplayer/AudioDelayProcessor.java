package com.sam.videoplayer;

import androidx.media3.common.audio.AudioProcessor;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * v1.19: manual audio/video sync correction. A shared AtomicInteger holds the delay in
 * milliseconds: positive = play the sound later (sound was ahead), negative = play it earlier
 * (sound was behind). Positive delay inserts silence at the start of the stream, which shifts
 * the audio clock forward so the sound lands later than the picture; negative delay drops the
 * first samples. Re-applied after every seek/track change (flush). A live change mid-playback
 * is netted into the pending pad/drop so the new value takes effect within a buffer or two.
 * Zero bytes are silence for every PCM encoding the pipeline produces (16-bit, float, 24/32-bit).
 */
public final class AudioDelayProcessor implements AudioProcessor {

    private static final int MAX_CHUNK = 65536;

    private final AtomicInteger delayMs;
    private AudioFormat format = AudioFormat.NOT_SET;
    private boolean configured;
    private ByteBuffer buffer = EMPTY_BUFFER;
    private long padPendingBytes;
    private long dropPendingBytes;
    private int appliedDelay;
    private boolean inputEnded;

    public AudioDelayProcessor(AtomicInteger delayMs) {
        this.delayMs = delayMs;
    }

    @Override
    public AudioFormat configure(AudioFormat inputAudioFormat) {
        format = inputAudioFormat;
        configured = true;
        recomputePending();
        return inputAudioFormat;
    }

    /** Always active once configured so live changes keep flowing through the chain. */
    @Override
    public boolean isActive() {
        return configured;
    }

    @Override
    public void queueInput(ByteBuffer input) {
        syncLiveChange();
        int remaining = input.remaining();
        if (remaining == 0) {
            buffer = EMPTY_BUFFER;
            return;
        }
        int frame = Math.max(1, format.bytesPerFrame);
        if (dropPendingBytes > 0) {
            int drop = (int) Math.min(dropPendingBytes, remaining);
            drop -= drop % frame;
            if (drop > 0) {
                input.position(input.position() + drop);
                dropPendingBytes -= drop;
                remaining = input.remaining();
            } else {
                dropPendingBytes = 0;
            }
            if (remaining == 0) {
                buffer = EMPTY_BUFFER;
                return;
            }
        }
        if (padPendingBytes > 0) {
            int pad = (int) Math.min(padPendingBytes, MAX_CHUNK);
            pad -= pad % frame;
            if (pad > 0) {
                ByteBuffer out = ByteBuffer.allocateDirect(pad + remaining);
                out.position(pad); // zero-filled head = silence
                out.put(input);
                out.flip();
                padPendingBytes -= pad;
                buffer = out;
                return;
            }
            padPendingBytes = 0;
        }
        buffer = input; // zero-copy passthrough
    }

    @Override
    public ByteBuffer getOutput() {
        if (!buffer.hasRemaining() && padPendingBytes > 0 && configured) {
            int frame = Math.max(1, format.bytesPerFrame);
            int chunk = (int) Math.min(padPendingBytes, MAX_CHUNK);
            chunk -= chunk % frame;
            if (chunk > 0) {
                padPendingBytes -= chunk;
                buffer = ByteBuffer.allocateDirect(chunk); // zeros = silence
            } else {
                padPendingBytes = 0;
            }
        }
        ByteBuffer out = buffer;
        buffer = EMPTY_BUFFER;
        return out;
    }

    @Override
    public void queueEndOfStream() {
        inputEnded = true;
    }

    @Override
    public boolean isEnded() {
        return inputEnded && !buffer.hasRemaining() && padPendingBytes == 0;
    }

    @Override
    public void flush() {
        buffer = EMPTY_BUFFER;
        inputEnded = false;
        recomputePending();
    }

    @Override
    public void reset() {
        flush();
        format = AudioFormat.NOT_SET;
        configured = false;
    }

    private long bytesPerMs() {
        if (!configured) return 0;
        return (long) format.sampleRate * Math.max(1, format.bytesPerFrame) / 1000;
    }

    /** Full re-application of the current delay at a stream (re)start: seek, track change. */
    private void recomputePending() {
        appliedDelay = delayMs.get();
        long b = Math.abs((long) appliedDelay) * bytesPerMs();
        padPendingBytes = appliedDelay > 0 ? b : 0;
        dropPendingBytes = appliedDelay < 0 ? b : 0;
    }

    /** A value changed mid-stream shifts by the delta only (the rest was already applied). */
    private void syncLiveChange() {
        int cur = delayMs.get();
        if (cur == appliedDelay) return;
        long deltaBytes = (long) (cur - appliedDelay) * bytesPerMs();
        if (deltaBytes > 0) padPendingBytes += deltaBytes;
        else dropPendingBytes += -deltaBytes;
        appliedDelay = cur;
    }
}
