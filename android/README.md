# Keepsky for Android

The Android version of Keepsky: your flights on a globe, alerts, a passport of where you have been, the flight feed, and friends to compare with.
It is written in Kotlin with Jetpack Compose and runs on Android 8.0 (API 26) and newer. The iPhone app in `../Keepsky`
is the reference for what it does, and `../backend` is the server for the feed, friends and Premium.

## What is where

- `core/`: everything that isn't Android. Flights, alerts, delay forecast, feed, plans, dates and map maths, with unit
  tests that run on any computer.
  `server/` holds what goes through a Keepsky server for one person alone, sealed on the phone first: live pages
  (`LivePages.kt`, `LiveSummary.kt`) and the same flights on your own devices (`DeviceSync.kt`, `SyncMerge.kt`), in the
  iPhone's own format (`SyncWire.kt`). Flights friends send as a link are in `friends/SharedFlights.kt`.
- `app/src/main/kotlin/app/keepsky/ui/`: the screens. They know nothing of Android itself: what they need from the
  phone goes through `ui/kit/Device.kt`. `ui/AppShell.kt` holds the tabs and the way between screens.
- `app/src/main/kotlin/app/keepsky/platform/`: what only a phone can do.
  - `Graph.kt` builds the stores and connects them.
  - `Stores.kt`: files, secrets (encrypted with a key in the phone's key store) and the connection.
  - `Alerts.kt`: notifications, and reminders set with the alarm clock.
  - `Glance.kt`: what shows of your flights outside the app, and when it is drawn again. `LockScreen.kt` is the countdown
    on the lock screen, `Widgets.kt` and `WidgetDrawing.kt` the widgets. What they say is decided in the core
    (`Countdown.kt`, `WidgetFaces.kt`).
  - `RefreshWorker.kt`: checks flights and sends waiting posts while the app is closed.
  - `PlayBilling.kt`: subscriptions through Google Play.
  - `AndroidDevice.kt`, `PhotoPrep.kt`, `FeedPhotos.kt`: sharing, picking, preparing and showing photos.
- `app/src/androidTest/`: a walk through the real app on an emulator, and the countdown and widgets at several sizes.
- `RELEASE.md`: putting it on Google Play. `THIRD_PARTY_NOTICES.md`: whose work is in it.

## Build it on Windows

### With Android Studio

1. Install [Android Studio](https://developer.android.com/studio) (Narwhal 3 Feature Drop or newer). It is free and
   brings Java and the Android tools with it.
2. **File > Open** and pick this `android` folder, not the folder above it. The first sync downloads the libraries and
   takes some minutes. If it asks to install an SDK platform, let it.
3. **Tools > Device Manager > Add a new device**, pick a Pixel and a recent Android version.
4. Choose that device at the top and press **Run**.

If the emulator says it can't start, turn on virtualization in the computer's BIOS, and **Windows Hypervisor Platform**
under "Turn Windows features on or off".

To use a real Android phone instead: Settings > About phone, tap **Build number** seven times, then turn on
**USB debugging** under Developer options and plug it in.

### From the command line

In PowerShell, in this folder:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat :core:test            # unit tests, no phone needed
.\gradlew.bat :app:assembleDebug    # app\build\outputs\apk\debug\app-debug.apk
.\gradlew.bat :app:installDebug     # onto the running emulator or phone
.\gradlew.bat :app:lintDebug
```

The debug app is called `xyz.mahakf.keepsky.debug`, so it installs beside the one from Google Play.

## See it working without any key

Open Keepsky and pick the sample trip on the first pages, or turn on sample trips in Settings. Without a server address
the feed then shows invented posts too. Everything made up is marked as a sample.

- **Real flights** need a Keepsky server whose flight lookups are on. The app asks it and says so in Settings > Flight data.
- **The real feed and Premium** need a Keepsky server. Put its address in `gradle.properties` as `keepsky.serverUrl`,
  pass it for one build with `-Pkeepsky.serverUrl=https://...`, or type it in Settings.

Debug builds also ask adsb.fi where a plane is. Its data is for personal, non-commercial use, so release builds don't.

## Tests on an emulator

The emulator test opens the app with sample data, walks through it and takes pictures. `connectedDebugAndroidTest`
removes the app afterwards, and the pictures with it, so to keep them run it by hand:

```powershell
.\gradlew.bat :app:installDebug :app:installDebugAndroidTest
adb shell am instrument -w xyz.mahakf.keepsky.debug.test/androidx.test.runner.AndroidJUnitRunner
adb pull /sdcard/Android/data/xyz.mahakf.keepsky.debug/files/shots
```

`adb` is in `%LOCALAPPDATA%\Android\Sdk\platform-tools`. The run worked when it ends with `OK`; the command itself
doesn't report a failure any other way.

GitHub runs the unit tests, lint and builds for every change: `../.github/workflows/android-tests.yml`. The finished test
app is under **Artifacts** on each run.

## Languages

English, Spanish, French, German, Japanese, Hindi and simplified Chinese, as on the iPhone. The app follows the phone's
language, or from Android 13 on the one picked for it in the phone's settings (Apps > Keepsky > Language).

Every sentence goes through `tr("English %@", value)` or `trCount(n, "%@ flight", "%@ flights")`. After adding or
changing one, or after a merge that brought some:

```
python3 tools/strings.py              # writes the tables again, and lists what has no translation yet
python3 tools/strings.py --missing    # the same list as JSON, to fill in
```

It takes a translation from the iPhone's `Localizable.xcstrings` when the iPhone says the same sentence, and otherwise
from `tools/machine-translations.json`. **Those were made by a machine and no native speaker has checked them.** Correct
them there, never in `core/src/main/resources/strings` or `res/values-*`, which are written over. Legal terms stay in
English until someone who may write them does: they are listed under `_english` in the same file. Until a sentence has a
translation it shows in English. A merge conflict in a table is settled by running the script again.

While the iPhone's newest words are on another branch, add `--catalogs origin/<branch>`. A unit test fails when the
tables don't match the code.

## Permissions

The app itself asks for the internet, the state of the connection, notifications, and being told about a restart (alarms
are gone after one). Photos come through Android's own picker, which needs no permission. The libraries add a few that
Android grants without asking: background work adds keeping the phone awake while it checks and running a foreground
service, and Play Billing adds billing.
