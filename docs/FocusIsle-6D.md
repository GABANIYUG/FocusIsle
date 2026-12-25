# FocusIsle 6D · First release trial

Record the commit, device, Android API, build variant, font size, and actual result for each run. Leave untested rows open. A successful build alone does not qualify the release.

## Windows checks

Use PowerShell in the repository root with JDK 17 or later. If Java is missing from PATH, use the full path to java.exe in Android Studio's jbr\bin directory. The Java tool reads the SDK path from local.properties, ANDROID_HOME or ANDROID_SDK_ROOT and also checks D:\Android\sdk. Run these one at a time.

~~~powershell
git rev-parse --short HEAD
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:assembleRelease :app:lintRelease :app:assembleDebugAndroidTest
java .\tools\FocusIsleCheck.java --check
~~~

Use one unlocked, disposable emulator for the next commands. Connected tests can replace or uninstall the installed debug app and remove its data. Keep the emulator visible with the display awake. The helper checks that one Android emulator is connected, then runs the full connected debug suite. It requires a fresh test report containing the new launch test.

~~~powershell
java .\tools\FocusIsleCheck.java --test-emulator
.\gradlew.bat :app:installDebug
java .\tools\FocusIsleCheck.java --launch
~~~

Read app\build\reports\androidTests\connected\debug\index.html and app\build\reports\lint-results-release.html. Record counts, failures and skips. The launch command opens an installed copy. It can reuse an existing task. For a cold launch, restart the phone or emulator with no active timer, unlock it and open the app. The tool samples screenshots in memory without saving them. Frame variation can catch blank screens but cannot prove that all controls work.

## If the display is black

1. Press Android Home. If the launcher is black too, stop the AVD in Device Manager and use Cold Boot. If that persists, stop the AVD, change Graphics to Software in the AVD settings and cold boot again. Avoid Wipe Data.
2. If ADB reports offline, wait for boot. With the emulator running and no other ADB work in progress, try the following, then repeat the connection check.

~~~powershell
& "D:\Android\sdk\platform-tools\adb.exe" reconnect offline
java .\tools\FocusIsleCheck.java --check
~~~

3. If Android Home works, unlock the device and run --launch. A focus failure can indicate a dialog, lock or crash. A BLACK or UNIFORM result describes the frame received from Android. If CONTENT appears while the laptop window is black, compare the emulator display with a physical test device.
4. For app-only failures, reproduce once, then inspect current ADB evidence locally. Share only relevant FocusIsle frames and timestamps.

~~~powershell
$adb = "D:\Android\sdk\platform-tools\adb.exe"
& $adb shell dumpsys activity exit-info com.yug.focusisle
& $adb logcat -b crash -d -v threadtime -t 120
~~~

## Real device trial

Use a spare test profile on the oldest supported API (31) and a current Android version. Include a signed release installation on a physical phone. Use a consistent signing key for upgrades and a separate test device or profile for debug. Do not uninstall a profile holding the history you want to verify. The release trial requires no developer menu.

| Check | Expected result | Observed / device |
|---|---|---|
| Fresh launch and relaunch | Home draws, the first focus action works and debug controls are absent in release | |
| Upgrade from 6B or 6C | Sessions, Sunlight, placed objects, a partial project and an earned postcard survive the upgrade | |
| Airplane mode | Start a session, pause, leave, reopen and resume. The same intention and timer return | |
| Reset a paused session | No history, extra minutes, project credit or Sunlight | |
| Complete 15 min from a fresh profile | One history row, +3 Sunlight, 15 lifetime minutes and 15/30 Grove minutes | |
| Finish another 15 min while locked | One more row, +3 Sunlight and exactly one Grove postcard. Reopening it grants nothing | |
| Permissions on/off | Repeat with alerts and exact alarms each allowed and denied, all four combinations where available. Denied alerts stay silent. Record any delay with inexact alarms and check recovery on reopening | |
| Background process death on debug test emulator | Press Home, use adb shell am kill com.yug.focusisle, let the deadline pass and reopen. Check a single reward even if the receiver also ran | |
| Rotation and large text | Try 200% text, portrait and landscape. Reach Begin Focus, final shop card, Builder actions, Journal day details and Settings | |
| TalkBack | Find all four destinations, hear remaining time on request, select a day and manage a placed object without tapping the map | |
| Reduce motion | Enable in Settings, relaunch, confirm the toggle persisted. On a level 5 profile check static sparkles. Also try system animations off | |
| Battery and idle | Compare matched 15-minute locked runs with and without a timer on the same phone. Record battery change, temperature, unexpected wakes and notification time. Repeat anomalies | |
| Collection and purchase | A missing item links to Shop. Insufficient funds preserve the balance. A full grid or stored building never blocks starting a session | |

## Student walkthrough

Give each volunteer a fresh test profile. Ask them to start a study session, find what they earned, and decide what to do next. Let them try before giving hints. Record time to start, where they hesitated, whether they understood the reward, and whether they could find their next project. Use anonymous notes and avoid collecting their personal study content.

| Tester code | Started unaided | Explained reward | Found next project | Friction or bug | Retest |
|---|---|---|---|---|---|
| A | | | | | |
| B | | | | | |
| C | | | | | |

Keep the build in testing if startup is blank, a timer loses state, history disappears, credit duplicates, or a core action is unreachable. Record the reproduction steps and retest the corrected build before release.
