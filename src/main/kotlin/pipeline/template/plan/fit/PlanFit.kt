package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.writtenShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measured
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.sizeFloor

// Zoom and focus are arithmetic, so the studio sets them: for every shape whose window shows a pack shot's product, the
// pair that draws the product largest while the whole of it is in view, inside the window's mask and clear of the
// window's edges. The model chooses the window; this chooses how the photograph sits in it. It reads the window through
// the same functions the picture rules use (HeroWindow and measureHero in HeroWindow.kt), so what it calls whole,
// clear and large is what the rules will measure.

/** What the request says once for each pack shot: the studio fits the photograph, so the model chooses the window. */
const val FIT_SENTENCE =
    "The studio sets zoom and focus itself so the whole product shows as large as the window allows: " +
        "choose the window; a window smaller than this is refused."


/**
 * What [fitPlan] made of an answer: the plan that is proved, stored and shown ([accepted]), and the [shapes] whose zoom
 * or focus the studio changed, and the [mends] that tell the windows it laid anew (PackWindowFit.kt).
 */
class FittedPlan(
    val accepted: AcceptedPlan,
    val shapes: List<AspectClass>,
    val mends: List<Mend> = emptyList()
)

/**
 * Sets zoom and focus of every shape [accepted] writes (the five of the plan, and the wide banner and the strip when it
 * has them, as the laws do) whose window shows a pack shot of [pictures] to the pair [bestFit] finds for it, and compiles
 * the plan again under the template's own id. A shape whose answer already has the pair, or has no picture, or for which
 * no pair keeps the product whole, is left as it is; so is a shape where the fitted pair makes a shape or layer drawn
 * over the picture cover more of the product than the rules allow and the answer's own pair did not. With no pack shot among [pictures] but a scene whose product was located, the shapes are fitted by
 * [sceneFit] instead (the zoom is never raised); with neither nothing is changed. A campaign with both is fitted for
 * its pack shots, among the pairs that also keep the located product of every scene whole, inside the mask and
 * uncovered (the test [sceneFit] uses); a shape for which no such pair exists is left as the answer wrote it. The
 * answer's text is never changed: only the plan the studio proves and stores. Last, a photo-led full photograph whose scenes have a located product
 * has the edge of each window made soft where the product stays clear of the fade, however the window was laid ([softenedPlan]).
 */
fun fitPlan(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): FittedPlan {
    val fitted = laidWindows(accepted, formats, content, tokens, fonts, pictures)
    val softened = softenedPlan(fitted.accepted, formats, content, tokens, fonts, pictures)

    return if (softened.mends.isEmpty()) fitted else FittedPlan(softened.accepted, fitted.shapes, fitted.mends + softened.mends)
}

/** [fitPlan] before the soft edge: the pairs, the scenes' and the windows laid anew. */
private fun laidWindows(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): FittedPlan {
    val packShots = pictures.filter { it.facts.measured }
    val located = pictures.filter { it.facts.located }
    val scenes = if (packShots.isEmpty()) located else emptyList()

    if (packShots.isEmpty() && scenes.isEmpty())
        return FittedPlan(accepted = accepted, shapes = emptyList())

    val padded = paddedScenes(located)
    val changes = mutableMapOf<AspectClass, Picture>()
    val relaid = mutableMapOf<AspectClass, RelaidWindow>()

    for (shape in writtenShapes(accepted.plan)) {
        val picture = accepted.plan.layouts[shape]?.picture ?: continue

        // A class whose full photograph the studio placed exactly keeps its zoom and its anchor: no pair of named focus and zoom is asked of it.
        if (placedAnchor(accepted, shape) != null)
            continue

        val windows = heroWindowsOf(
            template = accepted.template,
            shape = shape,
            formats = formats,
            content = content,
            tokens = tokens,
            fonts = fonts,
            pictures = pictures,
            // A class whose photograph the studio placed exactly never reaches here (it is skipped above), so only the story has a crop of its own.
            ownCrop = { format -> storyCropAt(accepted, shape, format) }
        )
        val own = FocusZoom(picture.focus, picture.zoom)

        if (scenes.isNotEmpty()) {
            val chosen = sceneFit(windows, scenes, own)

            if (chosen == null)
                relaidPackWindow(accepted, shape, formats, content, tokens, fonts, pictures)?.let { relaid[shape] = it }
            else if (chosen != own)
                changes[shape] = picture.copy(focus = chosen.focus, zoom = chosen.zoom)

            continue
        }

        // A located scene is drawn in the same window with the same crop: only a pair that keeps its product whole and
        // uncovered is a candidate.
        val floor = sizeFloor(shape)

        val fit = if (located.isEmpty()) {
            bestFit(windows = windows, pictures = packShots, own = own, floor = floor)
        } else {
            bestFit(windows = windows, pictures = packShots, own = own, floor = floor) { focus, zoom ->
                sceneProductShown(windows = windows, scenes = located, padded = padded, focus = focus, zoom = zoom)
            }
        }

        if (fit == null) {
            relaidPackWindow(accepted, shape, formats, content, tokens, fonts, pictures)?.let { relaid[shape] = it }

            continue
        }

        val best = fit

        if (best.focus == picture.focus && best.zoom == picture.zoom)
            continue

        val covers = { focus: PictureFocus, zoom: Int ->
            coversTooMuch(windows = windows, pictures = packShots, focus = focus, zoom = zoom)
        }

        if (covers(best.focus, best.zoom) && !covers(picture.focus, picture.zoom))
            continue

        changes[shape] = picture.copy(focus = best.focus, zoom = best.zoom)
    }

    if (changes.isEmpty() && relaid.isEmpty())
        return FittedPlan(accepted = accepted, shapes = emptyList())

    return combinedFit(accepted, changes, relaid, formats, content, tokens, fonts, pictures)
}


/**
 * The sentence that says what the studio does with zoom and focus of a pack shot; null for a scene, whose zoom and
 * focus are the model's.
 */
fun fitSentence(facts: PictureFacts): String? = if (facts.measured) FIT_SENTENCE else null
