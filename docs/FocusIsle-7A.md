# FocusIsle 7A · Release build and restore checks

Run from the project root in PowerShell with JDK 17 or later. Stop on an error. No signing credentials are required for this step.

~~~powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:assembleRelease :app:lintRelease :app:bundleRelease
java .\tools\FocusIsleRelease.java
~~~

Inspect app\build\reports\lint-results-release.html. The checker expects one AAB in app\build\outputs\bundle\release and one merged release manifest from this build. It checks the manifest, looks for known demo strings in the bundle's DEX files, and inspects the ELF load segments in ARM64 and x86-64 libraries. This is a local check. It cannot verify signing, all debug code, or Play acceptance. If a library fails, identify its source before changing dependencies.

~~~powershell
.\gradlew.bat :app:dependencies --configuration releaseRuntimeClasspath
~~~

## Packaging

With SDK Build Tools 35 or later, check the release APK separately. Adjust the SDK path if needed.

~~~powershell
$buildTools = Get-ChildItem "D:\Android\sdk\build-tools" -Directory |
    Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' -and ([version]$_.Name).Major -ge 35 } |
    Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
if (-not $buildTools) { throw "Install Android SDK Build Tools 35 or newer." }
$apk = @(Get-ChildItem .\app\build\outputs\apk\release\*.apk)
if ($apk.Count -ne 1) { throw "Select exactly one release APK." }
& (Join-Path $buildTools.FullName 'zipalign.exe') -c -P 16 -v 4 $apk[0].FullName
~~~

Expect Verification successful. Before distribution, also use bundletool dump config on the actual signed bundle and check for PAGE_ALIGNMENT_16K when shipping uncompressed native libraries. Test the generated APKs on a 16 KB device. See [Android's page size guide](https://developer.android.com/guide/practices/page-sizes).

## Restore trial

Use only a disposable emulator for connected tests. They may remove the debug app's data. With one emulator online and unlocked, run the full suite.

~~~powershell
& "D:\Android\sdk\platform-tools\adb.exe" devices
.\gradlew.bat :app:connectedDebugAndroidTest
~~~

Check the connected test report for all four FocusIsleRestoreTest cases. They simulate the marker that the Android backup agent writes after restoring the main database. They do not exercise the system backup transport.

Use a separate test profile and the same signing key on both devices for a real Android backup and restore trial. Use fictional study notes. Never wipe a personal device to test this.

1. Record the profile, history, reflection, purchases, island layout, project and postcard. Start a timer, then back up the app using Android backup with the session still open.
2. Restore to a second test device. Verify the permanent data returned, the unfinished timer is gone, and no extra session or Sunlight appeared. Check that a new timer survives reopening. Repeat with a paused timer.
3. On the original device, verify that an ordinary app restart preserves the active timer. Repeat for pause and resume, and for an in-place app update.
4. In debug, verify that Demo Mode still opens a separate profile. Release must always open the real profile, even if old developer preferences exist.

Keep the signed release trial, startup checks and physical device checks open until verified on Android. Record the build commit, Android version, device and actual result for each check. Keep keys and passwords outside Git.
