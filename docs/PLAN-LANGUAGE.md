# The design layout language

The model does not draw an ad. It writes a small structured document, a **direction** (`ArtDirection`). The program expands, checks, compiles and proves it.

- **The model chooses:** where the photograph goes, the edge between photograph and ground, riders along that edge, the ground color, type, button, logo and badge.
- **The program guarantees:** fixed rules, the **laws**, expand the direction into a **plan** (`LayoutPlan`) for all seven size classes. The plan is checked, compiled and built at every size before it is kept.
- Every value is a closed word or a small whole number, so an answer is read strictly and a refusal names what to change.
- The product photograph is protected by laws and checks: never cut, covered or recolored.
- A near miss is mended by the program. A refusal goes back to the model with its reasons, within 4 design calls per candidate.
- This is the default path (setting `LAYOUT_PATH` = `directed`). With `plain`, the model writes the plan itself, read by `decodePlan` and held to the same checks.

## Flow

| Step | What happens |
|---|---|
| Ask | Up to 3 candidates run at once (1 for a revision). A cast call may first give each a style and an **assignment** (`DirectionCell`, called a cell in refusal sentences): a value on five axes, skeleton, riders, ground, photo position and type contrast |
| Read and check | Key guard, strict decoding (`decodeDirected`), direction rules, then the candidate's style, density and assignment. A broken direction is refused unexpanded |
| Expand and mend | The laws write all seven layouts, with a law note (`LawNote`) for each choice they drop or change. Near misses are mended (`Mend`) |
| Judge | Written rules, compile, picture rules and proof all run; every fault from every stage is reported together |
| Compare and save | Refused if too like a passed sibling; asked once to differ from an earlier design. A passed design is stored, after the look (a model call that inspects renders) |

## Size classes

Width over height; each lower bound is inclusive (`aspectClassOf`). The story is a size of `tall`.

| Class | Width / height | Preset sizes |
|---|---|---|
| `skyscraper` | under 0.35 | 120x600, 160x600 |
| `tall` | 0.35 to 0.65 | 300x600, story 1080x1920 |
| `portrait` | 0.65 to 0.90 | 1080x1350 |
| `square` | 0.90 to 1.30 | 1080x1080, 300x250, 336x280 |
| `landscape` | 1.30 to 2.20 | 1200x628, 1920x1080 |
| `wide` | 2.20 to 5.00 | 970x250, 320x100, 1920x640, 600x200 |
| `strip` | 5.00 and over | 728x90, 970x90, 320x50 |

## The words the model writes

Defaults in **bold**; any key may be left out, and `{}` is a valid direction. A written `seam` needs its `shape`, a rider its `kind` and `color`, a `badge` its `shape` and `color`. The reply is `{name, idea, direction}`, all three required.

