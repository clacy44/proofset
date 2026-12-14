# Tests

Commands, per-area test files, the design replay.

## Commands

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

- `test`: quick tests (`kotlin("test")` in `build.gradle.kts`): 3,203 tests, about 7 minutes.
- `slowTest`: classes tagged `@Tag("slow")` (whole campaigns, every design, size, language): 1,466 tests in 196 classes, 54 to 81 minutes, up to four JVMs. `check` runs both.
- One class: `.\gradlew.bat slowTest --tests "*PlanGuaranteeTest*"` or `.\gradlew.bat test --tests "*PipelineBoundaryTest*"`.
- Slow tests pin exact layouts and digests; a change to the laws, fit or builder moves some on purpose.
- CI (`.github/workflows/test.yml`): quick tests every push; slow ones nightly and on demand, in twelve parts, on Windows. Java 21 or newer.
- Studio tests stop after 15 minutes (`src/test/kotlin/studio/TestSupport.kt` : `TEST_LIMIT`).

## Replay

`src/test/kotlin/studio/design/layout/LayoutReplayTest.kt` is an opt-in slow test that rejudges recorded live answers with no call.

- `REPLAY_WORKSPACES`: recorded workspaces. `REPLAY_CAMPAIGNS`, `REPLAY_CANDIDATES`: limit to those named.
- `REPLAY_STRICT=1`: a difference from the live record fails.
- `REPLAY_TILE_SIZES`: sizes whose report lists picture layers with box, foot, fit, crop, asset (`src/test/kotlin/studio/design/layout/ReplayStories.kt` : `imageLayersLine`).
- `REPLAY_JOBS`: job to replay when a workspace holds several of one campaign.

- Replay one job at a time: together, a later job's cast is chosen against earlier jobs' designs and its answers are refused at the concept stage.
- A corrected cast is corrected again against today's library, and an older prompt's answer meets today's rules.
- `LAYOUT_DEFAULT_DENSITY` and `LAYOUT_TONED_BACKDROP` run off, as the answers were asked without them.
- Baseline: 14 of 15 designs saved at the first answer on each of the two recorded models; judge changes to the laws, fit or builder against it. Refused designs: [LIMITATIONS.md](LIMITATIONS.md).

## What each area tests

- **Engine.** Every built-in design and good plan builds at every preset size, in both example brands and languages, with example and limit copy, no text over its box (`src/test/kotlin/pipeline/template/LayoutGuaranteeTest.kt`, `src/test/kotlin/pipeline/template/plan/PlanGuaranteeTest.kt`). Plan rules, compiler, mends, proof: `src/test/kotlin/pipeline/template/plan`. Example campaigns: `src/test/kotlin/pipeline/template/ExampleCampaignsReviewTest.kt`.
- **Design loop.** A scripted writer returns good, bad and cut-off answers (`src/test/kotlin/studio/design/DesignStageTest.kt`, `src/test/kotlin/studio/design/look/RepairBriefTest.kt`). No test reads a provider key, so none calls a model.
- **Server** (Ktor test host, no network): request guard (`src/test/kotlin/studio/api/RequestGuardTest.kt`), export folder and ZIP (`src/test/kotlin/studio/export/ExporterTest.kt`), no key or machine path in an answer or file (`src/test/kotlin/studio/keys/KeyLeakTest.kt`, `src/test/kotlin/studio/production/MachinePathTest.kt`).
- **Storage.** S3 store, first start and mirror run against an in-memory bucket and a fake client (`src/test/kotlin/pipeline/storage/impl/S3ObjectStoreTest.kt`, `src/test/kotlin/studio/workspace/BucketSyncTest.kt`, `src/test/kotlin/studio/workspace/MirrorTest.kt`). No test reads a bucket name.
- **Boundaries and documents.** `src/test/kotlin/pipeline/PipelineBoundaryTest.kt`: the engine does not name the server. `src/test/kotlin/studio/docs/StudioDocTest.kt`: fails on a missing named file or function, or a wrong link, section title or diagram bracket; after editing only a document, run `.\gradlew.bat cleanTest test --tests "*StudioDocTest*"`.
- **Page.** `npm test` is `vitest run`; `npm run build` is typecheck plus production build; Prettier config: `studio-web/.prettierrc.json`. CI runs these.
- **Browser-driven.** `npm run drive` drives the built page against the development server (`.\gradlew.bat devServerInstall`, `build/dev/bin/dev-server`). `npm run drive:desktop` checks the packaged `Proofset.exe` by hand (`studio-web/dev/README.md`).

