# seenboard-android

**English** · [Türkçe](README.tr.md)

Android client for [Seenboard](https://github.com/omertahaoztop/seenboard) running in server mode. It shows the same board as the terminal, lets you add notes, finish items and move them between boxes, and fires reminders without Google services. Built for a foldable: a tabbed list on the narrow outer screen, the desktop grid on the inner one.

Android 8.0 (API 26) or newer. The interface follows the device language, English or Turkish.

| Folded | Unfolded |
|---|---|
| ![Folded: tabbed list](docs/screenshots/folded.png) | ![Unfolded: box grid](docs/screenshots/unfolded.png) |

The data in the screenshots is made up.

## What it does

- **Board:** boxes and items from the server's profile. On a narrow screen boxes are grouped into tabs by the part of the title before ` · `; on a wide screen they sit in the profile's grid. Pull down (or the refresh button) to reload; boxes refresh on their own every `refresh` seconds while the app is open, never in the background.
- **Finish:** swipe an item left. It disappears and a snackbar offers Undo for 5 seconds; only then is `done` sent, exactly once. Boxes whose plugin does not support `done` ignore the swipe.
- **Move and reorder:** long-press and drag an item onto another box, or within its box to reorder. Long-press without moving opens a menu with Done and Move….
- **Notes:** the `+` button opens a capture field with the same syntax as `seenboard capture` (`// description  #tag  @from  tomorrow 9:00`). Without a connection the note waits in a queue and is sent later with the same idempotency key, so it is never added twice.
- **Reminders:** the app syncs reminders every 15 minutes and on boot, and sets exact alarms for the next 24 hours. Tapping the notification opens the item.

## Install

Download `seenboard-<version>.apk` and `seenboard-<version>.apk.sha256` from the [latest release](https://github.com/omertahaoztop/seenboard-android/releases/latest) and check the file:

```sh
sha256sum -c seenboard-0.1.0.apk.sha256
```

The release also carries a build provenance attestation:

```sh
gh attestation verify seenboard-0.1.0.apk --repo omertahaoztop/seenboard-android
```

Every release is signed with the same key. `apksigner verify --print-certs seenboard-0.1.0.apk` should print this certificate SHA-256 digest:

```
41e56e9777b6118691c018e20c5e0e43a2b8495bc54ac53fa634ba4d19ff49c5
```

Install it with `adb install seenboard-0.1.0.apk`, or open the file on the phone and allow installs from that source.

## Connect

On first start the app asks for the server address and the token.

- **Address:** the URL `seenboard server` is reachable at, for example `https://seenboard.example.com`. Release builds accept only `https://`. Debug builds also accept `http://` to `localhost`, `127.0.0.1` and `10.0.2.2` (the host as seen from the emulator).
- **Token:** the contents of the server's `token_file` (see [Server](https://github.com/omertahaoztop/seenboard#server)). It is encrypted with a key in the Android Keystore, sent only in the `Authorization` header, and the app opts out of backups.

If the server answers 401 the app forgets the token and returns to this screen. If the phone is lost, write a new token to the server's `token_file`, restart `seenboard server` and give the new token to your other clients.

## Build

JDK 21 and the Android SDK (platform 36, build-tools 37) are needed.

```sh
./gradlew assembleDebug
./gradlew lint testDebugUnitTest
```

A signed release build reads the keystore from the environment:

```sh
SIGNING_KEYSTORE_PATH=... SIGNING_STORE_PASSWORD=... SIGNING_KEY_ALIAS=... SIGNING_KEY_PASSWORD=... ./gradlew assembleRelease
```

Without these variables `assembleRelease` produces an unsigned APK. Pushing a `v*` tag runs the release workflow, which builds, signs, attests and publishes the APK.

## License

MIT
