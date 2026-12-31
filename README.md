# Explorator

Two-pane file manager for Android. Free, no ads, no tracking. Open source (GPL-3.0).

Gestore di file a due pannelli per Android. Gratis, senza pubblicità né tracciamento. Open source (GPL-3.0).

**Status: early development (0.3).** Keep a backup of important files.

- Two panes side by side in landscape and on tablets, stacked in portrait
- Drag files between panes or onto a source
- List or grid with thumbnails, remembered per folder
- Background queue for copy, move and delete, with pause and cancel
- When moving, the original is removed only after the copy is complete and its size matches
- Trash on every volume, with undo and restore to the original place
- Free space is checked before copying; failed files are listed with the reason and can be retried
- Favorite folders, folder details, tappable path
- Telegram channels and groups as folders (read-only), signing in with your own account
- Download from a link: videos, audio, galleries, playlists (also as MP3 with title, artist and cover), public Instagram posts and plain files; the engines update themselves
- Other apps can pick files through Explorator, and share files into it
- Light and dark theme, English and Italian

Planned: FTP/SFTP, SMB, WebDAV, archives.

## Download

[Latest build](https://github.com/perpetux/Explorator/releases/tag/ultima) (Android 8.0 or later, arm64) · [Website](https://perpetux.it/explorator)

## Other apps

[Sintonia](https://github.com/perpetux/Sintonia) (podcasts, radio, audiobooks, music) · [Memento](https://github.com/perpetux/Memento) (notes, passwords, due dates) · [Imago](https://github.com/perpetux/Imago) (QR, barcodes, NFC)

## Support the project

Explorator is free and will stay free. If you want to help, you can buy me a coffee on [Ko-fi](https://ko-fi.com/perpetux). Nothing is unlocked by paying.

## Build

JDK 17, Android SDK 35 and Gradle 8.10: `gradle assembleDebug`. Tests: `gradle testDebugUnitTest`.

## License

GPL-3.0-or-later with an [additional permission](LICENSE-EXCEPTION.md). Archivo font: [OFL](LICENSE-ARCHIVO-OFL.txt). Link extraction from [UniDown](https://github.com/DKT882/UniDown) ([MIT](LICENSE-UNIDOWN-MIT.txt)), with [yt-dlp](https://github.com/yt-dlp/yt-dlp) (Unlicense) and [youtubedl-android](https://github.com/yausername/youtubedl-android) (GPL-3.0). gallery-dl (GPL-2.0) is not included: the app downloads it from PyPI and runs it as a separate program. Includes [LAME](https://lame.sourceforge.io) 3.100 ([LGPL](LICENSE-LAME-LGPL.txt)) and [TDLib](https://github.com/tdlib/td) (Boost Software License 1.0).
