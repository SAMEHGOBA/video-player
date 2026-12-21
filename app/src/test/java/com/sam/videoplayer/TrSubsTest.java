package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TrSubsTest {

    @Test
    public void srtTimestampsUseTheStandardFormat() {
        assertEquals("00:00:00,000", TrSubs.stamp(0));
        assertEquals("00:00:01,500", TrSubs.stamp(1500));
        assertEquals("01:02:03,004", TrSubs.stamp(((1 * 60 + 2) * 60 + 3) * 1000 + 4));
        assertEquals("00:00:00,000", TrSubs.stamp(-5));
    }

    @Test
    public void writesAValidSrt() throws Exception {
        List<double[]> times = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        times.add(new double[]{1000, 2500});
        lines.add("مرحبا");
        times.add(new double[]{2600, 4000});
        lines.add("إزيك");
        File f = File.createTempFile("trsub", ".srt");
        TrSubs.writeSrt(f, times, lines);
        String s = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        assertTrue(s.startsWith("1\n00:00:01,000 --> 00:00:02,500\nمرحبا\n\n"));
        assertTrue(s.contains("2\n00:00:02,600 --> 00:00:04,000\nإزيك"));
        f.delete();
    }

    @Test
    public void keyIsStableForTheSameFileAndDifferentForAnother() {
        String a = TrSubs.keyFor("/sdcard/a.mp4", 100, 5);
        String b = TrSubs.keyFor("/sdcard/a.mp4", 100, 5);
        String c = TrSubs.keyFor("/sdcard/a.mp4", 101, 5);
        assertEquals(a, b);
        assertNotEquals(a, c);
        assertTrue(a.endsWith("_ar.srt"));
    }

    @Test
    public void chunkCountGrowsWithDuration() {
        assertEquals(1, TrSubs.chunkCount(0, 128000));
        assertEquals(1, TrSubs.chunkCount(5L * 60 * 1000000L, 128000));
        assertEquals(2, TrSubs.chunkCount(15L * 60 * 1000000L, 128000));
        assertTrue(TrSubs.chunkCount(2L * 60 * 60 * 1000000L, 128000) >= 12);
    }

    @Test
    public void chunkLengthStaysUnderTheByteCap() {
        long us = TrSubs.chunkLengthUs(320000); // a heavy 320 kbps track
        long bytes = us / 1000000L * 320000L / 8L;
        assertTrue("chunk would be " + bytes, bytes <= TrSubs.MAX_CHUNK_BYTES);
        assertTrue(us <= TrSubs.MAX_CHUNK_US);
    }

    @Test
    public void parsesTheModelsJsonReply() {
        String body = "{\"choices\":[{\"message\":{\"content\":\"{\\\"lines\\\":[\\\"واحد\\\",\\\"اتنين\\\"]}\"}}]}";
        List<String> out = TrSubs.parseLines(body, 2);
        assertEquals(Arrays.asList("واحد", "اتنين"), out);
    }

    @Test
    public void rejectsAReplyWithTheWrongLineCount() {
        String body = "{\"choices\":[{\"message\":{\"content\":\"{\\\"lines\\\":[\\\"واحد\\\"]}\"}}]}";
        assertNull(TrSubs.parseLines(body, 3));
    }

    @Test
    public void fallsBackToPlainLinesWhenTheModelIgnoresJson() {
        String body = "{\"choices\":[{\"message\":{\"content\":\"1. واحد\\n2. اتنين\"}}]}";
        List<String> out = TrSubs.parseLines(body, 2);
        assertEquals(Arrays.asList("واحد", "اتنين"), out);
    }

    @Test
    public void garbageReplyIsRejected() {
        assertNull(TrSubs.parseLines("not json at all", 1));
        assertNull(TrSubs.parseLines("{\"choices\":[]}", 1));
    }
}
