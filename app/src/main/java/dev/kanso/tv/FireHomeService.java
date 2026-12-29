package dev.kanso.tv;

import android.accessibilityservice.AccessibilityService;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

/** Optional Fire TV bridge. The system controls whether the service is enabled. */
public final class FireHomeService extends AccessibilityService {
    static final String AMAZON = "com.amazon.tv.launcher";
    private static long ignoreUntil;
    static boolean inFront;

    static void allowStockHome() {
        ignoreUntil = SystemClock.uptimeMillis() + 2500;
    }

    static boolean isHome(CharSequence pkg, CharSequence screen) {
        if (!AMAZON.equals(String.valueOf(pkg))) return false;
        String name = String.valueOf(screen);
        return name.equals(AMAZON + ".ui.HomeActivity_vNext")
            || name.equals(AMAZON + ".ui.HomeActivity");
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || !isHome(event.getPackageName(), event.getClassName()) || inFront) return;
        long now = SystemClock.uptimeMillis();
        if (now < ignoreUntil || now - event.getEventTime() > 1500) return;
        ignoreUntil = now + 650;
        try {
            startActivity(new Intent(this, HomeActivity.class)
                    .setAction(Intent.ACTION_MAIN)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } catch (ActivityNotFoundException | SecurityException ignored) {
            // Fire OS can decline a background launch. Leave stock Home usable.
        }
    }

    @Override public void onInterrupt() {}
}