## Delivery tests

Stub receiver on 127.0.0.1, made-up keys:

- **Settings:** `src/test/kotlin/studio/delivery/WebhookSettingsTest.kt`, `src/test/kotlin/studio/delivery/WebhookSettingsReviewTest.kt`, `src/test/kotlin/studio/delivery/DeliveryRoutesTest.kt`.
- **Bodies, byte for byte against the demo kit:** `src/test/kotlin/studio/delivery/DeliveryWireTest.kt`.
- **Call and each answer:** `src/test/kotlin/studio/delivery/WebhookCallTest.kt`, `src/test/kotlin/studio/delivery/WebhookCallReviewTest.kt`.
- **Rules, record, job, confirmation:** `src/test/kotlin/studio/delivery/DeliveryTest.kt`, `src/test/kotlin/studio/delivery/DeliveryRunTest.kt`, `src/test/kotlin/studio/delivery/DeliveryReviewTwoTest.kt`.
- **No duplicate after restart, cancel, unsaved record:** `src/test/kotlin/studio/delivery/DeliveryDurableTest.kt`.
- **After an export:** `src/test/kotlin/studio/delivery/DeliveryAfterExportTest.kt`.
- **No secret in log, answer, job, file:** `src/test/kotlin/studio/delivery/DeliveryLeakTest.kt`.

## Design path tests

