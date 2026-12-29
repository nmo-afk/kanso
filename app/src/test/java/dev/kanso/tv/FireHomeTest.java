package dev.kanso.tv;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public final class FireHomeTest {
    private static final String PKG = "com.amazon.tv.launcher";
    private static final String HOME = PKG + ".ui.HomeActivity_vNext";

    @Test public void onlyKnownHomeActivitiesQualify() {
        assertTrue(FireHomeService.isHome(PKG, HOME));
        assertTrue(FireHomeService.isHome(PKG, PKG + ".ui.HomeActivity"));
        assertFalse(FireHomeService.isHome("elsewhere", HOME));
        assertFalse(FireHomeService.isHome(PKG, PKG + ".ui.MainSettingsActivity"));
        assertFalse(FireHomeService.isHome(PKG, PKG + ".ui.SearchActivity"));
        assertFalse(FireHomeService.isHome(PKG, null));
        assertFalse(FireHomeService.isHome(null, null));
    }

    @Test public void opensOnceAndAllowsUserToLeave() {
        FireHomeService service = Robolectric.buildService(FireHomeService.class).create().get();
        var event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        event.setPackageName(PKG);
        event.setClassName(HOME);
        event.setEventTime(SystemClock.uptimeMillis());
        service.onAccessibilityEvent(event);
        assertEquals(HomeActivity.class.getName(), shadowOf(service).getNextStartedActivity().getComponent().getClassName());
        service.onAccessibilityEvent(event);
        assertNull(shadowOf(service).getNextStartedActivity());
        SystemClock.sleep(1000);
        FireHomeService.allowStockHome();
        event.setEventTime(SystemClock.uptimeMillis());
        service.onAccessibilityEvent(event);
        assertNull(shadowOf(service).getNextStartedActivity());
    }
}
