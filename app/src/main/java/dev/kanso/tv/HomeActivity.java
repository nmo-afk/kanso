package dev.kanso.tv;

import android.app.Activity;
import android.app.Dialog;
import android.net.Uri;
import android.provider.Settings;
import android.view.Window;
import android.view.WindowManager;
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
import android.widget.LinearLayout;
import android.view.View;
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
    private Updater updater;
    private Weather weather;
    private TextView weatherLine, weatherCredit;
    private int weatherIconSize;
    private final Runnable weatherChanged = this::showWeather;
    private boolean resumed;
    private Dialog ambientPreview;
    private final Runnable autoCheck = new Runnable() {
        @Override public void run() {
            if (!resumed) return;
            if (hasWindowFocus() && ambientPreview == null) updater.check(false, HomeActivity.this::updateStatus);
            main.postDelayed(this, Updater.RETRY);
        }
    };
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
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::navigateBack);
        }
        updater = Updater.get(getApplication());
        weather = Weather.get(this);
        catalog = new Catalog(this);
        actions = new Actions(this);
        layout = new Layout(getSharedPreferences("wall", MODE_PRIVATE));
        FrameLayout root = new FrameLayout(this);
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        int side = Math.round(.046f * width), cap = Math.round(height * .157f);
        root.setBackground(Backdrop.create(this));
        title = new TextView(this);
        title.setTextColor(getColor(R.color.sky));
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, width * .0175f);
        FrameLayout.LayoutParams top = new FrameLayout.LayoutParams((int)(width * .49f), cap);
        top.leftMargin = Math.round(width * .063f);
        top.topMargin = Math.round(height * .019f);
        root.addView(title, top);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.END | Gravity.TOP);
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("HH:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(getColor(R.color.pearl));
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, width * .022f);
        clock.setGravity(Gravity.END);
        clock.setIncludeFontPadding(false);
        header.addView(clock, new LinearLayout.LayoutParams(-2, -2));
        TextClock date = new TextClock(this);
        date.setFormat12Hour("EEEE, d MMMM yyyy");
        date.setFormat24Hour("EEEE, d MMMM yyyy");
        date.setTextColor(getColor(R.color.pearl));
        date.setTextSize(TypedValue.COMPLEX_UNIT_PX, width * .0115f);
        date.setIncludeFontPadding(false);
        date.setGravity(Gravity.END);
        header.addView(date, new LinearLayout.LayoutParams(-2, -2));
        weatherLine = new TextView(this);
        weatherLine.setTextColor(getColor(R.color.pearl));
        weatherLine.setTextSize(TypedValue.COMPLEX_UNIT_PX, width * .0115f);
        weatherLine.setIncludeFontPadding(false);
        weatherLine.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        weatherIconSize = Math.round(width * .014f);
        weatherLine.setCompoundDrawablePadding(Math.round(width * .003f));
        header.addView(weatherLine, new LinearLayout.LayoutParams(-2, -2));
        weatherCredit = new TextView(this);
        weatherCredit.setTextColor(getColor(R.color.sky));
        weatherCredit.setTextSize(TypedValue.COMPLEX_UNIT_PX, width * .0075f);
        weatherCredit.setIncludeFontPadding(false);
        weatherCredit.setText(R.string.weather_credit);
        header.addView(weatherCredit, new LinearLayout.LayoutParams(-2, -2));
        FrameLayout.LayoutParams time = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        time.rightMargin = top.leftMargin;
        time.topMargin = top.topMargin;
        root.addView(header, time);
        showWeather();

        wall = new Wall(this);
        FrameLayout.LayoutParams grid = new FrameLayout.LayoutParams(-1, -1);
        grid.setMargins(side, cap + top.topMargin, side, Math.round(.063f * height));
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
        resumed = true;
        weather.start(weatherChanged);
        main.removeCallbacks(autoCheck);
        main.postDelayed(autoCheck, 5000);
        refresh(false);
    }

    @Override protected void onPause() {
        resumed = false;
        weather.stop(weatherChanged);
        main.removeCallbacks(autoCheck);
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
        weather.stop(weatherChanged);
        unregisterReceiver(changes);
        closeMenu();
        if (ambientPreview != null) ambientPreview.dismiss();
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
        title.setText(allApps ? getString(items.isEmpty() ? R.string.no_apps : R.string.all) : updateHint());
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
        if (moving != null) return false;
        if (Catalog.SETTINGS.equals(item.id())) {
            kansoSettings();
            return true;
        }
        if (item.info() == null) return false;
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
        showMenu(new Options(this, item.label(), choices));
        return true;
    }

    private String updateHint() {
        return updater.ready() == null ? "" : getString(R.string.update_ready);
    }

    private void updateStatus(String status, String version) {
        if (isDestroyed()) return;
        if (!allApps && moving == null) title.setText(updateHint());
    }

    private void showWeather() {
        Weather.Reading reading = weather.current(System.currentTimeMillis());
        weatherLine.setVisibility(reading == null ? View.GONE : View.VISIBLE);
        weatherCredit.setVisibility(reading == null ? View.GONE : View.VISIBLE);
        if (reading == null) return;
        weatherLine.setText(reading.text);
        WeatherIcon icon = new WeatherIcon(reading, getColor(R.color.pearl));
        icon.setBounds(0, 0, weatherIconSize, weatherIconSize);
        weatherLine.setCompoundDrawables(icon, null, null, null);
    }

    private void kansoSettings() {
        Map<Integer, Runnable> choices = new LinkedHashMap<>();
        choices.put(R.string.preview_ambient, this::previewAmbient);
        choices.put(R.string.idle_delay, () -> new ScreenDelay(this).show());
        choices.put(R.string.configure_ambient, () -> {
            if (!actions.start(new Intent(Settings.ACTION_DREAM_SETTINGS)))
                Toast.makeText(this, "Fire OS hides screensaver settings. See Kanso's ADB setup guide.", Toast.LENGTH_LONG).show();
        });
        boolean showWeather = weather.enabled();
        choices.put(showWeather ? R.string.weather_off : R.string.weather_on, () -> {
            weather.setEnabled(!showWeather);
            Toast.makeText(this, showWeather ? "Weather hidden" : "Liverpool weather enabled", Toast.LENGTH_SHORT).show();
        });
        choices.put(R.string.check_update, () -> {
            Toast.makeText(this, "Checking for updates…", Toast.LENGTH_SHORT).show();
            updater.check(true, (status, version) -> {
                updateStatus(status, version);
                if (resumed && hasWindowFocus() && !isDestroyed())
                    Toast.makeText(this, status, Toast.LENGTH_LONG).show();
            });
        });
        if (updater.ready() != null) choices.put(R.string.install_update, this::installUpdate);
        boolean auto = updater.automatic();
        choices.put(auto ? R.string.auto_updates_off : R.string.auto_updates_on, () -> {
            updater.setAutomatic(!auto);
            if (!auto) updater.check(true, this::updateStatus);
        });
        showMenu(new Options(this, getString(R.string.kanso_options), choices));
    }

    void showMenu(Options options) {
        closeMenu();
        menu = options;
        menu.setOnDismissListener(dialog -> { if (dialog == menu) menu = null; });
        menu.show();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ScreenDelay.ACCESS_REQUEST) new ScreenDelay(this).afterPermission();
    }

    private void previewAmbient() {
        FireHomeService.leaveHome();
        Dialog preview = new Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        ambientPreview = preview;
        preview.setContentView(new AmbientView(this));
        Window window = preview.getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        window.getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        preview.setOnKeyListener((dialog, key, event) -> {
            if (event.getAction() == KeyEvent.ACTION_UP) preview.dismiss();
            return true;
        });
        preview.setOnDismissListener(dialog -> { if (ambientPreview == preview) ambientPreview = null; });
        preview.show();
        window.setLayout(-1, -1);
    }

    @SuppressWarnings("deprecation")
    private void installUpdate() {
        if (updater.ready() == null || !Updater.file(this).isFile()) return;
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            if (!actions.start(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.fromParts("package", getPackageName(), null)))) {
                Toast.makeText(this, "Allow Kanso in Fire TV's Install unknown apps settings, then try again.", Toast.LENGTH_LONG).show();
            }
            return;
        }
        Intent install = new Intent(Intent.ACTION_INSTALL_PACKAGE)
                .setDataAndType(UpdateFile.URI, UpdateFile.APK_TYPE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (!actions.start(install)) {
            install.setAction(Intent.ACTION_VIEW);
            if (!actions.start(install)) Toast.makeText(this, "Fire OS could not open the package installer.", Toast.LENGTH_LONG).show();
        }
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
        navigateBack();
    }

    private void navigateBack() {
        // Home is the root. A second Back after dismissing a menu must stay here too.
        if (moving != null) endMove();
        else if (allApps) {
            allApps = false;
            display(Catalog.ALL, 0);
        }
    }
}
