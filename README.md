# Proofset

A Windows desktop app for ad creatives. A creative brief (at least two products, a market, an audience and a message) and a brand kit go in; an ad for every product, in every chosen size and language, comes out.

A language model designs the look in a small plan language. The program checks, mends and proves each plan by building it at every size and language: the proof shows that a design fits and reads, not that it has taste.

Each creative is reviewed for banned words, the legal line, contrast, the logo and safe areas, can be edited by hand and is exported into folders by product and aspect ratio. The app is a native window around a local server and a React page.

![A campaign's creatives in several sizes, in English and Spanish (Mexico)](docs/img/creatives-designed.png)

Contents: [How to run it](#how-to-run-it) | [Example input and output](#example-input-and-output) | [Key design decisions](#key-design-decisions) | [Assumptions and limitations](#assumptions-and-limitations) | [Reference](#reference)

## How to run it

**Download (Windows 64-bit).**

1. Download `Proofset-<version>-windows-x64.zip` from the [Releases page](https://github.com/clacy44/proofset/releases).
2. Unzip it anywhere and start `Proofset.exe`. The app is not signed, so Windows may show "Windows protected your PC": choose **More info**, then **Run anyway**.
3. It needs the WebView2 Runtime (Windows 11 includes it) and nothing else: the app carries its own Java runtime, and no Node is needed.

**Build from source,** from the repository root, in PowerShell:

```
cd studio-web
npm ci
npm run build
cd ..
.\gradlew.bat proofset
```

`proofset` builds the app image and starts it; `.\gradlew.bat desktopImage` builds without starting. The program lands in `build\desktop\image\Proofset\Proofset.exe`.

| Needed to build | Version |
|---|---|
| Windows | 64-bit; WebView2 Runtime (Windows 11 includes it) |
| JDK | 21 or newer (run and test on 21 or newer too) |
| Node | 20.19 or newer; Gradle never runs npm and stops with the commands to run if the page is missing or stale |
| Gradle | 9.0.0, from the wrapper in the repository |

**Provider keys** are optional, typed in **Settings** (**Save and check**), and saved as one plain line in the `.env` of the data folder. A key set in the environment wins and cannot be changed in Settings.

| Variable | What it enables | Without it |
|---|---|---|
| `GEMINI_API_KEY` | Pictures, designs, translations, product location in a photograph, the look at a design | With no key at all: placeholder pictures (gradient with diagonal stripes) and standard designs |
| `OPENAI_API_KEY` | Pictures; designs and the look too when `LAYOUT_PROVIDER=openai` | Choosing `openai` with no OpenAI key is refused |
| `PHOTOROOM_API_KEY` | Cut-outs, only on a click (**Separate with Photoroom**, **Cut out with Photoroom**) | No photograph is sent to Photoroom |
| `S3_BUCKET` (`S3_PREFIX`, `AWS_REGION`) | Amazon S3 as the record of everything the app keeps | The `workspace` folder in the data folder |
| `DELIVERY_WEBHOOK_URL`, `DELIVERY_WEBHOOK_KEY` | Delivery of approved creatives after an export, set in Settings | Off: the app calls nothing but the providers |

A creative that uses a stand-in picture is marked "To fix" and cannot be approved. Details: [PROVIDER-KEYS.md](docs/PROVIDER-KEYS.md), [STORAGE.md](docs/STORAGE.md), [BUILD-AND-RUN.md](docs/BUILD-AND-RUN.md).

**First start.** The first start makes five example campaigns: Summer Refresh (Larkwell), Golden Mornings (MigaSol), Turn It Up (Scorchline), Own the Climb (Strideon) and Skin Simplified (Veil Lab). The first two have their creatives when the window opens; the other three get the design a model made for them and their creatives in the background, about a minute later. No model is called and no picture is generated. The cards are marked "Demo content".

Everything the app writes is in `%LOCALAPPDATA%\Proofset`, or the folder named by `Proofset.exe --data <folder>`.

## Example input and output

**Input.** The brief and the brand kit are JSON. `examples/larkwell/brief.json`, whole:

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

**Steps.**

1. Start `Proofset.exe`. On the Campaigns screen choose **New campaign**, then **Import a brief file**, and pick `examples/larkwell/brief.json` from the repository.
2. Choose the Larkwell brand kit, then **Create creatives**.
3. Choose **Review all creatives**, then **Approve all ready**.
4. On **Export** choose "What to export" (All, Selected or Approved) and "File type" (PNG or JPEG), then **Download ZIP**.
5. `examples/larkwell/brief-flagged.json` holds a banned word, to see the legal stop.

**Output.** An export is a ZIP; the same files sit under `campaigns/<id>/exports/<exportId>/` in the workspace. A file is `<product>/<ratio folder>/<campaign>_<product>_<format>_<width>x<height>_<language>.png` (or `.jpg`). The ratio folder is 1x1, 9x16 or 16x9, whichever is nearest; the file name keeps the exact size. For Summer Refresh:

```
summer-refresh-<exportId>.zip
  manifest.json
  citrus-sparkling-water/
    1x1/
      summer-refresh_citrus-sparkling-water_social-square_1080x1080_en.png
    9x16/
      summer-refresh_citrus-sparkling-water_story_1080x1920_es-MX.png
    16x9/
      summer-refresh_citrus-sparkling-water_widescreen_1920x1080_en.png
  sea-salt-dark-chocolate/
    ...
```

| ![Square social, English](docs/img/example-social-square.jpg) | ![Vertical story, Spanish (Mexico)](docs/img/example-story.jpg) | ![Widescreen, English](docs/img/example-widescreen.jpg) |
|---|---|---|
| `1x1`, 1080 x 1080, `en` | `9x16`, 1080 x 1920, `es-MX` | `16x9`, 1920 x 1080, `en` |

The pictures are the seeded Summer Refresh creatives of Citrus Sparkling Water, drawn with no key.

`manifest.json` at the root of the ZIP says, for every file, which revision it is, whether it was reviewed and approved, what the review found and where its product picture came from. PNG is opaque unless the Background layer is hidden or deleted; JPEG is written at quality 0.92 on white. Details: [WORKFLOW.md](docs/WORKFLOW.md#the-export-files).

## Key design decisions

| Decision (chosen over) | Why | What it costs |
|---|---|---|
| The model designs on the spot, behind a proof (fixed templates only) | It composes to the brief and the photographs; everything it must not decide (sizes, fonts, colors, zoom, checks) stays in code, and a plan that fails a check is never used | Up to 16 calls and a 150 s budget; the proof covers fit and legibility, not taste |
| A plan language (free HTML or pixels) | Fixed words and whole twelfths on a 12 by 12 grid, read strictly and compiled to the standard template format | A design cannot say what the language cannot; a new word touches up to nine files |
| The program mends before asking again (every refusal back to the model) | A request costs seconds and money; most faults are near misses with one answer, and each mend is an event | The mended plan is not exactly what the model wrote |
| The model directs, code lays out (a plan cell by cell) | Laws draw the direction into a plan for every shape class; 29 of 30 recorded answers saved at the first answer after the laws were repaired | A design is only what the laws can draw |
| Room and angle decided by the build, for each size (in the plan) | They depend on the words and the size, which the plan does not know | Sizes that take them are built again; a tilted design costs about half as much again |
| Devices that cannot be seen or would cover the product are not drawn (draw all, check after) | A rider is decoration; the product is what is sold | A design can have fewer devices than written |
| Interface and provider packages (vendor calls in the engine) | Tests run on fakes with no network; a new provider is a new class | More files; one boundary test, the rest a convention |
| Official provider SDKs (own HTTP client) | An API change is a version change; time limits, retries, reply caps and error sentences stay ours | Two SDKs; an unreadable reply is refused as a whole |
| S3 is the record when a bucket is named (local folder only, Azure, Dropbox) | The assignment names AWS; the work does not live on one machine; an unusable bucket stops the start | Needs a sign-in and a region; two copies on one bucket do not see each other until a restart |
| One desktop app (a server plus a browser tab) | One process, one data folder, one running copy, a close that asks before losing work, 127.0.0.1 only | Windows only; WebView2; JDK 21 to build |
| Keys typed in the app (editing `.env` by hand) | Set, check and replace with no restart; the reply never holds the key | The key sits in a plain file |
| The app runs with no key (refusing to start) | Anyone can run it; a placeholder draws pictures, a standard design lays them out | A placeholder is not an ad; review marks it "To fix" |
| Delivery is a call out after an export (a polling script, an inbound route, a tunnel) | Nothing listens; nothing a webhook answers can approve, edit or start anything | One fixed header; at least once, not exactly once |
| The replay is the regression check (a live run) | The recorded answers are judged again with no call; baseline 14 of 15 on each model | A recorded answer is judged by today's rules; no new model answers |

Each decision in full: [DECISIONS.md](docs/DECISIONS.md).

## Assumptions and limitations

- Windows only; one person per machine; no accounts. The server listens on 127.0.0.1, and any program on the machine can call it.
- Keys and the webhook address are stored in a plain, unencrypted `.env` readable by any program of the same user.
- The proof shows a design fits and reads at every size; it does not judge taste. Two checks are not made: a generated picture's lettering and a generated product's fidelity to its photo.
- Gemini translations are marked "Written by Gemini, not yet checked" and can still be approved and exported.
- The legal-line check is presence only. A campaign whose legal line is required cannot use a model design (422 `legal_required`).
- A banned word is found after the design stage, so such a campaign still spends design calls.
- The located product box is the model's reading, and the locator exists only where Gemini writes layouts.
- Product photographs go to the provider that writes designs; `GEMINI_LAYOUT_PICTURE=off` stops that.
- The story is every design's weakest size; strips and the small rectangles leave out lines.
- A design whose small banner is refused is judged twice; the replay refuses one recorded design on each model.
- Delivery is at least once; one destination, one fixed header, no signature; pictures over 3.5 MB are not delivered.
- Eight jobs at most (429 `busy`); nothing limits how many finished exports, jobs and pictures are kept.
- Only S3 and a local folder are built; two copies on one bucket do not see each other until a restart.
- Deleting a brand kit leaves its logos in the library.

All of them, each with its file: [LIMITATIONS.md](docs/LIMITATIONS.md).

## Reference

| Topic | Summary | Full detail |
|---|---|---|
| The assignment | Each requested item mapped to the screen and the code that meets it | [ASSIGNMENT.md](docs/ASSIGNMENT.md) |
| A campaign from brief to export | Campaigns, Brand kits, Asset library, Creative brief, Product pictures, Design, Create creatives, Editor, Creative review, Export | [WORKFLOW.md](docs/WORKFLOW.md) |
| How it works | Engine: parse and localize, legal check, pictures, compose and check. The engine never names the server's package (`src/test/kotlin/pipeline/PipelineBoundaryTest.kt` fails if it does); the page is in `studio-web`, the server in `src/main/kotlin/studio` | [ENGINE.md](docs/ENGINE.md), [ARCHITECTURE.md](docs/ARCHITECTURE.md) |
| The design layout language | What the model writes (a direction), and what the laws, checks and repairs guarantee, with an example that the program accepts | [PLAN-LANGUAGE.md](docs/PLAN-LANGUAGE.md) |
| The design loop | Cast, ask for three art directions, laws, strict read, mend, rules, fit, ladder, proof, look, adopt, fallback inside 150 s | [DESIGN-LOOP.md](docs/DESIGN-LOOP.md) |
| What a design costs | 25.3 s of studio work for the live Strideon plan; a live job of three designs took 7 model calls and 68.4 to 106.4 s | [DESIGN-LOOP.md](docs/DESIGN-LOOP.md#what-a-design-costs) |
| Delivery webhook | Off until set; posts approved creatives after an export; five rules, one place in the code each | [DELIVERY-WEBHOOK.md](docs/DELIVERY-WEBHOOK.md) |
| Storage | `S3_BUCKET` named: S3 first, local copy second, stop if unusable; otherwise the `workspace` folder | [STORAGE.md](docs/STORAGE.md) |
| Tests | `.\gradlew.bat test` (3,095 quick tests), `.\gradlew.bat slowTest` (1,435 tests in 195 classes), `npm test`, the replay | [TESTS.md](docs/TESTS.md) |
