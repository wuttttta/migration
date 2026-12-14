# Migration

Moving to a new Android phone? Migration lists the apps you installed yourself, encrypts the
list on the phone and gives you **one QR code**. On the new phone, the same app scans it and
lists every app with an **Install** button that opens its page in the Play Store app. Skip
the ones you don't want.

The list travels through [pastebox](https://paste.chatstats.wtf) **encrypted** (AES-256-GCM).
The key is made on the old phone and exists only inside the QR code, so the server stores
ciphertext it can't read. The paste expires after 7 days. Anyone who photographs the QR code
in that time can read the list.

[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="60">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/wuttttta/migration)

Or install the APK from the latest [release](https://github.com/wuttttta/migration/releases).
Install it on **both** phones.

## How to use

1. **Old phone:** open Migration. All your apps are ticked; untick the ones you don't want.
2. Tap **Show QR codes**. The list is encrypted and uploaded, and one QR code appears.
3. **New phone:** open Migration → **New phone? Import apps** → **Scan**, and point the camera at
   the code. The app downloads the list and decrypts it.
4. Tap **Install** next to each app. Apps already on the phone show **Installed** by
   themselves; tick others by hand. **Hide done** leaves only what's left.

**No internet?** If the upload fails, the app offers **offline codes** instead: the list goes
inside the QR codes themselves, split over several codes for a long list (roughly 25 to 30
apps each), and nothing is uploaded. Scan them all; the screen says which are still missing.

No camera? **Share as text** on the old phone sends the offline codes as text. Send it to yourself any
way you like, then on the new phone share it to Migration or copy it and tap **Paste**.

## What it reads

- Only apps with a launcher icon that you installed. Preinstalled apps are left out, because
  the new phone has its own.
- For each app: package name, name, and the store that installed it. Apps that didn't come
  from the Play Store show where they came from (F-Droid, Obtainium, an APK…) and get a
  **Find** button instead, since they may not be on Play.
- The imported list is kept in the app's private storage on the new phone. **Forget list**
  deletes it.

Permissions: camera (only for scanning, asked the first time you tap Scan) and internet (only
to upload and download the encrypted list on pastebox). Nothing else.

## What it can't do

- Install apps by itself: Android doesn't let an app install from the Play Store silently, so
  it's one tap per app.
- Copy the home-screen layout: other apps can't read the launcher's layout.

## Building

CI builds every push to `main` and publishes a signed APK as a release (tag `v1.0.<run>`),
which Obtainium picks up. Locally: `./gradlew assembleRelease` with JDK 17 and the Android
SDK. `signing/release.p12` is committed on purpose so every build has the same signature and
installs over the previous one.
