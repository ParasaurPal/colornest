# ColorNest

ColorNest organizes imported coloring-page artwork into a searchable personal library. It is a library manager, not a drawing or coloring editor.

## Features

- Android app and installable web app (PWA).
- Import images and PDFs, with PDF pages added as individual library items.
- Organize artwork by category and subcategory; search, sort, favorite, and track completion.
- Store original artwork as layered PSD files, with PNG export when requested.
- Browse and manage files in the user's own Google Drive account.
- Optional Gemini-powered tagging and color-palette tools.
- Local library storage with optional user-controlled cloud backup and transfer.
- Duplicate scanning, artwork cleanup, and bulk library management.

## Android

The Android project is at the repository root.

Build a debug APK:

```bash
./gradlew :app:assembleDebug
```

For a signed release, configure the repository Actions secrets used by the release workflow:

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`

Then run **Actions → Signed ColorNest Release**, enable stable release publishing, and download the APK from the repository's Releases page.

## Web app

The browser app is in `web/`.

```bash
cd web
npm install
npm test
npm run build
```

The production output is written to `web/dist/`. See [the web app guide](web/README.md) for configuration and deployment.

## Cloud setup

Google Drive features use the Google account the user chooses to connect. Enable the Google Drive API and configure OAuth client IDs for the Android package and deployed web origin.

Optional Gemini features require Firebase AI Logic and App Check configuration. Web settings are documented in `web/.env.example`; Android Firebase configuration is supplied through `app/google-services.json` when enabled.

Do not commit private signing keys, service-account credentials, OAuth client secrets, or populated environment files.