| Word | Values | Meaning |
|---|---|---|
| `name`, `idea` | 3 to 32 letters, digits, spaces, apostrophes, ampersands, hyphens; text asked at 100 characters, accepted to 120 | Name and one line on the composition |
| `arrangement` | **split**, full, inset | Photograph and ground each take a part; photograph under the words; photograph in a masked window |
| `photo.end`, `square`, `strip`, `upright` | start/**end**; start/**end**/top; start/end/middle/**null**; **top**/bottom | Photograph place in landscape and wide; square; strip (null follows `end`); skyscraper, tall, portrait |
| `photo.share` | compact, **regular**, generous | How much of the long side the photograph takes |
| `photo.tone`, `mask` | **none**, mono, tinted, deep; **none**, ellipse, arch, archOutlined, circle, circleOutlined, framed | Recoloring; window shape (inset only, and an inset needs one) |
| `seam` | **null** (straight edge), or `shape` straight, diagonal, arc | Edge where ground meets photograph; split only |
| `seam.lean`, `rise`, `bulge`, `depth` | 12, 18, **24**, 30, 36; **start**/end; **in**/out; shallow/**regular**/deep | Diagonal angle; diagonal's deep end; arc's direction and height |
| `riders` | 0 to 3 items, default none | Devices along the seam; a swath or dots may sit at a frame corner |
| `rider.kind`, `color` | band, ghost, outline, echo, swath, dots (the first four need a split); primary, secondary, accent, surface, ink | band: solid strip on the seam; ghost: see-through repeat of the band; outline: thin line on the seam; echo: three thin lines parallel to it; swath: ragged brush strokes; dots: dot texture. Color is a brand role |
| `rider.side` | band, ghost: photo, ground. outline: across. echo: ground, photo. swath: across, photo, corner. dots: ground, photo, corner. First is default | Side of the seam |
| `rider.weight`, `at`, `length`, `opacity` | thin/**regular**/wide; 0 to 100 (**50**); 20 to 100 (**100**); 20 to 100 or null (the kind's own: ghost 45, echo 35, others 100) | Thickness, place along the seam, span, see-through |
| `ground` | primary, accent, **surface**, ink | Color under the words; secondary is refused |
| `type.set`, `align` | **classic**, poster, editorial, kicker, caps, script (the campaign must offer it); **start**, center, end | Type styling; alignment (the program picks the side per class) |
| `type.accent`, `accentFace` | **none**, firstWord, lastWord, firstLine, middleLine, lastLine; **same**, text, script (needs the script set) | What takes the accent color; its face |
| `type.size`, `eyebrow`, `tilt` | small/**regular**/large; **upper**/asWritten; **level**/tilted | Headline size, eyebrow case, slanted headline |
| `button` | `place` **column**, own, seam; `shape` **pill**, rounded, square, circle; `icon` **arrow**, chevron, none; `color` **accent**, primary | Seam place is refused on full |
| `logo.size`, `badge` | small, **regular**, large; **null**, or `shape` circle, burst, pill, ribbon with `color` primary, accent | The program places both |
| `style`, `density`, `system` | not the model's | Stamped from the request; `system` is set to null |

The reader, the JSON schema (`directionSchema`) and the prompt are built from the same types and constants. Number ranges are not in the schema; the prompt states them and the rules check them.

A request may fix a style and a density. Each candidate then holds to what they ask, and to its assignment.

| Style or density | Asks |
|---|---|
| minimal | Split with straight edge, or inset in arch, circle or frame; at most 1 rider (outline, dots); tone none or mono; no second face |
| editorial | Split with straight edge, or framed inset; thin band or outline riders; type set editorial, caps or kicker |
| geometric | Split with diagonal edge leaning 18 to 36; riders band, ghost, outline, swath; accent firstWord or firstLine |
| organic | Split with arc edge, or round inset; riders echo, dots; light ground; tone none |
| bold | Split with straight or diagonal edge, or framed inset; riders swath, dots, band; type set poster or caps |
| photoLed | Full photograph; at most 1 rider (dots, swath); dark ground or tinted photograph; logo large |
| density | quiet: at most 1 rider, none of ghost, echo, dots. balanced: 1 to 2 riders. rich: 2 to 3 riders, one layered (ghost, echo, outline, dots, swath), and an accent or second face |

## What the laws do

| Law | Effect |
|---|---|
| Placement | Photograph size comes from `photo.share` (a diagonal seam adds one grid cell), never past the class maximum or the room the words need. Words, legal line, button, logo and badge are placed per class: wide puts the button under the words, strip gives it an area of its own, logo is small in skyscraper, wide and strip |
| Button | A circle needs an area of its own. A button the color of its ground takes the other color. A disc on the seam only where even the class's smallest size is 480 px on its short side |
| Seam, riders | Seam kept as written, on a split only. Ghost length 65, opacity 60 or more. Echo goes on the photograph side in the ground's color at 60 to 85, on an arc seam only. Surface swath or dots become a wide accent. Band or ghost on the ground side of a straight seam moves to the photograph side. Wide keeps 2 riders, strip 1 |
| Full, inset | Full: a fade panel (scrim) of the ground under the words; if it would cover over half the photograph, the photograph is tinted instead; wide and strip set it in a window beside the words. Inset: the split's window, one grid cell smaller on the side facing the ground, with the mask, and no edge riders |
| Product | Tone is forced to none for a pack shot (the photograph is the product itself) and for a scene whose product was located |
| Type | A second face goes on one word, so the accent moves to the last word. `tilted` holds only for bold and geometric, never in a strip; otherwise level, with a note |
| Fit | The program sets type sizes, breaks headline lines, fits zoom and focus, and leaves out what has no room |

## What is checked and what a refusal says

Areas are whole grid cells of a 12 by 12 grid. Each sentence names the field and what is allowed; the model gets at most 16 back.

| Check | Demands | A refusal says |
|---|---|---|
| Read | No unknown, missing or repeated key; no word outside its list; no wrong kind; whole numbers as digits. At most 8,000 characters; one code fence is removed | `Not valid layout data: $.direction.arrangement is "wide", which is not one of: split, full, inset.` |
| Key guard | The text holds no configured key; never sent back | `The text holds something that looks like a secret key, so it was not read.` |
| Direction rules | Seam only on split; mask only and always on inset; ground not secondary; no seam button on full; type set offered; at most 3 riders; each rider on its kind's sides | `seam: the arrangement is full and only a split has a seam; leave the seam out` |
| Style, density, assignment | The direction holds to what the request fixed | `type contrast: this candidate's cell asks for a line in the accent; the direction has a word in the accent` |
| Bounds, minimums | Text, legal, button, badge wholly on the board; picture x, y -3 to 11, w, h 2 to 18 (a strip's w from 1); panel x, y -6 to 11, w, h 1 to 24. Text at least 12x4 skyscraper, 10x4 tall and portrait, 5x6 square and landscape, 5x10 wide, 4x11 strip; legal 12x1 skyscraper, 3x1 wide, else 4x1; own button 8x1 skyscraper, 4x1 wide and strip, else 3x1 | `landscape text area: it runs past the right edge (x 8 + w 6 = 14); keep x + w at 12 or less` |
| Separation, under the words | Text, legal, button and badge share no grid cell; text and own button clear the logo's corner. Words sit on the background or an opaque plain panel, not on an untinted picture, a see-through or secondary panel or a fade's fading half. The button is not its ground's color | `landscape button: its color, accent, is the color it sits on; use the other color` |
| Picture visible | Panels at 80% opacity or more over the picture cover at most 50% of it | `...cover N percent of it; keep that to 50 or less` |
| Seam, riders | A band, ghost, outline or echo needs a seam | `landscape rider 1 kind: a band needs a seam and this shape has none; give the shape a seam (a straight one will do), or use a swath or dots` |
| Compile, proof | The plan turns into a template. Every preset and campaign size, language and copy case (campaign and limit copy) builds: valid document, text fits its box, glyphs exist, copy kept apart, words keep contrast 4.5 to 1 (3.0 large) | `<size> (<class>, <language>, <copy case> copy): <layer>: the text does not fit its box`; `copy too close: ...` |

Picture rules run on a candidate, with the campaign's photograph, never in the proof alone. They need the product's box: a pack shot, or a scene with a located product.

| Picture rule | Demands | Limit | Applies to |
|---|---|---|---|
| CUT, MASK, COVER, LINE | Product in view; mask hides none of it; nothing drawn over it; no stroke across it | 2% out of view; 5%; 5%; none | pack shot, located scene |
| MARGIN, SIZE | Gap to a window edge; product drawn big enough | 3% of the window; 28% of the board (20% in tall, skyscraper) | pack shot |
| Others | No empty third of the board; button contrast; no thin leftover strip; words contrast | 1/3; 1.3; 0.045 of the short side; 4.5 | every picture |

## Repairs

| Near miss | Mend |
|---|---|
| Name over 32 or idea over 120 characters | Cut at a word |
| Panel crossing the words | Listed behind the plain panel that holds the area, or trimmed or moved by at most 2 grid cells |
| Panels over the picture cover over half | Panels that touch no word area go behind the picture, one at a time |
| Button the color it sits on | Drawn in the other color |
| Picture fault, no written-rule fault | Device ladder: a rider, seam wedge, disc or panel is slid, thinned, shrunk, faded, flipped or straightened, and taken out if nothing else clears the fault. A step stays if it clears the fault and adds no new kind of fault; 12 steps per layout at most |
| Window cuts the product or draws it too small | The window grows into free room |
| Wide or strip still fails | That class falls back to the banner of its family (the built-in template the plan builds on), once |
| Anything else | Refused; the model is asked again |

- A mended plan is judged again and stands only if it adds no fault. Taking a device out is a mend, never a refusal.
- A repair request holds the first request, the previous direction, what the program changed and the faults by size class. The model returns the whole direction.
- An answer that repeats a key, a declined call and an empty reply are not repaired.

## Model calls

| Call | When | Count |
|---|---|---|
| Design | Each candidate: the first call and up to 3 repairs. A second ask for a same-arrangement design is one of the 4 | at most 4 per candidate |
| Cast | Once per new directed request (`LAYOUT_CAST`, default model); 10 s limit; the program casts alone if it fails | 0 or 1 per request |
| Look | Once per passed new design that has photographs, on up to 3 renders (`GEMINI_LAYOUT_LOOK` on, record or off). A directed design's faults are only recorded; a plain one gets one repair call | 0 or 1 (plain: 2) |
| Clock | A production's design stage asks 150 s; a call in flight may land 30 s later if nothing is saved; no call starts after | |

- One directed design costs at most 5 calls (4 design, 1 look); a request of 3 at most 16, with the cast. Locating the product in a photograph is a separate call, not counted.
- A candidate must differ from a passed sibling in at least 2 of the 5 assignment axes.
- A design with the same arrangement as another at 9 of 17 sizes is asked about once.

## Example: what the model writes

```json
{"name": "Red Cut",
 "idea": "A steep diagonal cut, a wide accent band along it and the first headline line in the accent color.",
 "direction": {
  "arrangement": "split",
  "photo": {"end": "start", "share": "generous"},
  "seam": {"shape": "diagonal", "lean": 30},
  "riders": [
   {"kind": "band", "side": "photo", "color": "accent", "weight": "wide", "at": 35, "length": 60},
   {"kind": "ghost", "side": "photo", "color": "accent", "at": 60, "length": 50}],
  "ground": "surface",
  "type": {"set": "poster", "accent": "firstLine", "size": "large"},
  "button": {"shape": "square", "icon": "none"}}}
```

Accepted with style `geometric` and density `balanced`, in one design call.

## Example: the plan it expands to

The header and `landscape` in full; `idea` and `direction` are shortened, and the other six layouts have the same keys. `type` is the family (`PlanType`: `diagonal`, `orbit`, `arch`, `fullbleed`), a built-in template the program sets.

```json
{"name": "Red Cut", "idea": "...", "type": "arch", "headlineAccent": "firstLine", "typeSet": "poster",
 "layouts": {"landscape": {
  "background": "surface", "panels": [],
  "picture": {"area": {"x": 0, "y": 0, "w": 5, "h": 12}, "mask": "none", "focus": "center", "zoom": 100},
  "text": {"area": {"x": 5, "y": 1, "w": 7, "h": 9}, "align": "left", "valign": "middle", "size": "large", "eyebrow": "upper"},
  "button": {"area": null, "color": "accent", "shape": "square", "icon": "none"},
  "legal": {"area": {"x": 5, "y": 11, "w": 7, "h": 1}},
  "logo": {"place": "topRight", "size": "regular"}, "badge": null,
  "seam": {"shape": "diagonal", "lean": 30},
  "riders": [
   {"kind": "band", "side": "photo", "color": "accent", "weight": "wide", "at": 35, "length": 60},
   {"kind": "ghost", "side": "photo", "color": "accent", "at": 60, "length": 65, "opacity": 60}]}},
 "direction": {"...": "the direction above, with style and density stamped"}}
```

The laws size each class on its own: `skyscraper` has the photograph at 0, 0, 12, 7 and the text at 0, 7, 12, 4; `square` has the photograph at 6, 0, 6, 12. The `strip` drops the ghost, which would span 33 px of the seam.

## Where it lives

| Concern | File |
|---|---|
| Direction, limits | `src/main/kotlin/pipeline/template/plan/direct/model/ArtDirection.kt`, `src/main/kotlin/pipeline/template/plan/direct/model/DirectionLimits.kt` |
| Reader, schema | `src/main/kotlin/pipeline/template/plan/direct/codec/DirectionDecode.kt`, `src/main/kotlin/pipeline/template/plan/direct/codec/DirectionSchema.kt` |
| Prompt the model is sent | `src/main/kotlin/pipeline/template/plan/prompt/direction/DirectionPrompt.kt` |
| Direction, style, assignment rules | `src/main/kotlin/pipeline/template/plan/direct/rules/DirectionRules.kt`, `src/main/kotlin/pipeline/template/plan/direct/rules/StyleRules.kt`, `src/main/kotlin/pipeline/template/plan/direct/rules/CellRules.kt` |
| Laws, banner fallback | `src/main/kotlin/pipeline/template/plan/direct/law/ExpandDirection.kt`, `src/main/kotlin/pipeline/template/plan/direct/law/BannerFallback.kt` |
| Plan, limits, written rules | `src/main/kotlin/pipeline/template/plan/model/LayoutPlan.kt`, `src/main/kotlin/pipeline/template/plan/rules/PlanLimits.kt`, `src/main/kotlin/pipeline/template/plan/rules/PlanRules.kt` |
| Compiler, proof, picture rules | `src/main/kotlin/pipeline/template/plan/compiler/PlanCompiler.kt`, `src/main/kotlin/pipeline/template/plan/proof/PlanProof.kt`, `src/main/kotlin/pipeline/template/plan/proof/picture/PictureRules.kt` |
| Mends, device ladder | `src/main/kotlin/pipeline/template/plan/mend/PlanMend.kt`, `src/main/kotlin/pipeline/template/plan/mend/ladder/DeviceLadder.kt` |
| One answer judged | `src/main/kotlin/studio/design/layout/DirectedJudge.kt` |
| Candidates, calls, clock, cast, look | `src/main/kotlin/studio/design/layout/LayoutDesign.kt`, `src/main/kotlin/studio/design/layout/Casting.kt`, `src/main/kotlin/studio/design/layout/LayoutRepair.kt` |
| Likeness | `src/main/kotlin/studio/design/layout/Closeness.kt`, `src/main/kotlin/pipeline/template/plan/variety/ArrangementLikeness.kt` |
| Size classes, preset sizes | `src/main/kotlin/pipeline/format/Format.kt`, `src/main/resources/formats.json` |
| Reference directions shown to the model | `src/main/resources/layouts/directions/` |
