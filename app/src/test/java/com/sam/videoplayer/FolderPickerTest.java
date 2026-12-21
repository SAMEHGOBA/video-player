package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.util.ArrayList;

/** v1.16: the destination browser lists only visible directories, sorted by name. */
public class FolderPickerTest {

    @Test
    public void visibleSorted_sortsCaseInsensitive_andSkipsHiddenAndFiles() throws Exception {
        File base = File.createTempFile("fpicker", "dir");
        base.delete();
        base.mkdirs();
        File b = new File(base, "beta");
        b.mkdirs();
        File A = new File(base, "Alpha");
        A.mkdirs();
        File hidden = new File(base, ".hidden");
        hidden.mkdirs();
        File notDir = File.createTempFile("plain", ".txt", base);
        ArrayList<File> out = FolderPicker.visibleSorted(base.listFiles(), false);
        assertEquals(2, out.size());
        ArrayList<File> withHidden = FolderPicker.visibleSorted(base.listFiles(), true);
        assertEquals(3, withHidden.size());
        assertEquals("Alpha", out.get(0).getName());
        assertEquals("beta", out.get(1).getName());
        notDir.delete();
        hidden.delete();
        A.delete();
        b.delete();
        base.delete();
    }

    @Test
    public void visibleSorted_nullIsEmpty() {
        assertTrue(FolderPicker.visibleSorted(null, false).isEmpty());
    }
}
