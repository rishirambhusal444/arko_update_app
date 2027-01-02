# Arko Update for Android

Kotlin and Jetpack Compose source for the 0.5.12 preview build. The Android project is in **android/**. Its Gradle build packages **web/dist/** as offline assets. Keep both directories together.

## Control Room

Contributors and reporters send stories and local notices for review. Editors can publish their own local stories and non-federal notices immediately. Senior editors can also publish national and international news and federal notices. **Import notices** previews a JSON export before publishing eligible notices and queuing any that require senior review.

Choose **Use current location** at the event to confirm local coverage. A private story draft can wait for location access. The server resolves rounded coordinates using [Open Knowledge Nepal boundaries](https://localboundries.oknp.org/) under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Local news shows an approximate point. Local notices show only the area. Official notices use the issuing office's area.

Use **News review** or **Notice review** to select another contributor's submission. After reading it, choose the publication area when available and enter a review note. **Approve and publish** publishes immediately. News decisions and notice returns or declines require at least five characters of feedback. Authors can find feedback under **My stories** or **Notices**.

The admin panel is for **Team access**. Super Admins review role applications and agreements in the web Control Room.

## Build

Use Android Studio with the Android 37 SDK and JDK 25 for Gradle. On Windows run **build-android.cmd** from the repository root. Alternatively, open **android/** in Android Studio or run the following from that directory.

    ./gradlew assembleDebug lintDebug

The APK is written to **android/app/build/outputs/apk/debug/app-debug.apk**. This is a debug build. A fresh checkout uses your own local signing key.

## Local testing

The bundled sample news and office directory work offline. The [web and newsroom project](https://github.com/rishirambhusal444/arkoupdate_web) provides published news, reviewed notices and account services. The app connects to the hosted newsroom for sign-in and live content. For local testing on a physical phone, connect by USB, enable debugging and run **Connect-Arko-Phone.cmd**.

Native Google sign-in uses Android Credential Manager and the newsroom's existing Google verification endpoints. This repository's preview APK is signed with the development machine's debug key. A different build machine or production signing key needs its own Android OAuth client in Google Cloud for package `com.arkoupdate.app` and that key's SHA-1. The web OAuth client ID is configured on the newsroom server. Never commit private signing material.

## 0.5.10 preview

The mobile feed uses full-photo vertical paging for news and local stories. The header has a compact search button, and the breaking strip advances every three seconds. Open Profile to sign in with Google or an existing staff password; Google may ask for a username on first registration or the existing Arko password to link an account. Newsroom roles then enter the native Control Room. Editors have separate news and notice review queues, plus lists of their published and returned or declined decisions. Contributors see review status and feedback. These new queues require the matching newsroom backend deployment. Selected-text poster formatting is available in the hosted web Control Room, not in the native Android editor. The account session currently lasts only while the app process remains open. This debug APK needs a real device sign-in test before it is treated as a final release.

Version 0.5.10 aligns the native publishing buttons with local, national and international scope. Super Admin accounts can manage access but cannot submit imported notices or directly change staff roles without a reviewed role application. Role application review remains in the web Control Room.
