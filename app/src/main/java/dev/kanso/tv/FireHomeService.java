package dev.kanso.tv;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

import java.lang.ref.WeakReference;

/** Optional Fire TV bridge. All callbacks, including those from HomeActivity, run on main. */
public final class FireHomeService extends AccessibilityService {
    static final String AMAZON = "com.amazon.tv.launcher";
    private static final long EARLY_BOOT = 90_000;
    private static final int MAX_RECOVERY_MS = 4500;
    private static final int[] RETRIES = {240, 660, 1200}; // successive delays in one recovery
    private static WeakReference<FireHomeService> active = new WeakReference<>(null);
    private static long bootDeadline;
    private static boolean inFront, bootHandled;

    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean asleep, amazonHome, hasFocus;
    private int homeWindow = -1;
    private int retry = -1, unlockChecks;
    private long firstRequest, settingsUntil;

    static void setInFront(boolean visible) {
        inFront = visible;
        if (visible) {
            FireHomeService service = active.get();
            if (service != null) service.settingsUntil = 0;
            bootHandled = true;
        } else homeFocus(false);
    }

    // Amazon can take Home back just after Kanso resumes. Wait for stable focus.
    static void homeFocus(boolean focused) {
        FireHomeService service = active.get();
        if (service != null) {
            service.hasFocus = focused;
            service.main.removeCallbacks(service.settled);
            if (focused) service.main.postDelayed(service.settled, 500);
        }
    }

    private final Runnable settled = () -> {
        if (inFront) leaveHome();
    };

    // Called before starting an app, Settings or an uninstall dialog, even before its window exists.
    static void leaveHome() {
        bootHandled = true;
        FireHomeService service = active.get();
        if (service != null) service.clear();
    }

    // Only the generic system Settings fallback can legitimately bounce via Amazon Home.
    static void awaitSystemSettings() {
        FireHomeService service = active.get();
        if (service != null) service.settingsUntil = SystemClock.uptimeMillis() + 2500;
    }

    static boolean isHome(CharSequence pkg, CharSequence screen) {
        if (!AMAZON.equals(String.valueOf(pkg))) return false;
        String name = String.valueOf(screen);
        return name.equals(AMAZON + ".ui.HomeActivity_vNext")
            || name.equals(AMAZON + ".ui.HomeActivity");
    }

