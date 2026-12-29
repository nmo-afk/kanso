package dev.kanso.tv;

import android.animation.ObjectAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

import java.util.List;

@android.annotation.SuppressLint("ViewConstructor") // Instantiated only from Java with a tile model.
final class Wall extends ViewGroup {
    private static final int ROWS = 3;
    private final HomeActivity host;
    private ObjectAnimator scroll;
    private Bitmap glow;
    private int topRow, cellHeight;
    private int pendingFocus = -1;
    boolean moving;

    Wall(HomeActivity host) {
        super(host);
        this.host = host;
        setClipChildren(true);
    }

    void display(List<Catalog.Item> items, int focus) {
        cancelScroll();
        removeAllViews();
        for (Catalog.Item item : items) {
            Tile tile = new Tile(getContext(), this, item);
            tile.setOnClickListener(v -> host.select(item));
            tile.setOnLongClickListener(v -> host.options(item));
            tile.setOnFocusChangeListener((v, focused) -> {
                if (focused && v.isLaidOut()) reveal(indexOfChild(v), true);
            });
            addView(tile);
        }
        if (!items.isEmpty()) {
            int target = Math.max(0, Math.min(items.size() - 1, focus));
            pendingFocus = target;
            getChildAt(target).requestFocus();
            reveal(target, false);
        } else {
            pendingFocus = -1;
            topRow = 0;
            scrollTo(0, 0);
        }
    }

    int position() { return Math.max(0, indexOfChild(getFocusedChild())); }

    void focus(int next) {
        if (next < 0 || next >= getChildCount()) return;
        pendingFocus = -1;
        getChildAt(next).requestFocus();
    }

    void move(int from, int to) {
        View tile = getChildAt(from);
        removeViewAt(from);
        addView(tile, to);
        tile.requestFocus();
        reveal(to, true);
    }

    private void reveal(int index, boolean animate) {
        int row = index / Layout.COLUMNS;
        int last = Math.max(0, (getChildCount() + Layout.COLUMNS - 1) / Layout.COLUMNS - ROWS);
        int next = Math.min(last, Math.max(row - ROWS + 1, Math.min(row, topRow)));
        if (next == topRow && animate) return;
        topRow = next;
        int y = topRow * cellHeight;
        cancelScroll();
        if (animate && isLaidOut() && getScrollY() != y) {
            scroll = ObjectAnimator.ofInt(this, "scrollY", getScrollY(), y);
            scroll.setInterpolator(new DecelerateInterpolator());
            scroll.setDuration(185);
            scroll.start();
        } else scrollTo(0, y);
        requestVisibleArt();
    }

    private void requestVisibleArt() {
        int start = Math.max(0, topRow - 1) * Layout.COLUMNS;
        int end = (topRow + ROWS + 1) * Layout.COLUMNS;
        for (int i = 0; i < getChildCount(); i++) {
            Tile tile = (Tile)getChildAt(i);
            if (tile.item.info() == null) continue;
            if (i >= start && i < end) {
                if (!tile.requested) host.requestArt(tile);
            } else if (tile.requested) {
                tile.requested = false;
                tile.setArt(null);
            }
        }
    }

    private void cancelScroll() {
        if (scroll != null) scroll.cancel();
        scroll = null;
    }

    @Override protected void onDetachedFromWindow() {
        cancelScroll();
        super.onDetachedFromWindow();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(width, height);
        int w = width / Layout.COLUMNS;
        cellHeight = height / ROWS;
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(cellHeight, MeasureSpec.EXACTLY));
        }
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int rows = (getChildCount() + Layout.COLUMNS - 1) / Layout.COLUMNS;
        int baseY = Math.max(0, (getHeight() - rows * cellHeight) / 2);
        int w = getWidth() / Layout.COLUMNS;
        for (int i = 0; i < getChildCount(); i++) {
            int x = i % Layout.COLUMNS * w, y = baseY + i / Layout.COLUMNS * cellHeight;
            getChildAt(i).layout(x, y, x + w, y + cellHeight);
        }
        if (changed) scrollTo(0, topRow * cellHeight);
        if (pendingFocus >= 0) focus(pendingFocus);
    }

    /** Rasterize one soft rim per display size, then vary its opacity at draw time. */
    Bitmap halo(Tile tile) {
        if (glow == null || glow.getWidth() != tile.getWidth() || glow.getHeight() != tile.getHeight()) {
            glow = Bitmap.createBitmap(tile.getWidth(), tile.getHeight(), Bitmap.Config.ARGB_8888);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            int mist = getContext().getColor(R.color.mist);
            float h = tile.surface.height();
            p.setColor(mist);
            p.setShadowLayer(.115f * h, 0, 0, mist);
            new Canvas(glow).drawRoundRect(tile.surface, h / 2, h / 2, p);
        }
        return glow;
    }
}
