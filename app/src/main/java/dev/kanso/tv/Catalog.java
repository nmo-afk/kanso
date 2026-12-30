package dev.kanso.tv;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class Catalog {
    static final String ALL = ":all", SETTINGS = ":settings";
    record Item(String id, String label, ActivityInfo info, String category) {
        Intent launch() {
            return new Intent(Intent.ACTION_MAIN).addCategory(category)
                    .setComponent(new ComponentName(id, info.name))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        }

        boolean removable() {
            return info != null && (info.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0;
        }
    }

    record Art(Bitmap image, boolean banner, int background) {
        Art(Bitmap image, boolean banner) {
            this(image, banner, banner ? Color.TRANSPARENT : iconBackground(image));
        }

        // Sample inside the mask so rounded corners and legacy icon padding are ignored.
        private static int iconBackground(Bitmap icon) {
            int size = icon.getWidth();
            if (size != icon.getHeight()) return Color.TRANSPARENT;
            int mid = size / 2, near = size / 8, far = size - near - 1;
            int color = icon.getPixel(mid, near);
            if (Color.alpha(color) != 255 || icon.getPixel(mid, far) != color
                    || icon.getPixel(near, mid) != color || icon.getPixel(far, mid) != color)
                return Color.TRANSPARENT;
            return color;
        }
    }
    private final PackageManager pm;
    private final String ownPackage;
    private final LruCache<String, Art> cache = new LruCache<>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Art art) { return art.image.getByteCount(); }
    };

    Catalog(Context context) {
        pm = context.getPackageManager();
        ownPackage = context.getPackageName();
    }

    List<Item> scan() {
        Map<String, Item> apps = new HashMap<>();
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(category);
            for (ResolveInfo result : pm.queryIntentActivities(intent, 0)) {
                ActivityInfo info = result.activityInfo;
                if (info == null || !info.exported || !info.enabled || !info.applicationInfo.enabled) continue;
                String id = info.packageName;
                if (apps.containsKey(id) || id.equals(ownPackage) || id.equals(FireHomeService.AMAZON)
                        || id.equals("com.android.settings") || id.equals("com.amazon.tv.settings.v2")) continue;
                if (info.permission != null && pm.checkPermission(info.permission, ownPackage)
                        != PackageManager.PERMISSION_GRANTED) continue;
                String title = id;
                try {
                    CharSequence name = result.loadLabel(pm);
                    if (name != null && !name.toString().trim().isEmpty()) title = name.toString().trim();
                } catch (RuntimeException ignored) { /* Package removed while listing. */ }
                apps.put(id, new Item(id, title, info, category));
            }
        }
        List<Item> sorted = new ArrayList<>(apps.values());
        sorted.sort(Comparator.comparing(Item::label, Collator.getInstance()).thenComparing(Item::id));
        return sorted;
    }

    void invalidate(String id) { cache.remove(id); }
    void trim() { cache.evictAll(); }
    Art cached(String id) { return cache.get(id); }

    /** Called only by the single background worker. Keep a small raster, never a package context. */
    Art load(Item item) {
        Art old = cached(item.id);
        if (old != null) return old;
        try {
            Drawable drawable;
            try {
                drawable = item.info.loadBanner(pm);
            } catch (RuntimeException unavailable) {
                drawable = null;
            }
            boolean banner = drawable != null && drawable.getIntrinsicWidth() > drawable.getIntrinsicHeight();
            if (!banner) drawable = item.info.loadIcon(pm);
            if (drawable == null) return null;
            int w = banner ? 416 : 144, h = banner ? 234 : 144;
            if (drawable.getIntrinsicWidth() > 0 && drawable.getIntrinsicHeight() > 0) {
                float ratio = drawable.getIntrinsicWidth() / (float)drawable.getIntrinsicHeight();
                w = Math.max(1, Math.min(w, Math.round(h * ratio)));
                h = Math.max(1, Math.min(h, Math.round(w / ratio)));
            }
            Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            drawable.setBounds(0, 0, w, h);
            drawable.draw(new Canvas(bitmap));
            Art art = new Art(bitmap, banner);
            cache.put(item.id, art);
            return art;
        } catch (RuntimeException ignored) {
            return null; // A readable text tile is always available.
        }
    }
}
