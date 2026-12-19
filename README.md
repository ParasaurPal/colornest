# ColorNest (Android)

Native Android coloring-page library built with Kotlin, Jetpack Compose, Material 3, Room, and Firebase AI Logic.

## Features

- **Multi-page PDF & image import**: Uses Android's native `PdfRenderer` and Storage Access Framework (`OpenMultipleDocuments`) to import PDFs and images from device storage or Google Drive, automatically removing neutral white paper into transparent PNGs.
- **Full 23-category taxonomy**: Organize illustrations by category, subcategory, and topic, with live library filter counts (`All`, `User Gallery`, `Originals`, `Favorites`, `In Progress`, `Completed`, `Easy`, `Medium`, `Intricate`), search, sorting, and bulk actions.
- **Local storage with Room**: Stores metadata in Room (`colornest.db`) and transparent PNG assets inside app storage, keeping User Gallery copies separate from original line art.
- **Layered PSD & PNG export**: Built-in Kotlin PSD writer exports 3-layer Photoshop `.psd` files (`White Background`, `Blank Coloring Layer`, and `Line Art` / `Colored Artwork` in Multiply blend mode) alongside transparent PNGs via `FileProvider` sharing or Save dialogs.
- **Duplicate detection**: Scans exact SHA-256 hashes and 9x8 perceptual visual fingerprints (Hamming distance ≤ 2) separately for originals and User Gallery copies.
- **JSON backup & restore**: Export, share, and restore full library JSON backups compatible with the original ColorNest backup schema.
- **Gemini AI tagging & palettes**: Powered by Firebase AI Logic (`gemini-4-hydrogen` with automatic `gemini-3.5-flash-lite` failover) for single/batch auto-tagging with learned correction preferences and five-color palette generation. No API key required.

## Build

Requires JDK 21 and Android SDK 37 (target SDK 36, min SDK 24).

```bash
./gradlew :app:assembleDebug
```
