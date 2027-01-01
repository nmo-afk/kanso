package dev.kanso.tv;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Map;

/** Modal remote menu. Back dismisses it and restores focus to the same app. */
final class Options extends Dialog {
    Options(HomeActivity host, String title, Map<Integer, Runnable> actions) {
        this(host, title, null, actions);
    }

    Options(HomeActivity host, String title, String message, Map<Integer, Runnable> actions) {
        super(host);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.64f);
        float unit = host.getResources().getDisplayMetrics().widthPixels / 960f;
        int inset = (int)(unit * 11);
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(shape(host.getColor(R.color.midnight), 23 * unit));
        box.setPadding(inset, inset, inset, inset);
        TextView heading = line(host, title, unit);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.setTextColor(host.getColor(R.color.sky));
        box.addView(heading, -1, (int)(unit * 49));
        if (message != null) {
            TextView body = line(host, message, unit);
            body.setSingleLine(false);
            body.setEllipsize(null);
            body.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 15);
            body.setTextColor(host.getColor(R.color.pearl));
            body.setPadding(inset, 0, inset, inset);
            box.addView(body, -1, -2);
        }
        int firstButton = box.getChildCount();
        for (var action : actions.entrySet()) {
            TextView button = line(host, host.getString(action.getKey()), unit);
            button.setFocusable(true);
            StateListDrawable bg = new StateListDrawable();
            bg.addState(new int[]{android.R.attr.state_focused}, shape(host.getColor(R.color.sky), 24 * unit));
            bg.addState(new int[0], new ColorDrawable(Color.TRANSPARENT));
            button.setBackground(bg);
            button.setOnFocusChangeListener((v, active) -> button.setTextColor(
                    host.getColor(active ? R.color.midnight : R.color.pearl)));
            button.setOnClickListener(v -> {
                dismiss();
                action.getValue().run();
            });
            box.addView(button, -1, (int)(43 * unit));
        }
        setContentView(box);
        window.setLayout((int)(unit * (message == null ? 300 : 500)), -2);
        box.getChildAt(firstButton).requestFocus();
    }

    private static TextView line(HomeActivity host, String label, float unit) {
        TextView v = new TextView(host);
        v.setText(label);
        v.setTextColor(host.getColor(R.color.pearl));
        v.setSingleLine();
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 16);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private static GradientDrawable shape(int color, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }
}
