package dev.kanso.tv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

final class Actions {
    private final Activity host;
    Actions(Activity host) { this.host = host; }

    boolean start(Intent intent) {
        try {
            FireHomeService.leaveHome();
            host.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    void settings() {
        // The system Settings action on some Fire OS builds bounces through Home.
        if (start(new Intent("amazon.intent.action.MAINSETTINGS").setClassName(
                FireHomeService.AMAZON, FireHomeService.AMAZON + ".ui.MainSettingsActivity"))) return;
        if (start(new Intent("amazon.intent.action.MAINSETTINGS"))) return;
        if (start(new Intent(Settings.ACTION_SETTINGS))
                || start(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))) {
            FireHomeService.awaitSystemSettings();
        } else {
            failed(host.getString(R.string.settings));
        }
    }

    void details(Catalog.Item item) {
        if (start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri(item)))) return;
        if (start(new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))) {
            Toast.makeText(host, host.getString(R.string.manage, item.label()), Toast.LENGTH_LONG).show();
        } else failed(item.label());
    }

    void uninstall(Catalog.Item item) {
        if (!item.removable() || !start(new Intent(Intent.ACTION_DELETE, uri(item)))) details(item);
    }

    void launch(Catalog.Item item) {
        if (!start(item.launch())) failed(item.label());
    }

    private Uri uri(Catalog.Item item) { return Uri.fromParts("package", item.id(), null); }

    private void failed(String name) {
        Toast.makeText(host, host.getString(R.string.unavailable, name), Toast.LENGTH_SHORT).show();
    }
}
