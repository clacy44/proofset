# Tests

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

## The Kotlin suites

| Command | What it runs | Count and time |
|---|---|---|
| `.\gradlew.bat test` | The quick Kotlin tests (JUnit through `kotlin("test")`, from `build.gradle.kts`) | 3,095 tests in the quick suite (counted from the sources), about seven minutes on a laptop |
| `.\gradlew.bat slowTest` | The tests that build whole campaigns or sweep every design at every size and language (the classes tagged `@Tag("slow")`) | 1,435 tests in 195 classes (counted from the sources), about 54 minutes on the machine this was written on with other work running, and 81 minutes when it was busier, up to four JVMs at once |
| `.\gradlew.bat check` | Both | |
| One slow class | `.\gradlew.bat slowTest --tests "*PlanGuaranteeTest*"` | |
| One quick class | `.\gradlew.bat test --tests "*PipelineBoundaryTest*"` | |

- The slow suite pins exact layouts and digests, so a change to the laws, the fit or the builder moves some of it on purpose, and its pins are restated with the change that moved them. It is run before a release and after a change that moves layouts, not on every change.
- CI runs the quick tests on every push and the slow ones each night and on demand, in twelve parts, on Windows (`.github/workflows/test.yml`). Java 21 or newer. `gradle.properties` gives the Kotlin compiler the memory the test sources need.

## Replay

`src/test/kotlin/studio/design/layout/LayoutReplayTest.kt` is an opt-in slow test that judges the recorded answers of a live run again with no call.

| Variable | Effect |
|---|---|
| `REPLAY_WORKSPACES` | Names the recorded workspaces |
| `REPLAY_CAMPAIGNS`, `REPLAY_CANDIDATES` | Limit a replay to the campaigns and the candidates they name |
| `REPLAY_STRICT=1` | Makes a difference from the live record fail it |
| `REPLAY_TILE_SIZES` | Names the sizes for which the report lists every picture layer of the document with its box, its foot, its fit, its crop and its asset, for each story (`src/test/kotlin/studio/design/layout/ReplayStories.kt` : `imageLayersLine`), so a change to a crop can be read in the report |
| `REPLAY_JOBS` | Names the job to replay when a workspace holds several recorded jobs of one campaign |

- It is for finding out what a change to the laws, the fit or the mends would have done to answers the model already gave, without spending a request.
- A workspace that holds several recorded jobs of one campaign is replayed one job at a time. Replayed together, the cast of a later job is chosen against the designs that the earlier replayed jobs saved, so it differs from the recorded cast and the recorded answers are refused at the concept stage (a workspace of 13 jobs replayed together saved 16 of 39 designs).
- Replayed alone, a job is cast as recorded only where the model's cast stood as written, since a cast the studio had corrected against the library of that day is corrected again against the library the workspace holds now, and an answer written under an earlier prompt version is held to today's rules.
- It runs with `LAYOUT_DEFAULT_DENSITY` and `LAYOUT_TONED_BACKDROP` off, because the recorded answers were asked without them.
- The baseline is 14 of 15 designs saved at the first answer on each of the two recorded models. A change to the laws, the fit or the builder is judged against it before it is kept, and the two designs it refuses are named in [LIMITATIONS.md](LIMITATIONS.md).
- A studio test may run 15 minutes on a busy machine before the runner stops it (`src/test/kotlin/studio/TestSupport.kt` : `TEST_LIMIT`).

## What each area tests

- **Engine.** The plan language and its guarantee: every built-in design and every good plan builds at every preset size, in both example brands and both languages, with the example copy and with copy at the limits, with no text over its box (`src/test/kotlin/pipeline/template/LayoutGuaranteeTest.kt`, `src/test/kotlin/pipeline/template/plan/PlanGuaranteeTest.kt`). The rules, the compiler, the mends and the proof have tests of their own in `src/test/kotlin/pipeline/template/plan`. The checks are run on the two example campaigns (`src/test/kotlin/pipeline/template/ExampleCampaignsReviewTest.kt`).
- **Design loop.** The stage is driven with a scripted writer that returns good, bad and cut-off answers, and the tests assert what each one leads to (`src/test/kotlin/studio/design/DesignStageTest.kt`, `src/test/kotlin/studio/design/look/RepairBriefTest.kt`). No test reads a provider key from the environment, so none calls a real model.
- **Server.** Routes run in Ktor's test host with no network: the request guard (`src/test/kotlin/studio/api/RequestGuardTest.kt`), the export folder and ZIP (`src/test/kotlin/studio/export/ExporterTest.kt`), keys and machine paths never reaching an answer or a file (`src/test/kotlin/studio/keys/KeyLeakTest.kt`, `src/test/kotlin/studio/production/MachinePathTest.kt`).
- **Storage.** The S3 store, the first-start level with a bucket and the mirror are tested against an in-memory bucket and a fake client (`src/test/kotlin/pipeline/storage/impl/S3ObjectStoreTest.kt`, `src/test/kotlin/studio/workspace/BucketSyncTest.kt`, `src/test/kotlin/studio/workspace/MirrorTest.kt`). No test reads a bucket name from the environment, so none uses a real bucket.
- **Boundaries and documents.** `src/test/kotlin/pipeline/PipelineBoundaryTest.kt` keeps the engine from naming the server. `src/test/kotlin/studio/docs/StudioDocTest.kt` fails when a file or function named in these documents does not exist, or a link, a section title or a diagram's brackets are wrong. Gradle does not track the documents as inputs of the test, so after editing only a document run it with `cleanTest` (`.\gradlew.bat cleanTest test --tests "*StudioDocTest*"`).
- **Page.** `npm run typecheck` is the TypeScript check, `npm test` is `vitest run` over the page's models and components, and `npm run build` is the typecheck followed by the production build. The same steps run in CI (`.github/workflows/test.yml`). Prettier keeps the page's code in one form (`studio-web/.prettierrc.json`), and CI checks it with `npm run format:check`.
- **Browser-driven suite.** `npm run drive` drives the built page in a real browser against the development server (`.\gradlew.bat devServerInstall`, `build/dev/bin/dev-server`). `npm run drive:desktop` checks the packaged `Proofset.exe` through its window, by hand. Setup and what each script covers are in `studio-web/dev/README.md`.

