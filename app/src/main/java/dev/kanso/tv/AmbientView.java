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
        glow(0xB52D4F78), glow(0x90325171), glow(0x7833445E), glow(0x60233D63)
    };
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface normal = Typeface.create("sans-serif", Typeface.NORMAL);
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.UK);
    private final SimpleDateFormat date = new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.UK);
    private final long start = SystemClock.elapsedRealtime();
    private final Weather weather;
    private final Runnable weatherChanged = this::invalidate;
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private long minute = Long.MIN_VALUE;
    private String timeText = "", dateText = "";

    AmbientView(Context context) {
        super(context);
        weather = Weather.get(context);
        setContentDescription(context.getString(R.string.ambient));
    }

    private static RadialGradient glow(int color) {
        return new RadialGradient(0, 0, 1, new int[]{color, (color & 0x00FFFFFF) | (((color >>> 24) / 3) << 24), color & 0x00FFFFFF},
                new float[]{0, .38f, 1}, Shader.TileMode.CLAMP);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        weather.start(weatherChanged);
    }

    @Override protected void onDetachedFromWindow() {
        weather.stop(weatherChanged);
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
        double phase = (SystemClock.elapsedRealtime() - start) * 2 * Math.PI / 85000;
        c.drawColor(getContext().getColor(R.color.midnight));
        // Layered, curved, moving light in the original midnight-blue palette.
        wave(c, 0, w * (.25f + .21f * sin(phase)), h * (.28f + .17f * sin(phase + .8)),
                w * .82f, h * .53f, -22 + 12 * sin(phase / 2));
        wave(c, 1, w * (.52f + .23f * sin(phase + 1.8)), h * (.66f + .19f * sin(phase)),
                w * .73f, h * .31f, -20 + 15 * sin(phase + .9));
        wave(c, 2, w * (.85f + .16f * sin(phase + 3)), h * (.70f + .19f * sin(phase + 2)),
                w * .65f, h * .66f, 18);
        wave(c, 3, w * (.50f + .23f * sin(phase + 4)), h * (.09f + .15f * sin(phase + 2.8)),
                w * .76f, h * .22f, 13);

        long now = System.currentTimeMillis();
        if (now / 60000 != minute) {
            minute = now / 60000;
            clock.setTimeZone(TimeZone.getDefault());
            date.setTimeZone(TimeZone.getDefault());
            Date instant = new Date(now);
            timeText = clock.format(instant);
            dateText = date.format(instant);
        }
        Weather.Reading forecast = weather.current(now);
        // Move the whole text group, including attribution, rather than just the background.
        float x = w * (.5f + .085f * sin(phase / 2.2));
        float y = h * (.48f + .065f * sin(phase / 2.7 + .5));
        float scale = Math.min(w / 16, h / 9);
        line(c, timeText, x, y - scale * .78f, scale * 2.65f, light, 0xFFE4ECF7, w * .74f);
        line(c, dateText, x, y + scale * .82f, scale * .48f, normal, 0xFFD6E1EF, w * .74f);
        if (forecast != null) {
            float iconSize = scale * .53f, gap = scale * .15f;
            paint.setTypeface(normal); paint.setTextSize(scale * .40f);
            float textWidth = paint.measureText(forecast.text);
            float left = x - (textWidth + gap + iconSize) / 2;
            float weatherY = y + scale * 1.64f;
            WeatherIcon.draw(c, left, weatherY - iconSize / 2, iconSize, forecast.code, forecast.day, iconPaint, 0xFFD6E1EF);
            line(c, forecast.text, left + iconSize + gap + textWidth / 2, weatherY, scale * .40f, normal, 0xFFD6E1EF, w * .68f);
            line(c, getContext().getString(R.string.weather_credit), x, y + scale * 2.13f,
                    scale * .18f, normal, 0xFFB6C4D4, w * .70f);
        }
        if (isAttachedToWindow() && isShown()) postInvalidateDelayed(66);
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
