# ColorNest

ColorNest is a native Android library for importing coloring artwork, converting PDF pages to PNG previews and layered PSD files, organizing pages, and sharing artwork with drawing apps.

## Android build

The repository builds with Gradle and GitHub Actions.

- Package: `com.parasaurpal.sketchbook`
- Minimum Android version: Android 7.0 (API 24)
- Compile / target SDK: 36
- Build locally: `bash ./gradlew assembleDebug`
- Output: `app/build/outputs/apk/debug/app-debug.apk`

Every push to `main` runs the Android build workflow. Successful builds are attached to the workflow run and published as the `ColorNest Android APK` prerelease on the repository Releases page.

## Google Drive backup and restore

Drive is optional and is never contacted automatically.

1. Open ColorNest.
2. Tap **CONNECT DRIVE FOLDER**.
3. In Android's folder picker, open Google Drive and choose the folder where you want ColorNest backups stored. Confirm folder access.
4. Tap **BACK UP TO DRIVE** whenever you want to upload the current library.
5. On another install or device, connect the same folder and tap **RESTORE FROM DRIVE**.

The backup contains the library manifest, PNG previews, and PSD files. Restoring merges by artwork ID: matching IDs are replaced and unrelated local artwork is retained.

The Android system folder picker handles access to the selected Drive folder. This avoids embedding Google OAuth client secrets or requesting broad access to the user's entire Drive. The app only reads or writes the folder after the user explicitly selects it and starts a backup or restore.

## PSD format

Imported artwork is stored locally as a PNG preview and a layered PSD with three layers:

1. Lines — imported artwork
2. Coloring — transparent blank layer
3. Background — pure white

## Important signing note

The current automated build produces an installable debug-signed APK. Debug signing is suitable for testing, but separate clean GitHub runners may generate different debug signing keys. For seamless in-place updates across releases, configure a persistent release keystore in GitHub Actions secrets and use it for release builds.
