package dev.kanso.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;

/** Wide capsule, fixed geometry. Only the focused halo changes over time. */
@android.annotation.SuppressLint("ViewConstructor") // Instantiated only from Java with a tile model.
final class Tile extends View {
    final Catalog.Item item;
    final RectF surface = new RectF();
    final Path mask = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final RectF image = new RectF();
    private final int pearl, slate, sky;
    private final Wall wall;
    private String label;
    private int fill;
    private float labelX, labelY;
    private Catalog.Art art;
    boolean requested;

    Tile(Context context, Wall wall, Catalog.Item item) {
        super(context);
        this.item = item;
        this.wall = wall;
        pearl = context.getColor(R.color.pearl);
        slate = context.getColor(R.color.slate);
        sky = context.getColor(R.color.sky);
        text.setTextAlign(Paint.Align.CENTER);
        setContentDescription(item.label());
        setFocusableInTouchMode(true);

        if (android.os.Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false);
    }

    @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }

    void setArt(Catalog.Art value) {
        art = value;
        if (getWidth() != 0) geometry();
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        float width = Math.min(w * .866f, h * 1.44f);
        float height = width * 9 / 16;
        surface.set((w - width) / 2, (h - height) / 2, (w + width) / 2, (h + height) / 2);
        mask.rewind();
        mask.addRoundRect(surface, height / 2, height / 2, Path.Direction.CW);
        geometry();
    }

    private void geometry() {
        float h = surface.height(), cx = surface.centerX(), cy = surface.centerY();
        boolean solid = art != null && art.background() != Color.TRANSPARENT;
        fill = solid ? art.background() : slate;
        text.setColor(solid ? (Color.luminance(fill) > .18f ? Color.BLACK : Color.WHITE) : pearl);
        if (solid && fitLogoAndName(cx, cy, h)) return;
        text.setTypeface(medium);
        labelX = cx;
        labelY = cy + (item.info() == null || art != null ? .249f * h : 0);
        if (art != null) {
            Bitmap b = art.image();
            float fit = art.banner() ? Math.min(surface.width() / b.getWidth(), h / b.getHeight())
                    : .44f * h / Math.max(b.getWidth(), b.getHeight());
            float x = b.getWidth() * fit / 2, y = b.getHeight() * fit / 2;
            if (!art.banner()) cy -= .108f * h;
            image.set(cx - x, cy - y, cx + x, cy + y);
        }
        float preferred = (item.info() == null ? .153f : .148f) * h;
        text.setTextSize(preferred);
        float room = surface.width() * .73f;
        if (text.measureText(item.label()) > room)
            text.setTextSize(Math.max(.112f * h, preferred * room / text.measureText(item.label())));
        label = TextUtils.ellipsize(item.label(), text, room, TextUtils.TruncateAt.END).toString();
    }

    // Extend the icon's flat color across the capsule. Long names keep the stacked layout.
    private boolean fitLogoAndName(float cx, float cy, float h) {
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextSize(.228f * h);
        float room = surface.width() * .59f;
        float width = text.measureText(item.label());
        if (width > room) {
            float size = text.getTextSize() * room / width;
            if (size < .145f * h) return false;
            text.setTextSize(size);
            width = text.measureText(item.label());
        }
        float x = cx - (width + .065f * h) / 2;
        float radius = .26f * h;
        image.set(x - radius, cy - radius, x + radius, cy + radius);
        label = item.label();
        labelX = cx + .19f * h;
        labelY = cy;
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        boolean active = isFocused();
        float h = surface.height(), cx = surface.centerX(), cy = surface.centerY();
        float wave = 0;
        if (active) {
            wave = (float)(.5 - .5 * Math.cos((SystemClock.uptimeMillis() % 1100) * Math.PI / 550));
            paint.setAlpha((int)(74 + 181 * wave));
            canvas.drawBitmap(wall.halo(this), 0, 0, paint);
            paint.setAlpha(255);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        canvas.drawRoundRect(surface, h / 2, h / 2, paint);
        if (art != null) {
            canvas.save();
            canvas.clipPath(mask);
            canvas.drawBitmap(art.image(), null, image, paint);
            canvas.restore();
        }
        boolean utility = item.info() == null;
        if (utility) drawSymbol(canvas, cx, cy - h * .115f, h);
        if (art == null || !art.banner()) {
            canvas.drawText(label, labelX, labelY - (text.descent() + text.ascent()) / 2, text);
        }
        if (active) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(wall.moving ? pearl : sky);
            paint.setStrokeWidth(Math.max(2, h * (wall.moving ? .031f : .015f)));
            paint.setAlpha((int)(214 + 41 * wave));
            canvas.drawRoundRect(surface, h / 2, h / 2, paint);
            paint.setAlpha(255);
            if (hasWindowFocus() && isShown() && (android.os.Build.VERSION.SDK_INT < 26
                    || android.animation.ValueAnimator.areAnimatorsEnabled())) postInvalidateDelayed(32);
        }
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        invalidate();
    }

    @Override protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    private void drawSymbol(Canvas c, float cx, float cy, float h) {
        paint.setColor(sky);
        if (item.id().equals(Catalog.ALL)) {
            float a = .081f * h, r = h * .039f;
            for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) {
                float x = cx + i * a, y = cy + j * a;
                c.drawRoundRect(x - .065f*h, y - .065f*h, x + .065f*h, y + .065f*h, r, r, paint);
            }
        } else {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(.036f * h);
            c.drawCircle(cx, cy, .055f * h, paint);
            paint.setStrokeWidth(.045f * h);
            c.drawCircle(cx, cy, .128f * h, paint);
            paint.setStrokeWidth(.052f * h);
            c.save();
            for (int i = 0; i < 8; i++) {
                c.drawLine(cx, cy - .13f * h, cx, cy - .158f * h, paint);
                c.rotate(45, cx, cy);
            }
            c.restore();
        }
    }
}
