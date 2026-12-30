package dev.kanso.tv;

import static org.junit.Assert.*;

import org.junit.Test;

public class BackdropTest {
    @Test public void midnightRemainsVisibleAndEachColorFadesSmoothly() {
        int base = 0xff101b2b;
        int[] pixels = Backdrop.shades(base);
        int midnight = 0, peak = 0, step = 0;
        for (int i = 0; i < pixels.length; i++) {
            int color = pixels[i];
            if (color == base) midnight++;
            peak = Math.max(peak, color & 255);
            if (i % Backdrop.WIDTH != 0) step = Math.max(step, delta(color, pixels[i-1]));
            if (i >= Backdrop.WIDTH) step = Math.max(step, delta(color, pixels[i-Backdrop.WIDTH]));
        }
        assertTrue(midnight > pixels.length / 5);
        assertTrue(peak >= 80 && peak < 100);
        assertTrue(step <= 2);
    }

    private int delta(int a, int b) {
        int max = 0;
        for (int shift = 0; shift < 24; shift += 8)
            max = Math.max(max, Math.abs(((a >> shift) & 255) - ((b >> shift) & 255)));
        return max;
    }
}