### Delivery tests

All against a stub receiver on 127.0.0.1, with made-up keys; no test leaves the machine.

| What | Tests |
|---|---|
| The settings and their rules | `src/test/kotlin/studio/delivery/WebhookSettingsTest.kt`, `src/test/kotlin/studio/delivery/WebhookSettingsReviewTest.kt`, `src/test/kotlin/studio/delivery/DeliveryRoutesTest.kt` |
| The two bodies against the demo kit's own samples, byte for byte | `src/test/kotlin/studio/delivery/DeliveryWireTest.kt` |
| The call and every answer of the table | `src/test/kotlin/studio/delivery/WebhookCallTest.kt`, `src/test/kotlin/studio/delivery/WebhookCallReviewTest.kt` |
| The rule, the record, the job and the confirm rule | `src/test/kotlin/studio/delivery/DeliveryTest.kt`, `src/test/kotlin/studio/delivery/DeliveryRunTest.kt`, `src/test/kotlin/studio/delivery/DeliveryReviewTwoTest.kt` |
| No duplicate after a restart, a cancel, a record that cannot be saved | `src/test/kotlin/studio/delivery/DeliveryDurableTest.kt` |
| After an export | `src/test/kotlin/studio/delivery/DeliveryAfterExportTest.kt` |
| Nothing secret in a log line, an answer, a job or a file | `src/test/kotlin/studio/delivery/DeliveryLeakTest.kt` |

### Design path tests

