# Kanso

A small, mostly offline home screen for Fire TV. Four columns of original app artwork, a soft blue gradient, a focus glow, a 24-hour clock, full date and local weather.

[Download Kanso for Fire TV](https://github.com/nmo-afk/kanso/releases/latest/download/kanso.apk)

Save the linked URL in Downloader or use it for one shortened code. It always points to the current signed release. Future updates install over Kanso and keep the home layout.

## Using the remote

| Control | What it does |
| --- | --- |
| Select | Launch the focused app |
| Hold Select | Open app actions |
| Left and right | Wrap around within the current row |
| Up and down | Move between rows and scroll the wall |
| Move | Use the directional buttons, then Select to save or Back to cancel |
| Remove from Home | Hide an app while keeping it installed |
| All Apps | Find an app alphabetically. Hold Select on a hidden app to add it back |
| App settings | Open the selected app’s system settings or the device’s application manager |
| Uninstall | Request system confirmation for a removable app |
| Settings | Open Fire TV settings directly |
| Hold Select on Settings | Kanso screensaver, weather and update options |
| Back on Home | Stay on the current tile, even after repeated presses |
| Back in menus or All Apps | Dismiss the menu or return to the Home grid |

Home starts with all launchable apps. New installs appear automatically. Apps with both standard and TV entries appear once, with the TV entry preferred.

Kanso keeps wide TV banners intact. If an app supplies a square icon in place of a banner, Kanso can extend the icon’s flat background across the tile and place the name beside the logo. Longer names and icons with uneven backgrounds keep the stacked layout. All artwork comes from your installed apps. The static gradient uses the original midnight blue as its base. Kanso draws it once when the home screen opens.

## Optional Home button support

Open Kanso normally first. Check that your apps launch and that Settings opens. To try the Home shortcut, turn off any competing launcher override, then enable **Kanso Home** in the device’s accessibility settings if listed. Disable that service to stop the shortcut. A second launcher can stay installed.

Kanso Home reacts to Amazon Home appearing and to the system’s Home signal when Fire OS sends it. Rapid presses share one recovery period with up to three retries. Kanso waits for its own window to hold focus before treating a return as complete. It cancels retries when you launch an app, enter a different screen or put the stick to sleep.

Back at the root of Kanso keeps the launcher in front. Only the generic system Settings fallback gets a brief handoff period. If Amazon Home appears during that handoff and Settings never opens, Kanso can recover even if the Home window stays unchanged. A Home signal takes effect immediately.

After a restart, Kanso checks for an early accessibility connection on Fire TV and also handles the boot broadcast. On wake it gives a returning app time to resume before retrying a pending Home request. You do not need a helper app or an ongoing ADB connection.

The service uses window changes across apps to stop recovery. It temporarily listens for focus changes while Amazon Home is the last known screen. It does not inspect screen text, filter keys or change other accessibility services. Amazon Home can appear briefly. Some Fire OS builds can suppress Home signals or reuse the Home window for other screens. If Fire OS sends no event, Kanso may miss a press. To use the stock launcher, disable Kanso Home in the accessibility settings.

## Kanso screensaver (experimental Fire OS compatibility)

Hold Select on the Settings tile and choose **Preview screensaver**. Press a remote key to exit.
Four layers of blue waves travel across Kanso’s original midnight blue (#101B2B).
Kanso draws the curves at the window’s resolution. The 24-hour clock, full date, weather
icon, conditions and credit drift more slowly as one layer. No video or image download is needed.
The animation follows the display refresh up to 60 fps. On a 60 Hz display it targets 30 fps
for the rest of the visible session if it misses over 15% of frame slots in a three-second
sample. Motion speed remains the same. Actual performance depends on the device and display.

Weather is enabled by default (unless previously switched off), uses
the selected Liverpool postcode area, and appears on both Home and the screensaver.
Both views share a cache, request current conditions in Celsius every 15 minutes while visible,
and hide readings older than two hours based on the provider timestamp. No location permission
is needed. The request-driven [weather endpoint](https://kanso-weather-nmo.vercel.app/api/weather)
runs on Vercel Hobby, caches valid responses for ten minutes and uses Open-Meteo's non-commercial
API. If the hosted endpoint is unreachable, the app can query Open-Meteo directly. Neither
view starts scheduled background requests when hidden. Weather may be switched off in Kanso settings.
The cloud source and tests are in `weather-cloud/`; no paid service, database or scheduled job is needed.

### Using Kanso with Onibi

Onibi 1.1.1 defaults to two minutes of inactivity on a browsing screen. It starts fetching
its first picture at that point. Check **Settings → Screensaver → Start when idle** in Onibi
if you changed its delay. Onibi needs to stay in focus to show its own screensaver.

Use **five minutes** for the Fire TV idle delay. This gives Onibi about three minutes
before Fire OS can switch to Kanso. Both timers count from the last interaction.
Onibi skips video playback, settings and text entry. Test from its main browsing screen.

If Kanso already starts after one minute, only the Fire TV delay needs changing. In AirHQ
Shell, send each command separately. The second should return `300000`.

```sh
settings put system screen_off_timeout 300000
settings get system screen_off_timeout
```

Alternatively, hold Select on Kanso’s **Settings** tile, open **Screensaver delay** and choose
**Set to 5 minutes**. Allow Kanso to modify system settings if prompted. On devices without
that permission screen, use the AirHQ command above, then select **Check again**.
Kanso reads the value back to confirm it. You can revoke the optional access after the change.

This delay applies across apps. Installing an update, launching Kanso, opening the delay menu
or restarting the stick leaves the setting unchanged. The separate sleep timeout is untouched.
To restore a previous one-minute delay, run `settings put system screen_off_timeout 60000`.

### First-time system setup

For system-wide idle activation, choose **System screensaver settings** if available and select
Kanso screensaver. Fire OS may hide that menu. DreamService support varies by firmware, so the
automatic system-wide behavior needs real-device testing. This APK does not change system
settings automatically, simulate global inactivity or keep the stick awake. The native system
decides when to start or stop dreaming, including during video playback.

If the menu is unavailable, advanced users can use their existing ADB connection. First record the
current values (including any literal `null` output) so you can restore them:

```sh
adb shell settings get secure screensaver_enabled
adb shell settings get secure screensaver_components
adb shell settings get secure screensaver_default_component
adb shell settings get secure screensaver_activate_on_sleep
adb shell settings get system screen_off_timeout
```

Then set Kanso as the dream:

```sh
adb shell settings put secure screensaver_components dev.kanso.tv/.AmbientDream
adb shell settings put secure screensaver_default_component dev.kanso.tv/.AmbientDream
adb shell settings put secure screensaver_enabled 1
adb shell settings put secure screensaver_activate_on_sleep 1
adb shell settings put system screen_off_timeout 300000
```

Test first on Home, then in another idle app, during playback and after a reboot.
If the screen stays black, the screensaver starts during playback or wake is unreliable,
restore your recorded settings using the original namespace (secure or system) and value.
Use `settings delete NAMESPACE KEY` for any setting whose original output was `null`.
No root or persistent ADB connection is required. Do not disable Amazon's power management.

## Automatic updates

Kanso automatically checks the public GitHub latest stable release from Home, at most once every
24 hours after a successful check. Failed checks retry after a while, and holding Settings lets
you check immediately or switch automatic checks off. A newer APK is downloaded privately
without leaving the launcher. Kanso checks the release asset size, SHA-256 if GitHub supplies it,
and the APK package name, version code, exact signer and version name. Invalid downloads are rejected.

When the subtle **Update ready · Hold Settings** hint appears, hold Select on Settings and select
**Install downloaded update**. The first time, allow Kanso to install unknown apps if asked; return to
Kanso and select Install again. Fire OS will show its own installation confirmation. Updates are
not silently installed, do not interrupt playback, and do not uninstall Kanso. Existing layout data
is kept by Android's in-place upgrade. After an upgrade, check that Kanso Home is still bound;
some Fire OS builds require opening Kanso or re-enabling accessibility after a package replacement.
The same permanent Downloader URL remains usable for manual recovery.

## Building

Use JDK 17, Android SDK 35 and Build Tools 35.0.0. The Gradle wrapper downloads Gradle 8.9 and checks its distribution digest.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

Tests use simulated Android devices. On the stick, press Home from playback and then several times in quick succession. Try Home again directly from Amazon Home, wake the stick and restart it without opening another app. Check that repeated Back presses stay on the same tile after exiting All Apps or the preview, and that Settings, app details and uninstall confirmation stay open. Check both the preview and the system screensaver for smooth waves and consistent spacing between all clock and weather rows.

## Publishing an update

1. Increase both version fields in `app/build.gradle`. Run the build and tests above.
2. Point `KANSO_KEYSTORE` and `KANSO_PASSWORD_FILE` at the original private PKCS12 file and its password file outside the checkout. Set `ANDROID_HOME` to the SDK directory.
3. Run `tools/sign.sh`. It verifies the certificate, version, TV entry point and alignment before replacing `dist/kanso.apk`.
4. Push the signed APK and corresponding sources together to `main`. The release workflow tests the code and verifies the signed file, compares the uploaded asset with the original and checks the permanent URL. Only a signed release changes the download. Keep the keystore and password private.

Package ID is `dev.kanso.tv`. The release certificate SHA-256 is `fb9438886533c041970311b0cb0674aa03e645e091a7a2432e1dd194e7ade398`.
