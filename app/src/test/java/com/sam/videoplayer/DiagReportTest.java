package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.List;

/** v1.33: the shared report must carry the failed-file and session lines, not only the screen. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DiagReportTest {

    private Context ctx() {
        return RuntimeEnvironment.getApplication();
    }

    private String read(File f) throws Exception {
        StringBuilder sb = new StringBuilder();
        java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(f));
        String l;
        while ((l = br.readLine()) != null) sb.append(l).append('\n');
        br.close();
        return sb.toString();
    }

    @Test
    public void reportCarriesFailuresAndSessions() throws Exception {
        Context c = ctx();
        Diag.clearLogs(c);
        Diag.fail(c, "engine=native ext=mkv codec=video/x-matroska err=0x80004005");
        Diag.session(c, "engine=backup end pos=12000 dur=60000 scale=0 sw=true");
        File f = Diag.write(c);
        assertNotNull(f);
        String t = read(f);
        assertTrue(t, t.contains("--- failed files ---"));
        assertTrue(t, t.contains("engine=native ext=mkv codec=video/x-matroska err=0x80004005"));
        assertTrue(t, t.contains("--- sessions ---"));
        assertTrue(t, t.contains("engine=backup end pos=12000 dur=60000 scale=0 sw=true"));
    }

    @Test
    public void emptyLogsSayNoneRecorded() throws Exception {
        Context c = ctx();
        Diag.clearLogs(c);
        String t = read(Diag.write(c));
        assertTrue(t, t.contains("--- failed files ---"));
        assertTrue(t, t.contains("--- sessions ---"));
        assertTrue(t, t.contains("(none recorded)"));
    }

    @Test
    public void tailReturnsNewestLinesRedacted() throws Exception {
        File f = new File(ctx().getFilesDir(), "tail-test.log");
        PrintWriter pw = new PrintWriter(new FileWriter(f, false));
        for (int i = 1; i <= 30; i++) pw.println("line" + i + " /storage/emulated/0/movie" + i + ".mkv");
        pw.close();
        List<String> last5 = Diag.tail(f, 5);
        assertEquals(5, last5.size());
        assertTrue(last5.get(0), last5.get(0).startsWith("line26"));
        assertTrue(last5.get(4), last5.get(4).startsWith("line30"));
        for (String l : last5) {
            assertFalse(l, l.contains("/storage/emulated"));
            assertTrue(l, l.contains("<path>"));
        }
        assertTrue(Diag.tail(new File(ctx().getFilesDir(), "nope.log"), 5).isEmpty());
        assertTrue(Diag.tail(f, 0).isEmpty());
    }

    @Test
    public void clearLogsWipesEverything() throws Exception {
        Context c = ctx();
        Diag.crumb(c, "test.crumb");
        Diag.fail(c, "engine=native ext=avi err=1");
        Diag.session(c, "engine=native end pos=1 dur=2 scale=0 sw=false");
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putLong("diag_banner_at", 123L).commit();
        Diag.write(c);
        Diag.clearLogs(c);
        for (String n : new String[]{"crumbs.log", "failures.log", "sessions.log", "crash.log", "diag.txt"}) {
            File f = new File(c.getFilesDir(), n);
            assertEquals(n, 0L, f.exists() ? f.length() : 0L);
        }
        assertEquals(0L, c.getSharedPreferences("settings", Context.MODE_PRIVATE).getLong("diag_banner_at", 0L));
        String t = read(Diag.write(c));
        assertFalse(t, t.contains("engine=native ext=avi"));
    }
}
