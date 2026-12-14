# Limitations

Known limits of the studio, grouped by area. Each item names the file that holds it. The short list is in the [README](../README.md#assumptions-and-limitations).

## Platform and scope

- **Windows only.** SWT window, WebView2, jpackage image (`build.gradle.kts` : `desktopImage` stops elsewhere). Engine and server are plain Kotlin.
- **Java 21 in the image.** The image bundles Java 21 (the toolchain's, not the JDK that runs Gradle; `build.gradle.kts` : `imageJavaVersion`), and the app turns the foreign-function font layout off (`sun.font.layout.ffm=false`; `build.gradle.kts` : `jniFontLayout`).
- **No accounts.** One person per machine; the server serves whoever can run a program on it (`src/main/kotlin/studio/api/RequestGuard.kt`).
- **Eight jobs at most.** The ninth gets 429 `busy` (`src/main/kotlin/studio/job/JobRunner.kt` : `MAX_ACTIVE_JOBS`). A delivery is a job and holds one of the 2 running places while it waits (`maxConcurrent`). Finished exports, jobs and pictures are unlimited.
- **Storage.** S3 and a local folder only; not Azure Blob Storage or Dropbox.
- **Two copies on one bucket.** The local copy is leveled with the bucket once, at start (`src/main/kotlin/studio/workspace/BucketSync.kt` : `fillFromBucket`); another copy's later changes appear after a restart.
- **Deleting a brand kit leaves its logos** in the library, listed nowhere (`src/main/kotlin/studio/brand/routes/BrandRoutes.kt`).

## What the checks do not cover

- **No taste judgment.** A passing design can be plain or odd; the look asks for 4 plain faults only (`src/main/kotlin/studio/design/layout/LayoutRepair.kt` : `lookAndRepair`).
- **Two checks are not made:** a generated picture's lettering and a generated product's fidelity to its reference photo are reported "not checked" (`src/main/kotlin/pipeline/check/Review.kt`).
- **Machine translation stays unchecked until a person says so.** Gemini's words are marked "Written by Gemini, not yet checked" and reviewed as "machine-translated"; this does not block approval or export (`src/main/kotlin/studio/review/MachineWords.kt`). Editing the words, or "Mark as checked", clears it.
- **The legal-line check is presence only:** a visible text layer with words; content and size are not read (`src/main/kotlin/pipeline/check/document/ContentChecks.kt` : `requiredContent`).
- **The located product box is the model's reading** for a photograph that is not a plain pack shot; the fit trusts it (`src/main/kotlin/studio/design/picture/DesignPicture.kt` : `locatedBox`).
- **A campaign with a required legal line cannot use a model design.** The studio refuses with 422 `legal_required` and uses a standard design (`src/main/kotlin/studio/design/library/LayoutChoice.kt` : `templateChosenFor`).
- **No place for a required legal line: that size fails** with a message saying so; the line is never dropped (`src/test/kotlin/pipeline/template/layout/LayoutEngineTest.kt`).
- **A legal line a brand does not require is the first item a tight size leaves out;** it stays only while the other items of its column lose at most 0.15 of their size (`src/main/kotlin/pipeline/template/layout/StackFit.kt` : `YIELD_TOLERANCE`). A required one never yields.

## Cost of a design

- **A banned word still costs design calls:** the design stage runs before the run stops on legal flags (`src/main/kotlin/studio/production/PipelineRunner.kt` : `produce`; `src/main/kotlin/pipeline/Pipeline.kt` : `prepareRun`, `finishRun`).
- **A design whose own small banner is refused is judged twice.** When the proof refuses the directed strip (for some designs the wide banner too), the judge restarts with the family's banner (`src/main/kotlin/studio/design/layout/DirectedJudge.kt` : `judgedWithFallback`); the second judgment stands and is never repeated (`src/main/kotlin/pipeline/template/plan/direct/law/BannerFallback.kt` : `fallBackToFamilyBanners`).
  - A strip that fails for real is proved twice (4 proofs for two answers). Judging the banners first is designed, not built.
- **The replay refuses one recorded design per model** (14 of 15 saved at the first answer), because it cannot ask for the repair (`src/test/kotlin/studio/design/layout/LayoutReplayTest.kt`).

## Sizes: the story, strips and banners

- **The story is the least composed size.** A plan with no direction gets the square design built between the platform's safe areas (`src/main/kotlin/pipeline/template/layout/StoryFrame.kt` : `buildInVirtualFrame`). A directed story is laid from its tall layout only where the tall photograph spans the full width at the top or foot, or covers the frame (`src/main/kotlin/pipeline/template/plan/compiler/PlanStory.kt` : `storyShapeOf`).
- **The story is every design's weakest size.** The photograph takes at most 6 grid rows (`src/main/kotlin/pipeline/template/plan/rules/PlanLimits.kt` : `MAX_STORY_ROWS`), 55 percent of the visible band, so the product stays small. A story in a structure of its own is not built.
- **A tall product in a split story may stand partly under the band the apps cover.** The story picks the photograph with the least product under it and says so in the job's notes. Showing it whole needs a full photograph with words over it, not built (`src/main/kotlin/pipeline/template/plan/fit/LawStoryRows.kt` : `fitStoryRows`).
- **A story the law changes may lose optional lines at the longest copy:** the subheadline, then the eyebrow; never headline, button, legal line, badge or rider (`src/main/kotlin/pipeline/template/plan/fit/LawStoryRows.kt` : `footLimitLoss`).
- **A framed inset can be one cell too small.** At the square it shrinks the split's window by one cell on the side facing the ground (`src/main/kotlin/pipeline/template/plan/direct/law/InsetLaw.kt` : `insetLayout`); for a wide product the picture check then refuses the design.
- **The two small rectangles leave out lines.** 300 by 250 and 336 by 280 are laid as the square class; a narrow words column drops the eyebrow and subheadline (`src/main/kotlin/pipeline/template/layout/StackFit.kt` : `fitStack`).
- **Strips leave out lines.** Leaderboards and the 320 by 50 mobile banner drop the eyebrow, subheadline and legal line for want of height (`src/main/kotlin/pipeline/template/layout/LayoutStacks.kt` : `accountForSlotsWithoutPlace`).
  - A directed strip also drops the eyebrow, then the subheadline, so the headline keeps one line.
  - A strip that gives up the button's arrow, picture width (never under 15 percent) and headline size (down to 9 px) and still cannot read uses the family's own type, with a note (see [PLAN-LANGUAGE.md](PLAN-LANGUAGE.md#repairs)).
- **The smallest mobile strip may use an 8 px headline.** Under 60 px of height only (of the presets, the 320 by 50) (`src/main/kotlin/pipeline/template/layout/LayoutStacks.kt` : `LOW_STRIP_HEADLINE_FLOOR`). A custom size may be as small as 16 px each way (`src/main/kotlin/pipeline/format/Formats.kt` : `formatProblems`). The ordinary banner floor is 10 px.
- **Corner marks are not fitted in the wide banner and the strip.** A stroke under its floor is drawn at the floor where it keeps clear, or left out whole with a sentence (`src/main/kotlin/pipeline/template/layout/seam/CornerReach.kt` : `cornerFitted`).
  - A stroke moved to another corner is counted as left out by the proof, which weighs against the design; the review and the fill guard do not count it (`src/main/kotlin/pipeline/template/layout/seam/OriginLeftOut.kt` : `leftOut`; `src/main/kotlin/pipeline/check/document/DroppedSentences.kt` : `strokeMovedSentences`).

## Pictures, logo, badge and type

- An added font is a TrueType file (.ttf) of 10 MB or less, upright, one weight per file. Web fonts (WOFF), font collections, PostScript outlines (.otf), variable fonts and italics are refused.
- **A badge that no corner shows whole is left out,** with a note (`src/main/kotlin/pipeline/template/plan/mend/ladder/CornerRungs.kt` : `badgeRungs`).
- **A small logo does not shrink a wordmark bound by its width.** The logo box is 0.8, 1 or 1.25 of the family's height for small, regular, large (`src/main/kotlin/pipeline/template/plan/compiler/PlanSpecs.kt` : `logoBox`); a wordmark sized by box width keeps its width.
- **A tilted headline is for two styles and some sizes.** Only bold and geometric tilt, by 6 degrees, rising toward the end of the lines. The strip and a wide banner under 200 px tall stay level; elsewhere the angle stays only where it costs nothing (`src/main/kotlin/pipeline/template/layout/LayoutTilt.kt` : `tiltDecided`).
- **The product crosses the seam only where every text and button label keeps nine tenths of its size** (`src/main/kotlin/pipeline/template/layout/SeamRoom.kt` : `roomKept`).
- **A located product's photograph keeps its colors:** no tone, tinted ground or tinted full photograph on either path; a tone is for a backdrop under a cut-out and for a scene whose product could not be located (`src/main/kotlin/pipeline/template/plan/direct/law/PictureToneLaw.kt` : `readForLocatedScene`).
- **Two designs of one campaign can share a layout.** A directed design with the same arrangement as an earlier one at too many sizes is asked once more to differ, then saved as it was (`src/main/kotlin/studio/design/layout/LayoutDesign.kt` : `askAgain`; `src/main/kotlin/studio/design/layout/DirectedJudge.kt` : `varied`).
- **A rebuilt document may move a plate or legal line the user did not touch:** after words change in the editor only hand-changed properties are kept (`src/main/kotlin/studio/document/DocumentBuild.kt` : `restackedDocument`; `src/main/kotlin/pipeline/document/Overrides.kt` : `mergeRebuild`).

## Providers and keys

- **The OpenAI writer has no product locator.** It exists only where Gemini writes layouts, on the same key and model (`src/main/kotlin/studio/keys/ProviderService.kt` : `subjectLocatorFor`). With `LAYOUT_PROVIDER=openai` a scene's product is known only from a box stored earlier, else unknown.
- **Stored keys and the delivery webhook are exposed to any program of the same user.**
  - Keys sit unencrypted in the `.env` of the data folder.
  - Any local program can call the server, which checks the Host and a request header but identifies no person. It can replace or remove a key (directing later briefs and product photographs to another account) or set the delivery webhook (receiving later approved creatives). It cannot read a key or address back (`src/main/kotlin/studio/api/RequestGuard.kt`).
  - Defense: visibility. Settings, the export screen before the click and every delivered creative name the host.
- **Photographs of the person's products go to the design provider** (Gemini, or OpenAI with `LAYOUT_PROVIDER=openai`), up to 3 per request. `GEMINI_LAYOUT_PICTURE=off` stops that (`src/main/kotlin/studio/keys/ProviderService.kt` : `layoutPicturesOn`; `src/main/kotlin/pipeline/template/plan/prompt/PlanBrief.kt` : `MAX_PROMPT_PICTURES`; [ARCHITECTURE.md](ARCHITECTURE.md#rules-the-code-keeps)).

## Delivery

- **Approved creatives go to the delivery webhook when one is set,** with campaign, product, size, language and review label (`src/main/kotlin/studio/delivery/DeliveryWire.kt` : `CreativeExported`).
- **A delivery is at least once.** A post whose answer was lost, or that was held in a scenario that was off, may have arrived. The app never repeats a post itself: the server refuses a second delivery with 409 `confirm_needed` until a person confirms (see [DELIVERY-WEBHOOK.md](DELIVERY-WEBHOOK.md)).
- **The record is for one export:** the same creative exported twice is delivered once per export.
- **Pictures over 3.5 MB are not delivered.** Export a large PNG as JPEG (`src/main/kotlin/studio/delivery/DeliveryWire.kt` : `MAX_PICTURE_BYTES`).
- **One destination, one fixed header name, no signature** (`src/main/kotlin/studio/delivery/WebhookCall.kt` : `WEBHOOK_KEY_HEADER`).
- **A webhook key or secret path of ordinary words costs words:** the app removes every piece of 8 or more characters of either from its messages and refuses briefs that hold one. Use a long random key.
