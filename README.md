# ColorNest

ColorNest organizes imported coloring-page artwork into a searchable personal library.

## Features

- Import images and multi-page PDFs, with each PDF page added as an individual library item (supports drag-and-drop).
- Organize artwork with the full 23-category ColorNest taxonomy, subcategories, and topics.
- Search, sort, favorite, track completion status, and manage items with bulk selection.
- Local-first browser storage via IndexedDB with layered PSD creation, previewing, and transparent PNG export.
- Tracked User Gallery copies kept separate from original line art.
- Exact SHA-256 and perceptual visual duplicate scanning.
- JSON backup, restore, and optional multi-account Google Drive browsing, import, backup, restore, and account-to-account transfer.
- Server-side Gemini AI auto-tagging (with learned local correction preferences) and five-color palette generation.

## Run locally

```bash
npm install
npm run dev
```

The development server runs on `http://localhost:3000`.

## Build and test

```bash
npm test
npm run lint
npm run build
npm start
```

## Configuration

Copy `.env.example` and configure the environment variables you use:

- `GEMINI_API_KEY` — server-side Gemini API key for auto-tagging and AI palette generation.
- `VITE_GOOGLE_CLIENT_ID` — Google OAuth web client ID for optional client-side Google Drive integration.
