package dev.kanso.tv;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.OpenableColumns;
import android.net.Uri;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.net.URL;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class UpdatesTest {
    @Test public void versionsCompareNumericallyAndRejectMalformedVersions() {
        assertTrue(Updater.newer("1.0.10", "1.0.3"));
        assertTrue(Updater.newer("2.0.0", "1.99.99"));
        assertFalse(Updater.newer("1.0.3", "1.0.3"));
        assertFalse(Updater.newer("1.0.2", "1.0.3"));
        assertFalse(Updater.newer("1.0.4-rc", "1.0.3"));
        assertFalse(Updater.newer("1000000000.1.0", "1.0.3"));
    }

    private JSONObject metadata(String url, long size, String digest) throws Exception {
        return new JSONObject().put("tag_name", "v1.0.5")
                .put("assets", new org.json.JSONArray().put(new JSONObject()
                    .put("name", "kanso.apk").put("browser_download_url", url)
                    .put("size", size).put("digest", digest)));
    }

    @Test public void releaseParserRequiresExactAssetAndBoundedSize() throws Exception {
        String url = Updater.REPO + "v1.0.5/kanso.apk";
        String digest = "sha256:" + "a".repeat(64);
        Updater.Release parsed = Updater.parse(metadata(url, 43000, digest));
        assertEquals("1.0.5", parsed.version);
        assertTrue(Updater.newer(parsed.version, "1.0.4"));
        assertEquals(digest, parsed.digest);
        assertEquals(43000, parsed.size);
        assertNull(Updater.parse(metadata(url, 43000, digest).put("prerelease", true)));
        assertNull(Updater.parse(metadata(url, 43000, digest).put("draft", true)));
        assertNull(Updater.parse(metadata(url, 43000, digest).put("tag_name", "v1.0.5-rc")));
        assertThrows(IOException.class, () -> Updater.parse(metadata("https://evil.example/kanso.apk", 43000, digest)));
        assertThrows(IOException.class, () -> Updater.parse(metadata(url, Updater.MAX_APK + 1, digest)));
        assertThrows(IOException.class, () -> Updater.parse(metadata(url, 43000, "bad")));
    }

    @Test public void redirectsConstrainedToKnownHttpsHosts() throws Exception {
        assertTrue(Updater.downloadHost(new URL("https://release-assets.githubusercontent.com/a")));
        assertTrue(Updater.downloadHost(new URL("https://github.com/a")));
        assertFalse(Updater.downloadHost(new URL("http://github.com/a")));
        assertFalse(Updater.downloadHost(new URL("https://github.com.evil.example/a")));
        assertFalse(Updater.downloadHost(new URL("https://evil.example/a")));
        assertFalse(Updater.downloadHost(new URL("https://github.com:8443/a")));
    }

    @Test public void providerIsPrivateAndOnlyServesOneReadOnlyPath() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        var info = context.getPackageManager().resolveContentProvider("dev.kanso.tv.update", 0);
        assertNotNull(info);
        assertFalse(info.exported);
        assertTrue(info.grantUriPermissions);
        UpdateFile provider = Robolectric.buildContentProvider(UpdateFile.class).create().get();
        assertEquals(UpdateFile.APK_TYPE, provider.getType(UpdateFile.URI));
        try (var cursor = provider.query(UpdateFile.URI, null, null, null, null)) {
            assertTrue(cursor.moveToFirst());
            assertEquals("kanso.apk", cursor.getString(cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)));
        }
        assertThrows(IllegalArgumentException.class, () -> provider.getType(Uri.parse("content://dev.kanso.tv.update/other.apk")));
        assertThrows(java.io.FileNotFoundException.class, () -> provider.openFile(UpdateFile.URI, "rw"));
    }

    @Test public void nativeDreamHasSystemBindingPermission() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        var info = context.getPackageManager().getServiceInfo(
                new android.content.ComponentName(context, AmbientDream.class), PackageManager.GET_META_DATA);
        assertEquals("android.permission.BIND_DREAM_SERVICE", info.permission);
        assertTrue(info.exported);
    }

    @Test public void weatherOnlyShowsRecognizedConditions() throws Exception {
        assertEquals("7°C · Cloudy", Weather.format(7.3, 3));
        assertEquals("-2°C · Snow", Weather.format(-2.1, 71));
        assertThrows(IOException.class, () -> Weather.format(Double.NaN, 3));
        assertThrows(IOException.class, () -> Weather.format(7, 999));
    }
    @Test public void weatherIsDefaultOnAndPersistedReadingExpiresByModelTime() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        var prefs = context.getSharedPreferences("ambient", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        JSONObject sample = new JSONObject().put("schema", 1).put("temperature_c", 6.4)
                .put("weather_code", 3).put("is_day", 0).put("observed_at", now / 1000);
        prefs.edit().clear().putString("weather_v2", sample.toString()).apply();
        Weather weather = new Weather(context);
        assertTrue(weather.enabled());
        assertEquals("6°C · Cloudy", weather.current(now).text);
        assertFalse(weather.current(now).day);
        assertNull(weather.current(now + Weather.STALE));
        weather.setEnabled(false);
        assertNull(weather.current(now));
        weather.setEnabled(true);
        assertEquals("6°C · Cloudy", weather.current(now).text);
        assertThrows(IOException.class, () -> Weather.parse(sample.put("observed_at", (now - Weather.STALE) / 1000), now));
        assertThrows(IOException.class, () -> Weather.parse(sample.put("observed_at", (now + Weather.REFRESH * 2) / 1000), now));
        assertEquals(900000L, Weather.REFRESH);
    }
}
