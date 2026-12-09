# Proofset

A Windows desktop app that turns a creative brief and a brand kit into checked, localized ad creatives. A language model designs them; the program proves each design fits and reads at every size.

The quickest way to run it: download the Windows build from the [Releases page](https://github.com/clacy44/proofset/releases), unzip it and start `Proofset.exe`. To build it yourself you need Windows with JDK 21 or newer and Node 20.19 or newer: build the page with npm, then `.\gradlew.bat proofset` (see [Run it](#run-it)).

## What it is

Proofset takes a creative brief (at least two products, a market, an audience and a message) and a brand kit, and makes an ad for every product, in every chosen size and language. A language model designs the campaign's look on the spot, in a small plan language, and the program checks, mends and proves each plan by building it at every size and language: the proof shows that a design fits and reads, and it does not judge taste. Each creative is then reviewed for banned words, the legal line, contrast, the logo and safe areas, can be edited by hand, and is exported into folders by product and aspect ratio. It is a Windows desktop app: a native window around a local server and a React page.

```mermaid
flowchart LR
    subgraph PC["On this computer: one Windows program"]
        direction LR
        P["Page<br/>React, in the app's own window<br/>(SWT shell, Edge WebView2)"]
        S["Local server<br/>Ktor, 127.0.0.1 only"]
        E["Engine<br/>designs, renders, checks, exports"]
        K["Provider keys<br/>Settings, .env or the environment"]
        P -->|"HTTP and server-sent events"| S
        S -->|"runs"| E
        K -.->|"read by"| S
    end
    subgraph OUT["Outside the computer"]
        direction TB
        T["Text model: Gemini<br/>designs, translates, locates products"]
        I["Image model: Gemini or OpenAI<br/>draws missing product pictures"]
        B[("Amazon S3<br/>or a local folder when no bucket is named")]
    end
    S -->|"HTTPS, with the key"| T
    S -->|"HTTPS, with the key"| I
    S -->|"everything the app keeps"| B
```

The engine (`src/main/kotlin/pipeline`) never names the server's package; `src/test/kotlin/pipeline/PipelineBoundaryTest.kt` fails if it does. The page is in `studio-web`, the server in `src/main/kotlin/studio`. The map of both is in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

The assignment, and where each part is:

| The assignment asked for | Where it is |
|---|---|
| A brief with at least two products, a region, an audience and a message | The **Creative brief** form, or **Import a brief file** on the Campaigns screen. A brief with fewer than two products is refused: `src/main/kotlin/pipeline/model/Brief.kt` : `parseBrief`. Examples: `examples/larkwell/brief.json`, `examples/migasol/brief.json` |
| Input assets, reused when they exist | **Asset library**, and **Product pictures** ("Upload", "Choose from library"). A supplied picture wins over a generated one: `src/main/kotlin/pipeline/hero/HeroResolver.kt` : `resolveHero` |
| Missing assets generated with a GenAI image model | **Product pictures**, "Generate", with "Made with" set to Gemini or OpenAI: `src/main/kotlin/pipeline/generate/gemini/GeminiImageGenerator.kt`, `src/main/kotlin/pipeline/generate/openai/OpenAiImageGenerator.kt`. With no key a placeholder draws a stand-in: `src/main/kotlin/pipeline/generate/placeholder/PlaceholderImageGenerator.kt` |
| At least three aspect ratios | "Sizes to make" on the brief: 17 presets, 15 of them chosen by default (`src/main/resources/formats.json`). An export has three ratio folders, 1x1, 9x16 and 16x9: `src/main/kotlin/studio/render/ImageEncoding.kt` : `ratioFolder` |
| The campaign message on the posts, in English and localized | "Languages" and "Copy" on the brief, English first: `src/main/kotlin/pipeline/localize/Messages.kt` : `localizedMessages`. Gemini can write a language; the words are marked until a person checks them: `src/main/kotlin/pipeline/generate/gemini/GeminiTranslator.kt` |
| Runs locally | One Windows program. The server listens on 127.0.0.1 only: `src/main/kotlin/studio/Server.kt` : `LOOPBACK_HOST`. See [Run it](#run-it) |
| Outputs organized by product and aspect ratio | The **Export** screen. Files are `<product>/<ratio>/<file>`: `src/main/kotlin/studio/export/Exporter.kt`, `src/main/kotlin/studio/render/ImageEncoding.kt` : `exportRelativePath` |
| Storage for generated and transient assets (Azure, AWS or Dropbox) | Amazon S3 when `S3_BUCKET` is named (`src/main/kotlin/pipeline/storage/impl/S3ObjectStore.kt`), otherwise the `workspace` folder in the data folder (`src/main/kotlin/studio/workspace/WorkspaceMirror.kt` : `openWorkspace`). A line at the foot of every screen says where the work is saved |
| A README with how to run, example input and output, design decisions, assumptions and limitations | [Run it](#run-it), [A campaign from brief to export](#a-campaign-from-brief-to-export), [Design decisions](#design-decisions), [Limitations](#limitations) |
| Bonus: brand compliance checks | **Creative review**: logo, brand colors, contrast, fonts: `src/main/kotlin/pipeline/check/BrandCheck.kt`, `src/main/kotlin/pipeline/check/document/DocumentChecks.kt` |
| Bonus: legal content checks | "Words to avoid" in the brand kit and a required legal line: `src/main/kotlin/pipeline/check/LegalCheck.kt` : `legalCheck` |
| Bonus: logging or reporting | A review for every creative, a job history in the **Campaign file** tab, `manifest.json` in every export, and the server log: `src/main/kotlin/studio/ServerLog.kt` |

## Run it

### Download

A built app is attached to each release on the [Releases page](https://github.com/clacy44/proofset/releases), as `Proofset-<version>-windows-x64.zip`. Unzip it anywhere and start `Proofset.exe`. It needs 64-bit Windows with the WebView2 Runtime (Windows 11 includes it) and nothing else: the app carries its own Java runtime, and no Node is needed. The app is not signed, so Windows may show "Windows protected your PC" at the first start; choose **More info**, then **Run anyway**. The rest of this section is about building the app from the source.

### What must be on the machine

- Windows, 64-bit. The window is an SWT shell around Microsoft Edge WebView2. Windows 11 includes the WebView2 Runtime; on an older Windows, install it from Microsoft (the app says so if it cannot start it: `src/main/kotlin/studio/desktop/StudioWindow.kt`).
- JDK 21 or newer, to build the app. `desktopImage` stops with a message on an older JDK (`build.gradle.kts`: SWT 3.135 is built for Java 21). The built app carries its own Java runtime, so running it needs no Java. The Kotlin code compiles to Java 17 bytecode and is checked against the Java 17 class library (`build.gradle.kts`: `jvmTarget`, `-Xjdk-release`), but run and test it on Java 21 or newer: Java 17 measures text a little differently, so a headline can break on another line there and the layouts the tests pin do not match (`src/test/kotlin/pipeline/template/layout/LogoFloorTest.kt`). CI runs `./gradlew test devServerInstall` on every push and, each night and on demand, `./gradlew slowTest` in twelve parts, on Windows with Temurin 21 (`.github/workflows/test.yml`); CI does not build the app image.
- Node 20.19 or newer (`studio-web/package.json`; CI uses 22), to build the page. Gradle never runs npm and stops with the commands to run if the page is missing or older than its source.
- The Gradle wrapper is in the repository (Gradle 9.0.0); no other installation is needed.

### Build and start

From the repository root, in PowerShell:

```
cd studio-web
npm ci
npm run build
cd ..
.\gradlew.bat proofset
```

`proofset` builds the app image and starts it. The program lands in `build\desktop\image\Proofset\Proofset.exe` and can be started from there again; `.\gradlew.bat desktopImage` builds without starting. The server inside the window listens on 127.0.0.1, on port 7077 or, when that is taken, a port the system picks. A second start says "Proofset is already running." (`src/main/kotlin/studio/desktop/DesktopMain.kt`).

### First start

The app keeps everything it writes in one data folder, `%LOCALAPPDATA%\Proofset`, or the folder named by `Proofset.exe --data <folder>`. Nothing is written beside the program (`src/main/kotlin/studio/desktop/DesktopHome.kt`). The folder holds `.env` (settings), `logs\studio.log` (and `studio.previous.log`), `WebView2`, `proofset.lock` and, when no bucket is named, `workspace`.

The first start makes two example campaigns from `examples/`, Summer Refresh (brand kit Larkwell) and Golden Mornings (brand kit MigaSol), and builds their creatives from the example photographs. No picture is generated and no model is called (`src/main/kotlin/studio/production/SeedProduction.kt` : `seedProduction`). The start window says "Preparing the two example campaigns. This happens on the first start only." The campaign cards are marked "Demo content". Closing the window with unsaved changes or a running job asks first.

### Provider keys

Keys are typed in the app. Choose **Settings** at the right of the top bar (`studio-web/src/app/SettingsButton.tsx`), open the Gemini or OpenAI section, type the key and choose **Save and check**. The page sends the key to the local server once, as the body of a `PUT`, and drops its own copy when the save has an answer (`studio-web/src/settings/settingsFlow.ts` : `saveAndCheck`). The server saves it, then asks the provider which models the key can use: one request, 10 seconds to answer, no retry. Nothing is made. The answer is "accepted", "refused" or "unanswered", and a key the provider refused is still saved (`src/main/kotlin/studio/keys/KeyCheck.kt` : `checkKey`). **Check** asks again about the saved key, and **Remove** deletes it.

A saved key is one plain line in the `.env` file of the data folder, `GEMINI_API_KEY=...` or `OPENAI_API_KEY=...`. It is not encrypted. The server changes only that line and keeps every other line as it was: it writes a temporary file, reads it back, compares it, and moves it over the file (`src/main/kotlin/studio/keys/KeyFile.kt` : `KeyFile`). A new file is made owner-only (`rw-------`) where the file system has POSIX permissions, and a file that exists keeps its own mode. No mode is set on a file system without them, and the test of the mode runs only where they exist (`src/test/kotlin/studio/keys/KeyFileTest.kt`). A settings file inside a folder the server stores, serves or starts from is refused with 409 `settings_file_unsafe` (`src/main/kotlin/studio/keys/ProviderService.kt` : `keyLockOf`).

A key is never shown again, not even in part: the page learns only whether a key is set, whether it can be sent and where it comes from (`src/main/kotlin/studio/keys/model/KeySettingsApi.kt` : `ProviderKeyView`, which has no field for a key, a part of it, its length or a digest). No reply, job event or log line holds a key or a part of one, and no record in the workspace does. A refusal of a typed key is a fixed sentence, and the server removes every key it has held from the messages it passes on (`src/main/kotlin/studio/keys/ProviderService.kt` : `secretValues`). Tests search the replies, the logs and the files for each key and its pieces of eight characters (`src/test/kotlin/studio/keys/routes/KeyRoutesTest.kt`, `src/test/kotlin/studio/keys/KeyLeakTest.kt`).

A key that is set in the environment (`GEMINI_API_KEY`, `OPENAI_API_KEY`) wins over the file, and it cannot be changed in Settings. Settings shows it as "Set outside Proofset" with no way to change it, and a save or a removal is refused with 409 `key_from_environment` (`src/main/kotlin/studio/keys/KeyStore.kt` : `source`, `save`). To change it, change the variable and restart Proofset: the environment is read once, at start.

A key saved or removed in Settings is used by the next job; no restart is needed. A job that has been accepted keeps the key it was accepted with: the production builds its layout writer, product locator, design looker and picture generator when it is accepted (`src/main/kotlin/studio/production/PipelineRunner.kt` : `plan`; `src/test/kotlin/studio/keys/KeyChangeDuringJobTest.kt`). The builders of one accepted job read the key one after another, each by itself, so a save or a removal in that instant can give one production a writer on one key and a locator, looker or picture generator on another. Every key involved is held, so none is leaked.

One Gemini key serves the pictures, the designs, the translations, the location of a product in a photograph and the look at a design. An OpenAI key serves pictures only. The models used when none is named are the constants `DEFAULT_GEMINI_IMAGE_MODEL` (`src/main/kotlin/pipeline/generate/gemini/GeminiImageGenerator.kt`), `DEFAULT_GEMINI_LAYOUT_MODEL` (`src/main/kotlin/pipeline/generate/gemini/GeminiLayoutWriter.kt`) and `DEFAULT_OPENAI_IMAGE_MODEL` (`src/main/kotlin/pipeline/generate/openai/OpenAiImageGenerator.kt`); `GEMINI_IMAGE_MODEL` and `OPENAI_IMAGE_MODEL` replace the image ones (`src/main/kotlin/pipeline/generate/Generators.kt`). The optional names `GEMINI_LAYOUT_MODEL`, `GEMINI_LAYOUT_THINKING`, `GEMINI_LAYOUT_PICTURE` and `GEMINI_LAYOUT_LOOK` are read from the same `.env` or the environment (`src/main/kotlin/studio/design/layout/LayoutProvider.kt`).

The risk of keeping a key in a plain file is stated once, in [Limitations](#limitations).

Without a key the app still runs. Pictures come from a placeholder generator that draws a gradient with diagonal stripes, and a campaign uses a standard design (`src/main/kotlin/studio/keys/ProviderService.kt` : `providers`, `src/main/kotlin/pipeline/generate/placeholder/PlaceholderImageGenerator.kt`). A creative that uses a stand-in picture is marked "To fix" in review and cannot be approved. A product with no picture, when no provider is set up, is refused with a sentence that says so (`src/main/kotlin/studio/production/PipelineRunner.kt` : `plan`).

### Storage

Name a bucket and the app keeps everything in Amazon S3. Put the bucket in the `.env` of the data folder (or in the environment):

```
S3_BUCKET=example-proofset-bucket
S3_PREFIX=proofset
```

`S3_PREFIX` is optional and defaults to `proofset`. The region and the sign-in are not read from `.env`: the AWS SDK finds them itself, so set `AWS_REGION` (or a region in `~/.aws/config`) and sign in with `aws login` before starting (`src/main/kotlin/pipeline/storage/impl/S3ObjectStore.kt`). The bucket must already exist, and the account needs to list the bucket and read, write and delete objects under the prefix.

What the app does with a bucket:

- It writes S3 first and the local copy second. The local working copy, `workspace-s3\<bucket>\<prefix>` in the data folder, is leveled with the bucket at every start (`src/main/kotlin/studio/workspace/BucketSync.kt`, `src/main/kotlin/studio/workspace/WorkspaceMirror.kt`).
- It stops, and the window says why, when the bucket cannot be used. It does not fall back to a folder. The sentences are specific: "There is no valid AWS sign-in: it is missing or it has expired. Sign in again (run aws login) and try again."; "No AWS region is set. Set the AWS_REGION environment variable, or set a region in ~/.aws/config."; "The bucket ... was not found."; "AWS cannot be reached."; "AWS did not allow this."
- It refuses a bucket that holds objects but no `workspace.json`, because that file is written last by the first start: a bucket without it holds a first start that did not finish, and the app will not seed into it. The message names two ways out: use another `S3_PREFIX`, or remove the objects (`src/main/kotlin/studio/workspace/BucketSync.kt` : `unfinishedFirstStart`).
- Each call to S3 has 10 seconds per try and 30 seconds in all.

With no `S3_BUCKET` the plain `workspace` folder in the data folder is the record, and the page says so. The layout of the keys is in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#what-is-stored-where).

## A campaign from brief to export

The five-step strip under the top bar (Brief, Assets, Design, Review, Export) shows where a campaign stands, and the band beside it names the next step ("Create creatives", "Create missing", "Approve creatives").

![A campaign's creatives in several sizes, in English and Spanish (Mexico)](docs/img/creatives-designed.png)

```mermaid
%%{init: {"flowchart": {"wrappingWidth": 320}}}%%
flowchart TD
    subgraph SETUP["1. Set up"]
        direction LR
        A(["Brief<br/>write or import it,<br/>pick a brand kit"]) --> B(["Assets<br/>upload, choose or<br/>generate product pictures"]) --> C(["Design<br/>keep a standard design<br/>or ask for a new one"])
    end
    subgraph MAKE["2. Make, check and ship"]
        direction LR
        D["Create creatives<br/>design stage, then every<br/>product, size and language"] --> E["Review<br/>the program checks<br/>every creative"]
        E -->|"Ready"| G(["Approve<br/>approve, or<br/>export all"]) --> H["Export<br/>ZIP and folders by<br/>product and ratio"]
        E -->|"To fix"| F(["Editor<br/>fix what a<br/>check names"])
        F -->|"saved, reviewed again"| E
    end
    SETUP --> MAKE
```

Rounded boxes are a person's decision; square boxes are the program's work.

1. **Campaigns.** The first screen. "New campaign" offers "Start from a creative brief" or "Import a brief file" ("Choose a brief file"; the import asks which brand kit to use). Campaigns can be searched and filtered by "Brand kit" and "Status", duplicated, archived and removed.
2. **Brand kits.** One page for a kit: logos, colors, fonts, the languages the kit writes in, and "Words to avoid" in each language. The first start makes a kit for each example brand.
3. **Asset library.** Every picture the app holds, for one brand kit at a time: upload by dropping files or "browse your computer", tags, where a picture is used. Uploads are limited to 25 MB (`src/main/kotlin/studio/asset/image/ImageInspect.kt` : `MAX_UPLOAD_BYTES`).
4. **Creative brief.** The form: Campaign name, Objective, Audience, Market ("Countries and regions", "Languages"), Brand kit, "At least two products" (each with a name and a description), then the Copy of each language (Headline, Supporting line, Eyebrow, Button text, Badge, Legal line) and "Sizes to make" with "Add a custom size". "Create campaign" saves it. The page reports problems as the person types, using the engine's own validation (`src/main/kotlin/studio/production/BriefMapping.kt` : `briefProblems`). A Translate strip writes another language with Gemini and marks it "Written by Gemini, not yet checked" until the person chooses "Mark as checked".
5. **Product pictures.** One block per product: "Generate", "Upload" or "Choose from library". "Made with" names the provider; "Generate" can start from the product's reference photo. A picture that holds both the product and a backdrop can be cut into two layers ("Split into two layers"), and a backdrop can be made on its own ("Make a backdrop"). A placeholder picture asks "Use a stand-in?" first.
6. **Design.** The Creatives tab of the campaign shows the design the creatives use and who made it. "Design now" (or "Redesign") asks the model for new designs; "Standard designs" lists the twelve that are always there (`src/main/kotlin/pipeline/template/Templates.kt` : `builtInTemplateIds`); the picker shows two rows of them and keeps the rest behind "Show all 12 standard designs". A made design has a menu with "Revise" and "Remove". A production asks the model for designs only when the campaign is in the `ai` design mode. The web page makes a new campaign `ai` only while Gemini is usable; otherwise it is `standard` (`studio-web/src/design/designModel.ts` : `designModeOf`).
7. **Create creatives.** One job. When the model designs: the missing pictures first, then the design stage, which looks at those photographs, then every creative for every product, size and language, then their review. With a standard design, the design is settled first and the pictures follow. The card shows each step and can be cancelled. When a product has no picture, a sheet asks first ("1 product has no picture"): "Generate it now" when an image provider is set up, so the production makes the picture; "Use stand-in"; or "Choose picture" (`studio-web/src/jobs/Production.tsx` : `NoPictureSheet`).
8. **Editor.** A click on a creative opens it. Tools and Layers at the left, the canvas with a "Safe area" switch, and a Design and a Review tab at the right. Changes save by themselves ("Saved"), with an undo history of 100 steps kept in memory (`studio-web/src/editor/session/history.ts` : `MAX_HISTORY`). "Add" puts in text, a button, a badge, a shape or a picture, and "Generate a picture" makes one. When the words of a text or of the button change, the studio lays the text column out again for them, and a box moved or resized by hand stays where it was put (`src/main/kotlin/studio/document/DocumentBuild.kt` : `restackedDocument`).
9. **Creative review.** "Review all creatives" runs every check. Creatives are sorted into To fix, To look at, Ready and Approved. A finding names its layer ("Go to layer"); "Open in editor" fixes it. Copy that lies over other copy blocks the approval, and copy closer together than the layout keeps it is a warning (`src/main/kotlin/pipeline/check/document/TextChecks.kt` : `copySpacing`). "Approve", "Approve and next" and "Approve all ready" approve; "Remove approval" takes one back. An approval belongs to the exact revision it was given to: an edit makes it stale (`src/main/kotlin/studio/review/CreativeSeal.kt` : `staleReason`).
10. **Export.** "What to export": All, Selected or Approved; "File type": PNG or JPEG; then "Download ZIP". "Earlier exports" lists the ones already made.

![The campaign page: the brief at the left, the creatives and their design at the right](docs/img/studio-creatives.png)

![The editor, with the layers, the canvas and the inspector](docs/img/studio-editor.png)

![Creative review, with the checks of one creative](docs/img/studio-review.png)

### Example input

The brief and the brand kit are JSON. `examples/larkwell/brief.json`, whole:

```json
{
  "campaignId": "summer-refresh",
  "market": { "region": "Mexico", "locale": "es-MX" },
  "audience": "Active adults aged 25 to 40 who buy on-the-go drinks and snacks",
  "message": "Refresh your everyday",
  "translations": {
    "es-MX": "Refresca tu día"
  },
  "products": [
    { "id": "citrus-sparkling-water", "name": "Citrus Sparkling Water", "description": "Lightly sparkling water with lemon and lime, in a slim can" },
    { "id": "sea-salt-dark-chocolate", "name": "Sea Salt Dark Chocolate", "description": "A 70 percent dark chocolate bar with sea salt flakes" }
  ]
}
```

An excerpt of `examples/larkwell/brand.json`, the brand kit:

```json
{
  "name": "Larkwell",
  "accentColor": "#FF7A1A",
  "prohibitedWords": ["guaranteed", "cure", "free"],
  "prohibitedWordsByLocale": { "es-MX": ["garantizado", "gratis"] },
  "template": "diagonal",
  "adCopy": {
    "en": { "cta": "Shop now", "legal": "Larkwell is a fictional brand." },
    "es-MX": { "cta": "Compra ahora", "legal": "Larkwell es una marca ficticia." }
  }
}
```

To try it, choose **Import a brief file** on the Campaigns screen and pick `examples/larkwell/brief.json` from the repository, then choose the Larkwell brand kit. `examples/larkwell/brief-flagged.json` holds a banned word, to see the legal stop.

### Example output

An export is a ZIP, and the same files sit under `campaigns/<id>/exports/<exportId>/` in the workspace. A file is `<product>/<ratio folder>/<campaign>_<product>_<format>_<width>x<height>_<language>.png` (or `.jpg`). The ratio folder is 1x1, 9x16 or 16x9, whichever is nearest the size; the file name keeps the exact size. `manifest.json` is at the root of the ZIP and says, for every file, which revision it is, whether it was reviewed and approved, what the review found, and where its product picture came from (`src/main/kotlin/studio/export/model/ExportApi.kt` : `ExportManifest`). For Summer Refresh the tree has this shape:

```
summer-refresh-<exportId>.zip
  manifest.json
  citrus-sparkling-water/
    1x1/
      summer-refresh_citrus-sparkling-water_social-square_1080x1080_en.png
    9x16/
      summer-refresh_citrus-sparkling-water_story_1080x1920_es-MX.png
    16x9/
      summer-refresh_citrus-sparkling-water_leaderboard_728x90_en.png
  sea-salt-dark-chocolate/
    ...
```

The folder names come from `src/main/kotlin/studio/render/ImageEncoding.kt` : `exportFileName` and `exportRelativePath` and the format ids in `src/main/resources/formats.json`. PNG is opaque unless the Background layer is hidden or deleted; JPEG is written at quality 0.92 on white. The export writes the files, then `manifest.json` and the ZIP, and `export.json` last, so an export that is listed is whole; a failed or cancelled export removes its folder (`src/main/kotlin/studio/export/Exporter.kt`).

## How it works

### The engine

The engine is a library (`src/main/kotlin/pipeline`): a brief and a brand kit go in, documents and pictures come out. The server runs it for a production through `src/main/kotlin/studio/production/PipelineRunner.kt` : `produce`.

```mermaid
%%{init: {"flowchart": {"wrappingWidth": 320}}}%%
flowchart TD
    subgraph PREP["1. Read and prepare"]
        direction LR
        A["Brief and brand kit<br/>parseBrief"] --> B["LOCALIZE<br/>the copy in<br/>every language"] --> C["LEGAL_CHECK<br/>banned words<br/>in every string"] --> D["RESOLVE_HEROES<br/>library, earlier picture,<br/>then generate"]
    end
    subgraph FIN["2. Design, compose and check"]
        direction LR
        E["Design stage<br/>the model designs,<br/>or a standard design"] --> F["COMPOSE_AND_CHECK<br/>build, draw and review<br/>each creative"] --> G["Creatives stored<br/>one document per product,<br/>size and language"]
        E -->|"banned word found earlier: stop"| X["Stopped<br/>no picture generated,<br/>nothing composed"]
    end
    PREP --> FIN
```

- **Parse and localize.** `src/main/kotlin/pipeline/model/Brief.kt` : `parseBrief` validates the brief. `src/main/kotlin/pipeline/localize/Messages.kt` : `localizedMessages` gives the message in each language: English first, then the market's language, then any other the brief has words for.
- **Legal check.** `src/main/kotlin/pipeline/check/LegalCheck.kt` : `legalCheck` finds a banned word, as a whole word or phrase and ignoring case, in every string a creative will carry, in every language. A flag means no picture is generated and nothing is composed, and the production ends naming the flagged words. For a campaign the model designs, the design stage has already run by then (see [Limitations](#limitations)).
- **Pictures.** `src/main/kotlin/pipeline/hero/HeroResolver.kt` : `resolveHero` takes a supplied picture first, then a picture generated earlier for the same shape and prompt, and only then calls the image provider. A product whose picture fails does not stop the others.
- **Compose and check.** `src/main/kotlin/pipeline/template/layout/LayoutEngine.kt` : `buildDocument` lays a creative out as a document of layers; `src/main/kotlin/pipeline/render/Renderer.kt` : `renderDocument` draws it; `src/main/kotlin/pipeline/check/Review.kt` : `reviewCreative` checks it. A creative that cannot be laid out is reported and the others go on.
- **The stages** are the values of `Stage` in `src/main/kotlin/pipeline/events/PipelineEvents.kt`: `LOCALIZE`, `LEGAL_CHECK`, `RESOLVE_HEROES`, `COMPOSE_AND_CHECK` and `REPORT`. `prepareRun` runs the first three and `finishRun` the rest (`src/main/kotlin/pipeline/Pipeline.kt`). The studio discards the engine's own report and keeps the creatives and their reviews instead.

Where each stage is in the code, the rules the code keeps and the storage layout are in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

### The design loop

For a campaign in the `ai` design mode, the design stage runs before any creative is built (`src/main/kotlin/studio/design/DesignStage.kt` : `runDesignStage`). It asks the model for three designs at once. Each is a plan, never pixels or markup.

```mermaid
%%{init: {"flowchart": {"wrappingWidth": 460}}}%%
flowchart TD
    R["Ask the model<br/>3 candidates, each a plan, never pixels or markup"]
    K["The program checks the plan<br/>1. Read: strict decode, no key-shaped text<br/>2. Mend: fix near misses itself<br/>3. Rules, then compile to a template<br/>4. Fill, fit and picture checks: empty areas, headline size, zoom, focus, mask<br/>5. Proof: build and measure every size and language"]
    L["Look<br/>drawn at 3 sizes, the model is asked for 4 plain faults"]
    S["Saved<br/>the best candidate becomes the campaign's design"]
    Q{"Requests and<br/>time left?"}
    B["Fallback<br/>a standard design, proved the same way"]
    R --> K
    K -->|"passes"| L
    L -->|"no fault"| S
    K -->|"a check refuses"| Q
    Q -->|"yes: numbered repair request"| R
    Q -->|"no, and no candidate was saved"| B
    L -->|"a fault: one more repair"| R
```

- **Read.** `src/main/kotlin/studio/design/layout/LayoutGate.kt` : `gateLayout` refuses key-shaped text; the strict reader refuses unknown words and values (`src/main/kotlin/pipeline/template/plan/codec/PlanStrict.kt`).
- **Mend.** `src/main/kotlin/pipeline/template/plan/mend/PlanMend.kt` fixes near misses itself, instead of spending another request: a panel that crosses a line of words is trimmed or moved by at most `MAX_MEND_CELLS` cells, a panel that covers the product is put behind the picture, a button the color of what lies under it is drawn in the other color, and a name that is too long is cut at a word. It reports what it changed.
- **Rules and compile.** `src/main/kotlin/pipeline/template/plan/rules/PlanRules.kt` : `checkPlan`, then `src/main/kotlin/pipeline/template/plan/compiler/PlanCompiler.kt` : `compilePlan`, which turns the plan into the same template format the standard designs use.
- **Fit and pictures.** `src/main/kotlin/pipeline/template/plan/fit/PlanFit.kt` : `fitPlan` and `src/main/kotlin/pipeline/template/plan/proof/picture/PictureRules.kt` : `pictureProblems`. The program, not the model, sets the zoom and focus of a product picture.
- **Systems.** A system is a complete plan for every shape, kept as a file (`src/main/resources/layouts/systems/red-geometric.json` is one of four) and shown to a candidate as its worked example (`src/main/kotlin/pipeline/template/plan/concept/PlanSystem.kt` : `SystemSpec`, `systemsOffered`). A candidate that returns the plan unchanged is refused (`src/main/kotlin/studio/design/layout/LayoutJudge.kt` : `sameAsKnown`). A system that needs a free product is offered only when the product picture is a cut-out (`needsFreeProduct`).
- **Fill and scale.** After a plan compiles, the program measures it: a shape with too many cells in no area is airy (`src/main/kotlin/pipeline/template/plan/fill/PlanFill.kt` : `airyProblems`), the fill step grows words and picture but never cuts the subject by more than `CUT_TOLERANCE` (`fillPlan`), and a headline set under `HEADLINE_FLOOR` of the size its shape asks for is a fault (`src/main/kotlin/pipeline/template/plan/fill/HeadlineReach.kt` : `smallHeadlineProblems`, `HEADLINE_LAW`, `src/main/kotlin/pipeline/template/plan/fill/WordsMeter.kt` : `CUT_TOLERANCE`). Each fault goes back to the model as a repair sentence (`src/main/kotlin/studio/design/layout/LayoutJudge.kt` : `judgePlan`, `filledJudgment`). The plan's headline size word sets the range of scale the fitter may use (`src/main/kotlin/pipeline/template/plan/compiler/PlanItems.kt` : `headlineItem`).
- **Strips and product.** A strip picture takes a share of the width the engine chooses (`src/main/kotlin/pipeline/template/layout/BannerShare.kt` : `bannerShares`), and the product is kept clear of shapes and badges (`src/main/kotlin/pipeline/template/product/ProductClear.kt` : `placeProductClear`).
- **Proof.** `src/main/kotlin/pipeline/template/plan/proof/PlanProof.kt` : `proveTemplate` builds the template at every preset size and the campaign's own sizes. It proves that the design fits and reads. It does not judge taste.
- **Refusal.** A refusal goes back to the model as a numbered repair request: the shapes to keep, what the program mended, and at most four faults for each shape and twelve in all, each reason at most 300 characters (`src/main/kotlin/studio/design/look/RepairBrief.kt`). Each candidate gets its first request and up to three repairs (`src/main/kotlin/studio/design/layout/LayoutDesign.kt` : `MAX_ATTEMPTS`). An answer that was cut off is asked for again one thinking level lower.
- **Look.** A design that passed is drawn at three sizes and the model is asked for four plain faults (something over the product, a notch in the photograph, a thin sliver, an empty end of the picture). One more repair is allowed, and its result is used only if it passes every check (`src/main/kotlin/studio/design/layout/LayoutRepair.kt` : `lookAndRepair`).
- **Adopt.** The saved design that leaves out the fewest items, then squeezes the fewest, then has the lowest number, becomes the campaign's design (`src/main/kotlin/studio/design/DesignStep.kt` : `chooseDesign`). The other candidates can be used or rejected by a person.
- **Fallback.** When no design passes, the stage stops asking: the production budget is 150 seconds, and 25 seconds after the first design is saved (`src/main/kotlin/studio/design/layout/LayoutDesign.kt` : `PRODUCTION_DESIGN_BUDGET`, `FIRST_DESIGN_GRACE`). A 429 stops later requests. The campaign's own standard design is proved, then the others in turn, and the first that passes at every size is used. If none passes, the campaign's own standard design is kept, and the warning names each standard design that failed and its first problem (`src/main/kotlin/studio/design/DesignStage.kt` : `provedSentence`). The job says why in a warning (`src/main/kotlin/studio/design/model/DesignApi.kt` : `FallbackReason`). A production never fails for want of a design.

## Design decisions

Each decision: what was chosen, over what, why, and what it costs.

**1. The model designs on the spot, behind a proof.**
- Chosen over: fixed templates only, which give every campaign of every brand the same few looks.
- Why: a model that has read the brief and seen the photographs can compose to them. It cannot be trusted to size type, keep it clear of a product or fit a headline, so everything it must not decide stays in code: sizes, fonts, color values, zoom and focus, and the checks. A plan that fails any check is never used.
- Cost: model calls in the production's path (up to three candidates of four requests each, and a look), a 150-second budget, and a proof that covers fit and legibility only. A design can pass and still be dull. The standard designs are the floor, not the ceiling.

**2. A plan language, not free HTML or pixels.**
- Chosen over: a model that writes markup or draws pixels.
- Why: the plan holds fixed words and whole numbers of twelfths on a 12 by 12 grid, never lengths. Code reads it strictly, checks it against written rules and compiles it into the same template format the standard designs have, so the engine, the editor and the checks are the same for both (`src/main/kotlin/pipeline/template/plan/model/LayoutPlan.kt`).
- Cost: a design cannot say what the language cannot. A new plan word touches up to nine files, and their tests ([docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#adding-things)).

**3. The program mends before asking the model again.**
- Chosen over: sending every refusal back to the model.
- Why: a request costs seconds and money, and most faults are near misses with one right answer. `src/main/kotlin/pipeline/template/plan/mend/PlanMend.kt` mends them and reports each mend as an event (`layoutMended`), so the person can see the plan was changed.
- Cost: the mended plan is no longer exactly what the model wrote, and the list of mends grows with what the model gets wrong.

**4. Interface packages and provider packages.**
- Chosen over: calling a vendor's API from the engine.
- Why: the engine defines `ImageGenerator`, `LayoutWriter`, `DesignLooker`, `SubjectLocator`, `Translator`, `ObjectStore` and `Storage`; the vendor code is in one folder for each vendor (`src/main/kotlin/pipeline/generate/gemini`, `src/main/kotlin/pipeline/generate/openai`, `src/main/kotlin/pipeline/generate/placeholder`) and in `src/main/kotlin/pipeline/storage/impl` for S3. Tests run against fakes with no network, and a new provider is a new class.
- Cost: more files. Only one rule is checked by a test, that the engine does not name the server (`src/test/kotlin/pipeline/PipelineBoundaryTest.kt`). That only these folders call a provider's SDK or the HTTP client is a convention.

**5. S3 is the record when a bucket is named.**
- Chosen over: files in a local folder only, Azure Blob Storage, Dropbox.
- Why: the assignment names AWS as storage; `ObjectStore` is five operations (put, get, delete, list, exists) and a check, which every object store offers; the work does not live on one machine. A named bucket that cannot be used stops the start, so the app never splits the work between a bucket and a folder.
- Cost: it needs an AWS sign-in and a region. Two copies of Proofset on one bucket do not see each other's changes until one restarts. Azure and Dropbox are not built. Without `S3_BUCKET` the app keeps a local folder.

**6. One desktop app, not a server plus a browser.**
- Chosen over: a server started by hand and a page opened in a browser tab, which is what the project began as.
- Why: one process, one data folder under the user's profile, one running copy at a time, no port to find, and a close that asks before it loses unsaved work. The server listens on 127.0.0.1 only and refuses requests from other web pages; any program on this machine can still call it (`src/main/kotlin/studio/api/RequestGuard.kt`).
- Cost: Windows only, a WebView2 runtime, a build of the app image that needs JDK 21 or newer, and a second launcher for the browser-driven tests (`src/test/kotlin/studio/DevServer.kt`).

**7. Keys are typed in the app.**
- Chosen over: editing a `.env` file by hand and restarting.
- Why: a person can set a key, check it and replace it without a restart. The app checks a key against the provider and says in words what it found; the reply never contains the key, and the page never receives it back. A key set in the environment still wins and is changed outside the app, with a restart.
- Cost: the key sits in a plain file on this machine; the consequence is stated once, in [Limitations](#limitations). A job keeps the key it was accepted with, and a save in the instant a job is accepted can split one production across two keys (see [Provider keys](#provider-keys)).

**8. The app runs with no key.**
- Chosen over: refusing to start until a provider is set up.
- Why: a reviewer can run it with nothing. A placeholder draws pictures and a standard design lays them out (`src/main/kotlin/studio/keys/ProviderService.kt`).
- Cost: a placeholder picture is not an ad. Review marks a creative that uses one "To fix", and it cannot be approved.

**9. Providers are called through their official SDKs.**
- Chosen over: our own HTTP client and readers of each provider's replies.
- Why: the SDKs (`com.google.genai:google-genai` and `com.openai:openai-java`) write the requests and read the replies, so a change of a provider's API is a change of a version, and the code of this app that knows a provider's format is the request builders and one reader of what the SDK hands back (`src/main/kotlin/pipeline/generate/gemini/GeminiRequest.kt`, `src/main/kotlin/pipeline/generate/gemini/GeminiOutcome.kt`, `src/main/kotlin/pipeline/generate/openai/OpenAiImageGenerator.kt`). Four things stay ours, on top of the SDK, each for one reason. The time limit of a call, retries included, so that a stuck provider cannot hold a run: 240 s for a layout, 90 s for a look, 60 s for the rest of the text calls, 10 s for a key check, and 180 s for an image call of either provider, which ends the call even when the provider keeps sending bytes (the SDKs' own time-outs are limits on each read, and the Gemini SDK uses its limit for a connection too, so a Gemini connection may take as long as its call may; a connection to OpenAI may take 20 s). The retry rule, at most three requests for a call, sent again after a server error or no reply (an image call also after a 429; a text call stops at a 429, because the account is limited and each request would be one more), and never after a time-out; a rule the SDK's own defaults do not have, and one no layer under it may widen: no redirect is followed, no connection is kept for another call, and a "Retry-After: 0" on a 503, on which OkHttp would send a request again at once, is taken out of the reply (`src/main/kotlin/pipeline/generate/ProviderHttp.kt`). The cap on a reply (512 KB for a text call, 256 KB for a key check, 64 MB for an image call: `src/main/kotlin/pipeline/generate/ReplyCap.kt`), which refuses a reply that declares more at the first read of its body and cuts one that holds more off at the limit and one byte, and never sends the request again, so that a server cannot make the app read without end. The sentences of an error, made from the status and the service's own error text and never from an SDK message, which can hold the request (`src/main/kotlin/pipeline/generate/ProviderFailure.kt` : `errorMessageIn`), and the check that a key a header cannot carry is refused before any client is built. A stopped run ends its calls at once, except that a stop during the lookup of a host name waits for the lookup.
- Cost: two SDKs and what they bring (the desktop image grew), and a reply the SDK cannot read as its own type is now refused as a whole: a reply with no status, or a token count that is not a whole number, is "a reply that could not be read", where the hand-written reader left out the count and kept the answer. The SDKs also write the keys of a request in their own order.

## Limitations

- **Windows only.** The window is SWT and WebView2, and the image is a jpackage app image (`build.gradle.kts` : `desktopImage` stops on any other system). The engine and the server are plain Kotlin.
- **The proof does not judge taste.** It shows a design fits and reads at every size, and the fill and headline checks measure area and type size. A passing design can be plain or odd. A look at three sizes asks the model for four plain faults only (`src/main/kotlin/studio/design/layout/LayoutRepair.kt` : `lookAndRepair`).
- **A banned word still costs design calls.** For a campaign the model designs, the run prepares the copy and finds the legal flags, then runs the design stage, and only afterwards stops on the flags. So a campaign with a banned word spends model requests before it is stopped (`src/main/kotlin/studio/production/PipelineRunner.kt` : `produce`). No product picture is generated and no creative is built (`src/main/kotlin/pipeline/Pipeline.kt` : `prepareRun`, `finishRun`).
- **The story is the least composed size.** The 1080 by 1920 story is the square design built inside the band between the platform's safe areas, with backgrounds carried to the edges (`src/main/kotlin/pipeline/template/layout/StoryFrame.kt` : `buildInVirtualFrame`).
- **Strips leave out lines.** The leaderboards and the 320 by 50 mobile banner leave out the eyebrow, the subheadline and the legal line for want of height. The review reports what was left out (`src/main/kotlin/pipeline/template/layout/LayoutStacks.kt` : `accountForSlotsWithoutPlace`).
- **A system is a target, not a guarantee.** A candidate that follows one can still be refused by the measured checks, and it is dropped after its last repair (`src/main/kotlin/studio/design/layout/LayoutDesign.kt` : `MAX_ATTEMPTS`).
- **The smallest mobile strip uses an 8 px headline as a last resort.** Under 60 px of height, a strip may shrink its headline to 8 px (`src/main/kotlin/pipeline/template/layout/LayoutStacks.kt` : `LOW_STRIP_HEADLINE_FLOOR`). Of the preset sizes, only the 320 by 50 mobile banner is under 60 px. A custom size may be as small as 16 px each way (`src/main/kotlin/pipeline/format/Formats.kt` : `formatProblems`). The ordinary banner floor is 10 px.
- **The stored key is readable by any program of the same user.** It is kept in a plain file, the `.env` of the data folder, and is not encrypted. Any program on the machine can also call the local server; the server checks the Host and a request header but does not identify a person, so such a program could replace or remove a key and so direct later requests, with the brief's words and the product photographs they carry, to another account. It cannot read a key back (`src/main/kotlin/studio/api/RequestGuard.kt`).
- **Machine translation is unchecked until a person says so.** Words that Gemini wrote are marked "Written by Gemini, not yet checked" and reviewed as "machine-translated". The review line is information, not a block, so an unchecked translation can be approved and exported (`src/main/kotlin/pipeline/check/Review.kt`, `src/main/kotlin/studio/review/MachineWords.kt`). A person editing the words, or choosing "Mark as checked", clears the mark.
- **The legal-line check is presence only.** A required legal line must be a visible text layer with words in it. The check does not read what the words say or how large they are (`src/main/kotlin/pipeline/check/document/ContentChecks.kt` : `requiredContent`).
- **The located product box is the model's reading.** For a photograph that is not a plain pack shot, Gemini says where the product is, and the fit trusts it (`src/main/kotlin/studio/design/picture/DesignPicture.kt` : `locatedBox`).
- **Photographs of the person's products go to Gemini when a design is asked for.** The design request carries up to three product photographs; `GEMINI_LAYOUT_PICTURE=off` stops that (`src/main/kotlin/studio/keys/ProviderService.kt` : `layoutPicturesOn`; `src/main/kotlin/pipeline/template/plan/prompt/PlanBrief.kt` : `MAX_PROMPT_PICTURES`, and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#provider-keys)).
- **A campaign whose legal line is required cannot use a model design.** A made design is proved with the legal line not required, so the studio refuses it for such a campaign with 422 `legal_required` and uses a standard design (`src/main/kotlin/studio/design/library/LayoutChoice.kt` : `templateChosenFor`).
- **Two checks are not made.** A generated picture's lettering and a generated product's fidelity to its reference photo are reported "not checked" (`src/main/kotlin/pipeline/check/Review.kt`). A person has to look.
- **Two copies on one bucket.** The local working copy is leveled with the bucket once, at start (`src/main/kotlin/studio/workspace/BucketSync.kt` : `fillFromBucket`). Another copy's later changes are not seen until a restart.
- **No accounts.** One person per machine. The server serves whoever can run a program on it (`src/main/kotlin/studio/api/RequestGuard.kt`).
- **Eight jobs at most.** The ninth is refused with 429 `busy` (`src/main/kotlin/studio/job/JobRunner.kt` : `MAX_ACTIVE_JOBS`). Nothing limits how many finished exports, jobs and pictures are kept.
- **Deleting a brand kit leaves its pictures.** The kit's logos stay in the library, and no screen lists them afterwards (`src/main/kotlin/studio/brand/routes/BrandRoutes.kt`).
- **Storage.** Only S3 and a local folder are built. Azure Blob Storage and Dropbox are not.

## Tests

From the repository root:

```
.\gradlew.bat test
.\gradlew.bat slowTest
cd studio-web
npm ci
npm run typecheck
npm run format:check
npm test
npm run build
```

- `.\gradlew.bat test` runs the quick Kotlin tests (JUnit through `kotlin("test")`, from `build.gradle.kts`): about 1,500 tests, a few minutes on a laptop. `.\gradlew.bat slowTest` runs the 996 tests that build whole campaigns or sweep every design at every size and language (the classes tagged `@Tag("slow")`): about 40 minutes on a laptop, up to four JVMs at once. `.\gradlew.bat check` runs both. A single slow class: `.\gradlew.bat slowTest --tests "*PlanGuaranteeTest*"`; a quick one: `.\gradlew.bat test --tests "*PipelineBoundaryTest*"`. CI runs the quick tests on every push and the slow ones each night and on demand, in twelve parts, on Windows (`.github/workflows/test.yml`). Java 21 or newer. `gradle.properties` gives the Kotlin compiler the memory the test sources need.
- **Engine.** The plan language and its guarantee: every built-in design and every good plan builds at every preset size, in both example brands and both languages, with the example copy and with copy at the limits, with no text over its box (`src/test/kotlin/pipeline/template/LayoutGuaranteeTest.kt`, `src/test/kotlin/pipeline/template/plan/PlanGuaranteeTest.kt`). The rules, the compiler, the mends and the proof have tests of their own in `src/test/kotlin/pipeline/template/plan`. The checks are run on the two example campaigns (`src/test/kotlin/pipeline/template/ExampleCampaignsReviewTest.kt`).
- **Design loop.** The stage is driven with a scripted writer that returns good, bad and cut-off answers, and the tests assert what each one leads to (`src/test/kotlin/studio/design/DesignStageTest.kt`, `src/test/kotlin/studio/design/look/RepairBriefTest.kt`). No test reads a provider key from the environment, so none calls a real model.
- **Server.** Routes run in Ktor's test host with no network: the request guard (`src/test/kotlin/studio/api/RequestGuardTest.kt`), the export folder and ZIP (`src/test/kotlin/studio/export/ExporterTest.kt`), keys and machine paths never reaching an answer or a file (`src/test/kotlin/studio/keys/KeyLeakTest.kt`, `src/test/kotlin/studio/production/MachinePathTest.kt`).
- **Storage.** The S3 store, the first-start level with a bucket and the mirror are tested against an in-memory bucket and a fake client (`src/test/kotlin/pipeline/storage/impl/S3ObjectStoreTest.kt`, `src/test/kotlin/studio/workspace/BucketSyncTest.kt`, `src/test/kotlin/studio/workspace/MirrorTest.kt`). No test reads a bucket name from the environment, so none uses a real bucket.
- **Boundaries and documents.** `src/test/kotlin/pipeline/PipelineBoundaryTest.kt` keeps the engine from naming the server. `src/test/kotlin/studio/docs/StudioDocTest.kt` fails when a file or function named in these documents does not exist, or a link, a section title or a diagram's brackets are wrong. Gradle does not track the documents as inputs of the test, so after editing only a document run it with `cleanTest` (`.\gradlew.bat cleanTest test --tests "*StudioDocTest*"`).
- **Page.** `npm run typecheck` is the TypeScript check, `npm test` is `vitest run` over the page's models and components, and `npm run build` is the typecheck followed by the production build. The same steps run in CI (`.github/workflows/test.yml`). Prettier keeps the page's code in one form (`studio-web/.prettierrc.json`), and CI checks it with `npm run format:check`.
- **Browser-driven suite.** `npm run drive` drives the built page in a real browser against the development server (`.\gradlew.bat devServerInstall`, `build/dev/bin/dev-server`); `npm run drive:desktop` checks the packaged `Proofset.exe` through its window, by hand. Setup and what each script covers are in `studio-web/dev/README.md`.
