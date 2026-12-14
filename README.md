# Migration

Moving to a new Android phone? Migration lists the apps you installed yourself and shows the
list as QR codes. On the new phone, the same app scans them and lists every app with an
**Install** button that opens its page in the Play Store app. Skip the ones you don't want.

Everything goes from one screen to the other camera. The app has **no internet permission**:
the list never leaves the two phones.

[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="60">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/wuttttta/migration)

Or install the APK from the latest [release](https://github.com/wuttttta/migration/releases).
Install it on **both** phones.

## How to use

1. **Old phone:** open Migration. All your apps are ticked; untick the ones you don't want.
2. Tap **Show QR codes**. A long list is split over several codes (roughly 25 to 30 apps each);
   tap the code or **Next** to page through them.
3. **New phone:** open Migration → **New phone? Import apps** → **Scan**, and point the camera at
   each code. The screen says which codes are still missing.
4. Tap **Install** next to each app. Apps already on the phone show **Installed** by
   themselves; tick others by hand. **Hide done** leaves only what's left.

No camera? **Share as text** on the old phone sends the codes as text. Send it to yourself any
way you like, then on the new phone share it to Migration or copy it and tap **Paste**.

## What it reads

- Only apps with a launcher icon that you installed. Preinstalled apps are left out, because
  the new phone has its own.
- For each app: package name, name, and the store that installed it. Apps that didn't come
  from the Play Store show where they came from (F-Droid, Obtainium, an APK…) and get a
  **Find** button instead, since they may not be on Play.
- The imported list is kept in the app's private storage on the new phone. **Forget list**
  deletes it.

Permissions: camera (only for scanning, asked the first time you tap Scan). Nothing else.

## What it can't do

- Install apps by itself: Android doesn't let an app install from the Play Store silently, so
  it's one tap per app.
- Copy the home-screen layout: other apps can't read the launcher's layout.

## Building

CI builds every push to `main` and publishes a signed APK as a release (tag `v1.0.<run>`),
which Obtainium picks up. Locally: `./gradlew assembleRelease` with JDK 17 and the Android
SDK. `signing/release.p12` is committed on purpose so every build has the same signature and
installs over the previous one.
