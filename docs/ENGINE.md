# The engine

The engine is a library (`src/main/kotlin/pipeline`): a brief and a brand kit go in, documents and pictures come out. The server runs it for a production through `src/main/kotlin/studio/production/PipelineRunner.kt` : `produce`. The engine never names the server's package; `src/test/kotlin/pipeline/PipelineBoundaryTest.kt` fails if it does.

## Where it runs

The engine is part of one Windows program. The page is in `studio-web`, the server in `src/main/kotlin/studio`; the map of both is in [ARCHITECTURE.md](ARCHITECTURE.md).

```mermaid
flowchart LR
    subgraph PC["On this computer: one Windows program"]
        direction LR
        P["Page<br/>React, in the app's own window<br/>(SWT shell, Edge WebView2)"]
        S["Local server<br/>Ktor, 127.0.0.1 only"]
        E["Engine<br/>designs, renders, checks, exports"]
        K["Provider keys, delivery webhook<br/>Settings or .env; keys also the environment"]
        P -->|"HTTP and server-sent events"| S
        S -->|"runs"| E
        K -.->|"read by"| S
    end
    subgraph OUT["Outside the computer"]
        direction TB
        T["Text model: Gemini<br/>designs, translates, locates products"]
        I["Image model: Gemini or OpenAI<br/>draws missing product pictures"]
        B[("Amazon S3<br/>or a local folder when no bucket is named")]
        H["Delivery webhook, optional<br/>for example a Make scenario"]
    end
    S -->|"HTTPS, with the key"| T
    S -->|"HTTPS, with the key"| I
    S -->|"everything the app keeps"| B
    S -->|"HTTPS, approved creatives after an export, with its key"| H
```

## The stages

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

| Step | What it does |
|---|---|
| Parse and localize | `src/main/kotlin/pipeline/model/Brief.kt` : `parseBrief` validates the brief. `src/main/kotlin/pipeline/localize/Messages.kt` : `localizedMessages` gives the message in each language: English first, then the market's language, then any other the brief has words for. |
| Legal check | `src/main/kotlin/pipeline/check/LegalCheck.kt` : `legalCheck` finds a banned word, as a whole word or phrase and ignoring case, in every string a creative will carry, in every language. A flag means no picture is generated and nothing is composed, and the production ends naming the flagged words. For a campaign the model designs, the design stage has already run by then (see [LIMITATIONS.md](LIMITATIONS.md)). |
| Pictures | `src/main/kotlin/pipeline/hero/HeroResolver.kt` : `resolveHero` takes a supplied picture first, then a picture generated earlier for the same shape and prompt, and only then calls the image provider. A product whose picture fails does not stop the others. |
| Compose and check | `src/main/kotlin/pipeline/template/layout/LayoutEngine.kt` : `buildDocument` lays a creative out as a document of layers, and `buildDocumentFinished` builds the document a user sees (see the finishing build in [DESIGN-LAWS.md](DESIGN-LAWS.md)). `src/main/kotlin/pipeline/render/Renderer.kt` : `renderDocument` draws it; `src/main/kotlin/pipeline/check/Review.kt` : `reviewCreative` checks it. A creative that cannot be laid out is reported and the others go on. |
| Stages | The values of `Stage` in `src/main/kotlin/pipeline/events/PipelineEvents.kt` are `LOCALIZE`, `LEGAL_CHECK`, `RESOLVE_HEROES`, `COMPOSE_AND_CHECK` and `REPORT`. `prepareRun` runs the first three and `finishRun` the rest (`src/main/kotlin/pipeline/Pipeline.kt`). The studio discards the engine's own report and keeps the creatives and their reviews instead. |

Where each stage is in the code, the rules the code keeps and the storage layout are in [ARCHITECTURE.md](ARCHITECTURE.md).
