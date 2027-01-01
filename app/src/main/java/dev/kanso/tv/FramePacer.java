package dev.kanso.tv;

/** Chooses whole display intervals. Use timestamps for motion regardless of cadence. */
final class FramePacer {
    private static final long SECOND = 1_000_000_000L;
    private final long interval;
    private long last = -1, sampleStart;
    private int samples;
    private boolean halfRate;

    FramePacer(float refreshHz) {
        if (!(refreshHz >= 20 && refreshHz <= 240)) refreshHz = 60;
        int divisor = (int)Math.ceil(refreshHz / 60.5);
        interval = Math.round(SECOND * (double)divisor / refreshHz);
    }

    boolean due(long vsync) {
        long elapsed = vsync - last;
        if (last < 0 || elapsed > SECOND) {
            sampleStart = last = vsync;
            samples = 0;
            return true;
        }
        // Allow a fraction of a refresh for timestamp jitter, including 59.94 Hz output.
        long target = halfRate ? interval * 2 : interval;
        if (elapsed < target - interval / 4) return false;
        last = vsync;
        // Don't punish an isolated slow frame. If more than 15% of slots were missed
        // over three seconds, hold the lower rate until the next visible session.
        if (!halfRate && interval < SECOND / 45) {
            samples++;
            long window = vsync - sampleStart;
            if (window >= 3 * SECOND) {
                halfRate = samples * interval < window * .85;
                sampleStart = vsync;
                samples = 0;
            }
        }
        return true;
    }
}
