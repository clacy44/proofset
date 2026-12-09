# Architecture

Proofset is one process. A Kotlin server holds the engine and the stored files, and serves the React page that the desktop window shows.

```mermaid
flowchart TD
    Web["studio-web/src<br/>the page: React and TypeScript"]
    Studio["src/main/kotlin/studio<br/>server, jobs, stores, window"]
    Pipe["src/main/kotlin/pipeline<br/>the engine: briefs, designs, checks, drawing"]
    Face["Interfaces in pipeline<br/>ImageGenerator, LayoutWriter, Translator, ObjectStore"]
    Impl["provider packages<br/>Gemini, OpenAI, placeholder, S3 (storage/impl)"]
    Ext["Gemini, OpenAI, Amazon S3"]
    Web -->|"HTTP and server-sent events"| Studio
    Studio -->|"function calls"| Pipe
    Pipe --> Face
    Impl -->|"implements"| Face
    Studio -->|"wires in"| Impl
    Impl -->|"HTTPS and the AWS SDK"| Ext
```

| Part | Folder | What is in it |
|---|---|---|
| Engine | `src/main/kotlin/pipeline` | Briefs, designs, the plan language, checks, drawing. It never imports the server. |
| Server | `src/main/kotlin/studio` | Routes, jobs, stores, review, export. The window is `src/main/kotlin/studio/desktop`. |
| Page | `studio-web/src` | React and TypeScript, built by Vite and served by the server. |

## Trace map

Where to start reading for each stage.

| Question | Start here |
|---|---|
| Where campaign briefs enter the pipeline | `src/main/kotlin/studio/production/BriefMapping.kt` : `toBrief`; `src/main/kotlin/pipeline/model/Brief.kt` : `parseBrief` |
| Where generation prompts are constructed | Pictures: `src/main/kotlin/pipeline/hero/HeroPrompt.kt` : `heroPrompt`. Designs: `src/main/kotlin/pipeline/template/plan/prompt/PlanPrompt.kt` : `planSystemPrompt` |
| Where Gemini API calls are made | `src/main/kotlin/pipeline/generate/gemini/GeminiImageGenerator.kt` : `GeminiImageGenerator.generate`; `src/main/kotlin/pipeline/generate/gemini/GeminiLayoutWriter.kt` : `GeminiLayoutWriter` |
| Where OpenAI API calls are made | `src/main/kotlin/pipeline/generate/openai/OpenAiImageGenerator.kt` : `OpenAiImageGenerator.generate` |
| Where provider responses are processed | `src/main/kotlin/pipeline/generate/gemini/GeminiClient.kt` : `askText`; `src/main/kotlin/pipeline/generate/gemini/GeminiOutcome.kt` : `GeminiOutcome`; `src/main/kotlin/pipeline/generate/ProviderFailure.kt` : `statusFailure` |
| Where images and assets are persisted | `src/main/kotlin/studio/asset/store/AssetStore.kt` : `create` |
| Where compliance and quality checks occur | `src/main/kotlin/pipeline/check/Review.kt` : `reviewCreative`; the rules are in `src/main/kotlin/pipeline/check/LegalCheck.kt` and `src/main/kotlin/pipeline/check/BrandCheck.kt` |
| Where creative documents are composed | `src/main/kotlin/pipeline/template/layout/LayoutEngine.kt` : `buildDocument` |
| Where final advertisements are rendered | `src/main/kotlin/pipeline/render/Renderer.kt` : `renderDocument` |
| Where final output artifacts are exported | `src/main/kotlin/studio/export/Exporter.kt` : `exportOne` |
| How application state is persisted | `src/main/kotlin/studio/workspace/Workspace.kt` : `writeJsonAtomic`; with a bucket, `src/main/kotlin/studio/workspace/WorkspaceMirror.kt` : `WorkspaceMirror` |
| How the frontend talks to the backend | `studio-web/src/api/http.ts` : `request`; `src/main/kotlin/studio/api/Routes.kt` : `installRoutes` |
| A whole production run | `src/main/kotlin/studio/production/PipelineRunner.kt` : `produce` |
| A design the model writes | `src/main/kotlin/studio/design/DesignStage.kt` : `runDesignStage`; checked by `src/main/kotlin/studio/design/layout/LayoutGate.kt` : `gateLayout`; proved by `src/main/kotlin/pipeline/template/plan/proof/PlanProof.kt` : `proveTemplate` |

