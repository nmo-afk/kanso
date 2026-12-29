package dev.kanso.tv;

import static android.view.KeyEvent.*;
import static org.junit.Assert.*;
import org.junit.Test;

public class NavigationTest {
    @Test public void everyRowWrapsLeftAndRightAndNeverLeavesTheGrid() {
        for (int count = 1; count < 150; count++) {
            for (int at = 0; at < count; at++) {
                int left = Layout.step(at, count, KEYCODE_DPAD_LEFT);
                int right = Layout.step(at, count, KEYCODE_DPAD_RIGHT);
                assertEquals(at / 4, left / 4);
                assertEquals(at / 4, right / 4);
                assertEquals(at, Layout.step(left, count, KEYCODE_DPAD_RIGHT));
                assertEquals(at, Layout.step(right, count, KEYCODE_DPAD_LEFT));
                assertTrue(Layout.step(at, count, KEYCODE_DPAD_UP) >= 0);
                assertTrue(Layout.step(at, count, KEYCODE_DPAD_DOWN) < count);
            }
        }
        assertEquals(7, Layout.step(4, 10, KEYCODE_DPAD_LEFT));
        assertEquals(8, Layout.step(9, 10, KEYCODE_DPAD_RIGHT));
        assertEquals(9, Layout.step(7, 10, KEYCODE_DPAD_DOWN));
    }
}