    public static final class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) || bootHandled) return;
            bootDeadline = SystemClock.elapsedRealtime() + 60_000;
            FireHomeService service = active.get();
            if (service != null) service.startup();
        }
    }

    private boolean bootPending() {
        return !bootHandled && SystemClock.elapsedRealtime() < bootDeadline;
    }

    private void startup() {
        if (!bootPending() || inFront || asleep) return;
        if (ready()) requestHome();
        else if (unlockChecks < 3) {
            // Some sticks clear the lock without reporting USER_PRESENT.
            main.removeCallbacks(wake);
            main.postDelayed(wake, 1000L << unlockChecks++);
        }
    }

    private final Runnable wake = () -> {
        if (bootPending()) startup();
        else if (amazonHome) requestHome();
    };

    private final BroadcastReceiver signals = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                asleep = true;
                stopChecks();
            } else if (Intent.ACTION_SCREEN_ON.equals(action) || Intent.ACTION_USER_PRESENT.equals(action)) {
                asleep = false;
                // Let playback or a real app resume first. Waking alone is not a Home request.
                main.removeCallbacks(wake);
                if (amazonHome || bootPending()) main.postDelayed(wake, 500);
            } else if (Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(action)
                    && "homekey".equals(intent.getStringExtra("reason"))) {
                settingsUntil = 0;
                main.removeCallbacks(wake);
                requestHome();
            }
        }
    };

    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag") // API 25–32 use a signature permission below.
    @Override protected void onServiceConnected() {
        if (active.get() == this) return;
        IntentFilter filter = new IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(signals, filter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(signals, filter, android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE, null);
        active = new WeakReference<>(this);
        asleep = false;
        if (bootPending()) startup();
        else if (!bootHandled && bootDeadline == 0 && Build.MODEL.startsWith("AFT")
                && SystemClock.elapsedRealtime() < EARLY_BOOT) {
            // Amazon Home may already be visible, long before BOOT_COMPLETED is delivered.
            bootDeadline = EARLY_BOOT;
            main.postDelayed(this::startup, 500);
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || active.get() != this || event.getPackageName() == null
                || SystemClock.uptimeMillis() - event.getEventTime() > 1500) return;
        boolean amazon = AMAZON.contentEquals(event.getPackageName());
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_FOCUSED) {
            // Android 11 strips the source window ID without screen-reading privileges.
            // Only use focus after a confirmed Home transition with no intervening app.
            if (!amazon || !amazonHome || homeWindow != event.getWindowId()) return;
            String view = String.valueOf(event.getClassName());
            if (view.endsWith("EditText") || view.contains("Search")) leaveHome();
            else if (!inFront && retry < 0) requestHome();
            return;
        }
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        String pkg = String.valueOf(event.getPackageName());
        String name = String.valueOf(event.getClassName());
        if (getPackageName().equals(pkg)) return; // HomeActivity reports actual focus.
        if (isHome(pkg, name)) {
            trackHome(true);
            homeWindow = event.getWindowId();
            requestHome();
            return;
        }
        // Keep a pending handoff through transient hints, the boot splash and same-window pane changes.
        if ("android.widget.Toast".equals(name) || "com.amazon.aca".equals(pkg)
                || ("com.amazon.tv.settings.v2".equals(pkg) && name.endsWith(".FallbackHome"))) return;
        if (amazon && amazonHome && homeWindow == event.getWindowId()
                && (name.equals("android.view.View") || name.equals("android.widget.FrameLayout"))) return;
        leaveHome(); // Another app, Settings, Search, quick controls or a dialog.
    }

    private void trackHome(boolean visible) {
        if (visible == amazonHome) return;
        amazonHome = visible;
        // Subscribe to the extra focus signal only while Amazon Home is the last known screen.
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        if (visible) info.eventTypes |= AccessibilityEvent.TYPE_VIEW_FOCUSED;
        else info.eventTypes &= ~AccessibilityEvent.TYPE_VIEW_FOCUSED;
        setServiceInfo(info);
    }

    private void stopChecks() {
        main.removeCallbacksAndMessages(null);
        retry = -1;
    }

    private void clear() {
        stopChecks();
        settingsUntil = 0;
        trackHome(false);
        homeWindow = -1;
    }

    private boolean ready() {
        return !asleep && getSystemService(PowerManager.class).isInteractive()
                && !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private void requestHome() {
        long now = SystemClock.uptimeMillis();
        if (!ready()) return;
        if (now < settingsUntil) {
            // Keep the confirmed window. If Settings never appears, recover even when
            // Fire OS reuses Home without another accessibility event or Home broadcast.
            main.removeCallbacks(wake);
            main.postAtTime(wake, settingsUntil);
            return;
        }
        if (retry < 0) {
            firstRequest = now;
            retry = 0;
            if (!inFront) open();
        }
        // A new Home event just before onPause supersedes an earlier focus confirmation.
        if (inFront && hasFocus) homeFocus(true);
        scheduleCheck(RETRIES[0]);
    }

    private void scheduleCheck(int delay) {
        main.removeCallbacks(check);
        // Both a retry count and an absolute ceiling protect against noisy launchers.
        main.postAtTime(check, Math.min(firstRequest + MAX_RECOVERY_MS, SystemClock.uptimeMillis() + delay));
    }

    private final Runnable check = new Runnable() {
        @Override public void run() {
            long elapsed = SystemClock.uptimeMillis() - firstRequest;
            if (elapsed < MAX_RECOVERY_MS + 500 && !inFront && ready()) open();
            if (++retry < RETRIES.length && elapsed < MAX_RECOVERY_MS) scheduleCheck(RETRIES[retry]);
            else retry = -1;
        }
    };

    private void open() {
        try {
            startActivity(new Intent(this, HomeActivity.class)
                    .setAction(Intent.ACTION_MAIN)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (ActivityNotFoundException | SecurityException ignored) {
            // Fire OS can decline a background launch. Leave stock Home usable.
        }
    }

    @Override public void onInterrupt() { clear(); }

    @Override public boolean onUnbind(Intent intent) {
        disconnect();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        disconnect();
        super.onDestroy();
    }

    private void disconnect() {
        if (active.get() == this) {
            unregisterReceiver(signals);
            active.clear();
        }
        clear();
    }
}
