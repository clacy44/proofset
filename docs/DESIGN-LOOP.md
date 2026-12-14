# The design loop

Covers the design stage of an `ai`-mode campaign (`src/main/kotlin/studio/design/DesignStage.kt` : `runDesignStage`): cast, direction, laws, checks, repair, look, adopt, fallback, cost, text memo.

## Overview

- Runs before any creative is built; asks the model for 3 designs at once. Default path: each design is an art direction (never pixels, markup or a plan cell by cell) that the laws draw into a plan.
- A request naming no density gets the richest its style allows. In a cut-out campaign one candidate gets a toned backdrop.
- Plain path: `LAYOUT_PATH=plain` (model writes plans), `LAYOUT_CAST=studio` (program chooses systems), see `.env.example`. Both paths share the checks after the first request.
- A saved answer records its prompt version; the replay reports the line where the rebuilt request differs.

| Prompt | Version constant |
|---|---|
| Plan (currently 23) | `src/main/kotlin/pipeline/template/plan/prompt/PlanPrompt.kt` : `PROMPT_VERSION` |
| Look | `src/main/kotlin/pipeline/generate/gemini/GeminiDesignLooker.kt` : `LOOK_PROMPT_VERSION` |

## Cast

- `src/main/kotlin/studio/design/layout/Casting.kt` : `Casting`, `castOf`: one call before the first candidate, limit 10 s (`CAST_DEADLINE`). Events: `providerCall`, `layoutsCast`.
- The model picks closed words: a style and one value on each of 5 visible axes (`src/main/kotlin/pipeline/template/plan/concept/CandidateCell.kt` : `CandidateCell`); riders only where they read on the skeleton (see [PLAN-LANGUAGE.md](PLAN-LANGUAGE.md#the-words-the-model-writes)).
- On failure, timeout or an unreadable answer the program casts the whole request; it also recasts a choice its checks refuse.
- Cast rule: no two candidates share a photograph (`photo.end` and `photo.upright` not both equal).
- Siblings are compared as built, per size. A candidate sharing a `photo.end` with one must change `photo.share` or the arrangement (`src/main/kotlin/pipeline/template/plan/prompt/direction/DirectionCandidateText.kt` : `appendSiblings`).
- A direction may name 1 of 4 systems: laws that fill in what it omits and place its parts in every class (`src/main/kotlin/pipeline/template/plan/direct/law/SystemLaws.kt` : `SystemLaw`, `systemLaws`).

## Direction and laws

- A direction: arrangement (split, inset, full), photograph, seam, riders, ground, type, button, logo, badge (`src/main/kotlin/pipeline/template/plan/direct/model/ArtDirection.kt` : `ArtDirection`). The studio stamps style and density; the model never chooses them.
- `src/main/kotlin/pipeline/template/plan/direct/codec/DirectionDecode.kt` : `decodeDirected` reads it; `src/main/kotlin/pipeline/template/plan/direct/rules/DirectionRules.kt` : `answerProblems` checks it.
- `src/main/kotlin/pipeline/template/plan/direct/law/ExpandDirection.kt` : `expandDirection` writes a plan with all 7 layouts (skyscraper, tall, portrait, square, landscape, wide banner, strip), with a note per thing a law left out or changed. Same direction, same plan.
- Tone is none for a pack shot (a full photograph becomes a window beside the words: `src/main/kotlin/pipeline/template/plan/direct/law/PackShotLaw.kt` : `fullLayoutOf`) and for a scene with a located product, with a note (`src/main/kotlin/pipeline/template/plan/direct/law/PictureToneLaw.kt` : `readForLocatedScene`).
- A banner failing its proof is replaced by the family's banner for that class, the design is judged again, and a mend says so (`src/main/kotlin/pipeline/template/plan/direct/law/BannerFallback.kt` : `fallBackToFamilyBanners`).
- That banner takes only the corners of the design's button; icon, fill, label color and padding stay the banner's (`src/main/kotlin/pipeline/template/plan/compiler/PlanBanner.kt` : `withButtonCorners`).
- Story: laid from the tall layout, with the photograph at the foot, across the top, or with its own crop, as the story law sets (`src/main/kotlin/pipeline/template/plan/compiler/PlanStory.kt` : `storyShapeOf`).
- Upright class with the photograph at the bottom: mirroring would put the legal line above the eyebrow, so it goes under the button (full photograph: on the solid half of the head scrim, inside that ground); unchanged where it is not at the head after mirroring, no window or scrim exists, or the ground is at the side (`src/main/kotlin/pipeline/template/plan/direct/law/Mirror.kt` : `mirrored`, `withLegalAtFoot`).

## Checks

- **Judge.** `src/main/kotlin/studio/design/layout/DirectedJudge.kt` : `DirectedJudge` runs key check (`src/main/kotlin/studio/design/layout/LayoutGate.kt` : `gateLayout` refuses key-shaped text), strict reading (unknown words and values refused), direction rules and stamp, expands, then judges the plan (`src/main/kotlin/studio/design/layout/LayoutJudge.kt` : `judgePlan`): one answer reports every fault.
- **Mend.** `src/main/kotlin/pipeline/template/plan/mend/PlanMend.kt` : `mendPlan` fixes near misses without a request and reports them: a panel crossing words is trimmed or moved by at most `MAX_MEND_CELLS` cells; a panel covering the product goes behind the picture; a button the color of what lies under it is recolored; a too-long name is cut at a word.
- **Rules, compile.** `src/main/kotlin/pipeline/template/plan/rules/PlanRules.kt` : `checkPlan`, then `src/main/kotlin/pipeline/template/plan/compiler/PlanCompiler.kt` : `compilePlan` (the standard designs' template format).
- **Proof.** `src/main/kotlin/pipeline/template/plan/proof/PlanProof.kt` : `proveTemplate` builds every preset size and the campaign's sizes. It proves fit and legibility, not taste.

## Fit, clear, ladder

- **Fit.** `src/main/kotlin/pipeline/template/plan/fit/PlanFit.kt` : `fitPlan` (program, not model) sets zoom and focus of a product picture. A window passes only when every known product (measured pack shot, cut-out, located scene) is whole in it (`src/main/kotlin/pipeline/template/plan/fit/KnownProducts.kt` : `KnownProducts`).
- No zoom and focus works: the class is laid again (other photograph cell counts, the square's other axis, a smaller inset; `src/main/kotlin/pipeline/template/plan/fit/PackWindowFit.kt` : `relaidPackWindow`; story: `src/main/kotlin/pipeline/template/plan/fit/TallStoryFit.kt` : `relaidStory`). `src/main/kotlin/pipeline/template/plan/fit/FitCombination.kt` : `combinedFit` combines the relays, re-proves, and drops relays until the plan holds; each is a mend.
- **Clear.** A full photograph over a located product or a cut-out's exact box is cleared: keep the crop, take the first crop that shows the product, or use a window beside the words (`src/main/kotlin/pipeline/template/plan/fit/FullClear.kt` : `clearFullPhotographs`). A photo-led design first looks for an exact placement.
- A fill is kept only when its plan is no worse: no new kind of picture fault, no kept line left out, except where on the directed path the fill took a cover off the product (`src/main/kotlin/studio/design/layout/FillGuard.kt` : `fillIsNoWorse`).
- **Ladder.** Before asking again, code mends picture-rule faults one step at a time (`src/main/kotlin/pipeline/template/plan/mend/ladder/DeviceLadder.kt` : `mendDevices`), keeping a step only if the rebuilt class loses the fault and gains none. Each kept step is the event `layoutMended`:
  - move or fade a panel (`panelRungs` in `src/main/kotlin/pipeline/template/plan/mend/ladder/PanelRungs.kt`);
  - move the logo to another corner (`src/main/kotlin/pipeline/template/plan/mend/ladder/CornerRungs.kt` : `logoRungs`, `badgeRungs`);
  - move the badge to another corner, or leave it out when no corner shows the product whole;
  - move the window by columns (`src/main/kotlin/pipeline/template/plan/mend/ladder/EdgeRungs.kt` : `edgeWindowRungs`);
  - thin, slide, shorten or fade a band or ghost under or near words (`src/main/kotlin/pipeline/template/plan/mend/ladder/RiderRungs.kt` : `riderRungs`);
  - mend a logo plate partly on, partly off the window.

## Plain path, fills, scale

- **Systems.** A system is a complete plan for every shape, kept as a file (`src/main/resources/layouts/systems/red-geometric.json` is one of 4) and shown to a candidate as its example (`src/main/kotlin/pipeline/template/plan/concept/PlanSystem.kt` : `SystemSpec`, `systemsOffered`).
- A candidate returning the plan unchanged is refused (`src/main/kotlin/studio/design/layout/KnownCopies.kt` : `sameAsKnown`); a system needing a free product is offered only for a cut-out (`needsFreeProduct`).
- **Story survives a refused fill.** When the guard refuses the whole fill, the story's choice is tried alone under the same guard.
- A refused fill is told once as the job event `layoutFillRefused`: design and first reason in plain words ("The studio's fill of Name was not taken, so the layout stays as first written: it would leave out the button at the leaderboard."), layout index in the data. A kept or unchanged fill tells none.
- Reason: the first line the filled plan leaves out or squeezes that the unfilled plan does not, else the first shape with a new picture-rule fault (`src/main/kotlin/studio/design/layout/FillRefusal.kt` : `fillRefusalReason`, `fillRefusedSentence`). A stroke in another corner counts as drawn, not left out (`src/main/kotlin/pipeline/template/layout/seam/OriginLeftOut.kt` : `leftOut`).
- **Fill and scale.** After compiling, the program measures the plan:
  - a shape with too many cells in no area is airy (`src/main/kotlin/pipeline/template/plan/fill/PlanFill.kt` : `airyProblems`);
  - the fill grows words and picture but never cuts the subject by more than `CUT_TOLERANCE` (`fillPlan`);
  - a headline under `HEADLINE_FLOOR` of its shape's size is a fault (`src/main/kotlin/pipeline/template/plan/fill/HeadlineReach.kt` : `smallHeadlineProblems`, `HEADLINE_LAW`; `src/main/kotlin/pipeline/template/plan/fill/WordsMeter.kt` : `CUT_TOLERANCE`);
  - the plan's headline size word sets the fitter's scale range (`src/main/kotlin/pipeline/template/plan/compiler/PlanItems.kt` : `headlineItem`); each fault returns to the model as a repair sentence.
- **Strips, product.** A strip picture takes a width share the engine chooses (`src/main/kotlin/pipeline/template/layout/BannerShare.kt` : `bannerShares`); the product stays clear of shapes and badges (`src/main/kotlin/pipeline/template/product/ProductClear.kt` : `placeProductClear`).

## Repair, look, adopt, fallback

- **Refusal.** The model gets a numbered repair request: shapes to keep, what the program mended, at most 4 faults per shape and 12 in all, each reason cut at 400 characters (`src/main/kotlin/studio/design/look/RepairBrief.kt` : `MAX_REASON_LENGTH`). Directed requests print each fault sentence whole (`src/main/kotlin/pipeline/template/plan/prompt/direction/DirectionRepairText.kt` : `directionRepairText`).
- Each candidate: first request plus up to 3 repairs (`src/main/kotlin/studio/design/layout/LayoutDesign.kt` : `MAX_ATTEMPTS`); a cut-off answer is asked again one thinking level lower.
- **Look.** A passing design is drawn at 3 sizes; the model is asked for 4 plain faults: something over the product, a notch in the photograph, a thin sliver, an empty end of the picture.
- Plain path: one more repair, used only if it passes every check. Directed path (default): faults are only recorded, since the repair's guards cannot keep shapes unchanged when a direction is rewritten (`src/main/kotlin/studio/design/layout/LayoutRepair.kt` : `lookAndRepair`).
- **Adopt.** Saved designs are ordered; the first becomes the campaign's design (`src/main/kotlin/studio/design/DesignStep.kt` : `chooseDesign`). Designs leaving out at most `MAX_DROPPED_SLACK` items more than the best come first. Among them:
  1. a design unlike one already made for the campaign first;
  2. a design with measured richness before one without;
  3. the richer by gain over the standard design (within one `RICHNESS_STEP` is a tie);
  4. ties: fewest items left out, then fewest squeezed, then lowest number.
- Designs leaving out more follow, fewest first; a person can use or reject any other candidate.
- A design may carry a card sentence, `arrangementNote` ("A has the same arrangement as B at 9 of the 17 sizes: the photograph and the words stand in the same places there."), absent when a design has none (`src/main/kotlin/studio/design/DesignChoiceSentence.kt` : `arrangementNoteOf`; `src/main/kotlin/studio/design/model/LayoutApi.kt` : `LayoutProvenance`, `MadeLayoutView`). The page shows it in the quiet note register, no warning color (`studio-web/src/design/ArrangementNote.tsx` : `ArrangementNote`).
- **Fallback.** When no design passes, the stage stops asking.
  - Budget 150 s, no call started after it. With nothing saved by then, a call in flight may return for 30 s (`src/main/kotlin/studio/design/layout/LayoutDesign.kt` : `PRODUCTION_DESIGN_BUDGET`, `LAST_CALL_LANDING`). A 429 stops later requests.
  - The campaign's standard design is proved, then the others; the first passing at every size is used. None passes: the campaign's standard design is kept and the warning names each failed standard design and its first problem (`src/main/kotlin/studio/design/DesignStage.kt` : `provedSentence`).
  - The job says why in a warning (`src/main/kotlin/studio/design/model/DesignApi.kt` : `FallbackReason`). A production never fails for want of a design.

## What a design costs

Studio's own work for one design, no model call, on one machine (relative cost only).

| Case | Before text memo | With it |
|---|---|---|
| Live Strideon plan | 37.4 s | 25.3 s |
| Bold cut-out reference | 19.6 s | 12.9 s |
| One build of one size (mean, 17 sizes) | 59 ms | 42 ms |

The finishing build adds at most 3 trial builds per size (polish the words, seat the logo, keep the words off the plate), counted in a document's build, not a design's judging.

### A live run through the page

One recorded run: 2 jobs of 3 designs (directed path, model's cast) saved all designs at the first answer in 7 calls each (cast, 3 requests, 3 looks): 106.4 s and 68.4 s; cast 6.2 s and 7.7 s; request 9.8 to 13.1 s; look 3.5 to 4.9 s; 51,307 and 52,146 tokens.


- Ceiling on the default path: 16 calls per job (cast, up to 4 requests and 1 look per candidate) within 150 s (`PRODUCTION_DESIGN_BUDGET`), not counting product-locating calls.

### Where the time goes

- A job's 3 designs are judged concurrently; at most 2 proofs run at once studio-wide (`src/main/kotlin/studio/design/library/LayoutLibrary.kt` : `PROOFS_AT_ONCE`), so a design waits while the others prove.
- To measure again, run `src/test/kotlin/pipeline/template/plan/fit/StudioProfileTest.kt` with `STUDIO_PROFILE` set (`plain`: without the text memo; any other value: with it). Unset, it is skipped. It prints the stage table and writes `build/perf/profile.txt`; each case runs cold, then warm.

### The text memo

A job remembers the measure of its text, so repeated builds of one design measure the same words once.

- `TextMemo` keeps plain values only: a text's measured extent in a column, and where its lines break.
- The job's font registry holds one memo (`src/main/kotlin/studio/design/layout/LayoutContext.kt`; `src/main/kotlin/pipeline/render/text/FontRegistry.kt` : `withTextMemo`).
- A job's 3 designs share its memo; each thread makes a line's layout anew.
- Each map stops at 100,000 entries and evicts nothing; past that, text is measured without the memo. A design makes about 5,500 extents (`src/main/kotlin/pipeline/render/text/TextMemo.kt` : `TextMemo`, `FontKey`, `EXTENT_LIMIT`, `BREAKS_LIMIT`).
