package org.violinmate;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34)
public class UpdatesTest {
    @Test public void numericVersions() {
        assertTrue(Updates.newer("v0.1.10", "0.1.9"));
        assertTrue(Updates.newer("1.0.0", "0.12.17"));
        assertFalse(Updates.newer("v0.1.1", "0.1.1"));
        assertFalse(Updates.newer("v0.1.1", "0.2.0"));
        assertThrows(IllegalArgumentException.class, () -> Updates.newer("v1.2.3-beta", "1.1.0"));
    }
    @Test public void downloadsOnlyMatchingApk() throws Exception {
        JSONObject release = new JSONObject().put("tag_name", "v0.1.1");
        String base = "https://github.com/cnwuzhh/ViolinMate/releases/";
        assertNull(Updates.parse(release, "0.1.1").link);
        assertEquals(base + "tag/v0.1.1", Updates.parse(release, "0.1.0").link);
        JSONObject asset = new JSONObject().put("state", "uploaded").put("browser_download_url", "https://example.org/ViolinMate.apk");
        release.put("assets", new JSONArray().put(asset));
        assertEquals(base + "tag/v0.1.1", Updates.parse(release, "0.1.0").link);
        String apk = base + "download/v0.1.1/ViolinMate.apk";
        asset.put("browser_download_url", apk);
        assertEquals(apk, Updates.parse(release, "0.1.0").link);
        release.put("prerelease", true);
        assertThrows(java.io.IOException.class, () -> Updates.parse(release, "0.1.0"));
    }
}
