package dev.kanso.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Optional explicitly selected city, no location permission or background polling. */
final class Weather {
    static final String ENABLED = "liverpool_weather";
    static final long REFRESH = 30 * 60_000L, STALE = 2 * 60 * 60_000L;
    private static final String URL = "https://api.open-meteo.com/v1/forecast?latitude=53.41&longitude=-2.98&current=temperature_2m,weather_code";
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ExecutorService worker;
    private Runnable changed;
    private final Runnable refresh = this::refresh;

    Weather(Context c) { prefs = c.getSharedPreferences("ambient", Context.MODE_PRIVATE); }

    String current(long now) {
        if (!prefs.getBoolean(ENABLED, false)) return null;
        long age = now - prefs.getLong("weather_time", 0);
        return age >= 0 && age < STALE ? prefs.getString("weather_value", null) : null;
    }

    void start(Runnable changed) {
        if (!prefs.getBoolean(ENABLED, false) || worker != null) return;
        this.changed = changed;
        worker = Executors.newSingleThreadExecutor();
        long age = System.currentTimeMillis() - prefs.getLong("weather_time", 0);
        if (age >= 0 && age < REFRESH) main.postDelayed(refresh, REFRESH - age);
        else refresh();
    }

    private void refresh() {
        ExecutorService running = worker;
        if (running == null) return;
        running.execute(() -> {
            try {
                JSONObject result = new JSONObject(Net.text(URL, 32 * 1024)).getJSONObject("current");
                String value = format(result.getDouble("temperature_2m"), result.getInt("weather_code"));
                if (!Thread.currentThread().isInterrupted()) prefs.edit()
                        .putString("weather_value", value).putLong("weather_time", System.currentTimeMillis()).apply();
            } catch (Exception ignored) { /* Cached value expires; show only clock and date. */ }
            main.post(() -> {
                if (worker != running) return;
                changed.run();
                main.postDelayed(refresh, REFRESH);
            });
        });
    }

    void stop() {
        main.removeCallbacksAndMessages(null);
        if (worker != null) worker.shutdownNow();
        worker = null;
        changed = null;
    }

    static String format(double celsius, int code) throws IOException {
        if (!Double.isFinite(celsius) || celsius < -100 || celsius > 70) throw new IOException("Invalid weather");
        String condition;
        if (code == 0) condition = "Clear";
        else if (code == 1 || code == 2) condition = "Partly cloudy";
        else if (code == 3) condition = "Cloudy";
        else if (code == 45 || code == 48) condition = "Fog";
        else if (code >= 51 && code <= 57) condition = "Drizzle";
        else if (code >= 61 && code <= 67 || code >= 80 && code <= 82) condition = "Rain";
        else if (code >= 71 && code <= 77 || code == 85 || code == 86) condition = "Snow";
        else if (code >= 95 && code <= 99) condition = "Thunderstorms";
        else throw new IOException("Unknown condition");
        return Math.round(celsius) + "°C · " + condition;
    }
}