The rules in [DESIGN-LAWS.md](DESIGN-LAWS.md#what-a-direction-is-drawn-into) have tests of their own, which build the case with the rule and without it. A test that fails without its rule has a control beside it, such as a story whose product is cut even with its crop, which must still be laid again (`src/test/kotlin/pipeline/template/plan/fit/StoryCropRefitTest.kt`).

| Area | Tests |
|---|---|
| Density and the cast by rider kind | `src/test/kotlin/studio/design/layout/DefaultDensityTest.kt`, `src/test/kotlin/pipeline/template/plan/concept/RoundsRuleTest.kt` |
| Bands, the outline and the contrast floor | `src/test/kotlin/pipeline/template/layout/seam/BandsKeptTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/RiderThinningTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/RiderOutlineWindowTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/OutlineNoteTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/CutoutSeamOrderTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/LawBandsInWindowTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/ThinBandLawTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/OutlineLawTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/DeviceContrastTest.kt`, `src/test/kotlin/pipeline/template/layout/OutlineUnderProductTest.kt`, `src/test/kotlin/pipeline/template/layout/GhostUnderProductTest.kt`, `src/test/kotlin/pipeline/template/plan/proof/picture/CutoutCoverTest.kt` |
| The words' room and the strips | `src/test/kotlin/pipeline/template/layout/WordsSpreadTest.kt`, `src/test/kotlin/pipeline/template/layout/CenteredColumnExactTest.kt`, `src/test/kotlin/pipeline/template/layout/StripYieldTest.kt`, `src/test/kotlin/pipeline/template/layout/StripPictureFloorTest.kt`, `src/test/kotlin/pipeline/template/layout/StripCostTest.kt`, `src/test/kotlin/pipeline/template/layout/LogoColumnTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/SeamStripTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/StripHeadlineLinesTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/StripPlainCapitalsTest.kt`, `src/test/kotlin/pipeline/template/plan/compiler/StripFamilyCaseTest.kt` |
| The corner marks | `src/test/kotlin/pipeline/template/layout/seam/CornerFitTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/CornerFloorTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/DotsOnGroundTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/WashWithoutStrokeTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/CornerSlideTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/WordsKeepClearTest.kt`, `src/test/kotlin/pipeline/template/layout/LeavesNoMoreThanTest.kt` |
| The drawn devices | `src/test/kotlin/pipeline/template/layout/DeviceStrengthTest.kt`, `src/test/kotlin/pipeline/template/layout/GroundEchoTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/DeviceLineWeightTest.kt`, `src/test/kotlin/pipeline/template/layout/SealOneSizeTest.kt`, `src/test/kotlin/pipeline/template/plan/proof/NotesCarriedTest.kt` |
| The finishing build | `src/test/kotlin/pipeline/template/layout/FinishJudgedTest.kt`, `src/test/kotlin/studio/design/layout/FinishKeptTest.kt` |
| The accent plate | `src/test/kotlin/pipeline/render/draw/AccentPlateRenderTest.kt`, `src/test/kotlin/pipeline/template/PlateAccentDecisionTest.kt` |
| The story | `src/test/kotlin/pipeline/template/plan/compiler/StoryAtFootTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/FootLimitGuardTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/StoryCropChoiceTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/StoryCropRefitTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/StorySafeAreaTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/LiveStoriesTest.kt` |
| The story's exact anchor, its cover guard and its kept choice | `src/test/kotlin/pipeline/template/plan/fit/StoryAnchorGeometryTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/LawStoryRowsTest.kt`, `src/test/kotlin/pipeline/template/plan/compiler/StoryAtFootTest.kt`, `src/test/kotlin/studio/design/layout/StoryKeptTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/StoryCoverGuardTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/TallStoryFitTest.kt` |
| The tone | `src/test/kotlin/pipeline/template/plan/concept/cast/CastToneTest.kt`, `src/test/kotlin/pipeline/template/plan/concept/LocatedSceneGridTest.kt`, `src/test/kotlin/pipeline/template/plan/concept/LocatedSceneSystemsTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/LocatedSceneToneTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/RedCutoutProductTest.kt`, `src/test/kotlin/pipeline/template/plan/prompt/direction/ToneCellTextTest.kt`, `src/test/kotlin/studio/design/layout/LayoutTonedBackdropTest.kt` |
| The product across the seam | `src/test/kotlin/pipeline/template/product/ProductBreakoutTest.kt`, `src/test/kotlin/pipeline/template/product/ProductBreakoutParityTest.kt`, `src/test/kotlin/pipeline/template/layout/SeamRoomTest.kt`, `src/test/kotlin/pipeline/template/layout/SeamRoomBuildTest.kt` |
| The angle | `src/test/kotlin/pipeline/template/layout/HeadlineTiltLayoutTest.kt`, `src/test/kotlin/pipeline/template/layout/TiltShortBannerTest.kt`, `src/test/kotlin/pipeline/template/layout/TiltPipelineTest.kt`, `src/test/kotlin/pipeline/template/layout/TiltRoomTest.kt`, `src/test/kotlin/pipeline/template/layout/TiltSheetTest.kt`, `src/test/kotlin/pipeline/template/plan/compiler/PlanTiltTest.kt`, `src/test/kotlin/pipeline/render/TurnedWordsTest.kt` |
| The strip's crop and the outline's frame | `src/test/kotlin/pipeline/template/layout/StripProductWholeTest.kt`, `src/test/kotlin/pipeline/template/layout/OutlineFrameTest.kt` |
| The story's law, as named under its rules | `src/test/kotlin/studio/design/layout/ThenStoriedTest.kt`, `src/test/kotlin/pipeline/template/plan/codec/PlanStoryFieldsTest.kt`, `src/test/kotlin/pipeline/template/plan/rules/PlanStoryFieldsRulesTest.kt` |

The parity test compares the plan, the template read without the crossing and the mends of a loud cut-out with those of the plain plan, so the crossing is shown to be decided last.

### What the pins guard

- A built-in design is pinned to the thousandth of a pixel: every layer box of the example brands on every standard design at every default size is compared with the one recorded (`src/test/kotlin/pipeline/template/layout/LogoFloorTest.kt`). That is what caught a float rounding in the stack's placement (`src/main/kotlin/pipeline/template/layout/StackFit.kt` : `place`; `src/test/kotlin/pipeline/template/layout/CenteredColumnExactTest.kt` pins the two numbers it moved).
- The words stage is guarded by a count and not by a clock. The test runs the stage as a job runs it, with the job's text memo, and asserts that the memo answers at least one and a half times as many readings from memory as it works out afresh (measured: 3.2 to 5.0 times across the sixteen reference plans), with a control that a second run on the same memo works nothing out again (`src/test/kotlin/pipeline/template/plan/fit/LawWordsTableTest.kt`). A stage that lost its memo fails that count on any machine.
- The clock stays only as a far limit of 60 seconds that catches a hang: the loudest reference takes 4.3 to 5.2 seconds on a quiet machine and two to three times that on a busy one, which is why a time limit close to it was not kept.
