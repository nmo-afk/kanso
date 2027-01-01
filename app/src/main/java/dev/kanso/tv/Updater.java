package dev.kanso.tv;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.HttpsURLConnection;

/** Single bounded worker; checks from visible Home, never starts an installer itself. */
final class Updater {
    static final String AUTO = "automatic";
    static final String REPO = "https://github.com/nmo-afk/kanso/releases/download/";
    private static final String API = "https://api.github.com/repos/nmo-afk/kanso/releases/latest";
    static final long MAX_APK = 32 * 1024 * 1024L;
    static final long DAY = 24 * 60 * 60_000L, RETRY = 30 * 60_000L;
    private static final int SIGNATURE_FLAGS = Build.VERSION.SDK_INT >= 28
            ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
    private static Updater instance;
    private final Application app;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private boolean busy;
    private volatile String ready;
    private long lastFailure = -RETRY;

    interface Result { void done(String status, String version); }

    static Updater get(Application app) {
        if (instance == null) instance = new Updater(app);
        return instance;
    }

    private Updater(Application app) {
        this.app = app;
        prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE);
    }

    boolean automatic() { return prefs.getBoolean(AUTO, true); }
    void setAutomatic(boolean enabled) { prefs.edit().putBoolean(AUTO, enabled).apply(); }
    String ready() { return ready; }
    static File file(Context c) { return new File(c.getFilesDir(), "kanso-update.apk"); }

    void check(boolean manual, Result result) {
        if (busy) {
            if (manual) result.done("Checking for updates…", ready);
            return;
        }
        busy = true;
        worker.execute(() -> {
            String status = "Up to date";
            String version = null;
            try {
                PackageInfo installed = app.getPackageManager().getPackageInfo(app.getPackageName(), SIGNATURE_FLAGS);
                File apk = file(app);
                PackageInfo cached = verified(apk, installed);
                if (cached != null) version = cached.versionName;
                else if (apk.exists() && !apk.delete()) throw new IOException("Could not clear old update");
                long age = System.currentTimeMillis() - prefs.getLong("checked", 0);
                boolean due = age < 0 || age >= DAY;
                if (manual || (automatic() && due
                        && android.os.SystemClock.elapsedRealtime() - lastFailure >= RETRY)) {
                    Release release = parse(new JSONObject(Net.text(API, 256 * 1024)));
                    if (release != null && newer(release.version, installed.versionName)
                            && (version == null || newer(release.version, version))) {
                        download(release, installed);
                        version = release.version;
                    }
                    prefs.edit().putLong("checked", System.currentTimeMillis()).apply();
                    lastFailure = -RETRY;
                } else if (!manual) status = "";
                if (version != null) status = "Update " + version + " ready";
            } catch (Exception e) {
                lastFailure = android.os.SystemClock.elapsedRealtime();
                status = version == null ? "Could not check for updates. Try again later." : "Update " + version + " ready";
            }
            String finalStatus = status, finalVersion = version;
            main.post(() -> {
                ready = finalVersion;
                busy = false;
                result.done(finalStatus, finalVersion);
            });
        });
    }

    static boolean newer(String candidate, String installed) {
        if (candidate == null || installed == null || !candidate.matches("[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}")
                || !installed.matches("[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}")) return false;
        String[] a = candidate.split("\\."), b = installed.split("\\.");
        for (int i = 0; i < 3; i++) {
            int diff = Integer.compare(Integer.parseInt(a[i]), Integer.parseInt(b[i]));
            if (diff != 0) return diff > 0;
        }
        return false;
    }

    static final class Release {
        final String version, url, digest;
        final long size;
        Release(String version, String url, String digest, long size) {
            this.version = version; this.url = url; this.digest = digest; this.size = size;
        }
    }

    static Release parse(JSONObject json) throws Exception {
        if (json.optBoolean("draft") || json.optBoolean("prerelease")) return null;
        String tag = json.getString("tag_name");
        if (!tag.matches("v[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}")) return null;
        JSONArray assets = json.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (!"kanso.apk".equals(asset.optString("name"))) continue;
            String url = asset.getString("browser_download_url");
            long size = asset.getLong("size");
            String digest = asset.optString("digest", "");
            if ("null".equals(digest)) digest = "";
            if (!url.equals(REPO + tag + "/kanso.apk") || size <= 0 || size > MAX_APK
                    || (!digest.isEmpty() && !digest.matches("sha256:[a-fA-F0-9]{64}"))) throw new IOException("Invalid release");
            return new Release(tag.substring(1), url, digest, size);
        }
        throw new IOException("Missing update asset");
    }

    static boolean downloadHost(URL url) {
        String host = url.getHost();
        return "https".equals(url.getProtocol()) && url.getUserInfo() == null
                && (url.getPort() == -1 || url.getPort() == 443)
                && ("github.com".equals(host) || "release-assets.githubusercontent.com".equals(host)
                    || "objects.githubusercontent.com".equals(host) || "github-releases.githubusercontent.com".equals(host));
    }

    private void download(Release release, PackageInfo installed) throws Exception {
        File temporary = new File(app.getFilesDir(), "kanso-update.part.apk");
        try {
            URL url = new URL(release.url);
            for (int redirect = 0; redirect < 5; redirect++) {
                if (!downloadHost(url)) throw new IOException("Unexpected download host");
                HttpsURLConnection connection = Net.open(url.toExternalForm());
                try {
                    int response = connection.getResponseCode();
                    if (response >= 300 && response < 400) {
                        String location = connection.getHeaderField("Location");
                        if (location == null) throw new IOException("Missing redirect");
                        url = new URL(url, location);
                        continue;
                    }
                    if (response != 200) throw new IOException("HTTP " + response);
                    MessageDigest sha = MessageDigest.getInstance("SHA-256");
                    try (InputStream in = connection.getInputStream();
                         FileOutputStream out = new FileOutputStream(temporary)) {
                        byte[] buffer = new byte[16 * 1024]; long size = 0; int n;
                        while ((n = in.read(buffer)) != -1) {
                            size += n;
                            if (size > release.size) throw new IOException("Download too large");
                            sha.update(buffer, 0, n);
                            out.write(buffer, 0, n);
                        }
                        if (size != release.size) throw new IOException("Incomplete download");
                    }
                    if (!release.digest.isEmpty() && !release.digest.equalsIgnoreCase("sha256:" + hex(sha.digest())))
                        throw new IOException("Digest mismatch");
                    PackageInfo candidate = verified(temporary, installed);
                    if (candidate == null || !release.version.equals(candidate.versionName))
                        throw new IOException("APK identity mismatch");
                    if (!temporary.renameTo(file(app))) throw new IOException("Could not save update");
                    return;
                } finally { connection.disconnect(); }
            }
            throw new IOException("Too many redirects");
        } finally { if (temporary.exists()) temporary.delete(); }
    }

    @SuppressWarnings("deprecation")
    private PackageInfo verified(File apk, PackageInfo installed) {
        if (!apk.isFile() || apk.length() <= 0 || apk.length() > MAX_APK) return null;
        PackageInfo candidate = app.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), SIGNATURE_FLAGS);
        if (candidate == null || !app.getPackageName().equals(candidate.packageName)
                || code(candidate) <= code(installed) || !newer(candidate.versionName, installed.versionName)) return null;
        Signature[] a = signers(candidate), b = signers(installed);
        // Require the exact current signer (this app has one permanent signing key).
        return a != null && b != null && a.length == 1 && Arrays.equals(a, b) ? candidate : null;
    }

    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28
                ? info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners()
                : info.signatures;
    }

    @SuppressWarnings("deprecation")
    private static long code(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    private static String hex(byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        String digits = "0123456789abcdef";
        for (int i = 0; i < bytes.length; i++) {
            out[2*i] = digits.charAt((bytes[i] & 255) >>> 4);
            out[2*i+1] = digits.charAt(bytes[i] & 15);
        }
        return new String(out);
    }
}
