package dev.kanso.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

/**
 * Flowing layers of blue light. Each texture describes only the cross-section
 * of a fold. Its geometry and lighting are calculated at the current display
 * size every frame, so no small background image is stretched across the TV.
 */
final class WaveField {
    private static final int COLUMNS = 240, ROWS = 12;
    private static final int SAMPLES = 2048;
    private static final float CREST = .25f;
    private final float[] vertices = new float[(COLUMNS + 1) * (ROWS + 1) * 2];
    private final int[] colors = new int[(COLUMNS + 1) * (ROWS + 1)];
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint base = new Paint(Paint.DITHER_FLAG);
    private final Paint grain = new Paint();
    private final Bitmap silk = profile(true);
    private final Bitmap mist = profile(false);

    WaveField() {
        // Fixed, sub-shade dither breaks up visible steps in blue without temporal shimmer.
        Bitmap noise = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        int[] tile = new int[128 * 128];
        int seed = 61;
        for (int i = 0; i < tile.length; i++) {
            seed = seed * 1664525 + 1013904223;
            int n = seed >>> 28;
            tile[i] = n < 8 ? (n << 24) : ((n - 8) / 3 << 24) | 0xFFFFFF;
        }
        noise.setPixels(tile, 0, 128, 0, 0, 128, 128);
        grain.setShader(new BitmapShader(noise, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
    }

    void resize(int height, int midnight) {
        base.setShader(new LinearGradient(0, 0, 0, height,
                new int[]{0xFF0B2345, 0xFF122C50, midnight, 0xFF0D284F},
                new float[]{0, .30f, .59f, 1}, Shader.TileMode.CLAMP));
    }

    private static double bell(double x, double width) {
        return Math.exp(-x * x / (width * width));
    }

    private static Bitmap profile(boolean near) {
        int[] ramp = new int[SAMPLES];
        for (int i = 0; i < SAMPLES; i++) {
            double v = i / (double) (SAMPLES - 1) - CREST;
            double body = bell(v - .075, v < .075 ? .116 : .30);
            double shine = bell(v, v < 0 ? .009 : .045);
            double rim = bell(v, .0034);
            // Unevenly spaced silk filaments with a second, softer fold in the tail.
            double strand = .5 + .5 * Math.cos(282*v + 2.4*Math.sin(51*v) + 97*v*v);
            double filaments = Math.pow(strand, 5) * bell(v - .14, .17)
                    * (.55 + .45 * Math.sin(65*v + .4));
            double fold = bell(v - .31, .034) + .52 * bell(v - .345, .008);
            double light = near ? .38*shine + .44*rim + .35*filaments + .15*fold
                    : .18*shine + .16*filaments + .12*fold;
            double opacity = (near ? .54 : .65)*body + .65*light + .12*bell(v, .095);
            int a = channel(255 * opacity);
            int r = channel((near ? 22 : 29) + 115*light);
            int g = channel((near ? 89 : 65) + 158*light + body*17);
            int b = channel((near ? 162 : 168) + 124*light + body*25);
            ramp[i] = Color.argb(a, r, g, b);
        }
        return Bitmap.createBitmap(ramp, 1, SAMPLES, Bitmap.Config.ARGB_8888);
    }

    private static int channel(double value) { return Math.min(255, (int)(value + .5)); }

    void draw(Canvas c, int width, int height, double seconds) {
        c.drawRect(0, 0, width, height, base);
        // The banks move in opposite directions; neither follows the clock.
        bank(c, width, height, seconds, false, false);
        bank(c, width, height, seconds, true, false);
        bank(c, width, height, seconds, false, true);
        bank(c, width, height, seconds, true, true);
        c.drawRect(0, 0, width, height, grain);
    }

    private void bank(Canvas c, int w, int h, double t, boolean lower, boolean near) {
        double a = (lower ? -.42 : .49)*t + (lower ? 2.6 : .3);
        double b = (lower ? .31 : -.27)*t + (near ? .5 : 2.75);
        double sway = .06 * Math.sin(.33*t + (lower ? 1.6 : 0));
        for (int i = 0; i <= COLUMNS; i++) {
            double x = i / (double)COLUMNS;
            double swell = 5.7*x + a + .53*Math.sin(3.2*x+b);
            double curl = 9.8*x + b + .43*Math.sin(7*x-a*.72);
            double ridge = (near ? .264 : .21) + sway + .142*Math.sin(swell)
                    + .067*Math.sin(curl) + (near ? .035 : -.119)*Math.cos(4.9*x-a*.63);
            double turn = Math.sin(curl*.77 + a*.64);
            double span = (near ? .54 : .77) + .175*Math.sin(swell - 1.9) + .08*turn;
            double gleam = .5 + .5*Math.sin(8.5*x - .82*a + b);
            // Keep a dimmer channel behind the moving clock and small weather type.
            double edge = Math.min(1, 4.8*(x-.5)*(x-.5));
            double strength = (.60 + .40*gleam) * (.37 + .63*edge);
            for (int row = 0; row <= ROWS; row++) {
                double v = row / (double)ROWS - CREST;
                double y = ridge - span * v * (1 + .38*turn*v);
                int k = row * (COLUMNS + 1) + i;
                vertices[2*k] = (float)(x*w);
                vertices[2*k+1] = (float)((lower ? 1-y : y)*h);
                colors[k] = (channel(strength*255) << 24) | 0xFFFFFF;
            }
        }
        c.drawBitmapMesh(near ? silk : mist, COLUMNS, ROWS, vertices, 0, colors, 0, paint);
    }
}
