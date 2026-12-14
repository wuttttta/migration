# Migration

Moving to a new Android phone? This app lists the apps you installed yourself and turns the
list into QR codes. Scan them with the new phone's camera: a web page opens with every app and
an **Install** button that goes straight to its Play Store page. Tick off apps as you go, and
skip the ones you don't want.

[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="60">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/wuttttta/migration)

Or install the APK from the latest [release](https://github.com/wuttttta/migration/releases).
Only the old phone needs the app.

## How to use

1. **Old phone:** open Migration. All your apps are ticked; untick the ones you don't want.
2. Tap **Show QR codes**. Long lists are split over several codes (about 30 to 40 apps each);
   tap the code or **Next** to page through them.
3. **New phone:** scan each code with the camera app and open the link. The codes add up on
   the same page, which says which ones are still missing.
4. Tap **Install** next to each app. Done apps get ticked; **Hide done** leaves the rest.

No camera handy? **Share links** sends the same links as text (to yourself in a chat, or by
email), and opening them works the same way.

## What it reads and where it goes

- Only apps with a launcher icon that you installed. Preinstalled apps are left out, because
  the new phone has its own.
- For each app: package name, name, and the store that installed it. The import page uses the
  store to offer the right link: F-Droid apps get an F-Droid button; apps from APKs,
  Obtainium or other stores get a "Try Play" link, since they may not be on Play.
- The list travels **inside the QR code**, in the part of the link after `#`, which the browser
  never sends to the server. The page stores it in that browser only (`localStorage`);
  **Forget this list** deletes it. The app has no internet permission.

## What it can't do

- Install apps by itself: Android doesn't let an app install from the Play Store silently,
  so it's one tap per app.
- Copy the home-screen layout: other apps can't read the launcher's layout.

## Building

CI builds every push to `main`: `.github/workflows/release.yml` publishes a signed APK as a
release (tag `v1.0.<run>`), and `.github/workflows/pages.yml` publishes `docs/` to
<https://wuttttta.github.io/migration/>. Locally: `./gradlew assembleRelease` with JDK 17 and
the Android SDK. `signing/release.p12` is committed on purpose so every build has the same
signature and installs over the previous one.
