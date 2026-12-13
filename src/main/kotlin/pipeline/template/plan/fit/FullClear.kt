package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.forPicture
import io.github.clacy44.creative.pipeline.template.plan.direct.law.resolveSystem
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located

// A full photograph's scrim always reaches the middle of the frame, and the photograph is drawn over the whole artboard at the
// focus center and the zoom 100, so a product that stands in the middle of its photograph is covered, and the fit of a scene
// cannot slide the photograph along the scrim's axis (SceneFit.kt). This stage is the studio's own repair of that: in a full
// arrangement whose scenes show a located product, or whose pictures are a product cut out with its exact box, each class keeps the plan as it is when the product is shown, else takes a
// crop of the photograph that shows it, else sets the photograph in a window beside the words (FullLaw.kt, PackShotLaw.kt),
// else stays as it was.

/**
 * The highest zoom, in percent, that the clearing of a full photograph raises a scene to. It is this stage's alone: the fit of a
 * scene never raises the zoom ([sceneFit]), and the rules allow more.
 */
internal const val FULL_CLEAR_MAX_ZOOM = 150

/** True for a product cut out over its own backdrop with its exact box: its place is known, and the laws leave a full photograph over it. */
private val PictureFacts.cutOut: Boolean get() = kind == PictureKind.PRODUCT && subject != null

/** True for a pack shot proper: the laws have already set its photograph in a window beside the words (PackShotLaw.kt). */
private val PictureFacts.packShot: Boolean get() = kind == PictureKind.PACK_SHOT && subject != null

/**
 * The pictures whose product the clearing of a full photograph judges: a scene's located product and the exact box of a product cut out over its own backdrop. The clearing places a photograph against exactly
 * these, and whoever asks whether a placement still stands clear (the unborn story's gate) judges the same ones, by this function.
 */
internal fun clearingScenes(pictures: List<LabeledFacts>): List<LabeledFacts> = pictures.filter { it.facts.located || it.facts.cutOut }

/**
 * [accepted] with the full photograph of each of its five classes that covers the located product of a scene, or the exact box of a
 * product cut out over its own backdrop, cleared of it: the
 * class stays when the product is shown as the plan has it ([sceneFit]); else it takes the first crop that shows the product, the
 * zoom raised in steps of [FIT_ZOOM_STEP] up to [FULL_CLEAR_MAX_ZOOM] and the focus words nearest the plan's own first; else its
 * photograph is set in a window beside the words with the tone kept (the pair that shows the product largest, no zoom above the same
 * ceiling), when the window shows the product; else it stays as it was.
 * Each class that changes is told by one fill mend. A plan with no direction, a direction that is not a full photograph, a
 * campaign with a pack shot (whose photograph the laws already set in a window), and a campaign with no located scene and no cut-out
 * come back as they were, with no mends. Only the classes of [placeable] (every class but the tall one, [PLACEABLE_CLASSES]) of a photo-led design are placed exactly; the others are cleared as before. The same plan and
 * pictures give the same answer.
 */
fun clearFullPhotographs(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>,
    placeable: Set<AspectClass> = PLACEABLE_CLASSES
): FilledPlan {
    val direction = accepted.plan.direction
    val scenes = clearingScenes(pictures)
    val unchanged = FilledPlan(accepted = accepted, shapes = emptyList(), mends = emptyList(), refusals = emptyList())

    if (direction == null || direction.arrangement != Arrangement.FULL || scenes.isEmpty() || pictures.any { it.facts.packShot })
        return unchanged

    val clearing = FullClearing(
        formats = formats,
        content = content,
        tokens = tokens,
        fonts = fonts,
        pictures = pictures,
        scenes = scenes,
        resolved = resolveSystem(direction, mutableListOf()).forPicture(scenes.firstOrNull()?.facts?.kind, scenes.any { it.facts.located }),
        placeable = placeable
    )
    var current = accepted
    val mends = mutableListOf<Mend>()
    val kept = mutableListOf<AspectClass>()

    for (shape in planShapes) {
        val cleared = clearing.clear(current, shape) ?: continue

        current = cleared.accepted
        mends += cleared.mend

        if (!cleared.replacesLayout)
            kept += shape
    }

    // [FilledPlan.kept]: the classes whose photograph was placed or cropped keep the layout the words' fit chose, and what the fit told of it (ThenCleared.kt).
    return FilledPlan(accepted = current, shapes = mends.mapNotNull { it.shape }, mends = mends, refusals = emptyList(), kept = kept)
}
