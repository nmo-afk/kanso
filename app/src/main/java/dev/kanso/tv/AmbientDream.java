package dev.kanso.tv;

import android.service.dreams.DreamService;

/** System owns the idle timeout, wake input, playback exclusions and sleep. */
public final class AmbientDream extends DreamService {
    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        FireHomeService.leaveHome();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(false);
        setContentView(new AmbientView(this));
    }
}
