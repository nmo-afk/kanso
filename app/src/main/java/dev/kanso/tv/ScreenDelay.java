package dev.kanso.tv;

import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.content.Intent;
import android.provider.Settings;

import java.util.LinkedHashMap;
import java.util.Map;

/** Fire OS starts the dream. Delaying inside AmbientDream would already pause Onibi. */
final class ScreenDelay {
    static final int ACCESS_REQUEST = 501;
    static final int TARGET_MS = 5 * 60_000;
    private static final String KEY = Settings.System.SCREEN_OFF_TIMEOUT;
    private final HomeActivity host;

    ScreenDelay(HomeActivity host) {
        this.host = host;
    }

    private int read() {
        try {
            return Settings.System.getInt(host.getContentResolver(), KEY, -1);
        } catch (SecurityException unavailable) {
            return -1;
        }
    }

    private String duration(int ms) {
        if (ms < 0) return host.getString(R.string.delay_unknown);
        if (ms > 86_400_000) return host.getString(R.string.delay_long);
        boolean minutes = ms % 60_000 == 0;
        int count = minutes ? ms / 60_000 : ms / 1000;
        return host.getResources().getQuantityString(
                minutes ? R.plurals.delay_minutes : R.plurals.delay_seconds, count, count);
    }

    void show() {
        render(false, false);
    }

    private void render(boolean adb, boolean failed) {
        int current = read();
        String title = host.getString(R.string.delay_title, duration(current));
        String message;
        Map<Integer, Runnable> choices = new LinkedHashMap<>();
        if (current == TARGET_MS) {
            message = host.getString(R.string.delay_ready);
            choices.put(R.string.done, () -> {});
        } else if (adb) {
            message = host.getString(R.string.delay_instructions, "settings put system " + KEY + " " + TARGET_MS);
            if (failed) message = host.getString(R.string.delay_failed) + "\n\n" + message;
            choices.put(R.string.delay_check, () -> render(true, true));
            choices.put(R.string.cancel, () -> {});
        } else {
            message = host.getString(R.string.delay_message) + "\n\n" + host.getString(R.string.delay_permission);
            choices.put(R.string.delay_set, () -> apply(true));
            choices.put(R.string.delay_adb, () -> render(true, false));
            choices.put(R.string.cancel, () -> {});
        }
        host.showMenu(new Options(host, title, message, choices));
    }

    void afterPermission() {
        // Settings can return RESULT_CANCELED even when access was granted. Check directly once.
        apply(false);
    }

    @SuppressWarnings("deprecation")
    private void apply(boolean mayRequest) {
        try {
            if (read() != TARGET_MS) {
                if (Settings.System.canWrite(host)) {
                    Settings.System.putInt(host.getContentResolver(), KEY, TARGET_MS);
                } else if (mayRequest) {
                    FireHomeService.leaveHome();
                    host.startActivityForResult(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.fromParts("package", host.getPackageName(), null)), ACCESS_REQUEST);
                    return;
                }
            }
        } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException blocked) {
            // Some Fire OS versions hide this panel or reject a system setting write.
        }
        // Only show success if Fire OS actually stored the requested value.
        render(true, true);
    }
}
