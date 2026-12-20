# Arko Update for Android

Kotlin and Jetpack Compose source for the 0.5.2 development build. The Android project is in **android/**. Its Gradle build packages **web/dist/** as offline assets. Keep both directories together.

## Build

Use Android Studio with the Android 37 SDK and JDK 25 for Gradle. On Windows run **build-android.cmd** from the repository root. Alternatively, open **android/** in Android Studio or run the following from that directory.

    ./gradlew assembleDebug lintDebug

The APK is written to **android/app/build/outputs/apk/debug/app-debug.apk**. This is a debug build. A fresh checkout uses your own local signing key.

## Local testing

The bundled sample news and office directory work offline. The [web and newsroom project](https://github.com/rishirambhusal444/arkoupdate_web) provides published news, reviewed notices and account services. Start its reader on port 8031. Port 8035 is optional for disposable test users. For a physical phone connect by USB, enable debugging and run **Connect-Arko-Phone.cmd**. Account tools open in the browser. Local links require the laptop connection.

Before a public release, configure your own HTTPS endpoints and signing key. The release endpoint in this snapshot is a placeholder. Never commit private signing material.

## 0.5.2 preview
The mobile feed uses full-photo vertical paging for news and local stories. Use the header search, or open Profile for settings and browser access to the Control Room. The APK uses local development endpoints.
