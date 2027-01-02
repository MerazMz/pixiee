<p align="center"><img src="docs/icon.png" width="128" alt="Pixiee icon"></p>
<h1 align="center">Pixiee</h1>
<p align="center">A fast, dark, fully offline photo gallery for Android.</p>
<p align="center"><a href="https://github.com/MerazMz/pixiee/releases/latest/download/Pixiee.apk"><b>Download the APK</b></a> · <a href="https://github.com/MerazMz/pixiee/releases">All releases</a></p>

![Selection, albums, photo viewer and Void gesture, shown with sample images](docs/screenshots.png)

## Features

- **Swipe to delete:** swipe a photo up to send it to Trash with a genie effect, and down to bring it back.
- **Filmstrip:** tap or drag the thumbnails under a photo to move through the album.
- **Twist to rotate:** turn a JPEG, PNG or WebP with two fingers. It saves without re-encoding the image.
- **Albums:** hold and drag to reorder, pick covers, and pinch to change the grid size.
- **Move and copy:** send selected photos to another album's folder, including on an SD card. Create, rename, merge or delete albums from their side menu.
- **Guest lock:** hand over your phone showing only the photos you chose, with optional time limits.
- **Void:** an encrypted private space for photos you want out of the gallery.
- **Offline:** the app doesn't request internet permission, and has no ads, accounts or tracking.

## Install

1. Download [Pixiee.apk](https://github.com/MerazMz/pixiee/releases/latest/download/Pixiee.apk) on a phone running Android 8.0 or later.
2. Open it, and allow installs from your browser or file manager if Android asks.
3. Allow photo access. On Android 11 and later, also allow all-files access, which lets Pixiee trash photos without asking each time.

## Void

Choose **Occlude** on a photo to encrypt it, check the encrypted copy, and remove the original from shared storage.

To open Void, hold **Trash** for 2 seconds, slide to **Photos** without lifting, then confirm your screen lock.

> [!WARNING]
> Void photos exist only inside Pixiee. **Uninstalling the app or clearing its data permanently deletes them**, so restore them first. Keep a separate backup of anything important: this is an early release that has not been independently security audited.

Occluding a photo can't remove copies that already exist elsewhere, such as in chats or cloud backups. Void uses [Tink](https://github.com/tink-crypto/tink-java) streaming encryption, with its key protected by Android Keystore.

## Build

You need the Android SDK and JDK 17 or later.

```bash
git clone https://github.com/MerazMz/pixiee.git
cd pixiee
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. Release builds use your local debug key unless you add a `keystore.properties` file with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Never commit that file.

## Contribute

Issues and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) for the branch and pull request steps. For larger changes, please open an issue first. Keep each pull request to one change, and include a screenshot or recording for anything visual. Please don't attach private photos.

Pixiee is written in Kotlin with Jetpack Compose. The code is in `app/src/main/java/me/meraz/pixiee`.

## License

[MIT](LICENSE). The Outfit font is under the [SIL Open Font License](licenses/Outfit-OFL.txt).
