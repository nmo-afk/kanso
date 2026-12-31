package dev.kanso.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Native, slow-moving monochrome backdrop; no video, wake lock, or frame allocations. */
final class AmbientView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final RadialGradient[] waves = {
        glow(0xA500408D), glow(0x840055A8), glow(0x70002562)
    };
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface normal = Typeface.create("sans-serif", Typeface.NORMAL);
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.UK);
    private final SimpleDateFormat date = new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.UK);
    private final long start = SystemClock.elapsedRealtime();
    private final Weather weather;
    private long minute = Long.MIN_VALUE;
    private String timeText = "", dateText = "";

    AmbientView(Context context) {
        super(context);
        weather = new Weather(context);
        setContentDescription(context.getString(R.string.ambient));
    }

    private static RadialGradient glow(int color) {
        return new RadialGradient(0, 0, 1, new int[]{color, (color & 0x00FFFFFF) | (((color >>> 24) / 3) << 24), color & 0x00FFFFFF},
                new float[]{0, .38f, 1}, Shader.TileMode.CLAMP);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        weather.start(this::invalidate);
    }

    @Override protected void onDetachedFromWindow() {
        weather.stop();
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        double phase = (SystemClock.elapsedRealtime() - start) * Math.PI / 60000;
        c.drawColor(getContext().getColor(R.color.midnight));
        wave(c, 0, w * (.23f + .065f * sin(phase)), h * (.22f + .10f * sin(phase + .8)),
                w * .76f, h * .59f, 19);
        wave(c, 1, w * (.51f + .075f * sin(phase + 1.8)), h * (.69f + .07f * sin(phase)),
                w * .68f, h * .22f, -20);
        wave(c, 2, w * (.88f + .05f * sin(phase + 3)), h * .78f,
                w * .52f, h * .62f, -18);

        long now = System.currentTimeMillis();
        if (now / 60000 != minute) {
            minute = now / 60000;
            clock.setTimeZone(TimeZone.getDefault());
            date.setTimeZone(TimeZone.getDefault());
            Date instant = new Date(now);
            timeText = clock.format(instant);
            dateText = date.format(instant);
        }
        String forecast = weather.current(now);
        // Small, continuous drift reduces stationary high-contrast pixels.
        float x = w * (.5f + .012f * sin(phase / 5));
        float y = h * (.5f + .018f * sin(phase / 7));
        float scale = Math.min(w / 16, h / 9);
        line(c, timeText, x, y - scale * .78f, scale * 2.65f, light, Color.WHITE, w * .85f);
        line(c, dateText, x, y + scale * .82f, scale * .48f, normal, 0xFFEAF2F8, w * .86f);
        if (forecast != null) {
            line(c, forecast, x, y + scale * 1.69f, scale * .40f, normal, 0xFFEAF2F8, w * .85f);
            line(c, getContext().getString(R.string.weather_credit), w * .50f, h * .94f,
                    scale * .18f, normal, 0xFFB6C4D4, w * .8f);
        }
        if (isAttachedToWindow() && isShown()) postInvalidateDelayed(100);
    }

    private static float sin(double angle) { return (float)Math.sin(angle); }

    private void wave(Canvas c, int index, float x, float y, float rx, float ry, float angle) {
        matrix.reset();
        matrix.setScale(rx, ry);
        matrix.postRotate(angle);
        matrix.postTranslate(x, y);
        Shader shader = waves[index];
        shader.setLocalMatrix(matrix);
        paint.setColor(Color.WHITE);
        paint.setShader(shader);
        c.drawRect(0, 0, getWidth(), getHeight(), paint);
        paint.setShader(null);
    }

    private void line(Canvas c, String text, float x, float center, float size,
                      Typeface type, int color, float maxWidth) {
        paint.setTypeface(type);
        paint.setTextSize(size);
        float measured = paint.measureText(text);
        if (measured > maxWidth) paint.setTextSize(size * maxWidth / measured);
        paint.setColor(color);
        paint.setTextAlign(Paint.Align.CENTER);
        c.drawText(text, x, center - (paint.ascent() + paint.descent()) / 2, paint);
    }
}
