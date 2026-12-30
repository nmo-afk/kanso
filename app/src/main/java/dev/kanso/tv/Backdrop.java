package dev.kanso.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;

/** A static, softly shaded version of Kanso's original midnight blue. */
final class Backdrop {
    static final int WIDTH = 512, HEIGHT = 288;

    static BitmapDrawable create(Context context) {
        int[] pixels = shades(context.getColor(R.color.midnight));
        Bitmap image = Bitmap.createBitmap(pixels, WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        BitmapDrawable drawable = new BitmapDrawable(context.getResources(), image);
        drawable.setFilterBitmap(true);
        return drawable;
    }

    static int[] shades(int base) {
        int[] pixels = new int[WIDTH * HEIGHT];
        int noise = 127;
        for (int i = 0; i < WIDTH; i++) {
            float x = i / (float)WIDTH;
            float curve = .16f * (float)Math.sin(6.6f * x - .9f);
            for (int j = 0; j < HEIGHT; j++) {
                float y = j / (float)HEIGHT;
                float light = .78f * glow((x - .17f) * 1.45f, (y - .15f - curve) * 2.05f)
                        + glow((x - .78f) * 1.45f, (y - .85f - curve) * 2.1f)
                        + .44f * glow(x * 2.3f, (y - .96f) * 2f);
                // Dither between adjacent shades before TV scaling to prevent visible steps.
                noise = noise * 1664525 + 1013904223;
                float d = (noise >>> 24) / 256f;
                pixels[j * WIDTH + i] = base + ((int)(light * 8 + d) << 16)
                        + ((int)(light * 26 + d) << 8) + (int)(light * 50 + d);
            }
        }
        return pixels;
    }

    private static float glow(float x, float y) {
        float t = Math.max(0, 1 - x * x - y * y);
        float soft = t * t * t;
        return soft * soft;
    }
}
