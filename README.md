# Explorator

Two-pane file manager for Android. Free, no ads, no tracking. Open source (GPL-3.0).

Gestore di file a due pannelli per Android. Gratis, senza pubblicità né tracciamento. Open source (GPL-3.0).

**Status: early development (0.2).** Keep a backup of important files.

- Two panes side by side in landscape and on tablets, stacked in portrait
- Drag files between panes or onto a source
- List or grid with thumbnails, remembered per folder
- Background queue for copy, move and delete, with pause and cancel
- When moving, the original is removed only after the copy is complete and its size matches
- Trash on every volume, with undo and restore to the original place
- Free space is checked before copying; failed files are listed with the reason and can be retried
- Favorite folders, folder details, tappable path
- Other apps can pick files through Explorator, and share files into it
- Light and dark theme, English and Italian

Planned: Telegram channels as folders, FTP/SFTP, SMB, WebDAV, archives.

## Download

[Latest build](https://github.com/perpetux/Explorator/releases/tag/ultima) (Android 8.0 or later)

## Build

JDK 17, Android SDK 35 and Gradle 8.10: `gradle assembleDebug`. Tests: `gradle testDebugUnitTest`.

## License

GPL-3.0-or-later with an [additional permission](LICENSE-EXCEPTION.md). Archivo font: [OFL](LICENSE-ARCHIVO-OFL.txt).
