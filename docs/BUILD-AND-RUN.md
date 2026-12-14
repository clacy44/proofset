# Build, run and first start

## Download

- A built app is attached to each release on the [Releases page](https://github.com/clacy44/proofset/releases), as `Proofset-<version>-windows-x64.zip`. Unzip it anywhere and start `Proofset.exe`.
- It needs 64-bit Windows with the WebView2 Runtime (Windows 11 includes it) and nothing else: the app carries its own Java runtime, and no Node is needed.
- The app is not signed, so Windows may show "Windows protected your PC" at the first start. Choose **More info**, then **Run anyway**.

## What must be on the machine (to build)

- **Windows, 64-bit.** The window is an SWT shell around Microsoft Edge WebView2. Windows 11 includes the WebView2 Runtime; on an older Windows, install it from Microsoft (the app says so if it cannot start it: `src/main/kotlin/studio/desktop/StudioWindow.kt`).
- **JDK 21 or newer**, to build the app. `desktopImage` stops with a message on an older JDK (`build.gradle.kts`: SWT 3.135 is built for Java 21). The built app carries its own Java runtime, so running it needs no Java.
- **Java 17 bytecode.** The Kotlin code compiles to Java 17 bytecode and is checked against the Java 17 class library (`build.gradle.kts`: `jvmTarget`, `-Xjdk-release`), but run and test it on Java 21 or newer. Java 17 measures text a little differently, so a headline can break on another line there and the layouts the tests pin do not match (`src/test/kotlin/pipeline/template/layout/LogoFloorTest.kt`).
- **CI.** `./gradlew test devServerInstall` runs on every push. Each night and on demand `./gradlew slowTest` runs in twelve parts, on Windows with Temurin 21 (`.github/workflows/test.yml`). CI does not build the app image.
- **Node 20.19 or newer** (`studio-web/package.json`; CI uses 22), to build the page. Gradle never runs npm and stops with the commands to run if the page is missing or older than its source.
- **Gradle** 9.0.0: the wrapper is in the repository; no other installation is needed.

## Build and start

From the repository root, in PowerShell:

```
cd studio-web
npm ci
npm run build
cd ..
.\gradlew.bat proofset
```

- `proofset` builds the app image and starts it. The program lands in `build\desktop\image\Proofset\Proofset.exe` and can be started from there again. `.\gradlew.bat desktopImage` builds without starting.
- The server inside the window listens on 127.0.0.1, on port 7077 or, when that is taken, a port the system picks.
- A second start says "Proofset is already running." (`src/main/kotlin/studio/desktop/DesktopMain.kt`).

## The data folder

- The app keeps everything it writes in one data folder, `%LOCALAPPDATA%\Proofset`, or the folder named by `Proofset.exe --data <folder>`. Nothing is written beside the program (`src/main/kotlin/studio/desktop/DesktopHome.kt`).
- It holds `.env` (settings), `logs\studio.log` (and `studio.previous.log`), `WebView2`, `proofset.lock` and, when no bucket is named, `workspace`.

## First start

- It makes two example campaigns from `examples/`, Summer Refresh (brand kit Larkwell) and Golden Mornings (brand kit MigaSol), and builds their creatives from the example photographs. No picture is generated and no model is called (`src/main/kotlin/studio/production/SeedProduction.kt` : `seedProduction`).
- The start window says "Preparing the two example campaigns. This happens on the first start only."
- The campaign cards are marked "Demo content".
- Closing the window with unsaved changes or a running job asks first.
