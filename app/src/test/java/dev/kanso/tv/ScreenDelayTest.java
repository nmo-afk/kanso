package dev.kanso.tv;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowSettings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi", shadows = ScreenDelayTest.SystemAccess.class)
public class ScreenDelayTest {
    @Implements(Settings.System.class)
    public static class SystemAccess extends ShadowSettings.ShadowSystem {
        static boolean granted, ignoreWrite, blockWrite;
        static int writes;
        @Implementation protected static boolean canWrite(Context context) { return granted; }
        @Implementation protected static boolean putInt(ContentResolver resolver, String key, int value) {
            if (Settings.System.SCREEN_OFF_TIMEOUT.equals(key)) {
                writes++;
                if (blockWrite) throw new SecurityException();
                if (ignoreWrite) return true;
            }
            return ShadowSettings.ShadowSystem.putInt(resolver, key, value);
        }
    }

    private ActivityController<HomeActivity> controller;
    private HomeActivity host;
    private ContentResolver resolver;
    private static final String COMMAND = "settings put system screen_off_timeout 300000";

    @Before public void open() {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("ambient", Context.MODE_PRIVATE).edit().putBoolean(Weather.ENABLED, false).apply();
        resolver = context.getContentResolver();
        SystemAccess.granted = SystemAccess.ignoreWrite = SystemAccess.blockWrite = false;
        Settings.System.putInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, 60_000);
        Settings.Secure.putInt(resolver, "sleep_timeout", 1_200_000);
        Settings.Secure.putString(resolver, "screensaver_components", "dev.kanso.tv/.AmbientDream");
        SystemAccess.writes = 0;
        controller = Robolectric.buildActivity(HomeActivity.class).setup();
        host = controller.get();
        new ScreenDelay(host).show();
    }

    @After public void close() {
        controller.pause().stop().destroy();
        assertEquals(1_200_000, Settings.Secure.getInt(resolver, "sleep_timeout", -1));
        assertEquals("dev.kanso.tv/.AmbientDream", Settings.Secure.getString(resolver, "screensaver_components"));
    }

    private int delay() {
        return Settings.System.getInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, -1);
    }

    private ViewGroup panel() {
        var dialog = ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());
        ViewGroup content = dialog.findViewById(android.R.id.content);
        return (ViewGroup)content.getChildAt(0);
    }

    private String message() { return ((TextView)panel().getChildAt(1)).getText().toString(); }

    private void choose(int action) {
        ViewGroup box = panel();
        for (int i = 2; i < box.getChildCount(); i++) {
            TextView button = (TextView)box.getChildAt(i);
            if (host.getString(action).contentEquals(button.getText())) {
                assertTrue(button.performClick());
                shadowOf(Looper.getMainLooper()).idle();
                return;
            }
        }
        fail("Missing " + host.getString(action));
    }

    @Test public void explicitSelectionWritesOnceAndPreservesLaterSystemChanges() {
        SystemAccess.granted = true;
        assertEquals(0, SystemAccess.writes);
        assertEquals(60_000, delay());
        choose(R.string.delay_set);
        assertEquals(300_000, delay());
        assertTrue(delay() > 2 * 60_000);
        assertEquals(1, SystemAccess.writes);
        assertEquals(host.getString(R.string.delay_ready), message());
        choose(R.string.done);
        Settings.System.putInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, 600_000);
        controller.pause().resume();
        new ScreenDelay(host).show();
        choose(R.string.cancel);
        assertEquals(600_000, delay());
        assertNull(shadowOf(host).getNextStartedActivity());
    }

    @Test public void grantRechecksAccessInsteadOfTrustingResultCode() {
        choose(R.string.delay_set);
        var request = shadowOf(host).getNextStartedActivityForResult();
        assertEquals(Settings.ACTION_MANAGE_WRITE_SETTINGS, request.intent.getAction());
        assertEquals("package:dev.kanso.tv", request.intent.getDataString());
        assertEquals(0, SystemAccess.writes);
        SystemAccess.granted = true;
        host.onActivityResult(request.requestCode, Activity.RESULT_CANCELED, null);
        assertEquals(300_000, delay());
        assertEquals(host.getString(R.string.delay_ready), message());
    }

    @Test public void denialShowsOneCommandWithoutLooping() {
        choose(R.string.delay_set);
        var request = shadowOf(host).getNextStartedActivityForResult();
        host.onActivityResult(request.requestCode, Activity.RESULT_OK, null);
        assertTrue(message().contains(COMMAND));
        assertEquals(0, SystemAccess.writes);
        assertNull(shadowOf(host).getNextStartedActivityForResult());
    }

    @Test public void hiddenPanelShowsCommandWithoutChangingAnything() {
        var app = shadowOf(host.getApplication());
        app.checkActivities(true);
        try {
            choose(R.string.delay_set);
            assertTrue(message().contains(COMMAND));
            assertEquals(0, SystemAccess.writes);
        } finally {
            app.checkActivities(false);
        }
    }

    @Test public void aWriteThatDoesNotStickCannotReportSuccess() {
        SystemAccess.granted = SystemAccess.ignoreWrite = true;
        choose(R.string.delay_set);
        assertEquals(60_000, delay());
        assertTrue(message().contains(COMMAND));
        assertTrue(message().contains(host.getString(R.string.delay_failed)));
    }

    @Test public void revokedAccessAtWriteTimeShowsCommand() {
        SystemAccess.granted = SystemAccess.blockWrite = true;
        choose(R.string.delay_set);
        assertEquals(60_000, delay());
        assertTrue(message().contains(COMMAND));
    }

    @Test public void airHqCanBeUsedWithoutGivingKansoAccess() {
        choose(R.string.delay_adb);
        assertTrue(message().contains(COMMAND));
        assertEquals(0, SystemAccess.writes);
        Settings.System.putInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, 300_000);
        choose(R.string.delay_check);
        assertEquals(host.getString(R.string.delay_ready), message());
        choose(R.string.done);
        new ScreenDelay(host).show();
        assertEquals(host.getString(R.string.delay_ready), message());
        assertNull(shadowOf(host).getNextStartedActivity());
        assertEquals(1, SystemAccess.writes);
    }
}
