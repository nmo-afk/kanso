package dev.kanso.tv;

import android.content.SharedPreferences;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Installed apps are identified by package name, even if a label or launcher alias changes. */
final class Layout {
    static final int COLUMNS = 4;
    private final SharedPreferences preferences;
    private final Set<String> hidden;

    Layout(SharedPreferences preferences) {
        this.preferences = preferences;
        hidden = new HashSet<>(preferences.getStringSet("hidden", Collections.emptySet()));
    }

    boolean shown(String id) { return !hidden.contains(id); }

    List<String> home(List<String> installed) {
        LinkedHashSet<String> ordered = order();
        if (ordered.addAll(installed)) save(ordered);
        ordered.retainAll(installed);
        ordered.removeAll(hidden);
        return new ArrayList<>(ordered);
    }

    void show(String id, boolean visible) {
        if (visible) hidden.remove(id);
        else hidden.add(id);
        preferences.edit().putStringSet("hidden", new HashSet<>(hidden)).apply();
    }

    void saveMove(List<String> visibleOrder) {
        // Keep hidden and temporarily unavailable packages in their previous slots.
        LinkedHashSet<String> all = order();
        var moved = visibleOrder.iterator();
        List<String> result = new ArrayList<>();
        for (String id : all) result.add(visibleOrder.contains(id) ? moved.next() : id);
        save(result);
    }

    private LinkedHashSet<String> order() {
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        Collections.addAll(ordered, preferences.getString("order", "").split("\n"));
        ordered.remove("");
        return ordered;
    }

    private void save(Iterable<String> ids) {
        preferences.edit().putString("order", android.text.TextUtils.join("\n", ids)).apply();
    }

    static int step(int index, int count, int key) {
        if (count < 1) return -1;
        int first = index / COLUMNS * COLUMNS;
        int last = Math.min(first + COLUMNS, count) - 1;
        return switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT -> index == first ? last : index - 1;
            case KeyEvent.KEYCODE_DPAD_RIGHT -> index == last ? first : index + 1;
            case KeyEvent.KEYCODE_DPAD_UP -> first == 0 ? index : index - COLUMNS;
            case KeyEvent.KEYCODE_DPAD_DOWN -> first + COLUMNS >= count
                    ? index : Math.min(index + COLUMNS, count - 1);
            default -> index;
        };
    }
}
