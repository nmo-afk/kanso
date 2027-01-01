package dev.kanso.tv;

import static android.view.KeyEvent.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Dialog;
import android.content.pm.ResolveInfo;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class WallTest {
    private ActivityController<HomeActivity> controller;
    private HomeActivity host;
    private Wall wall;
    private final Context context = RuntimeEnvironment.getApplication();

    private void install(int i) {
        String id = "example.app" + i;
        PackageInfo pkg = new PackageInfo();
        pkg.packageName = id;
        ApplicationInfo app = new ApplicationInfo();
        app.packageName = id;
        app.nonLocalizedLabel = String.format(java.util.Locale.US, "App %02d", i);
        pkg.applicationInfo = app;
        ActivityInfo a = new ActivityInfo();
        a.applicationInfo = app;
        a.name = id + ".Main";
        a.packageName = id;
        a.exported = true;
        a.nonLocalizedLabel = app.nonLocalizedLabel;
        pkg.activities = new ActivityInfo[]{a};
        var pm = shadowOf(context.getPackageManager());
        pm.installPackage(pkg);
        ResolveInfo result = new ResolveInfo();
        result.activityInfo = a;
        pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER), result);
        if (i % 2 == 0) pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), result);
    }

    private void open(int count) throws Exception {
        // UI tests do not make real weather requests.
        context.getSharedPreferences("ambient", Context.MODE_PRIVATE).edit().putBoolean(Weather.ENABLED, false).apply();
        for (int i = 0; i < count; i++) install(i);
        controller = Robolectric.buildActivity(HomeActivity.class).setup();
        host = controller.get();
        FrameLayout content = host.findViewById(android.R.id.content);
        FrameLayout root = (FrameLayout)content.getChildAt(0);
        wall = (Wall)root.getChildAt(2);
        for (int i = 0; wall.getChildCount() == 0 && i < 160; i++) {
            Thread.sleep(10);
            idle(20);
        }
        idle(100);
        assertEquals(count + 2, wall.getChildCount());
    }

    @After public void finish() {
        if (controller != null) controller.pause().stop().destroy();
    }

    private void idle(int millis) {
        shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS);
    }

    private Tile tile(int at) { return (Tile)wall.getChildAt(at); }
    private void press(int key) {
        host.dispatchKeyEvent(new KeyEvent(ACTION_DOWN, key));
        host.dispatchKeyEvent(new KeyEvent(ACTION_UP, key));
        idle(32);
    }

    private void choose(int at, int action) {
        wall.focus(at);
        assertTrue(tile(at).performLongClick());
        Dialog menu = ShadowDialog.getLatestDialog();
        assertTrue(menu.isShowing());
        var buttons = new java.util.ArrayList<android.view.View>();
        menu.getWindow().getDecorView().findViewsWithText(buttons, host.getString(action),
                android.view.View.FIND_VIEWS_WITH_TEXT);
        buttons.removeIf(v -> !((android.widget.TextView)v).getText().toString().equals(host.getString(action)));
        assertEquals(1, buttons.size());
        assertTrue(buttons.get(0).performClick());
        idle(50);
    }

    @Test public void bothCategoriesBecomeOneTileAndTvEntryWins() throws Exception {
        open(3);
        assertEquals(Intent.CATEGORY_LEANBACK_LAUNCHER, tile(0).item.category());
        assertEquals(Intent.CATEGORY_LAUNCHER, tile(1).item.category());
        assertEquals(Catalog.ALL, tile(3).item.id());
        assertEquals(Catalog.SETTINGS, tile(4).item.id());
        assertTrue(tile(0).isFocused());
        press(KEYCODE_DPAD_CENTER);
        assertEquals("example.app0", shadowOf(host).getNextStartedActivity().getComponent().getPackageName());
    }

    @Test public void movingSavesAndBackDiscardsTheNextMove() throws Exception {
        open(5);
        choose(0, R.string.move);
        press(KEYCODE_DPAD_LEFT);
        assertEquals(3, wall.position());
        assertEquals("example.app0", tile(3).item.id());
        press(KEYCODE_DPAD_CENTER);
        assertFalse(wall.moving);
        choose(3, R.string.move);
        press(KEYCODE_DPAD_DOWN);
        assertEquals(4, wall.position());
        press(KEYCODE_BACK);
        assertEquals("example.app0", tile(3).item.id());
        assertEquals(3, wall.position());
        assertEquals(Catalog.ALL, tile(5).item.id());
    }

    @Implements(android.app.Activity.class)
    public static class RootBackGuard extends ShadowActivity {
        @Implementation @Override protected boolean moveTaskToBack(boolean nonRoot) {
            throw new AssertionError("Back should never background the launcher");
        }
    }

    @Test @Config(sdk = {30, 35}, shadows = RootBackGuard.class)
    public void repeatedBackAfterAllAppsStaysOnHomeAndPreservesFocus() throws Exception {
        open(6);
        wall.focus(6);
        press(KEYCODE_DPAD_CENTER);
        assertEquals(6, wall.getChildCount());
        press(KEYCODE_BACK);
        assertEquals(8, wall.getChildCount());
        for (int i = 0; i < 6; i++) press(KEYCODE_BACK);
        assertEquals(6, wall.position());
        assertTrue(tile(6).isFocused());
        assertFalse(host.isFinishing());
        assertNull(shadowOf(host).getNextStartedActivity());
        press(KEYCODE_DPAD_RIGHT);
        assertEquals(Catalog.SETTINGS, tile(wall.position()).item.id());
    }

    @Test @Config(shadows = RootBackGuard.class)
    public void backDismissesOptionsAndPreviewWithoutLeavingHome() throws Exception {
        open(3);
        wall.focus(1);
        assertTrue(tile(1).performLongClick());
        idle(50);
        Dialog menu = ShadowDialog.getLatestDialog();
        menu.dispatchKeyEvent(new KeyEvent(ACTION_DOWN, KEYCODE_BACK));
        menu.dispatchKeyEvent(new KeyEvent(ACTION_UP, KEYCODE_BACK));
        idle(50);
        assertFalse(menu.isShowing());
        press(KEYCODE_BACK);
        assertEquals(1, wall.position());
        choose(4, R.string.preview_ambient);
        Dialog preview = ShadowDialog.getLatestDialog();
        preview.dispatchKeyEvent(new KeyEvent(ACTION_DOWN, KEYCODE_BACK));
        preview.dispatchKeyEvent(new KeyEvent(ACTION_UP, KEYCODE_BACK));
        idle(50);
        assertFalse(preview.isShowing());
        press(KEYCODE_BACK);
        assertEquals(4, wall.position());
        assertFalse(host.isFinishing());
    }

    @Test public void hiddenAppsReturnThroughTheAlphabeticalList() throws Exception {
        open(4);
        choose(1, R.string.remove);
        assertEquals(5, wall.getChildCount());
        assertEquals("example.app2", tile(1).item.id());
        tile(3).performClick();
        assertEquals(4, wall.getChildCount());
        choose(1, R.string.add);
        assertEquals(6, wall.getChildCount());
        assertEquals("example.app1", tile(wall.position()).item.id());
    }

    @Test public void holdingSelectOpensMenuWithoutLaunching() throws Exception {
        open(4);
        host.dispatchKeyEvent(new KeyEvent(ACTION_DOWN, KEYCODE_DPAD_CENTER));
        idle(850);
        assertTrue(ShadowDialog.getLatestDialog().isShowing());
        assertNull(shadowOf(host).getNextStartedActivity());
        ShadowDialog.getLatestDialog().cancel();
        idle(60);
        assertEquals(0, wall.position());
    }

    @Test public void appDetailsAndDeleteAreSystemRequestsForSelectedPackage() throws Exception {
        open(3);
        choose(1, R.string.details);
        Intent details = shadowOf(host).getNextStartedActivity();
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, details.getAction());
        assertEquals("package:example.app1", details.getDataString());
        choose(2, R.string.uninstall);
        Intent uninstall = shadowOf(host).getNextStartedActivity();
        assertEquals(Intent.ACTION_DELETE, uninstall.getAction());
        assertEquals("package:example.app2", uninstall.getDataString());
    }

    @Test @Config(sdk = {30, 35})
    public void allAppsRestoresFocusAndUtilitiesStayFixed() throws Exception {
        open(6);
        assertTrue(tile(7).performLongClick());
        ShadowDialog.getLatestDialog().dismiss();
        idle(50);
        wall.focus(6);
        press(KEYCODE_DPAD_CENTER);
        assertEquals(6, wall.getChildCount());
        host.onBackPressed();
        idle(50);
        assertEquals(6, wall.position());
        assertEquals(Catalog.ALL, tile(6).item.id());
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void delayMenuShowsSystemValueAndBackKeepsSettingsFocused() throws Exception {
        Settings.System.putInt(context.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, 60_000);
        open(3);
        choose(4, R.string.idle_delay);
        Dialog dialog = ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());
        ViewGroup content = dialog.findViewById(android.R.id.content);
        ViewGroup panel = (ViewGroup)content.getChildAt(0);
        assertTrue(((android.widget.TextView)panel.getChildAt(0)).getText().toString().contains("1 minute"));
        assertEquals(host.getString(R.string.delay_set), ((android.widget.TextView)panel.getChildAt(2)).getText());
        int width = host.getResources().getDisplayMetrics().widthPixels;
        panel.measure(android.view.View.MeasureSpec.makeMeasureSpec(width * 500 / 960, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.UNSPECIFIED);
        panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
        assertTrue(panel.getHeight() < host.getResources().getDisplayMetrics().heightPixels * .85f);
        if (System.getenv("KANSO_DELAY_RENDER") != null) {
            Bitmap image = Bitmap.createBitmap(panel.getWidth(), panel.getHeight(), Bitmap.Config.ARGB_8888);
            panel.draw(new Canvas(image));
            try (var output = new java.io.FileOutputStream(System.getenv("KANSO_DELAY_RENDER"))) {
                image.compress(Bitmap.CompressFormat.PNG, 100, output);
            }
        }
        dialog.dispatchKeyEvent(new KeyEvent(ACTION_DOWN, KEYCODE_BACK));
        dialog.dispatchKeyEvent(new KeyEvent(ACTION_UP, KEYCODE_BACK));
        idle(50);
        assertFalse(dialog.isShowing());
        assertEquals(4, wall.position());
        assertEquals(60_000, Settings.System.getInt(context.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT));
        assertNull(shadowOf(host).getNextStartedActivity());
    }

    @Test public void screensaverPreviewAndSettingsPreserveHomeFocus() throws Exception {
        open(3);
        choose(4, R.string.preview_ambient);
        Dialog preview = ShadowDialog.getLatestDialog();
        assertTrue(preview.isShowing());
        AmbientView scene = (AmbientView)((ViewGroup)preview.findViewById(android.R.id.content)).getChildAt(0);
        // Robolectric attaches the dialog but leaves its window GONE. Supply the window
        // visibility signals and advance vsync explicitly to exercise the real callback.
        assertTrue(scene.isAttachedToWindow());
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        scene.onVisibilityAggregated(true);
        assertNotNull(ReflectionHelpers.getField(scene, "pacer"));
        long firstFrame = ReflectionHelpers.getField(scene, "frameNanos");
        idle(100);
        long nextFrame = ReflectionHelpers.getField(scene, "frameNanos");
        assertTrue(nextFrame > firstFrame);
        scene.onVisibilityAggregated(false);
        idle(50);
        assertNull(ReflectionHelpers.getField(scene, "pacer"));
        scene.onVisibilityAggregated(true);
        idle(50);
        assertNotNull(ReflectionHelpers.getField(scene, "pacer"));
        assertNull(shadowOf(host).getNextStartedActivity());
        preview.dispatchKeyEvent(new KeyEvent(ACTION_UP, KEYCODE_DPAD_DOWN));
        idle(50);
        assertFalse(preview.isShowing());
        assertNull(ReflectionHelpers.getField(scene, "pacer"));
        ShadowChoreographer.setPaused(false);
        assertEquals(4, wall.position());
        tile(4).performClick();
        assertEquals("com.amazon.tv.launcher.ui.MainSettingsActivity",
                shadowOf(host).getNextStartedActivity().getComponent().getClassName());
    }

    @Test public void emptyHomeKeepsSettingsAndAllApps() throws Exception {
        open(0);
        tile(0).performClick();
        assertEquals(0, wall.getChildCount());
        host.onBackPressed();
        tile(1).performClick();
        assertEquals("com.amazon.tv.launcher.ui.MainSettingsActivity",
                shadowOf(host).getNextStartedActivity().getComponent().getClassName());
    }

    @Test public void scrollsDownThenBackAndWrapsPartialLastRow() throws Exception {
        open(16);
        for (int i = 0; i < 4; i++) press(KEYCODE_DPAD_DOWN);
        idle(330);
        assertEquals(16, wall.position());
        assertTrue(wall.getScrollY() > 0);
        press(KEYCODE_DPAD_LEFT);
        assertEquals(17, wall.position());
        press(KEYCODE_DPAD_RIGHT);
        assertEquals(16, wall.position());
        for (int i = 0; i < 4; i++) press(KEYCODE_DPAD_UP);
        idle(330);
        assertEquals(0, wall.getScrollY());
        assertEquals(0, wall.position());
    }

    @Test public void orderAndHiddenStateSurviveReopeningAndTemporaryAbsence() {
        var prefs = context.getSharedPreferences("sample", Context.MODE_PRIVATE);
        var first = new Layout(prefs);
        List<String> original = List.of("a", "b", "c", "d");
        assertEquals(original, first.home(original));
        first.show("b", false);
        assertEquals(List.of("a", "c", "d"), first.home(original));
        first.saveMove(List.of("d", "a", "c"));
        var second = new Layout(prefs);
        assertEquals(List.of("d", "c", "e"), second.home(List.of("b", "c", "d", "e")));
        assertEquals(List.of("d", "a", "c", "e"), second.home(List.of("a", "b", "c", "d", "e")));
        second.show("b", true);
        assertEquals(List.of("d", "b", "a", "c"), second.home(original));
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void squareBannerUsesItsIconColorButWideAndMulticolorArtStayIntact() {
        Catalog catalog = new Catalog(context);
        Bitmap square = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888);
        square.eraseColor(0xff282114);
        square.setPixel(72, 72, Color.YELLOW);
        Drawable artwork = new BitmapDrawable(context.getResources(), square);
        ActivityInfo info = new ActivityInfo() {
            @Override public Drawable loadBanner(PackageManager pm) { return artwork; }
            @Override public Drawable loadIcon(PackageManager pm) { return artwork; }
        };
        Catalog.Art art = catalog.load(new Catalog.Item("square", "Sports", info, ""));
        assertFalse(art.banner());
        assertEquals(0xff282114, art.background());
        assertEquals(Color.YELLOW, art.image().getPixel(72, 72));
        assertEquals(Color.TRANSPARENT, new Catalog.Art(square, true).background());
        square.setPixel(72, 18, Color.BLUE);
        assertEquals(Color.TRANSPARENT, new Catalog.Art(square, false).background());
        square.eraseColor(Color.TRANSPARENT);
        assertEquals(Color.TRANSPARENT, new Catalog.Art(square, false).background());
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void nativeDrawUsesFourWideCapsulesAndClock() throws Exception {
        open(10);
        ViewGroup root = (ViewGroup)wall.getParent();
        android.widget.LinearLayout header = (android.widget.LinearLayout) root.getChildAt(1);
        assertEquals("HH:mm", ((android.widget.TextClock)header.getChildAt(0)).getFormat24Hour().toString());
        assertEquals("EEEE, d MMMM yyyy", ((android.widget.TextClock)header.getChildAt(1)).getFormat24Hour().toString());
        assertTrue(header.getBottom() <= wall.getTop());
        assertTrue("initial focus", tile(0).isFocused());
        press(KEYCODE_DPAD_RIGHT);
        assertTrue("focus follows the remote", tile(1).isFocused());
        Tile tile = tile(0);
        tile.setArt(null);
        // Feed the actual renderer the app's own resources to cover both artwork paths.
        for (int i : new int[] { 1, 4 }) {
            android.graphics.drawable.Drawable d = host.getDrawable(i == 1 ? R.drawable.banner : R.drawable.kanso);
            int w = i == 1 ? 320 : 144, h = i == 1 ? 180 : 144;
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, w, h);
            d.draw(new Canvas(b));
            tile(i).setArt(new Catalog.Art(b, i == 1));
        }
        assertEquals(16f / 9, tile.surface.width() / tile.surface.height(), .01);
        assertTrue(tile.getWidth() > tile.surface.width() * 1.1f);
        assertEquals(4, wall.getWidth() / tile.getWidth());
        Bitmap image = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(image));
        if (System.getenv("KANSO_RENDER") != null) {
            try (var output = new java.io.FileOutputStream(System.getenv("KANSO_RENDER"))) {
                image.compress(Bitmap.CompressFormat.PNG, 100, output);
            }
        }
        int right = image.getWidth() - 1, bottom = image.getHeight() - 1;
        assertNotEquals(image.getPixel(0, 0), image.getPixel(right, 0));
        assertNotEquals(image.getPixel(0, bottom), image.getPixel(right, bottom));
        assertNotEquals(image.getPixel(0, 0), image.getPixel(0, bottom));
        assertTrue(Color.luminance(image.getPixel(right, 0)) < .1f);
        assertEquals(host.getColor(R.color.slate), image.getPixel(
                wall.getLeft() + tile.getWidth() / 2, wall.getTop() + tile.getHeight() / 4));
    }
}
