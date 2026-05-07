# Android APK Build Notes

This workspace now contains a real Android project in:

- `settings.gradle.kts`
- `build.gradle.kts`
- `app/`

## What it does

The Android app prototype:

- checks for real cellular transport with `ConnectivityManager`
- allows a demo simulation switch for testing
- counts active session time up to 1 hour
- locks the build after 60 minutes
- requires a signed activation key to reactivate
- uses a modern Jetpack Compose UI

## Why the APK was not generated here

This machine currently has:

- Java `1.8.0_491`
- no Gradle on PATH
- no confirmed Android SDK / build-tools in the workspace

A modern Android build with the included Gradle files expects:

- Java 17+
- Android SDK platform 34
- Android build tools
- Gradle wrapper or Android Studio

## Build the APK

Open this folder in Android Studio and let it install the Android SDK and Gradle dependencies, then build:

1. Open the project root.
2. Sync Gradle.
3. Run `Build > Build APK(s)`.

If you prefer command line after installing the toolchain:

1. Generate or add a Gradle wrapper.
2. Run `.\gradlew assembleDebug`

The APK will be created under:

- `app/build/outputs/apk/debug/app-debug.apk`

## Important security note

The activation secret is still embedded in the app for prototype purposes. For production:

- move token issuance to a server
- validate keys server-side
- avoid shipping the signing secret inside the client
