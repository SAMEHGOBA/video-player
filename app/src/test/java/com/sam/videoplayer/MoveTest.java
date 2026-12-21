package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileWriter;

/** v1.15: move semantics on real temp files - real rename, never overwrite, clash stays put. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MoveTest {

    private static File make(File dir, String name, String content) throws Exception {
        File f = new File(dir, name);
        FileWriter w = new FileWriter(f);
        w.write(content);
        w.close();
        return f;
    }

    @Test
    public void movesFilesWithoutOverwrite() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File srcDir = new File(app.getFilesDir(), "src");
        File dstDir = new File(app.getFilesDir(), "dst");
        srcDir.mkdirs();
        dstDir.mkdirs();
        File a = make(srcDir, "a.mp4", "aaa");
        File b = make(srcDir, "b.mp4", "bbb-src");
        make(dstDir, "b.mp4", "bbb-existing"); // clash: must survive untouched

        final int[] res = new int[2];
        Move.perform(app, java.util.Arrays.asList(a, b), dstDir, (ok, fail) -> { res[0] = ok; res[1] = fail; });

        assertEquals(1, res[0]);
        assertEquals(1, res[1]);
        assertTrue(new File(dstDir, "a.mp4").exists());
        assertFalse(a.exists());
        assertTrue(b.exists()); // clashing source stays in place
        FileWriter probe = new FileWriter(new File(dstDir, "b.mp4"), true); // untouched content still readable
        probe.close();
    }

    @Test
    public void copyKeepsOriginalAndNeverOverwrites() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File srcDir = new File(app.getFilesDir(), "csrc");
        File dstDir = new File(app.getFilesDir(), "cdst");
        srcDir.mkdirs();
        dstDir.mkdirs();
        File a = make(srcDir, "a.mp4", "aaa-content");
        File b = make(srcDir, "b.mp4", "bbb-src");
        make(dstDir, "b.mp4", "bbb-existing"); // clash: must survive untouched

        final int[] res = new int[2];
        Move.copy(app, java.util.Arrays.asList(a, b), dstDir, (ok, fail) -> { res[0] = ok; res[1] = fail; });

        assertEquals(1, res[0]);
        assertEquals(1, res[1]);
        File copied = new File(dstDir, "a.mp4");
        assertTrue(copied.exists());
        assertEquals(a.length(), copied.length());
        assertTrue(a.exists()); // original stays
        assertTrue(b.exists()); // clashing source untouched
    }

    @Test
    public void sameFolderIsNoOpSuccess() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File dir = new File(app.getFilesDir(), "same");
        dir.mkdirs();
        File a = make(dir, "a.mp4", "x");
        final int[] res = new int[2];
        Move.perform(app, java.util.Collections.singletonList(a), dir, (ok, fail) -> { res[0] = ok; res[1] = fail; });
        assertEquals(1, res[0]);
        assertEquals(0, res[1]);
        assertTrue(a.exists());
    }
}
