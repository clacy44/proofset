# The design loop

For a campaign in the `ai` design mode, the design stage runs before any creative is built (`src/main/kotlin/studio/design/DesignStage.kt` : `runDesignStage`). It asks the model for three designs at once.

- By default each is an art direction: the model says what it wants, and the program's laws draw it into a plan. The model never writes pixels or markup, and on the default path it does not write a plan cell by cell.
- Before the first request the model makes one short call that casts a system for each of the three. The program keeps the casts its own checks keep and chooses the rest.
- A candidate whose request names no density is asked in the richest its style allows. In a campaign of cut-out products one candidate is cast with a toned backdrop (see [DESIGN-LAWS.md](DESIGN-LAWS.md#what-a-direction-is-drawn-into)).
- The instructions to the model carry a version (`src/main/kotlin/pipeline/template/plan/prompt/PlanPrompt.kt` : `PROMPT_VERSION`, now 23: 22 added the words of the toned backdrop and 23 the words of the headline's angle). The cast's instructions have their own version (`src/main/kotlin/pipeline/template/plan/prompt/cast/CastPrompt.kt` : `CAST_PROMPT_VERSION`) and so do the look's (`src/main/kotlin/pipeline/generate/gemini/GeminiDesignLooker.kt` : `LOOK_PROMPT_VERSION`).
- A saved answer records the version it was asked with. The replay builds the request again and says on which line it differs from the recorded one.
- `LAYOUT_PATH=plain` and `LAYOUT_CAST=studio` (see `.env.example`) are the way back: plans written by the model, and the program's own choice of systems. Both paths share the checks below the first request.

```mermaid
%%{init: {"flowchart": {"wrappingWidth": 460}}}%%
flowchart TD
    C["Cast<br/>one short call: the model chooses a system for each of 3 candidates"]
    R["Ask the model<br/>3 candidates, each an art direction, never pixels or markup"]
    X["The laws draw each direction<br/>one plan for every shape class, with a note for each thing they changed"]
    K["The program checks the plan<br/>1. Read: strict decode, no key-shaped text<br/>2. Mend: fix near misses itself<br/>3. Rules, then compile to a template<br/>4. Fit: windows laid so every known product shows whole, full photographs cleared<br/>5. Ladder: panels, logo, badge and window edge moved by code, each told as a mend<br/>6. Proof: build and measure every size and language"]
    L["Look<br/>drawn at 3 sizes, the model is asked for 4 plain faults"]
    S["Saved<br/>the best candidate becomes the campaign's design"]
    Q{"Requests and<br/>time left?"}
    B["Fallback<br/>a standard design, proved the same way"]
    C --> R
    R --> X
    X --> K
    K -->|"passes"| L
    L -->|"no fault"| S
    K -->|"a check refuses"| Q
    Q -->|"yes: numbered repair request"| R
    Q -->|"no, and no candidate was saved"| B
    L -->|"a fault, plain path: one more repair"| R
    L -->|"a fault, directed path: recorded"| S
```

## The stages

- **Cast.** `src/main/kotlin/studio/design/layout/Casting.kt` : `Casting`, `castOf` makes one short call before the first candidate, with a limit of ten seconds (`CAST_DEADLINE`).
  - The model chooses from closed words. A cast system is a style and one value on each of five visible axes of that style's grid (`src/main/kotlin/pipeline/template/plan/concept/CandidateCell.kt` : `CandidateCell`). The grid offers a family of riders only where a kind of it reads on the skeleton (see [DESIGN-LAWS.md](DESIGN-LAWS.md)).
  - When the call fails, runs out of time or cannot be read, the program casts the whole request itself. A model's choice that its checks refuse is cast again by the program. The outcome is told as the events `providerCall` and `layoutsCast`.
  - The cast's rules tell the model that no two candidates have the same photograph (their `photo.end` and `photo.upright` are not both the same), and that a full photograph whose product the words would cover counts as a split at its end, since the program sets it in a window beside the words there (`src/main/kotlin/pipeline/template/plan/prompt/cast/CastPrompt.kt` : `CAST_PROMPT_VERSION`; `src/test/kotlin/pipeline/template/plan/prompt/cast/CastPromptTest.kt`).
  - A direction's request names the candidates already made as siblings and says the studio compares layouts as they are built, size by size (where the photograph stands, how much of the frame it takes, where the words stand, whether the headline is on the photograph; color, riders, the badge and the seam's edge do not count). A candidate that shares a `photo.end` with a sibling is asked to change `photo.share` or the arrangement (`src/main/kotlin/pipeline/template/plan/prompt/direction/DirectionCandidateText.kt` : `appendSiblings`).
  - A direction may also name one of four systems, each a set of laws that fills in what the direction leaves out and places its parts in every shape class (`src/main/kotlin/pipeline/template/plan/direct/law/SystemLaws.kt` : `SystemLaw`, `systemLaws`).
- **Direction and laws.** A direction is an arrangement (split, inset or full), a photograph, a seam, riders, a ground, type, a button, a logo and a badge (`src/main/kotlin/pipeline/template/plan/direct/model/ArtDirection.kt` : `ArtDirection`).
  - The model writes it. The studio stamps its style and density, which the model never chooses (a request that names no density gets the richest its style allows).
  - `src/main/kotlin/pipeline/template/plan/direct/codec/DirectionDecode.kt` : `decodeDirected` reads it strictly and `src/main/kotlin/pipeline/template/plan/direct/rules/DirectionRules.kt` : `answerProblems` checks it.
  - `src/main/kotlin/pipeline/template/plan/direct/law/ExpandDirection.kt` : `expandDirection` then writes a plan with all seven layouts (the skyscraper, tall, portrait, square and landscape classes, the wide banner and the strip), with a note for each thing a law left out or changed. The same direction always gives the same plan.
  - A pack shot: the tone of the photograph is none and a full photograph becomes a window beside the words (`src/main/kotlin/pipeline/template/plan/direct/law/PackShotLaw.kt` : `fullLayoutOf`).
  - A scene whose product the studio located: the tone is none too, whatever the direction asked, and a note says so (`src/main/kotlin/pipeline/template/plan/direct/law/PictureToneLaw.kt` : `readForLocatedScene`).
  - A banner that fails its proof: the family's own banner is drawn for that class, the design is judged a second time, and a mend says so (`src/main/kotlin/pipeline/template/plan/direct/law/BannerFallback.kt` : `fallBackToFamilyBanners`).
  - The family's banner takes the corners of the design's own button, so a directed design's button has one shape at every size, the strip and the wide sizes included. Only the corners are taken (a pill stays as round as the button is high, a square stays square); the icon, the fill, the label color and the padding stay the banner's own (`src/main/kotlin/pipeline/template/plan/compiler/PlanBanner.kt` : `withButtonCorners`; `src/main/kotlin/pipeline/template/plan/compiler/PlanCompiler.kt` : `compilePlan`).
  - The plate under the logo takes the corners of the same button, as round as the plate allows for a pill and square for a square button, so a square design's plate is square at every size (`src/main/kotlin/pipeline/template/layout/LayoutLogo.kt` : `plateRadius`; `src/test/kotlin/pipeline/template/layout/DesignCornersTest.kt`).
  - The story is laid from the tall layout, with the photograph at the foot where the story's law sets it there, across the top where the law turns a tall photograph at the foot over, and with a crop of its own where the law chose one (`src/main/kotlin/pipeline/template/plan/compiler/PlanStory.kt` : `storyShapeOf`).
  - Where the photograph of an upright class stands at the bottom, the layout is mirrored in rows, which would put the legal line in the first row of the frame, above the eyebrow. The legal line is set under the button instead, as every layout with the photograph on top has it, and, for a full photograph, on the solid half of the scrim at the head of the frame, as long as it stays inside that ground. A layout whose legal line is not at the head of the frame after the mirroring, or that has no window or no scrim to stand on, is as it was, and a class whose ground is at the side keeps its legal line at the foot of the column (`src/main/kotlin/pipeline/template/plan/direct/law/Mirror.kt` : `mirrored`, `withLegalAtFoot`; `src/test/kotlin/pipeline/template/plan/direct/law/FullLegalLineTest.kt`).
- **Judge.** `src/main/kotlin/studio/design/layout/DirectedJudge.kt` : `DirectedJudge` takes the answer through the key check, the strict reading, the rules of the direction and the stamp, expands it, and then judges the plan as a plan is judged (`src/main/kotlin/studio/design/layout/LayoutJudge.kt` : `judgePlan`), so one answer tells every fault.
- **Read.** `src/main/kotlin/studio/design/layout/LayoutGate.kt` : `gateLayout` refuses key-shaped text. The strict reader refuses unknown words and values (`src/main/kotlin/pipeline/template/plan/codec/PlanStrict.kt`).
- **Mend.** `src/main/kotlin/pipeline/template/plan/mend/PlanMend.kt` : `mendPlan` fixes near misses itself, instead of spending another request, and reports what it changed:
  - a panel that crosses a line of words is trimmed or moved by at most `MAX_MEND_CELLS` cells;
  - a panel that covers the product is put behind the picture;
  - a button the color of what lies under it is drawn in the other color;
  - a name that is too long is cut at a word.
- **Rules and compile.** `src/main/kotlin/pipeline/template/plan/rules/PlanRules.kt` : `checkPlan`, then `src/main/kotlin/pipeline/template/plan/compiler/PlanCompiler.kt` : `compilePlan`, which turns the plan into the same template format the standard designs use.
- **Fit.** `src/main/kotlin/pipeline/template/plan/fit/PlanFit.kt` : `fitPlan` sets the zoom and focus of a product picture; the program, not the model, does this.
  - The window is laid so that every known product shows whole. `src/main/kotlin/pipeline/template/plan/fit/KnownProducts.kt` : `KnownProducts` holds the pictures whose product box is known (the pack shots and cut-outs that were measured and the scenes whose product was located), and a window passes only when all of them are whole in it.
  - When no zoom and focus does that, `src/main/kotlin/pipeline/template/plan/fit/PackWindowFit.kt` : `relaidPackWindow` lays the class again, trying other cell counts for the photograph, the square's other axis and a smaller inset. `src/main/kotlin/pipeline/template/plan/fit/TallStoryFit.kt` : `relaidStory` does the same for the story.
  - `src/main/kotlin/pipeline/template/plan/fit/FitCombination.kt` : `combinedFit` puts the relays together, settles the square first, proves the story again on the square that is saved, runs the plan rules and the compiler on the whole, and drops relays until the plan holds. Each relay is told as a mend.
  - A story that has a crop of its own is read with that crop, as it is drawn, so the stage that lays a story again leaves a story the story's law proved and lays only one whose product is cut even with its crop (see [DESIGN-LAWS.md](DESIGN-LAWS.md#what-a-direction-is-drawn-into)).
- **Clear.** A full photograph that lies over a located product, or over the exact box of a cut-out, is cleared of it: the class keeps its crop, or takes the first crop that shows the product, or sets the photograph in a window beside the words (`src/main/kotlin/pipeline/template/plan/fit/FullClear.kt` : `clearFullPhotographs`).
  - A fill is kept only when the plan it makes is no worse than the plan as it was: no kind of picture fault that was not there before, and no line left out that was kept, except on the directed path where the fill took a cover off the product (`src/main/kotlin/studio/design/layout/FillGuard.kt` : `fillIsNoWorse`).
  - For a photo-led design the clearing first looks for an exact placement of the full photograph (see the exact placement in [DESIGN-LAWS.md](DESIGN-LAWS.md)).
- **Ladder.** Before the model is asked again, code mends what the picture rules found, one step at a time, and keeps a step only when the class, built and measured again, has the fault gone and no new one (`src/main/kotlin/pipeline/template/plan/mend/ladder/DeviceLadder.kt` : `mendDevices`). Each kept step is told as a mend in the event `layoutMended`. The steps:
  - move or fade a panel (`src/main/kotlin/pipeline/template/plan/mend/ladder/PanelRungs.kt` : `panelRungs`);
  - take the logo to another corner (`src/main/kotlin/pipeline/template/plan/mend/ladder/CornerRungs.kt` : `logoRungs`);
  - move the badge to another corner, or leave it out when no corner shows the product whole (`badgeRungs`);
  - move the picture's window by columns (`src/main/kotlin/pipeline/template/plan/mend/ladder/EdgeRungs.kt` : `edgeWindowRungs`);
  - thin, slide, shorten or fade a band or a ghost that lies under a line of words or too near it (`src/main/kotlin/pipeline/template/plan/mend/ladder/RiderRungs.kt` : `riderRungs`);
  - mend a logo plate that lies partly on the picture's window and partly off it, found by the plate rule (`src/main/kotlin/pipeline/template/plan/proof/picture/PlateMeasures.kt` : `PlateMeasure`).
- **Systems on the plain path.** A system is a complete plan for every shape, kept as a file (`src/main/resources/layouts/systems/red-geometric.json` is one of four) and shown to a candidate as its worked example (`src/main/kotlin/pipeline/template/plan/concept/PlanSystem.kt` : `SystemSpec`, `systemsOffered`).
  - A candidate that returns the plan unchanged is refused (`src/main/kotlin/studio/design/layout/KnownCopies.kt` : `sameAsKnown`).
  - A system that needs a free product is offered only when the product picture is a cut-out (`needsFreeProduct`).
- **The story's choice survives a turned-down fill.** The fill of the words is kept only when the plan it makes is no worse (the guard above).
  - When the guard turns the whole fill away, the story's choice, which does not depend on the cells of the other classes, is tried alone under the same guard, so it stands or falls on its own. The plan as it was is judged once for both tries.
  - Like is compared with like: the plan as it was is judged by the picture rules in the same way as the filled plan before the lines they leave out are counted, so a rider the judging drops or moves is not counted against the fill, and a stroke that stands in another corner is drawn and not counted as left out (`src/main/kotlin/pipeline/template/layout/seam/OriginLeftOut.kt` : `leftOut`; `src/main/kotlin/studio/design/layout/LeftOut.kt` : `leftOutOf`).
  - A fill the guard turns away is told once in the job's events as `layoutFillRefused`. Its message names the design and the first reason in plain words ("The studio's fill of Name was not taken, so the layout stays as first written: it would leave out the button at the leaderboard."), and its data carries the layout's index. The reason is the first line the filled plan leaves out or squeezes that the plan as it was does not, else the first shape in which the picture rules would find a new fault. A fill that is kept, or that changes nothing, tells none.
  - Where: `src/main/kotlin/studio/design/layout/FilledJudgment.kt` : `filledJudgment`; `src/main/kotlin/studio/design/layout/FillRefusal.kt` : `fillRefusalReason`, `fillRefusedSentence`; `src/main/kotlin/studio/design/layout/LayoutJudge.kt` : `fillRefusedEvent`; `src/test/kotlin/studio/design/layout/StoryKeptTest.kt`; `src/test/kotlin/studio/design/layout/FillRefusedEventTest.kt`.
- **Fill and scale.** After a plan compiles, the program measures it.
  - A shape with too many cells in no area is airy (`src/main/kotlin/pipeline/template/plan/fill/PlanFill.kt` : `airyProblems`).
  - The fill step grows words and picture but never cuts the subject by more than `CUT_TOLERANCE` (`fillPlan`).
  - A headline set under `HEADLINE_FLOOR` of the size its shape asks for is a fault (`src/main/kotlin/pipeline/template/plan/fill/HeadlineReach.kt` : `smallHeadlineProblems`, `HEADLINE_LAW`, `src/main/kotlin/pipeline/template/plan/fill/WordsMeter.kt` : `CUT_TOLERANCE`).
  - Each fault goes back to the model as a repair sentence (`src/main/kotlin/studio/design/layout/LayoutJudge.kt` : `judgePlan`; `src/main/kotlin/studio/design/layout/FilledJudgment.kt` : `filledJudgment`).
  - The plan's headline size word sets the range of scale the fitter may use (`src/main/kotlin/pipeline/template/plan/compiler/PlanItems.kt` : `headlineItem`).
- **Strips and product.** A strip picture takes a share of the width the engine chooses (`src/main/kotlin/pipeline/template/layout/BannerShare.kt` : `bannerShares`), and the product is kept clear of shapes and badges (`src/main/kotlin/pipeline/template/product/ProductClear.kt` : `placeProductClear`). A strip's headline has a rule of its own, a strip shows its located product whole, and so has a product of a cut-out in the loud styles (see [DESIGN-LAWS.md](DESIGN-LAWS.md)).
- **Proof.** `src/main/kotlin/pipeline/template/plan/proof/PlanProof.kt` : `proveTemplate` builds the template at every preset size and the campaign's own sizes. It proves that the design fits and reads. It does not judge taste.
- **Refusal.** A refusal goes back to the model as a numbered repair request: the shapes to keep, what the program mended, and at most four faults for each shape and twelve in all, each reason cut at 400 characters (`src/main/kotlin/studio/design/look/RepairBrief.kt` : `MAX_REASON_LENGTH`).
  - A directed design's repair request prints the sentence of each fault whole, by class of size (`src/main/kotlin/pipeline/template/plan/prompt/direction/DirectionRepairText.kt` : `directionRepairText`).
  - Each candidate gets its first request and up to three repairs (`src/main/kotlin/studio/design/layout/LayoutDesign.kt` : `MAX_ATTEMPTS`).
  - An answer that was cut off is asked for again one thinking level lower.
- **Look.** A design that passed is drawn at three sizes and the model is asked for four plain faults (something over the product, a notch in the photograph, a thin sliver, an empty end of the picture).
  - On the plain path one more repair is allowed, and its result is used only if it passes every check.
  - On the directed path, the default, the faults the look names are only recorded with the design, because the repair's guards cannot keep the shapes unchanged when a direction is written again (`src/main/kotlin/studio/design/layout/LayoutRepair.kt` : `lookAndRepair`).
- **Adopt.** The saved designs are put in order, and the first becomes the campaign's design (`src/main/kotlin/studio/design/DesignStep.kt` : `chooseDesign`).
  - The designs that leave out at most `MAX_DROPPED_SLACK` items more than the one that leaves out the fewest come first. Among them:
    1. a design that does not look like one already made for the campaign comes before one that does;
    2. a design whose richness was measured comes before one whose richness was not;
    3. then the richer one by its gain over the standard design, a gain within one `RICHNESS_STEP` of another counting as a tie;
    4. ties go to the design that leaves out the fewest items, then squeezes the fewest, then has the lowest number.
  - The designs that leave out more follow, the fewest left out first. The other candidates can be used or rejected by a person.
  - A design can carry one sentence for its card, `arrangementNote` ("A has the same arrangement as B at 9 of the 17 sizes: the photograph and the words stand in the same places there."), through the saved design (`src/main/kotlin/studio/design/layout/ToSave.kt` : `ToSave`; `src/main/kotlin/studio/design/layout/Outcome.kt` : `Outcome`; `src/main/kotlin/studio/design/DesignChoiceSentence.kt` : `arrangementNoteOf`; `src/test/kotlin/studio/design/layout/ArrangementNoteCarrierTest.kt`), the layout's provenance and the layout's view (`src/main/kotlin/studio/design/model/LayoutApi.kt` : `LayoutProvenance`, `MadeLayoutView`; absent for a design with none and in every file written without it).
  - The page sets it on the design's card in the quiet note register, with no warning color, because it is information for choosing between designs and not a fault (`studio-web/src/design/ArrangementNote.tsx` : `ArrangementNote`).
- **Fallback.** When no design passes, the stage stops asking.
  - The production budget is 150 seconds and no call is started after it. When no design is saved by then, a call on its way may still come back for 30 seconds (`src/main/kotlin/studio/design/layout/LayoutDesign.kt` : `PRODUCTION_DESIGN_BUDGET`, `LAST_CALL_LANDING`). A 429 stops later requests.
  - The campaign's own standard design is proved, then the others in turn, and the first that passes at every size is used. If none passes, the campaign's own standard design is kept, and the warning names each standard design that failed and its first problem (`src/main/kotlin/studio/design/DesignStage.kt` : `provedSentence`).
  - The job says why in a warning (`src/main/kotlin/studio/design/model/DesignApi.kt` : `FallbackReason`). A production never fails for want of a design.

## What a design costs

The numbers were measured on the machine this was written on, so they say how much one step costs against another and not how long it takes on yours. The measure is the studio's own work for one design, from the model's direction to the plan that is saved, with no model call in it.

| Case | Before the text memo | With it |
|---|---|---|
| The live Strideon plan | 37.4 s | 25.3 s |
| A bold cut-out reference | 19.6 s | 12.9 s |
| One build of one size (mean over the 17 sizes) | 59 ms | 42 ms |

The finishing build adds trial builds at the sizes that need them, at most three for one size (one to polish the words, one to seat the logo, one to keep the words off the plate), each a whole build of the size, to the build of a document and not to a design's judging.

### A live run through the page

One recorded run, so it shows the shape of a job and not a spread. The first set of numbers leaves the model out; this run is the other half.

- Two jobs of three designs each, on the directed path with the model's cast, saved three of three designs at the first answer, in 106.4 s for one campaign and 68.4 s for the other, each in seven model calls: the cast (one), the first request of each of the three designs (three, none repaired) and a look at each saved design (three).
- The cast took 6.2 and 7.7 s, a request 9.8 to 13.1 s and a look 3.5 to 4.9 s, 52.3 s and 53.4 s added up in the two jobs.
- The app records the tokens of each call: 41,755 and 41,962 in, 834 and 1,021 out and 8,718 and 9,163 of thought, 51,307 and 52,146 in all (the cast 3,807 and 4,080, a request 11,164 to 11,911 and a look 4,343 to 4,547).
- The three designs are asked at once, so the last answer came at 19.5 s and 22.2 s. The 86.9 s and 46.2 s after it, which include the looks, are the studio's own work on three designs that share two proof places.
- The code's ceiling on the default path is 16 calls for a job, not counting the calls that locate a product in a scene photograph, which are made before the design stage's clock starts: the cast, up to four requests for each of the three candidates (`src/main/kotlin/studio/design/layout/LayoutDesign.kt` : `MAX_ATTEMPTS`, the first request and up to three repairs) and one look for each, asked inside a budget of 150 s (`PRODUCTION_DESIGN_BUDGET`). The run used 7 of the 16 and 106.4 s of the 150.

### Where the time goes

- Before the memo, for the reference with the cut-out, the first pass took 12.6 s in the words stage (`src/main/kotlin/pipeline/template/plan/fit/LawWords.kt` : `fitLawWords`), 1.9 s in the fit of the windows, 1.9 s in the picture rules and 5.8 s in one proof pass of every size and both copy cases.
- A picture mend adds its own time where the picture rules find faults, and the proof of a design that is mended runs again on the mended plan (see [LIMITATIONS.md](LIMITATIONS.md) for the second judging of a strip).
- The three designs of a job are judged at the same time, one coroutine each (`src/main/kotlin/studio/design/layout/LayoutDesign.kt`), and at most two proofs run at once across the studio (`src/main/kotlin/studio/design/library/LayoutLibrary.kt` : `PROOFS_AT_ONCE`), so a design waits for a proof when the others are proving.
- To measure it again, run `src/test/kotlin/pipeline/template/plan/fit/StudioProfileTest.kt` with the environment variable `STUDIO_PROFILE` set: the value `plain` profiles without the text memo (the numbers from before it) and any other value profiles with it, as a job runs.
- The test is skipped without the variable, asserts nothing, prints the stage table and writes it to `build/perf/profile.txt`, with each case run twice in one JVM so the first pass shows a cold start and the second a warm one.

### The text memo

The text memo is the change that made the second number. A job remembers the measure of its text, so the many builds of one design, which set the same words at the same sizes again and again, measure them once.

- `TextMemo` keeps two kinds of answer, both plain values: the measured extent of a text in a column, and where its lines break (for each line where it starts, how many characters it holds and how wide it is, with the size reached, whether a word was too wide and the plate's inset). It never holds a Java text layout object.
- The three designs of a job are judged at the same time and share the job's memo. The JDK's glyph vector rewrites its own state when it is drawn at another scale, so such an object must not be shared between threads; a line's layout is made anew by the thread that needs it.
- A font in a key is compared by identity, because the JDK's `Font.equals` compares names and not files, so two files that carry one name never share an answer.
- Each map stops taking entries at 100,000 and nothing is evicted; past that the text is measured as without a memo. A design makes about 5,500 extents (`src/main/kotlin/pipeline/render/text/TextMemo.kt` : `TextMemo`, `FontKey`, `EXTENT_LIMIT`, `BREAKS_LIMIT`).
- The job's context makes one memo for the job and hands it down in the job's font registry (`src/main/kotlin/studio/design/layout/LayoutContext.kt`; `src/main/kotlin/pipeline/render/text/FontRegistry.kt` : `withTextMemo`). A registry made any other way has no memo, so the editor and the export run as before.
- What proves that it changes nothing:
  - the documents of two designs at every size, with the campaign's copy and the limit copy, are the same with a memo and without (`src/test/kotlin/pipeline/template/layout/TextMemoTest.kt`);
  - the pictures drawn from them are the same pixel for pixel with no memo, a cold one and a warm one, and three threads that share one memo draw what each draws alone (`src/test/kotlin/pipeline/template/layout/TextMemoRenderTest.kt`);
  - the pinned digests and the law sheets did not move.
- A control in the same test shows what the memo's rule guards against: one laid-out text handed to three threads that draw it at three transforms drew wrongly in 22 and 19 of 50 rounds in two runs on the machine this was written on, and the memo's own texts, made anew by each thread, in 0 of 50.
