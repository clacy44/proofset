# Bundled fonts

Static TrueType files for the renderer (`render/text/Fonts.kt` reads `fonts.json`). Java2D cannot select an axis of a
variable font, so only static files are registered; a weight is always its own file, never a synthesized bold.
Every family is licensed under the SIL Open Font License 1.1; the license text of each sits beside its files
(`OFL-<family>.txt`).

| Family | Weights | Source |
|---|---|---|
| Inter | 400, 500, 600, 700, 800, 900 | https://github.com/rsms/inter/releases/download/v4.1/Inter-4.1.zip, files `extras/ttf/Inter-{Regular,Medium,SemiBold,Bold,ExtraBold,Black}.ttf`, license `LICENSE.txt` |
| Outfit | 500, 700, 800 | https://github.com/Outfitio/Outfit-Fonts/tree/main/fonts/ttf (`Outfit-{Medium,Bold,ExtraBold}.ttf`), license https://github.com/Outfitio/Outfit-Fonts/blob/main/OFL.txt |
| Oswald | 500, 600, 700 | https://github.com/googlefonts/OswaldFont/tree/main/fonts/ttf (`Oswald-{Medium,SemiBold,Bold}.ttf`), license https://github.com/googlefonts/OswaldFont/blob/main/OFL.txt |
| Playfair Display | 400, 700, 900 | instanced from the Google Fonts variable file https://github.com/google/fonts/blob/main/ofl/playfairdisplay/PlayfairDisplay%5Bwght%5D.ttf, license https://github.com/google/fonts/blob/main/ofl/playfairdisplay/OFL.txt |
| Kaushan Script | 400 | https://github.com/google/fonts/tree/main/ofl/kaushanscript (`KaushanScript-Regular.ttf`, a static file), license `OFL.txt` of that folder; the face of the headline of the script type set (`PlanTypeSet.kt`) |

## How Playfair Display was instanced

Google publishes Playfair Display only as a variable font, so three static instances were cut once with fonttools 4.69
and committed:

```
python -m fontTools.varLib.instancer PlayfairDisplay[wght].ttf wght=400 --update-name-table -o PlayfairDisplay-Regular.ttf
python -m fontTools.varLib.instancer PlayfairDisplay[wght].ttf wght=700 --update-name-table -o PlayfairDisplay-Bold.ttf
python -m fontTools.varLib.instancer PlayfairDisplay[wght].ttf wght=900 --update-name-table -o PlayfairDisplay-Black.ttf
```

## fonts.json

`{"fonts": [{"family", "weight", "italic", "file", "license"}]}`. A manifest is needed because `Font.getFamily()` on a
static file returns names such as "Inter ExtraBold", not the family a document asks for.

The sample brand font `examples/fonts/Inter-SemiBold.ttf` stays where it is; brand.json files point at it.
