# A campaign from brief to export

The five-step strip under the top bar (Brief, Assets, Design, Review, Export) shows where a campaign stands. The band beside it names the next step ("Create creatives", "Create missing", "Approve creatives").

![A campaign's creatives in several sizes, in English and Spanish (Mexico)](img/creatives-designed.png)

```mermaid
%%{init: {"flowchart": {"wrappingWidth": 320}}}%%
flowchart TD
    subgraph SETUP["1. Set up"]
        direction LR
        A(["Brief<br/>write or import it,<br/>pick a brand kit"]) --> B(["Assets<br/>upload, choose or<br/>generate product pictures"]) --> C(["Design<br/>keep a standard design<br/>or ask for a new one"])
    end
    subgraph MAKE["2. Make, check and ship"]
        direction LR
        D["Create creatives<br/>design stage, then every<br/>product, size and language"] --> E["Review<br/>the program checks<br/>every creative"]
        E -->|"Ready"| G(["Approve<br/>approve, or<br/>export all"]) --> H["Export<br/>ZIP and folders by<br/>product and ratio"]
        E -->|"To fix"| F(["Editor<br/>fix what a<br/>check names"])
        F -->|"saved, reviewed again"| E
    end
    SETUP --> MAKE
```

Rounded boxes are a person's decision; square boxes are the program's work.

1. **Campaigns.** The first screen.
   - "New campaign" offers "Start from a creative brief" or "Import a brief file" ("Choose a brief file"; the import asks which brand kit to use).
   - Campaigns can be searched and filtered by "Brand kit" and "Status", duplicated, archived and removed.
2. **Brand kits.** One page for a kit: logos, colors, fonts, the languages the kit writes in, and "Words to avoid" in each language. The first start makes a kit for each example brand.
3. **Asset library.** Every picture the app holds, for one brand kit at a time: upload by dropping files or "browse your computer", tags, where a picture is used. Uploads are limited to 25 MB (`src/main/kotlin/studio/asset/image/ImageInspect.kt` : `MAX_UPLOAD_BYTES`).
4. **Creative brief.** The form:
   - Campaign name, Objective, Audience, Market ("Countries and regions", "Languages"), Brand kit, "At least two products" (each with a name and a description).
   - The Copy of each language (Headline, Supporting line, Eyebrow, Button text, Badge, Legal line) and "Sizes to make" with "Add a custom size". "Create campaign" saves it.
   - The page reports problems as the person types, using the engine's own validation (`src/main/kotlin/studio/production/BriefMapping.kt` : `briefProblems`).
   - A Translate strip writes another language with Gemini and marks it "Written by Gemini, not yet checked" until the person chooses "Mark as checked".
5. **Product pictures.** One block per product: "Generate", "Upload" or "Choose from library". "Made with" names the provider; "Generate" can start from the product's reference photo. A picture that holds both the product and a backdrop can be cut into two layers ("Split into two layers"), and a backdrop can be made on its own ("Make a backdrop"). A placeholder picture asks "Use a stand-in?" first.
6. **Design.** The Creatives tab of the campaign shows the design the creatives use and who made it.
   - "Design now" (or "Redesign") asks the model for new designs. "Standard designs" lists the twelve that are always there (`src/main/kotlin/pipeline/template/Templates.kt` : `builtInTemplateIds`); the picker shows two rows of them and keeps the rest behind "Show all 12 standard designs".
   - A made design has a menu with "Revise" and "Remove". Its About panel and the count of sizes checked beside it ("17 sizes checked") tell what the check of the design's sizes found, one sentence to a line: the notes the builder wrote where it changed a size, such as an item left out or a logo drawn without its plate.
   - A production asks the model for designs only when the campaign is in the `ai` design mode. The web page makes a new campaign `ai` only while Gemini is usable; otherwise it is `standard` (`studio-web/src/design/designModel.ts` : `designModeOf`).
7. **Create creatives.** One job. The card shows each step and can be cancelled.
   - When the model designs: the missing pictures first, then the design stage (which looks at those photographs), then every creative for every product, size and language, then their review.
   - With a standard design, the design is settled first and the pictures follow.
   - When a product has no picture, a sheet asks first ("1 product has no picture"): "Generate it now" when an image provider is set up, so the production makes the picture; "Use stand-in"; or "Choose picture" (`studio-web/src/jobs/Production.tsx` : `NoPictureSheet`).
8. **Editor.** A click on a creative opens it.
   - Tools and Layers at the left, the canvas with a "Safe area" switch, and a Design and a Review tab at the right.
   - Changes save by themselves ("Saved"), with an undo history of 100 steps kept in memory (`studio-web/src/editor/session/history.ts` : `MAX_HISTORY`).
   - "Add" puts in text, a button, a badge, a shape or a picture, and "Generate a picture" makes one.
   - The Layers panel names the decorations of a made design in plain words ("Seam band", "Corner stroke 1 of 2", "Seam panel, top") and not by the engine's own names. A name a person typed is never replaced, and an item the layout left out is listed under "Not shown".
   - When the words of a text or of the button change, the studio lays the text column out again for them, and a box moved or resized by hand stays where it was put (`src/main/kotlin/studio/document/DocumentBuild.kt` : `restackedDocument`).
9. **Creative review.** "Review all creatives" runs every check. Creatives are sorted into To fix, To look at, Ready and Approved.
   - A finding names its layer ("Go to layer"); "Open in editor" fixes it.
   - Copy that lies over other copy blocks the approval, and copy closer together than the layout keeps it is a warning (`src/main/kotlin/pipeline/check/document/TextChecks.kt` : `copySpacing`).
   - "Approve", "Approve and next" and "Approve all ready" approve; "Remove approval" takes one back. An approval belongs to the exact revision it was given to: an edit makes it stale (`src/main/kotlin/studio/review/CreativeSeal.kt` : `staleReason`).
10. **Export.** "What to export": All, Selected or Approved; "File type": PNG or JPEG; then "Download ZIP". "Earlier exports" lists the ones already made. With a delivery webhook set in Settings, the approved creatives of each export are delivered to it, and each earlier export has **Deliver** (see [DELIVERY-WEBHOOK.md](DELIVERY-WEBHOOK.md)).

![The campaign page: the brief at the left, the creatives and their design at the right](img/studio-creatives.png)

![The editor, with the layers, the canvas and the inspector](img/studio-editor.png)

![Creative review, with the checks of one creative](img/studio-review.png)

## The export files

- An export is a ZIP, and the same files sit under `campaigns/<id>/exports/<exportId>/` in the workspace.
- A file is `<product>/<ratio folder>/<campaign>_<product>_<format>_<width>x<height>_<language>.png` (or `.jpg`). The ratio folder is 1x1, 9x16 or 16x9, whichever is nearest the size; the file name keeps the exact size.
- `manifest.json` is at the root of the ZIP. For every file it says which revision it is, whether it was reviewed and approved, what the review found, and where its product picture came from (`src/main/kotlin/studio/export/model/ExportApi.kt` : `ExportManifest`).
- The folder names come from `src/main/kotlin/studio/render/ImageEncoding.kt` : `exportFileName`, `exportRelativePath` and the format ids in `src/main/resources/formats.json`.
- PNG is opaque unless the Background layer is hidden or deleted. JPEG is written at quality 0.92 on white.
- The export writes the files, then `manifest.json` and the ZIP, and `export.json` last, so an export that is listed is whole. A failed or cancelled export removes its folder (`src/main/kotlin/studio/export/Exporter.kt`).
- A delivery writes `delivery.json` beside `export.json`.
