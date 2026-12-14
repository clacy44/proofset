# The engine

What the engine does, where it runs, its stages. The engine is a library (`src/main/kotlin/pipeline`): a brief and a brand kit in, documents and pictures out. The server runs it through `src/main/kotlin/studio/production/PipelineRunner.kt` : `produce`. The engine never names the server's package; `src/test/kotlin/pipeline/PipelineBoundaryTest.kt` fails if it does.

## Where it runs

One Windows program; map in [ARCHITECTURE.md](ARCHITECTURE.md).

```mermaid
flowchart LR
    subgraph PC["On this computer"]
        direction LR
        P["Page<br/>React, SWT shell, Edge WebView2"]
        S["Local server<br/>Ktor, 127.0.0.1 only"]
        E["Engine<br/>designs, renders, checks, exports"]
        K["Provider keys, delivery webhook<br/>Settings or .env; keys also the environment"]
        P -->|"HTTP, server-sent events"| S
        S -->|"runs"| E
        K -.->|"read by"| S
    end
    subgraph OUT["Outside the computer"]
        direction TB
        T["Text model: Gemini<br/>designs, translations, product location"]
        I["Image model: Gemini or OpenAI<br/>missing product pictures"]
        B[("Amazon S3, or a local folder<br/>when no bucket is named")]
        H["Delivery webhook, optional<br/>for example a Make scenario"]
    end
    S -->|"HTTPS, with the key"| T
    S -->|"HTTPS, with the key"| I
    S -->|"everything the app keeps"| B
    S -->|"HTTPS, approved creatives after an export"| H
```

## The stages

```mermaid
flowchart TD
    A["Brief, brand kit: parseBrief"] --> B["LOCALIZE"] --> C["LEGAL_CHECK"] --> D["RESOLVE_HEROES"] --> E["Design stage: model or standard design"] --> F["COMPOSE_AND_CHECK"] --> G["Creatives stored: one document per product, size, language"]
    E -->|"banned word found earlier: stop"| X["Stopped: no picture generated, nothing composed"]
```

| Step | What it does |
|---|---|
| Parse, localize | `src/main/kotlin/pipeline/model/Brief.kt` : `parseBrief` validates the brief. `src/main/kotlin/pipeline/localize/Messages.kt` : `localizedMessages` gives each language: English, then the market's language, then any other the brief has words for. |
| Legal check | `src/main/kotlin/pipeline/check/LegalCheck.kt` : `legalCheck` finds a banned word (whole word or phrase, case ignored) in every string of every language. A flag ends the production naming the words: no picture, nothing composed. For a model-designed campaign the design stage has already run (see [LIMITATIONS.md](LIMITATIONS.md)). |
| Pictures | `src/main/kotlin/pipeline/hero/HeroResolver.kt` : `resolveHero` takes a supplied picture, then one generated earlier for the same shape and prompt, then calls the image provider. A failed product does not stop the others. |
| Compose, check | `src/main/kotlin/pipeline/template/layout/LayoutEngine.kt` : `buildDocument` lays a creative out as layers; `buildDocumentFinished` builds what a user sees. `src/main/kotlin/pipeline/render/Renderer.kt` : `renderDocument` draws it; `src/main/kotlin/pipeline/check/Review.kt` : `reviewCreative` checks it. An unplaceable creative is reported; the others go on. |
| Stages | `Stage` in `src/main/kotlin/pipeline/events/PipelineEvents.kt`: `LOCALIZE`, `LEGAL_CHECK`, `RESOLVE_HEROES`, `COMPOSE_AND_CHECK`, `REPORT`. `prepareRun` runs the first three, `finishRun` the rest (`src/main/kotlin/pipeline/Pipeline.kt`). The studio discards the engine's report and keeps the creatives and their reviews. |

Code locations, rules, storage layout: [ARCHITECTURE.md](ARCHITECTURE.md).
