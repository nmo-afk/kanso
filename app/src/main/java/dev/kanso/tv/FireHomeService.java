package dev.kanso.tv;

import android.accessibilityservice.AccessibilityService;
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

/** Optional Fire TV bridge. The system controls whether the service is enabled. */
public final class FireHomeService extends AccessibilityService {
    static final String AMAZON = "com.amazon.tv.launcher";
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static long stockUntil, bootDeadline;
    private static boolean inFront, connected, bootHandled, launching;

    static void setInFront(boolean visible) {
        inFront = visible;
        if (visible) {
            stockUntil = 0;
            cancel();
        }
    }

    static void allowStockHome() {
        cancel();
        stockUntil = SystemClock.uptimeMillis() + 2500;
    }

    static boolean isHome(CharSequence pkg, CharSequence screen) {
        if (!AMAZON.equals(String.valueOf(pkg))) return false;
        String name = String.valueOf(screen);
        return name.equals(AMAZON + ".ui.HomeActivity_vNext")
            || name.equals(AMAZON + ".ui.HomeActivity");
    }

    // Boot and accessibility binding can arrive in either order. Only a bound service opts in.
    public static final class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) || bootHandled) return;
            bootDeadline = SystemClock.elapsedRealtime() + 60_000;
            if (connected) requestHome(context);
        }
    }

    private final BroadcastReceiver signals = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                cancel();
            } else if (Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(intent.getAction())
                    && "homekey".equals(intent.getStringExtra("reason"))) {
                // Pressing Home on an already visible Amazon Home may not change the window.
                stockUntil = 0;
                requestHome(context);
            }
        }
    };

    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag") // API 25–32 use a signature permission below.
    @Override protected void onServiceConnected() {
        if (connected) return;
        IntentFilter filter = new IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(signals, filter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(signals, filter, android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE, null);
        connected = true;
        if (!bootHandled && SystemClock.elapsedRealtime() < bootDeadline) requestHome(this);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || !AMAZON.equals(String.valueOf(event.getPackageName()))
                || SystemClock.uptimeMillis() - event.getEventTime() > 1500) return;
        if (isHome(event.getPackageName(), event.getClassName())) requestHome(this);
        else cancel(); // Never pull the user out of Settings, Search or a dialog.
    }

    private static void cancel() {
        main.removeCallbacksAndMessages(null);
        launching = false;
        bootHandled = true;
    }

    // React immediately, then check once after the last event. Fire OS may report
    // Home before Kanso pauses, or take the foreground back during a burst.
    private static void requestHome(Context context) {
        if (SystemClock.uptimeMillis() < stockUntil) return;
        // An early window can arrive while the TV is still locked. Keep the boot
        // handoff available until boot completes or Kanso actually resumes.
        if (bootDeadline != 0) bootHandled = true;
        main.removeCallbacksAndMessages(null);
        if (!inFront && !launching) {
            launching = true;
            open(context);
        }
        Context app = context.getApplicationContext();
        main.postDelayed(() -> {
            launching = false;
            if (!inFront) open(app);
        }, 240);
    }

    private static void open(Context context) {
        if (!context.getSystemService(PowerManager.class).isInteractive()
                || context.getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
        try {
            context.startActivity(new Intent(context, HomeActivity.class)
                    .setAction(Intent.ACTION_MAIN)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (ActivityNotFoundException | SecurityException ignored) {
            // Fire OS can decline a background launch. Leave stock Home usable.
        }
    }

    @Override public void onInterrupt() { cancel(); }

    @Override public boolean onUnbind(Intent intent) {
        disconnect();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        disconnect();
        super.onDestroy();
    }

    private void disconnect() {
        if (connected) unregisterReceiver(signals);
        connected = false;
        cancel();
    }
}
