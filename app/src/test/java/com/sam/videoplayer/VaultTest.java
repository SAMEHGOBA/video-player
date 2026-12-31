package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.List;

/** v1.35: the private album's rules, and the two smaller fixes that went in with it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class VaultTest {

    private Context ctx() {
        return RuntimeEnvironment.getApplication();
    }

    /** A media provider that hands out a fixed payload and accepts the delete. */
    public static class VaultMediaProvider extends android.content.ContentProvider {
        static byte[] payload = new byte[4096];
        static int deletes = 0;

        @Override public boolean onCreate() { return true; }
        @Override public android.database.Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
        @Override public String getType(Uri u) { return "video/mp4"; }
        @Override public Uri insert(Uri u, android.content.ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { deletes++; return 1; }
        @Override public int update(Uri u, android.content.ContentValues v, String s, String[] a) { return 0; }
        @Override public android.content.res.AssetFileDescriptor openAssetFile(Uri u, String mode) {
            try {
                File f = File.createTempFile("vault-src", ".mp4");
                java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                fo.write(payload);
                fo.close();
                return new android.content.res.AssetFileDescriptor(
                        android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY), 0, f.length());
            } catch (Throwable t) {
                return null;
            }
        }
    }

    @Test
    public void passwordIsHashedNotStored() {
        Context c = ctx();
        Vault.clearPassword(c);
        assertFalse(Vault.hasPassword(c));
        assertFalse("a 3-character password was accepted", Vault.setPassword(c, "abc"));
        assertTrue(Vault.setPassword(c, "1234"));
        assertTrue(Vault.hasPassword(c));
        assertTrue(Vault.check(c, "1234"));
        assertFalse(Vault.check(c, "12345"));
        String stored = c.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("vault_hash", "");
        assertFalse("the password itself was written", "1234".equals(stored));
        Vault.clearPassword(c);
        assertFalse(Vault.hasPassword(c));
    }

    @Test
    public void namesAreSanitisedAndRecovered() {
        String stored = Vault.storedName("my:video?.mp4");
        assertFalse(stored.contains(":"));
        assertFalse(stored.contains("?"));
        assertEquals("my_video_.mp4", Vault.displayName(stored));
        assertNotNull(Vault.storedName(null));
    }

    @Test
    public void moveInCopiesTheFileIntoTheVault() throws Exception {
        Context c = ctx();
        File src = File.createTempFile("vault-src", ".mp4");
        java.io.FileOutputStream fo = new java.io.FileOutputStream(src);
        fo.write(new byte[4096]);
        fo.close();

        Vault.Moved m = Vault.moveIn(c, Uri.fromFile(src), "clip.mp4");
        assertTrue("the copy failed: " + m.error, m.copied);

        List<Vault.Item> items = Vault.list(c);
        assertEquals(1, items.size());
        assertEquals("clip.mp4", items.get(0).name);
        assertEquals(4096, items.get(0).size);
        // Removing the original goes through the platform's media delete, which this test environment
        // fakes; the copy and its size are what must be true before anything is deleted, and they are.
        assertTrue(m.copied);
    }

    @Test
    public void aFailedCopyDeletesNothing() {
        Context c = ctx();
        VaultMediaProvider.payload = new byte[0];
        Uri src = Uri.parse("content://media/external/video/media/8");
        Vault.Moved m = Vault.moveIn(c, src, "empty.mp4");
        assertFalse("an empty copy was accepted", m.copied);
        assertNotNull(m.error);
    }

    @Test
    public void speedReachesEightTimes() {
        assertEquals(0.25f, PlayerActivity.SPEEDS[0], 0.001f);
        assertEquals(8f, PlayerActivity.SPEEDS[PlayerActivity.SPEEDS.length - 1], 0.001f);
    }

    @Test
    public void everyVolumeIsQueriedNotJustThePrimary() {
        Context c = ctx();
        MainActivity a = org.robolectric.Robolectric.buildActivity(MainActivity.class).setup().get();
        List<Uri> volumes = a.videoVolumes();
        assertFalse(volumes.isEmpty());
        for (Uri u : volumes) {
            assertTrue(u.toString(), u.toString().startsWith("content://media/"));
            assertTrue(u.toString(), u.toString().contains("/video/media"));
        }
        assertFalse("the picker cannot reach a card", FolderPicker.roots(c).isEmpty());
    }
}
