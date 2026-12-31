package com.sam.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * v1.36: the update card is decided by the versionCode line and nothing else, and a release that
 * cannot be read offers nothing at all.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class UpdaterTest {

    private static String release(int code, String tag, boolean withAsset) {
        return "{"
                + "\"tag_name\":\"" + tag + "\","
                + "\"draft\":false,\"prerelease\":false,"
                + "\"body\":\"تحديث مهم\\nversionCode: " + code + "\\nحاجات تانية\","
                + "\"assets\":" + (withAsset
                    ? "[{\"name\":\"app.apk\",\"size\":28000000,\"browser_download_url\":\"https://example.invalid/app.apk\"}]"
                    : "[]")
                + "}";
    }

    @Test
    public void aNewerCodeIsOffered() {
        Updater.Release r = Updater.decide(release(37, "v1.36", true), 36);
        assertNotNull(r);
        assertEquals(37, r.versionCode);
        assertEquals("v1.36", r.name);
        assertEquals("https://example.invalid/app.apk", r.apkUrl);
    }

    @Test
    public void theSameOrOlderCodeIsNot() {
        assertNull(Updater.decide(release(36, "v1.35", true), 36));
        assertNull(Updater.decide(release(30, "v1.29", true), 36));
    }

    @Test
    public void aBodyWithoutTheLineOffersNothing() {
        String noLine = "{\"tag_name\":\"v9\",\"body\":\"notes only\",\"assets\":[{\"browser_download_url\":\"https://example.invalid/app.apk\"}]}";
        assertNull("a release with no versionCode line was offered", Updater.decide(noLine, 36));
    }

    @Test
    public void brokenJsonOffersNothing() {
        assertNull(Updater.decide("not json at all", 36));
        assertNull(Updater.decide(null, 36));
        assertNull(Updater.decide("", 36));
        assertNull(Updater.decide("{\"body\":\"versionCode: abc\"}", 36));
    }

    @Test
    public void noApkAssetOffersNothing() {
        assertNull(Updater.decide(release(40, "v2.0", false), 36));
    }

    @Test
    public void prereleaseIsIgnored() {
        String pre = release(40, "v2.0", true).replace("\"prerelease\":false", "\"prerelease\":true");
        assertNull(Updater.decide(pre, 36));
    }

    @Test
    public void theLineIsReadFromAnywhereInTheBody() {
        String body = "{\"tag_name\":\"v1.37\",\"body\":\"عنوان\\n\\n  versionCode:   38  \\nملاحظات\","
                + "\"assets\":[{\"browser_download_url\":\"https://example.invalid/a.apk\"}]}";
        Updater.Release r = Updater.decide(body, 36);
        assertNotNull(r);
        assertEquals(38, r.versionCode);
    }
}