Each law in [PLAN-LANGUAGE.md](PLAN-LANGUAGE.md#what-the-laws-do) is tested with and without the rule. A test that fails without it has a control (`src/test/kotlin/pipeline/template/plan/fit/StoryCropRefitTest.kt`).

- **Density, cast:** `src/test/kotlin/studio/design/layout/DefaultDensityTest.kt`, `src/test/kotlin/pipeline/template/plan/concept/RoundsRuleTest.kt`.
- **Bands, outline, contrast floor:** `src/test/kotlin/pipeline/template/layout/seam/BandsKeptTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/RiderThinningTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/RiderOutlineWindowTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/OutlineNoteTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/CutoutSeamOrderTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/LawBandsInWindowTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/ThinBandLawTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/OutlineLawTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/DeviceContrastTest.kt`, `src/test/kotlin/pipeline/template/layout/OutlineUnderProductTest.kt`, `src/test/kotlin/pipeline/template/layout/GhostUnderProductTest.kt`, `src/test/kotlin/pipeline/template/plan/proof/picture/CutoutCoverTest.kt`.
- **Words' room, strips:** `src/test/kotlin/pipeline/template/layout/WordsSpreadTest.kt`, `src/test/kotlin/pipeline/template/layout/CenteredColumnExactTest.kt`, `src/test/kotlin/pipeline/template/layout/StripYieldTest.kt`, `src/test/kotlin/pipeline/template/layout/StripPictureFloorTest.kt`, `src/test/kotlin/pipeline/template/layout/StripCostTest.kt`, `src/test/kotlin/pipeline/template/layout/LogoColumnTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/SeamStripTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/StripHeadlineLinesTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/StripPlainCapitalsTest.kt`, `src/test/kotlin/pipeline/template/plan/compiler/StripFamilyCaseTest.kt`.
- **Corner marks:** `src/test/kotlin/pipeline/template/layout/seam/CornerFitTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/CornerFloorTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/DotsOnGroundTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/WashWithoutStrokeTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/CornerSlideTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/WordsKeepClearTest.kt`, `src/test/kotlin/pipeline/template/layout/LeavesNoMoreThanTest.kt`.
- **Drawn devices:** `src/test/kotlin/pipeline/template/layout/DeviceStrengthTest.kt`, `src/test/kotlin/pipeline/template/layout/GroundEchoTest.kt`, `src/test/kotlin/pipeline/template/layout/seam/DeviceLineWeightTest.kt`, `src/test/kotlin/pipeline/template/layout/SealOneSizeTest.kt`, `src/test/kotlin/pipeline/template/plan/proof/NotesCarriedTest.kt`.
- **Finishing build:** `src/test/kotlin/pipeline/template/layout/FinishJudgedTest.kt`, `src/test/kotlin/studio/design/layout/FinishKeptTest.kt`.
- **Accent plate:** `src/test/kotlin/pipeline/render/draw/AccentPlateRenderTest.kt`, `src/test/kotlin/pipeline/template/PlateAccentDecisionTest.kt`.
- **Story:** `src/test/kotlin/pipeline/template/plan/compiler/StoryAtFootTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/FootLimitGuardTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/StoryCropChoiceTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/StoryCropRefitTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/StorySafeAreaTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/LiveStoriesTest.kt`.
- **Story anchor and cover:** `src/test/kotlin/pipeline/template/plan/fit/StoryAnchorGeometryTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/LawStoryRowsTest.kt`, `src/test/kotlin/studio/design/layout/StoryKeptTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/StoryCoverGuardTest.kt`, `src/test/kotlin/pipeline/template/plan/fit/TallStoryFitTest.kt`.
- **Story law:** `src/test/kotlin/studio/design/layout/ThenStoriedTest.kt`, `src/test/kotlin/pipeline/template/plan/codec/PlanStoryFieldsTest.kt`, `src/test/kotlin/pipeline/template/plan/rules/PlanStoryFieldsRulesTest.kt`.
- **Tone:** `src/test/kotlin/pipeline/template/plan/concept/cast/CastToneTest.kt`, `src/test/kotlin/pipeline/template/plan/concept/LocatedSceneGridTest.kt`, `src/test/kotlin/pipeline/template/plan/concept/LocatedSceneSystemsTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/LocatedSceneToneTest.kt`, `src/test/kotlin/pipeline/template/plan/direct/law/RedCutoutProductTest.kt`, `src/test/kotlin/pipeline/template/plan/prompt/direction/ToneCellTextTest.kt`, `src/test/kotlin/studio/design/layout/LayoutTonedBackdropTest.kt`.
- **Product across the seam:** `src/test/kotlin/pipeline/template/product/ProductBreakoutTest.kt`, `src/test/kotlin/pipeline/template/product/ProductBreakoutParityTest.kt` (the crossing is decided last), `src/test/kotlin/pipeline/template/layout/SeamRoomTest.kt`, `src/test/kotlin/pipeline/template/layout/SeamRoomBuildTest.kt`.
- **Angle:** `src/test/kotlin/pipeline/template/layout/HeadlineTiltLayoutTest.kt`, `src/test/kotlin/pipeline/template/layout/TiltShortBannerTest.kt`, `src/test/kotlin/pipeline/template/layout/TiltPipelineTest.kt`, `src/test/kotlin/pipeline/template/layout/TiltRoomTest.kt`, `src/test/kotlin/pipeline/template/layout/TiltSheetTest.kt`, `src/test/kotlin/pipeline/template/plan/compiler/PlanTiltTest.kt`, `src/test/kotlin/pipeline/render/TurnedWordsTest.kt`.
- **Strip crop, outline frame:** `src/test/kotlin/pipeline/template/layout/StripProductWholeTest.kt`, `src/test/kotlin/pipeline/template/layout/OutlineFrameTest.kt`.

## What the pins guard

- **Built-in designs:** every layer box of the example brands, every standard design and default size, to the thousandth of a pixel (`src/test/kotlin/pipeline/template/layout/LogoFloorTest.kt`). `src/main/kotlin/pipeline/template/layout/StackFit.kt` : `place` is pinned by `src/test/kotlin/pipeline/template/layout/CenteredColumnExactTest.kt`.
- **Words stage:** a count, not a clock. With the job's text memo, at least 1.5 times as many readings come from memory as are worked out; a second run works out none (`src/test/kotlin/pipeline/template/plan/fit/LawWordsTableTest.kt`).
- A 60-second limit catches a hang.
