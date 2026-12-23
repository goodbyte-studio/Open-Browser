# Open Browser

An experimental Android browser with a lightweight interface for viewing desktop-oriented web layouts on a phone.

## Project overview

The application uses Kotlin, Jetpack Compose and Android WebView. Its source includes bookmark management, site preferences, URL resolution, browsing sessions and a find-in-page interface.

This is not a standalone Chromium distribution, and desktop Chrome extension compatibility is not established. Website access is subject to the site's policies and authentication requirements.

## Development

- Android Studio and the Android SDK version declared in `app/build.gradle.kts`
- Android 7.0 (API 24) or newer device/emulator
- Gradle wrapper included in the repository

Open the project in Android Studio, synchronize Gradle and configure local debug signing if required. Run the app configuration on a test device.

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

## Goodbyte Studio

Explore the [Goodbyte Studio project portfolio](https://goodbyte-studio.github.io/goodbyte-studio-site/) for the studio's current project listings and updates.
