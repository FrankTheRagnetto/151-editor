# 151 Editor

A door to the real creative programs on your PC, and a pocket for your projects on your phone.

Part of The 151 Universe family of apps.

## Download

From the [latest release](https://github.com/FrankTheRagnetto/151-editor/releases/latest):

- **Linux (x64)**: [151-editor-linux-x64.tar.gz](https://github.com/FrankTheRagnetto/151-editor/releases/latest/download/151-editor-linux-x64.tar.gz) – unpack it and run `./151-editor` (Java is included), then choose the folder where your projects live.
- **Android**: [151-editor.apk](https://github.com/FrankTheRagnetto/151-editor/releases/latest/download/151-editor.apk)

**Android** – download the APK on the phone, open it and allow your browser to install apps when Android asks. If you already have a copy of this app that you built yourself, uninstall it first: Android does not update an app signed with a different key. Release APKs are signed with the certificate SHA-256 `BA:F6:6C:75:55:C0:EE:8A:72:ED:FF:86:93:2B:78:A5:97:37:A5:8E:F8:B0:FE:D2:27:D2:D9:D6:8C:64:8F:B1` (`apksigner verify --print-certs <file>.apk`).

Every release lists the SHA-256 of its files in its notes.

<img src="docs/screenshots/art-phone.png" alt="The phone pocket on a clean phone, before the hand-over from the PC" width="360">

*The phone pocket on a clean phone, before the hand-over from the PC (Setup, step 3).*

<img src="docs/screenshots/editor-linux.png" alt="The PC app, first start" width="720">

*The PC app, first start.*

## Known limits

- Linux only on the PC side.

## What it does
- **PC** – one window with six rooms: Video (FilmCraft), Photo (PhotoCraft), Design (DesignCraft), Pixel (Aseprite), 3D (Blender) and Games (Godot). Each room lists the projects it finds in the folder you choose; click selects, double-click opens the project in its own program. Filters (to do / done / all), search, rename, move to trash, hidden folders, previews made by the programs themselves.
- **Phone (pocket)** – browse the same projects: Blender scenes in 3D (drag to turn), Aseprite animations as GIFs, photos, InDesign files as PDF. Mark as done, rename, move to trash (the PC carries out the request) and upload material from the phone: videos, and photos of paper drawings, which the PC turns into clean copies ready to colour in PhotoCraft.
- **Nothing is edited on the phone.** The phone never touches the project folder: the PC prepares an index and readable copies in a shared SFTP folder (`tasca/`) and picks up the phone's requests from there.

## What it does not do
No account, no ads, no tracking, no cloud service of ours. The phone app's only permission is the network, and it only ever connects to the one SFTP server you hand it from your PC (see below). Before that hand-over it opens no connection at all.

## Requirements
- PC: Linux, JDK 21 (only to build; the packaged app carries its own runtime). The six programs are optional: a room says «not installed» when its program's `.desktop` file is missing. Previews and pocket copies use `blender`, `aseprite`, `magick` (ImageMagick) and the DesignCraft flatpak when present; the copies of paper drawings need `python3` with numpy and Pillow.
- Phone: Android 8.0 or newer, and an SFTP server reachable from both PC and phone (port 23 or 22), with the PC seeing the same folder on disk (for example through an `sshfs` or `rclone mount`).

## Build
You need JDK 21 (`JAVA_HOME`) and the Android SDK with platform 36 (`ANDROID_HOME`, or `sdk.dir` in `local.properties`). One command each:

```
./gradlew assembleRelease              # Android: app/build/outputs/apk/release/ (unsigned without a key)
./gradlew :pc:createDistributable      # Linux: pc/build/compose/binaries/main/app/pc/ (the app with its own Java; start bin/pc)
```

The author's own helpers, `bash tools/pc.sh` (opens the PC app, builds it the first time) and `bash tools/test.sh` (JVM tests, builds, permission check, SFTP test against a throwaway sshd; non-zero on failure), expect the JDK in `~/jdk21` and the SDK in `~/Android/Sdk`, and some of their checks need tools from the author's PC: they say which.

Signing is optional. To sign debug and release with your own key, put `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) and the keystore in a `.signing/` folder (ignored by git). Without it, debug uses the standard Android debug key and release is unsigned.

## Setup
1. **PC**: open the app and choose your projects folder. Settings live in `~/.config/151-editor/porta.json`: `cartella` (projects folder), `altre` (extra folders to scan, added with «Also look in…»), `tasca` (the pocket folder on the mounted SFTP share, needed only for the phone) and, optional, `materiale` (the folder for the phone's uploads; without it, a `Material` folder next to the projects folder is used when it exists).
2. **Pocket refresh**: run `pc/build/compose/binaries/main/app/pc/bin/pc --tasca` from a timer (for example every 5 minutes). It applies the phone's requests, moves each finished upload into `Material/Uploads/<name>/` (with no Material folder: videos into `<projects>/Video/<name>/`, drawings into `<projects>/Art/Drawings/<name>/`) and rewrites the index and copies.
3. **Phone hand-over (once)**: with the phone on a cable (USB debugging on), run `BOX_HOST=<server> BOX_PORT=23 BOX_USER=<user> BOX_BASE=<folder that holds tasca/, empty for the login folder> python3 tools/box-consegna.py editor my-phone --seriale <adb serial>`.
   The first run makes a key for this phone (`~/.ssh/the151-box-editor-my-phone`) and stops: add its `.pub` to the keys allowed on the server, then run it again. While it waits, tap «This phone is not connected to the Box» in the app. The tool listens only on `127.0.0.1:47152`, sets up and removes the `adb reverse` by itself, and stops after the first hand-over (or after 10 minutes). The server needs an RSA or ECDSA P-521 host key.
   The phone keeps it encrypted with a key from the Android Keystore and talks only to that host, with strict host-key checking (`BoxEditor.consegna`, `ReteBox.valida`).

## How it is built
Native Kotlin. Phone: minSdk 26, plain Android views, JSch for SFTP, Google's `<model-viewer>` for 3D. PC: Compose Multiplatform for Desktop. The logic of each piece is tested on the JVM (`TascaDatiTest`, `ReteBoxTest`, `PortaTest`, `TascaTest`, `DisegniTest` and others); `tools/BoxProva.java` tests the SFTP client against a local throwaway `sshd`. Code comments are in Italian, and so are the developer notes: `docs/LEGGIMI.md` and the map of every piece with its test, `docs/dove-sta-cosa.md`.

## License
The app code is released under the MIT License (see `LICENSE`).

Third-party parts keep their own licenses:
- **model-viewer** (`app/src/main/assets/tasca/model-viewer.min.js`) – Apache 2.0, Google LLC.
- **Program icons** (`app/src/main/assets/tasca/*.png`) – belong to their programs (Aseprite, Blender, Godot, FilmCraft, PhotoCraft, DesignCraft) and are used only to label the rooms.
- **AndroidX, Material Components, JSch, Compose, org.json** – fetched by Gradle under their own licenses (Apache 2.0, BSD, JSON License).

A personal project, shared as is: no support, but issues are welcome.
