# Build and test

Use Android Studio with JDK 21 and Android SDK Platform 36. The build uses Android build-tools 35.0.0 and Gradle 8.14.3 through the checked-in wrapper. Install platform-tools for ADB. Accept the SDK licenses and set `ANDROID_HOME` or let Android Studio generate `local.properties`.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
```

- Debug APK comes from `app/build/outputs/apk/debug/app-debug.apk`.
- JVM test report is in `app/build/reports/tests/testDebugUnitTest/index.html`.
- Lint report is in `app/build/reports/lint-results-debug.html`.
- With an Android device or emulator attached, run `./gradlew connectedDebugAndroidTest` for the Room instrumentation test.
- Use `adb install -r app/build/outputs/apk/debug/app-debug.apk` to install over a compatible debug build. Android requires the same debug signing key for an in-place update. An uninstall deletes app data, so export rides before replacing a differently signed build.
- GitHub Actions runs the JVM tests and lint, builds both APKs, and uploads the app APK. It also runs the Room instrumentation test on a headless Android 13 emulator.

BLE behavior needs a real Android phone and the target cluster. Run the [stationary verification](HARDWARE_TESTING.md) on the Samsung and OPPO.
