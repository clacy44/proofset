# Build, run and first start

Download, build requirements, build commands, the data folder, the first start.

## Download

- Each release on the [Releases page](https://github.com/clacy44/proofset/releases) has `Proofset-<version>-windows-x64.zip`. Unzip anywhere, start `Proofset.exe`.
- Needs 64-bit Windows with the WebView2 Runtime (in Windows 11). The app carries its own Java; no Node needed.
- Unsigned: on "Windows protected your PC" choose **More info**, then **Run anyway**.

## Requirements to build

- **Windows, 64-bit.** The window is an SWT shell around Edge WebView2. Older Windows needs the Runtime from Microsoft; the app says so if it cannot start it (`src/main/kotlin/studio/desktop/StudioWindow.kt`).
- **JDK 21 or newer** to run Gradle. `desktopImage` builds the image with a Java 21 JDK that Gradle's toolchain finds, whichever JDK runs Gradle, so the image always bundles Java 21; with no Java 21 JDK installed it stops with a message (`build.gradle.kts` : `imageJavaVersion`). The built app needs no Java.
- **Font layout.** The app and every JVM the build starts to run or test the app set `sun.font.layout.ffm=false`, so text is shaped through JNI and not the foreign-function API (`src/main/kotlin/pipeline/render/text/JniFontLayout.kt` : `useJniFontLayout`; `build.gradle.kts` : `jniFontLayout`).
- **Java 17 bytecode.** Kotlin compiles to Java 17 bytecode against the Java 17 class library (`build.gradle.kts`: `jvmTarget`, `-Xjdk-release`); run and test on Java 21 or newer. Java 17 measures text differently, so headlines break elsewhere and pinned layouts fail (`src/test/kotlin/pipeline/template/layout/LogoFloorTest.kt`).
- **CI** (`.github/workflows/test.yml`): `./gradlew test devServerInstall` on every push; `./gradlew slowTest` nightly and on demand, in twelve parts, Windows, Temurin 21. CI builds no app image.
- **Node 20.19 or newer** for the page (`studio-web/package.json`; CI uses 22). Gradle never runs npm; it stops with the commands to run if the page is missing or older than its source.
- **Gradle** 9.0.0, from the wrapper.

## Build and start

From the repository root, in PowerShell:

```
cd studio-web
npm ci
npm run build
cd ..
.\gradlew.bat proofset
```

- `proofset` builds the app image and starts it: `build\desktop\image\Proofset\Proofset.exe`. `.\gradlew.bat desktopImage` builds only.
- The server listens on 127.0.0.1, port 7077 or, if taken, one the system picks.
- A second start says "Proofset is already running." (`src/main/kotlin/studio/desktop/DesktopMain.kt`).

## The data folder

- `%LOCALAPPDATA%\Proofset`, or the folder of `Proofset.exe --data <folder>`. Nothing is written beside the program (`src/main/kotlin/studio/desktop/DesktopHome.kt`).
- Holds `.env` (settings), `logs\studio.log` (and `studio.previous.log`), `WebView2`, `proofset.lock` and, with no bucket named, `workspace`.

## First start

- Makes five example campaigns from `examples/`: Summer Refresh (Larkwell), Golden Mornings (MigaSol), Turn It Up (Scorchline), Own the Climb (Strideon), Skin Simplified (Veil Lab). No picture is generated, no model called.
- The first two have creatives built from the example photographs before the window opens (`src/main/kotlin/studio/production/SeedProduction.kt` : `seedProduction`).
- The other three start on their brand's standard design with no creatives. Once the studio serves, one background step per workspace gives each the design a model made for it (proved again on this machine) and starts the same job as "Create creatives" (`src/main/kotlin/studio/workspace/seed/SeedFinish.kt` : `finishExamples`). A design that fails its checks leaves the standard design; the creatives are made all the same.
- A workspace first made by an earlier version has nothing to finish.
- The start window says "Preparing the example campaigns. This happens on the first start only."
- Campaign cards are marked "Demo content".
- Closing the window with unsaved changes or a running job asks first.
