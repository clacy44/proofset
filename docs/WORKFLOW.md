# A campaign from brief to export

The ten screens from brief to ZIP, and the files an export holds. The step strip under the top bar (Brief, Assets, Design, Review, Export) shows progress; the band beside it names the next step ("Create creatives", "Create missing", "Approve creatives").

![Creatives in several sizes, in English and Spanish (Mexico)](img/creatives-designed.png)

```mermaid
flowchart TD
    A(["Brief: write or import, pick a brand kit"]) --> B(["Assets: upload, choose or generate pictures"]) --> C(["Design: standard or new"])
    C --> D["Create creatives"] --> E["Review: every creative checked"]
    E -->|"Ready"| G(["Approve or export all"]) --> H["Export: ZIP by product and ratio"]
    E -->|"To fix"| F(["Editor: fix what a check names"])
    F -->|"saved, reviewed again"| E
```

Rounded boxes are a person's decision; square boxes are the program's work.

## The steps

1. **Campaigns.** The first screen.
   - "New campaign": "Start from a creative brief" or "Import a brief file" ("Choose a brief file"; asks for a brand kit).
   - Search, filter by "Brand kit" and "Status", duplicate, archive, remove.
2. **Brand kits.** One page per kit: logos, colors, fonts, languages, "Words to avoid" per language. The first start makes a kit per example brand. "Add font" on a kit's page adds a TrueType file (.ttf) for that kit; **Settings**, "Fonts" adds one for every kit.
3. **Asset library.** Every picture, one brand kit at a time: upload by dropping files or "browse your computer", tags, where a picture is used. Upload limit 25 MB (`src/main/kotlin/studio/asset/image/ImageInspect.kt` : `MAX_UPLOAD_BYTES`).
4. **Creative brief.** The form:
   - Campaign name, Objective, Audience, Market ("Countries and regions", "Languages"), Brand kit, "At least two products" (name and description each).
   - Copy per language (Headline, Supporting line, Eyebrow, Button text, Badge, Legal line); "Sizes to make" with "Add a custom size". "Create campaign" saves.
   - Problems show while typing, from the engine's validation (`src/main/kotlin/studio/production/BriefMapping.kt` : `briefProblems`).
   - The Translate strip writes another language with Gemini, marked "Written by Gemini, not yet checked" until "Mark as checked".
5. **Product pictures.** Per product: "Generate", "Upload" or "Choose from library". "Made with" names the provider; "Generate" can start from the reference photo.
   - "Split into two layers" cuts a picture holding product and backdrop; "Make a backdrop" makes one alone.
   - A placeholder picture asks "Use a stand-in?" first.
6. **Design.** The Creatives tab shows the design in use and who made it.
   - "Design now" (or "New designs", once a model design exists) asks the model for designs; "Revise this design" asks for one change to the current one. "Standard designs" lists the twelve always present (`src/main/kotlin/pipeline/template/Templates.kt` : `builtInTemplateIds`); the picker shows two rows, the rest behind "Show all 12 standard designs".
   - A made design has a menu: "Revise", "Remove". Its About panel and the count beside it ("17 sizes checked") list what the size check found, one sentence per line: builder notes where a size changed, such as an item left out or a logo drawn without its plate.
   - The model designs only in the `ai` design mode. A new campaign is `ai` only while Gemini is usable, else `standard` (`studio-web/src/design/designModel.ts` : `designModeOf`).
7. **Create creatives.** One job; the card shows each step and can cancel.
   - Model designs: missing pictures, the design stage (which looks at those photographs), every creative per product, size and language, then review.
   - Standard design: design first, then pictures.
   - A product with no picture opens a sheet ("1 product has no picture"): "Generate it now" (with an image provider), "Use stand-in" or "Choose picture" (`studio-web/src/jobs/Production.tsx` : `NoPictureSheet`).
8. **Editor.** Click a creative.
   - Tools and Layers at the left, canvas with a "Safe area" switch, Design and Review tabs at the right.
   - Changes save by themselves ("Saved"); undo keeps 100 steps in memory (`studio-web/src/editor/session/history.ts` : `MAX_HISTORY`).
   - "Add": text, button, badge, shape, picture; "Generate a picture".
   - Layers names a made design's decorations in plain words ("Seam band", "Corner stroke 1 of 2", "Seam panel, top"). A typed name is never replaced; an item the layout left out is under "Not shown".
   - Changing text or button words lays out the text column again; a box moved or resized by hand stays (`src/main/kotlin/studio/document/DocumentBuild.kt` : `restackedDocument`).
9. **Creative review.** "Review all creatives" runs every check and sorts creatives into To fix, To look at, Ready, Approved.
   - A finding names its layer ("Go to layer"); "Open in editor" fixes it.
   - Copy over other copy blocks approval; copy closer than the layout keeps it warns (`src/main/kotlin/pipeline/check/document/TextChecks.kt` : `copySpacing`).
   - "Approve", "Approve and next", "Approve all ready"; "Remove approval". An approval belongs to one revision; an edit makes it stale (`src/main/kotlin/studio/review/CreativeSeal.kt` : `staleReason`).
10. **Export.** "What to export": All, Selected or Approved; "File type": PNG or JPEG; "Download ZIP". "Earlier exports" lists past ones. With a delivery webhook set in Settings, each export's approved creatives are delivered to it, and each earlier export has **Deliver** (see [DELIVERY-WEBHOOK.md](DELIVERY-WEBHOOK.md)).

![The campaign page: brief at the left, creatives and design at the right](img/studio-creatives.png)

![The editor: layers, canvas, inspector](img/studio-editor.png)

![Creative review: the checks of one creative](img/studio-review.png)

## The export files

- An export is a ZIP; the same files sit in `campaigns/<id>/exports/<exportId>/` in the workspace.
- File: `<product>/<ratio folder>/<campaign>_<product>_<format>_<width>x<height>_<language>.png` (or `.jpg`). The ratio folder is the nearest of 1x1, 9x16 or 16x9; the file name keeps the exact size.
- `manifest.json` at the ZIP root lists per file: revision, reviewed and approved, review findings, and the source of its product picture (`src/main/kotlin/studio/export/model/ExportApi.kt` : `ExportManifest`).
- Names come from `src/main/kotlin/studio/render/ImageEncoding.kt` : `exportFileName`, `exportRelativePath` and the format ids in `src/main/resources/formats.json`.
- PNG is opaque unless the Background layer is hidden or deleted. JPEG is quality 0.92 on white.
- Write order: files, `manifest.json` and ZIP, then `export.json`, so a listed export is whole. A failed or cancelled export removes its folder (`src/main/kotlin/studio/export/Exporter.kt`).
- A delivery writes `delivery.json` beside `export.json`.
