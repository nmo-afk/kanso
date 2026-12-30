package dev.kanso.tv;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;
import java.util.concurrent.TimeUnit;
import android.view.accessibility.AccessibilityEvent;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public final class FireHomeTest {
    private static final String PKG = "com.amazon.tv.launcher";
    private static final String HOME = PKG + ".ui.HomeActivity_vNext";

    private ServiceController<FireHomeService> controller;

    @Before public void startProcess() {
        // Robolectric reuses the same app classes across simulated reboots.
        FireHomeService.setInFront(true);
        FireHomeService.setInFront(false);
        ReflectionHelpers.setStaticField(FireHomeService.class, "bootHandled", false);
        ReflectionHelpers.setStaticField(FireHomeService.class, "bootDeadline", 0L);
        controller = Robolectric.buildService(FireHomeService.class).create();
        // The test process sends the broadcasts that normally come from the system.
        shadowOf(controller.get().getApplication()).grantPermissions(
                android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE);
    }

    @After public void stopService() {
        controller.destroy();
    }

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
        FireHomeService service = controller.get();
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

    private FireHomeService service() {
        FireHomeService service = controller.get();
        service.onServiceConnected();
        return service;
    }

    private void window(FireHomeService service, String name) {
        var event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        event.setPackageName(PKG);
        event.setClassName(name);
        event.setEventTime(SystemClock.uptimeMillis());
        service.onAccessibilityEvent(event);
    }

    private void waitFor(long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS);
    }

    private void assertHome(FireHomeService service) {
        Intent launched = shadowOf(service).getNextStartedActivity();
        assertNotNull(launched);
        assertEquals(HomeActivity.class.getName(), launched.getComponent().getClassName());
        assertTrue((launched.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test public void lastPressInBurstGetsOneRecoveryEvenWhenFirstLaunchWasLost() {
        var service = service();
        window(service, HOME);
        assertHome(service);
        for (int i = 0; i < 12; i++) {
            waitFor(60);
            window(service, HOME);
        }
        assertNull(shadowOf(service).getNextStartedActivity());
        waitFor(300);
        assertHome(service);
        waitFor(1000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void windowCanArriveBeforePauseAndResumeCancelsRetries() {
        var service = service();
        FireHomeService.setInFront(true);
        window(service, HOME);
        assertNull(shadowOf(service).getNextStartedActivity());
        FireHomeService.setInFront(false);
        waitFor(300);
        assertHome(service);
        FireHomeService.setInFront(true);
        FireHomeService.setInFront(false);
        window(service, HOME);
        assertHome(service);
        FireHomeService.setInFront(true);
        FireHomeService.setInFront(false);
        waitFor(500);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void settingsBackAndSleepCancelRecovery() {
        var service = service();
        window(service, HOME);
        assertHome(service);
        window(service, PKG + ".ui.MainSettingsActivity");
        waitFor(500);
        assertNull(shadowOf(service).getNextStartedActivity());
        window(service, HOME);
        assertHome(service);
        FireHomeService.allowStockHome();
        window(service, HOME);
        waitFor(2600);
        assertNull(shadowOf(service).getNextStartedActivity());
        window(service, HOME);
        assertHome(service);
        service.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        waitFor(500);
        assertNull(shadowOf(service).getNextStartedActivity());
        window(service, HOME);
        assertHome(service);
    }

    @Test @Config(sdk = {30, 35})
    public void homeOnAnUnchangedWindowCanStillReturnToKanso() {
        var service = service();
        Intent dialogs = new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        service.sendBroadcast(dialogs.putExtra("reason", "recentapps"));
        waitFor(100);
        assertNull(shadowOf(service).getNextStartedActivity());
        service.sendBroadcast(dialogs.putExtra("reason", "homekey"));
        waitFor(100);
        assertHome(service);
        service.onUnbind(new Intent());
        service.sendBroadcast(dialogs);
        waitFor(500);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void rebindRestoresHomeWithoutReplayingStaleEvents() {
        var service = service();
        window(service, HOME);
        assertHome(service);
        service.onUnbind(new Intent());
        waitFor(500);
        assertNull(shadowOf(service).getNextStartedActivity());
        service.onServiceConnected();
        waitFor(500);
        assertNull(shadowOf(service).getNextStartedActivity());
        service.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS).putExtra("reason", "homekey"));
        waitFor(100);
        assertHome(service);
    }

    @Test public void bootBeforeBindingWaitsForAnEnabledService() {
        var service = controller.get();
        new FireHomeService.Boot().onReceive(service, new Intent(Intent.ACTION_BOOT_COMPLETED));
        waitFor(3000);
        assertNull(shadowOf(service).getNextStartedActivity());
        service.onServiceConnected();
        assertHome(service);
    }

    @Test public void earlyLockedWindowDoesNotConsumeTheBootHandoff() {
        var service = service();
        var lock = shadowOf(service.getSystemService(KeyguardManager.class));
        lock.setKeyguardLocked(true);
        window(service, HOME);
        waitFor(500);
        assertNull(shadowOf(service).getNextStartedActivity());
        lock.setKeyguardLocked(false);
        new FireHomeService.Boot().onReceive(service, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertHome(service);
    }

    @Test public void bootAfterBindingDoesNotDependOnAnotherWindowEvent() {
        var service = service();
        var receiver = new FireHomeService.Boot();
        receiver.onReceive(service, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertHome(service);
        FireHomeService.setInFront(true);
        FireHomeService.setInFront(false);
        receiver.onReceive(service, new Intent(Intent.ACTION_BOOT_COMPLETED));
        waitFor(500);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void lateEnableDoesNotReplayAnOldBoot() {
        var service = controller.get();
        new FireHomeService.Boot().onReceive(service, new Intent(Intent.ACTION_BOOT_COMPLETED));
        waitFor(61_000);
        service.onServiceConnected();
        waitFor(500);
        assertNull(shadowOf(service).getNextStartedActivity());
    }
}
