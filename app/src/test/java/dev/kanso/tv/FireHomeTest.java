package dev.kanso.tv;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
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
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAccessibilityService;
import org.robolectric.shadows.ShadowBuild;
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
        FireHomeService service = service();
        var event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        event.setPackageName(PKG);
        event.setClassName(HOME);
        event.setEventTime(SystemClock.uptimeMillis());
        service.onAccessibilityEvent(event);
        assertEquals(HomeActivity.class.getName(), shadowOf(service).getNextStartedActivity().getComponent().getClassName());
        service.onAccessibilityEvent(event);
        assertNull(shadowOf(service).getNextStartedActivity());
        SystemClock.sleep(1000);
        FireHomeService.leaveHome();
        playback(service);
        waitFor(4000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    private FireHomeService service() {
        FireHomeService service = controller.get();
        service.onServiceConnected();
        return service;
    }

    private void window(FireHomeService service, String name) {
        event(service, AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, PKG, name, -1);
    }

    private void event(FireHomeService service, int type, String pkg, String name, int id) {
        var event = AccessibilityEvent.obtain(type);
        event.setPackageName(pkg);
        event.setClassName(name);
        event.setEventTime(SystemClock.uptimeMillis());
        ReflectionHelpers.setField(event, "mSourceWindowId", id);
        service.onAccessibilityEvent(event);
    }

    private void focus(FireHomeService service, int id) {
        event(service, AccessibilityEvent.TYPE_VIEW_FOCUSED, PKG, "android.view.View", id);
    }

    private void playback(FireHomeService service) {
        event(service, AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, "example.player", "VideoActivity", 57);
    }

    private void settledHome() {
        FireHomeService.setInFront(true);
        FireHomeService.homeFocus(true);
        waitFor(550);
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

    @Test public void repeatedHomeCoalescesThenStopsAfterThreeRetries() {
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
        waitFor(650);
        assertHome(service);
        waitFor(1200);
        assertHome(service);
        waitFor(10000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void windowCanArriveBeforePauseAndStableFocusCancelsRetries() {
        var service = service();
        FireHomeService.setInFront(true);
        window(service, HOME);
        assertNull(shadowOf(service).getNextStartedActivity());
        FireHomeService.setInFront(false);
        waitFor(300);
        assertHome(service);
        settledHome();
        FireHomeService.setInFront(false);
        window(service, HOME);
        assertHome(service);
        settledHome();
        FireHomeService.setInFront(false);
        waitFor(3000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void settingsAndSleepCancelRecovery() {
        var service = service();
        window(service, HOME);
        assertHome(service);
        window(service, PKG + ".ui.MainSettingsActivity");
        waitFor(500);
        assertNull(shadowOf(service).getNextStartedActivity());
        window(service, HOME);
        assertHome(service);
        FireHomeService.leaveHome();
        FireHomeService.awaitSystemSettings();
        window(service, HOME);
        window(service, PKG + ".ui.MainSettingsActivity");
        waitFor(2600);
        assertNull(shadowOf(service).getNextStartedActivity());
        window(service, HOME);
        assertHome(service);
        service.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        waitFor(500);
        assertNull(shadowOf(service).getNextStartedActivity());
        window(service, HOME);
        assertNull(shadowOf(service).getNextStartedActivity());
        service.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));
        waitFor(550);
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
        settledHome();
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

    @Test public void transientResumeAndFireTvHintDoNotLoseTheLastPress() {
        var service = service();
        window(service, HOME);
        assertHome(service);
        FireHomeService.setInFront(true);
        FireHomeService.homeFocus(true);
        waitFor(320);
        FireHomeService.setInFront(false);
        event(service, AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, "com.amazon.aca", "Hint", 9);
        window(service, "android.view.View");
        waitFor(600);
        assertHome(service);
        settledHome();
        FireHomeService.setInFront(false);
        waitFor(5000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void newPressJustBeforeFocusSettlesGetsAFastRetry() {
        var service = service();
        window(service, HOME);
        assertHome(service);
        FireHomeService.setInFront(true);
        FireHomeService.homeFocus(true);
        waitFor(470);
        window(service, HOME);
        waitFor(80);
        FireHomeService.setInFront(false);
        waitFor(175);
        assertHome(service);
    }

    @Test public void staleWindowAndEventsAfterUnbindingCannotReopenKanso() {
        var service = service();
        var stale = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        stale.setPackageName(PKG);
        stale.setClassName(HOME);
        stale.setEventTime(SystemClock.uptimeMillis());
        waitFor(1600);
        service.onAccessibilityEvent(stale);
        service.onUnbind(new Intent());
        window(service, HOME);
        waitFor(5000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test @Config(sdk = {30, 35})
    public void focusRecoversAnUnchangedHomeEvenWithTheSourceRedacted() {
        var service = service();
        focus(service, -1);
        assertNull(shadowOf(service).getNextStartedActivity());
        window(service, HOME);
        assertHome(service);
        waitFor(3000);
        for (int i = 0; i < 3; i++) assertHome(service);
        focus(service, -1);
        assertHome(service);
        window(service, PKG + ".ui.SearchActivity");
        focus(service, -1);
        waitFor(5000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    // Robolectric has no system accessibility connection to retain dynamic subscriptions.
    @Implements(AccessibilityService.class)
    public static class BoundService extends ShadowAccessibilityService {
        private AccessibilityServiceInfo info;
        @Implementation protected void setServiceInfo(AccessibilityServiceInfo value) { info = value; }
        @Implementation protected AccessibilityServiceInfo getServiceInfo() { return info; }
    }

    @Test @Config(shadows = BoundService.class)
    public void focusOnlyAppliesToTheKnownHomeUntilAnotherWindowOpens() {
        var service = service();
        var info = new AccessibilityServiceInfo();
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        service.setServiceInfo(info);
        event(service, AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, PKG, HOME, 22);
        assertHome(service);
        assertTrue((service.getServiceInfo().eventTypes & AccessibilityEvent.TYPE_VIEW_FOCUSED) != 0);
        waitFor(3000);
        for (int i = 0; i < 3; i++) assertHome(service);
        focus(service, 23);
        assertNull(shadowOf(service).getNextStartedActivity());
        focus(service, 22);
        assertHome(service);
        playback(service);
        assertEquals(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, service.getServiceInfo().eventTypes);
        focus(service, 22);
        waitFor(4000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void appLaunchSearchAndQuickSettingsCancelTheWholeBurst() {
        var service = service();
        window(service, HOME);
        assertHome(service);
        FireHomeService.leaveHome();
        waitFor(2500);
        window(service, HOME);
        assertHome(service);
        event(service, AccessibilityEvent.TYPE_VIEW_FOCUSED, PKG, "android.widget.EditText", -1);
        waitFor(2500);
        window(service, HOME);
        assertHome(service);
        event(service, AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, "com.amazon.tv.settings.v2",
                "com.amazon.tv.settings.v2.hud.HudActivity", 29);
        waitFor(5000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void failedSettingsHandoffRecoversOnTheSameHomeWindow() {
        var service = service();
        FireHomeService.awaitSystemSettings();
        window(service, HOME);
        waitFor(1900);
        focus(service, -1);
        assertNull(shadowOf(service).getNextStartedActivity());
        waitFor(610);
        assertHome(service);
        settledHome();
        FireHomeService.setInFront(false);
        focus(service, -1);
        waitFor(3500);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void explicitHomeOverridesPendingSystemSettings() {
        var service = service();
        FireHomeService.awaitSystemSettings();
        window(service, HOME);
        assertNull(shadowOf(service).getNextStartedActivity());
        service.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS).putExtra("reason", "homekey"));
        waitFor(50);
        assertHome(service);
        settledHome();
        FireHomeService.setInFront(false);
        playback(service);
        waitFor(3000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void appExitToStockHomeNeedsNoHomeKeyOrSecondWindow() {
        var service = service();
        settledHome();
        FireHomeService.leaveHome();
        FireHomeService.setInFront(false);
        playback(service);
        window(service, HOME);
        assertHome(service);
        settledHome();
        waitFor(4000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void wakeDoesNotInterruptPlaybackEvenWhenHomeAppearedDuringStandby() {
        var service = service();
        service.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        waitFor(50);
        window(service, HOME);
        service.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));
        waitFor(250);
        playback(service);
        waitFor(5000);
        assertNull(shadowOf(service).getNextStartedActivity());
        service.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        service.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));
        waitFor(3000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void aftkmBindingCanRecoverBeforeBootBroadcastWithoutANewWindow() {
        ShadowBuild.setModel("AFTKM");
        var service = service();
        waitFor(550);
        assertHome(service);
        settledHome();
        FireHomeService.setInFront(false);
        new FireHomeService.Boot().onReceive(service, new Intent(Intent.ACTION_BOOT_COMPLETED));
        waitFor(4000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void bindingDuringBootYieldsToAnExistingApp() {
        ShadowBuild.setModel("AFTKM");
        var service = service();
        playback(service);
        waitFor(1000);
        new FireHomeService.Boot().onReceive(service, new Intent(Intent.ACTION_BOOT_COMPLETED));
        waitFor(3000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void ordinaryReconnectionDoesNotLaunchOverTheCurrentApp() {
        ShadowBuild.setModel("AFTKM");
        waitFor(91000);
        var service = service();
        waitFor(5000);
        assertNull(shadowOf(service).getNextStartedActivity());
    }

    @Test public void lockedAtBootStillStartsAfterUnlockWithoutAWindowChange() {
        var service = service();
        var lock = shadowOf(service.getSystemService(KeyguardManager.class));
        lock.setKeyguardLocked(true);
        new FireHomeService.Boot().onReceive(service, new Intent(Intent.ACTION_BOOT_COMPLETED));
        waitFor(1300);
        assertNull(shadowOf(service).getNextStartedActivity());
        lock.setKeyguardLocked(false);
        waitFor(1800);
        assertHome(service);
    }
}
