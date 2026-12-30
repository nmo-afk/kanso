# Kanso

A small, offline home screen for Fire TV. Four columns of original app artwork, a soft blue gradient, a focus glow and a clock.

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
| Back on Home | Leave Kanso and temporarily allow the stock launcher through |

Home starts with all launchable apps. New installs appear automatically. Apps with both standard and TV entries appear once, with the TV entry preferred.

Kanso keeps wide TV banners intact. If an app supplies a square icon in place of a banner, Kanso can extend the icon’s flat background across the tile and place the name beside the logo. Longer names and icons with uneven backgrounds keep the stacked layout. All artwork comes from your installed apps. The static gradient uses the original midnight blue as its base. Kanso draws it once when the home screen opens.

## Optional Home button support

Open Kanso normally first. Check that your apps launch and that Settings opens. To try the Home shortcut, turn off any competing launcher override, then enable **Kanso Home** in the device’s accessibility settings if listed. Disable that service to stop the shortcut. A second launcher can stay installed.

When enabled, Kanso Home responds to Amazon Home window changes and the system’s Home signal. It can also open Kanso after a restart. If repeated presses leave Amazon Home in front, Kanso tries once more after the last event. Opening Kanso, going to Fire TV Settings or Search, putting the device to sleep or pressing Back on Kanso Home cancels that retry.

The service does not read screen contents, filter keys or change other accessibility services. Amazon Home may appear briefly. Some Fire OS builds may hide the accessibility switch or block the redirect. Kanso still works as a standalone app.

## Building

Use JDK 17, Android SDK 35 and Build Tools 35.0.0. The Gradle wrapper downloads Gradle 8.9 and checks its distribution digest.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

Tests use simulated Android devices. On the stick, press Home from playback and then several times in quick succession. Try Home again directly from Amazon Home, wake the stick and restart it without opening another app. Check that Back still lets you visit Amazon Home and that Settings, app details and uninstall confirmation stay open.

## Publishing an update

1. Increase both version fields in `app/build.gradle`. Run the build and tests above.
2. Point `KANSO_KEYSTORE` and `KANSO_PASSWORD_FILE` at the original private PKCS12 file and its password file outside the checkout. Set `ANDROID_HOME` to the SDK directory.
3. Run `tools/sign.sh`. It verifies the certificate, version, TV entry point and alignment before replacing `dist/kanso.apk`.
4. Push the signed APK and corresponding sources together to `main`. The release workflow tests the code and verifies the signed file, compares the uploaded asset with the original and checks the permanent URL. Only a signed release changes the download. Keep the keystore and password private.

Package ID is `dev.kanso.tv`. The release certificate SHA-256 is `fb9438886533c041970311b0cb0674aa03e645e091a7a2432e1dd194e7ade398`.
