package dev.kanso.tv;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class HomeActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Catalog.Item> apps = new LinkedHashMap<>();
    private final List<String> order = new ArrayList<>();
    private Catalog catalog;
    private Actions actions;
    private Layout layout;
    private TextView title;
    private Wall wall;
    private Options menu;
    private boolean allApps;
    private int revision;
    private String moving;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())
                    && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
            if (intent.getData() != null) {
                String id = intent.getData().getSchemeSpecificPart();
                if (id != null) {
                    worker.execute(() -> catalog.invalidate(id));
                    if (Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())) layout.show(id, true);
                }
            }
            refresh(true);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        catalog = new Catalog(this);
        actions = new Actions(this);
        layout = new Layout(getSharedPreferences("wall", MODE_PRIVATE));
        FrameLayout root = new FrameLayout(this);
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        int side = Math.round(.046f * width), cap = Math.round(height * .106f);
        root.setBackground(Backdrop.create(this));
        title = new TextView(this);
        title.setTextColor(getColor(R.color.sky));
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, width * .0175f);
        FrameLayout.LayoutParams top = new FrameLayout.LayoutParams((int)(width * .70f), cap);
        top.leftMargin = Math.round(width * .063f);
        top.topMargin = Math.round(height * .019f);
        root.addView(title, top);

        TextClock clock = new TextClock(this);
        clock.setTextColor(getColor(R.color.pearl));
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, width * .022f);
        clock.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams time = new FrameLayout.LayoutParams(-2, cap, Gravity.TOP | Gravity.END);
        time.rightMargin = top.leftMargin;
        time.topMargin = top.topMargin;
        root.addView(clock, time);

        wall = new Wall(this);
        FrameLayout.LayoutParams grid = new FrameLayout.LayoutParams(-1, -1);
        grid.setMargins(side, cap, side, Math.round(.063f * height));
        root.addView(wall, grid);
        setContentView(root);
        if (state != null) allApps = state.getBoolean("all");

        IntentFilter filter = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        filter.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
    }

    @Override protected void onResume() {
        super.onResume();
        FireHomeService.setInFront(true);
        refresh(false);
    }

    @Override protected void onPause() {
        FireHomeService.setInFront(false);
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        FireHomeService.homeFocus(hasFocus);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        closeMenu();
        if (allApps || moving != null) {
            allApps = false;
            moving = null;
            display(null, 0);
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("all", allApps);
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        unregisterReceiver(changes);
        closeMenu();
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) catalog.trim();
    }

    private void refresh(boolean force) {
        int request = ++revision;
        worker.execute(() -> {
            List<Catalog.Item> result = catalog.scan();
            main.post(() -> {
                if (isDestroyed() || request != revision) return;
                if (!force && wall.getChildCount() > 0 && sameApps(result)) return;
                int position = wall.position();
                String focused = position < order.size() ? order.get(position) : null;
                List<String> before = new ArrayList<>(apps.keySet());
                apps.clear();
                for (Catalog.Item item : result) apps.put(item.id(), item);
                if (moving != null) {
                    if (before.equals(new ArrayList<>(apps.keySet()))) return;
                    moving = null;
                    Toast.makeText(this, R.string.changed, Toast.LENGTH_SHORT).show();
                }
                if (menu != null && !before.equals(new ArrayList<>(apps.keySet()))) closeMenu();
                display(focused, position);
            });
        });
    }

    private boolean sameApps(List<Catalog.Item> result) {
        if (apps.size() != result.size()) return false;
        int index = 0;
        for (Catalog.Item before : apps.values()) {
            Catalog.Item now = result.get(index++);
            if (!before.id().equals(now.id()) || !before.label().equals(now.label())
                    || !before.info().name.equals(now.info().name)) return false;
        }
        return true;
    }

    private void display(String focusId, int fallback) {
        List<String> available = new ArrayList<>(apps.keySet());
        order.clear();
        order.addAll(allApps ? available : layout.home(available));
        List<Catalog.Item> items = new ArrayList<>();
        for (String id : order) items.add(apps.get(id));
        if (!allApps) {
            utility(items, Catalog.ALL, R.string.all);
            utility(items, Catalog.SETTINGS, R.string.settings);
        }
        title.setText(allApps ? getString(items.isEmpty() ? R.string.no_apps : R.string.all) : "");
        wall.moving = false;
        int at = order.indexOf(focusId);
        wall.display(items, at < 0 ? fallback : at);
    }

    private void utility(List<Catalog.Item> items, String id, int name) {
        order.add(id);
        items.add(new Catalog.Item(id, getString(name), null, null));
    }

    void requestArt(Tile tile) {
        tile.requested = true;
        Catalog.Art existing = catalog.cached(tile.item.id());
        if (existing != null) {
            tile.setArt(existing);
            return;
        }
        worker.execute(() -> {
            Catalog.Art loaded = catalog.load(tile.item);
            main.post(() -> {
                if (!isDestroyed() && tile.getParent() == wall && tile.requested) tile.setArt(loaded);
            });
        });
    }

    void select(Catalog.Item item) {
        if (moving != null) {
            layout.saveMove(order.subList(0, order.size() - 2));
            endMove();
        } else if (Catalog.ALL.equals(item.id())) {
            allApps = true;
            display(null, 0);
        } else if (Catalog.SETTINGS.equals(item.id())) {
            actions.settings();
        } else {
            actions.launch(item);
        }
    }

    boolean options(Catalog.Item item) {
        if (moving != null || item.info() == null) return false;
        Map<Integer, Runnable> choices = new LinkedHashMap<>();
        if (!allApps && order.size() > 3) choices.put(R.string.move, () -> {
            moving = item.id();
            title.setText(getString(R.string.moving, item.label()));
            wall.moving = true;
            wall.focus(order.indexOf(moving));
            wall.invalidate();
        });
        boolean add = !layout.shown(item.id());
        choices.put(add ? R.string.add : R.string.remove, () -> {
            layout.show(item.id(), add);
            int previous = order.indexOf(item.id());
            if (add) allApps = false;
            display(add ? item.id() : null, previous);
            Toast.makeText(this, getString(add ? R.string.added : R.string.removed, item.label()),
                    Toast.LENGTH_SHORT).show();
        });
        choices.put(R.string.details, () -> actions.details(item));
        if (item.removable()) choices.put(R.string.uninstall, () -> actions.uninstall(item));
        menu = new Options(this, item.label(), choices);
        menu.setOnDismissListener(dialog -> { if (dialog == menu) menu = null; });
        menu.show();
        return true;
    }

    private void closeMenu() {
        if (menu != null) menu.dismiss();
        menu = null;
    }

    private void endMove() {
        String focus = moving;
        moving = null;
        display(focus, 0);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && !order.isEmpty()) {
                int from = wall.position();
                int to = Layout.step(from, order.size() - (moving == null ? 0 : 2), key);
                if (moving == null) wall.focus(to);
                else if (from != to) {
                    order.add(to, order.remove(from));
                    wall.move(from, to);
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public void onBackPressed() {
        if (moving != null) endMove();
        else if (allApps) {
            allApps = false;
            display(Catalog.ALL, 0);
        } else {
            FireHomeService.allowStockHome();
            moveTaskToBack(true);
        }
    }
}