## Rules the code keeps

| Rule | Kept by |
|---|---|
| The engine never names the server's package | `src/test/kotlin/pipeline/PipelineBoundaryTest.kt` |
| Only a program on this machine can call the server: it listens on 127.0.0.1, checks the Host header, and a write needs a header that a page from another site cannot send | `src/main/kotlin/studio/api/RequestGuard.kt` : `RequestGuard` |
| A provider key is never sent to the page and never written into a job, an event or a design | `src/main/kotlin/studio/keys/Secrets.kt` : `redactSecrets`; `src/test/kotlin/studio/keys/KeyLeakTest.kt` |
| An approval counts for one exact revision of the creative and of its brand kit, so an edit makes it stale | `src/main/kotlin/studio/review/CreativeSeal.kt` : `staleReason` |
| A stored file is replaced whole, never half written | `src/main/kotlin/studio/workspace/Workspace.kt` : `replaceFile` |
| An uploaded original is written once and never rewritten | `src/main/kotlin/studio/asset/store/AssetStore.kt` |
| A stand-in picture stays flagged, and review blocks a creative that uses one | `src/main/kotlin/studio/asset/store/AssetStore.kt` : `standInFlagged` |

There are no accounts. Any program that can run on this machine can call the server.

## What is stored where

One tree of files. With `S3_BUCKET` set it lives in that bucket under `S3_PREFIX` (default `proofset`), with a working copy on disk, and every write goes to S3 first and to the local file second. Without a bucket the tree is a folder in the data folder. A bucket that cannot be used stops the start with a sentence that says why; there is no fallback. The `.env` with the keys and the logs stay on the machine.

```
workspace.json            written last by the first start
formats.json              size presets and custom sizes
brands/{id}/              kit.json, brand.json, fonts/brand.ttf
assets/{id}/              asset.json, original.png or .jpg, thumb.jpg
campaigns/{id}/           campaign.json, brief.json, approvals.json, failures.json
    documents/{product}/{format}/{locale}.json    one creative
    reviews/{product}/{format}/{locale}.json      its review
    exports/{exportId}/   export.json, manifest.json, the ZIP, the files
jobs/{jobId}.json         a job and its events
layouts/                  designs the model made, its answers, where a product sits in a photo
```

The code: `src/main/kotlin/studio/workspace/Workspace.kt` : `writeBytes`, `src/main/kotlin/studio/workspace/WorkspaceMirror.kt`, `src/main/kotlin/pipeline/storage/impl/S3ObjectStore.kt`.

## Adding things

| To add | Change | Proved by |
|---|---|---|
| A standard design | A file in `src/main/resources/templates` and its id in `src/main/kotlin/pipeline/template/Templates.kt` : `builtInTemplateIds` | `src/test/kotlin/pipeline/template/LayoutGuaranteeTest.kt`: it builds at every size, in both example brands and both languages |
| A plan family (a design the model can build on) | A value in `src/main/kotlin/pipeline/template/plan/model/LayoutPlan.kt` : `PlanType` and its plan in `src/main/resources/layouts/built-in` | `src/test/kotlin/pipeline/template/plan/rules/BuiltInPlanTest.kt` |
| A plan word (a panel shape, a type set, a mark) | The schema, rules, compiler and prompt in `src/main/kotlin/pipeline/template/plan`: up to nine files | `src/test/kotlin/pipeline/template/plan/rules/PlanContractTest.kt` |
| An image provider | A class in its own folder of `src/main/kotlin/pipeline/generate` that implements `src/main/kotlin/pipeline/generate/ImageGenerator.kt` : `ImageGenerator`, a value of `GeneratorName` and a branch in `src/main/kotlin/pipeline/generate/Generators.kt` : `chooseGenerator`, and an entry in `src/main/kotlin/studio/keys/ProviderService.kt` : `providers` | A test against a fake HTTP server (`src/test/kotlin/pipeline/generate/FakeProvider.kt` : `FakeProvider`) in the test folder of its own |
| A storage backend | A class in `src/main/kotlin/pipeline/storage/impl` that implements `src/main/kotlin/pipeline/storage/ObjectStore.kt` : `ObjectStore` | Only S3 is built |
