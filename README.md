# Open Browser

An experimental Android browser with a lightweight interface for viewing desktop-oriented web layouts on a phone.

## Project overview

The application uses Kotlin, Jetpack Compose and Android WebView. Its source includes bookmark management, site preferences, URL resolution, browsing sessions and a find-in-page interface.

This is not a standalone Chromium distribution, and desktop Chrome extension compatibility is not established. Website access is subject to the site's policies and authentication requirements.

## Development

- Android Studio and the Android SDK version declared in `app/build.gradle.kts` (currently compile SDK 37).
- Android 7.0 (API 24) or newer device/emulator
- Gradle wrapper 9.3.1 (`gradlew` shell script; a Windows `gradlew.bat` is not included)

Open the project in Android Studio and synchronize Gradle. The debug signing configuration expects a local `debug.keystore` in the repository root (gitignored); configure it before assembling or installing a debug APK. Run the app configuration on a test device. Unit tests can be run from Android Studio's Gradle panel, or use `./gradlew :app:testDebugUnitTest` in a compatible Unix shell after setting up the required SDK and signing configuration.

## Project structure

| Directory | Purpose |
| --- | --- |
| `app/src/main/java/com/example/core` | Browser models and URL handling |
| `app/src/main/java/com/example/engine` | Browser engine abstraction and WebView integration |
| `app/src/main/java/com/example/data` | Local bookmarks and settings |
| `app/src/main/java/com/example/ui` | Compose browser, bookmarks and settings screens |
| `app/src/test` | Core and persistence tests |

## Status

Experimental project, not a stable browser release. Do not use it to circumvent website access restrictions or workplace security controls. Test with non-sensitive sites and dummy accounts.

## License status

No `LICENSE` file has been published for this repository. Source visibility alone is not a license grant; confirm redistribution terms with the maintainer.

## Goodbyte Studio

Explore the [Goodbyte Studio project portfolio](https://goodbyte-studio.github.io/goodbyte-studio-site/) for the studio's current project listings and updates.
