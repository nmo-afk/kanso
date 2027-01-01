package dev.kanso.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.Display;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Full-size waves behind one independently drifting clock surface. */
final class AmbientView extends View implements Choreographer.FrameCallback {
    private final WaveField waves = new WaveField();
    private final Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface normal = Typeface.create("sans-serif", Typeface.NORMAL);
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.UK);
    private final SimpleDateFormat date = new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.UK);
    private final Weather weather;
    private final Runnable weatherChanged = () -> {
        dirty = true;
        invalidate();
    };
    private Bitmap group;
    private Canvas surface;
    private float unit;
    private long minute = Long.MIN_VALUE;
    private boolean dirty = true;
    private FramePacer pacer;
    private long frameNanos;

    AmbientView(Context context) {
        super(context);
        weather = Weather.get(context);
        text.setTextAlign(Paint.Align.CENTER);
        setContentDescription(context.getString(R.string.ambient));
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (w <= 0 || h <= 0) return;
        waves.resize(h, getContext().getColor(R.color.midnight));
        unit = Math.min(w / 16f, h / 9f);
        text.setShadowLayer(unit * .065f, 0, unit * .012f, 0xAA051429);
        // Reserve the same bounds whether or not a weather reading is available.
        group = Bitmap.createBitmap((int)Math.ceil(unit * 10), (int)Math.ceil(unit * 5),
                Bitmap.Config.ARGB_8888);
        surface = new Canvas(group);
        dirty = true;
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible && pacer == null && isAttachedToWindow()) {
            Display display = getDisplay();
            pacer = new FramePacer(display == null ? 60 : display.getRefreshRate());
            weather.start(weatherChanged);
            Choreographer.getInstance().postFrameCallback(this);
        } else if (!visible) stop();
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    private void stop() {
        if (pacer == null) return;
        Choreographer.getInstance().removeFrameCallback(this);
        pacer = null;
        frameNanos = 0;
        weather.stop(weatherChanged);
    }

    @Override public void doFrame(long frameTimeNanos) {
        if (pacer == null) return;
        if (pacer.due(frameTimeNanos)) {
            frameNanos = frameTimeNanos;
            invalidate();
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (group == null || getWidth() <= 0 || getHeight() <= 0) return;
        // Use a continuous phase across openings to vary which pixels carry bright text.
        double seconds = frameNanos == 0 ? SystemClock.uptimeMillis() * .001 : frameNanos * 1e-9;
        drawFrame(c, seconds, System.currentTimeMillis());
    }

    void drawFrame(Canvas c, double seconds, long now) {
        waves.draw(c, getWidth(), getHeight(), seconds);
        if (dirty || minute != now / 60000) renderGroup(now);
        float x = getWidth() * (.5f + .115f * (float)Math.sin(seconds * .081));
        float y = getHeight() * (.48f + .092f * (float)Math.sin(seconds * .063 + .5));
        // Only one filtered bitmap moves. No line, glyph or icon can snap independently.
        c.drawBitmap(group, x - group.getWidth() * .5f, y - group.getHeight() * .5f, filter);
    }

    private void renderGroup(long now) {
        minute = now / 60000;
        dirty = false;
        group.eraseColor(Color.TRANSPARENT);
        TimeZone zone = TimeZone.getDefault();
        clock.setTimeZone(zone);
        date.setTimeZone(zone);
        Date instant = new Date(now);
        float x = group.getWidth() * .5f, y = group.getHeight() * .5f;
        text.setFontFeatureSettings("tnum");
        line(clock.format(instant), x, y - unit * .78f, 2.65f, light, 0xFFE4ECF7);
        text.setFontFeatureSettings(null);
        line(date.format(instant), x, y + unit * .82f, .48f, normal, 0xFFD6E1EF);
        Weather.Reading forecast = weather.current(now);
        if (forecast != null) {
            float iconSize = unit * .53f, gap = unit * .15f;
            text.setTextSize(unit * .40f);
            float textWidth = text.measureText(forecast.text);
            float left = x - (textWidth + gap + iconSize) / 2;
            float weatherY = y + unit * 1.64f;
            WeatherIcon.draw(surface, left, weatherY - iconSize / 2, iconSize, forecast.code,
                    forecast.day, icon, 0xFFD6E1EF);
            line(forecast.text, x + (iconSize + gap) / 2, weatherY, .40f, normal, 0xFFD6E1EF);
            line(getContext().getString(R.string.weather_credit), x, y + unit * 2.13f,
                    .18f, normal, 0xFFB6C4D4);
        }
    }

    private void line(String value, float x, float center, float size, Typeface type, int color) {
        text.setTypeface(type);
        text.setTextSize(size * unit);
        float measured = text.measureText(value);
        if (measured > 9.5f * unit) text.setTextSize(text.getTextSize() * 9.5f * unit / measured);
        text.setColor(color);
        surface.drawText(value, x, center - (text.ascent() + text.descent()) / 2, text);
    }
}
