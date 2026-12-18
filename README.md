# ColorNest Web

ColorNest is a browser-based library for organizing coloring-page artwork. It is a library manager, not a drawing or coloring editor.

## Features

- Responsive interface for desktop, tablet, and mobile.
- Installable Progressive Web App (PWA) with an offline app shell.
- Import multiple images and PDFs; each PDF page becomes a separate library item.
- Search, category and subcategory navigation, difficulty filters, favorites, completion status, and sorting.
- Local-first library storage in the browser using IndexedDB.
- Layered PSD storage and export, with PNG sharing options.
- User Gallery copies that keep shared/exported copies separate from originals.
- Duplicate detection, bulk actions, JSON backup and restore.
- Optional Google Drive browsing, import, library backup/restore, and account-to-account transfer.
- Optional Gemini artwork tagging and color-palette generation.

## Run locally

```bash
npm install
cp .env.example .env.local
npm run dev
```

The development server prints the local URL after startup.

## Build and test

```bash
npm test
npm run build
npm run preview
```

The production build is written to `dist/`.

## Configuration

Copy `.env.example` to `.env.local` and configure the public client-side settings you intend to use:

- `VITE_GOOGLE_CLIENT_ID` — Google OAuth web client ID for optional Drive features.
- `VITE_FIREBASE_API_KEY`, `VITE_FIREBASE_PROJECT_ID`, and `VITE_FIREBASE_APP_ID` — Firebase web app configuration used by the optional Gemini integration.
- `VITE_RECAPTCHA_ENTERPRISE_SITE_KEY` — optional Firebase App Check site key for production AI requests.

Do not put service-account credentials, private keys, or server secrets in Vite environment variables; values prefixed with `VITE_` are included in the browser bundle.

Google Drive features require the Drive API to be enabled and the deployed site origin to be authorized in the Google OAuth web client. Users choose when to connect an account and initiate Drive operations.

## Deploy

This is a Vite application. For Vercel, use:

- Framework preset: **Vite**
- Root directory: repository root
- Build command: `npm run build`
- Output directory: `dist`

For Firebase Hosting, the included `firebase.json` publishes `dist/`. Build first, then deploy from this directory with the Firebase CLI.

## Data and privacy

The library is stored locally in the browser by default. Cloud operations are optional and use accounts the user connects. Clearing browser site data can remove the local library, so export a backup before clearing site data or changing browsers.
