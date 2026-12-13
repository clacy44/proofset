package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.variety.PicturePlace
import io.github.clacy44.creative.pipeline.template.plan.variety.placeOf

/**
 * What the studio fixes about one candidate before it asks, so that the candidates of
 * a request look unlike one another by construction and not by chance: where the picture lies against the words in each
 * of the five shapes ([place]; square, portrait and landscape are the shapes that are checked, tall and skyscraper are
 * told only), how the words are aligned in each shape ([align]), the corner of the [logo], the look of the button
 * ([buttonShape] and [buttonIcon]) and the [tone] of the picture. A null [tone] leaves the picture's tone to the model
 * (a tinted ground has its own). A campaign with no photograph is told the places too; they are the place of the picture
 * window a plan draws, which the studio does not check against a photograph.
 */
data class PlanStance(
    val place: Map<AspectClass, PicturePlace>,
    val align: Map<AspectClass, TextAlign>,
    val logo: LogoCorner,
    val buttonShape: ButtonShape,
    val buttonIcon: ButtonIcon,
    val tone: PictureTone?
)

/** The position sentences are three, and so are the stances that go with them. */
private const val POSITIONS = 3

/** The third position, whose picture is large and central. */
private const val CENTRAL_POSITION = 3

/** The index of the second position, whose words are aligned right in square and landscape and centered elsewhere. */
private const val SECOND_POSITION_INDEX = 1

/**
 * Where the picture lies in each shape for positions 1, 2 and 3 (the position sentences, [positionSentence]): on the
 * right and above, on the left and below, large and central.
 */
private val placesOfPosition = listOf(
    mapOf(
        AspectClass.SQUARE to PicturePlace.RIGHT,
        AspectClass.PORTRAIT to PicturePlace.TOP,
        AspectClass.LANDSCAPE to PicturePlace.RIGHT,
        AspectClass.TALL to PicturePlace.TOP,
        AspectClass.SKYSCRAPER to PicturePlace.TOP
    ),
    mapOf(
        AspectClass.SQUARE to PicturePlace.LEFT,
        AspectClass.PORTRAIT to PicturePlace.BOTTOM,
        AspectClass.LANDSCAPE to PicturePlace.LEFT,
        AspectClass.TALL to PicturePlace.BOTTOM,
        AspectClass.SKYSCRAPER to PicturePlace.BOTTOM
    ),
    mapOf(
        AspectClass.SQUARE to PicturePlace.TOP,
        AspectClass.PORTRAIT to PicturePlace.TOP,
        AspectClass.LANDSCAPE to PicturePlace.RIGHT,
        AspectClass.TALL to PicturePlace.TOP,
        AspectClass.SKYSCRAPER to PicturePlace.TOP
    )
)

/** The alignment of the words in square and landscape for positions 1, 2 and 3; the narrow shapes are set by [alignOf]. */
private val alignOfPosition = listOf(TextAlign.LEFT, TextAlign.RIGHT, TextAlign.CENTER)

/** The corner of the logo for positions 1, 2 and 3. */
private val logoOfPosition = listOf(LogoCorner.TOP_LEFT, LogoCorner.TOP_RIGHT, LogoCorner.TOP)

/** The three button forms, in the order that a request turns through them: a pill with an arrow, a square, a rounded one. */
private val buttonForms = listOf(
    ButtonShape.PILL to ButtonIcon.ARROW,
    ButtonShape.SQUARE to ButtonIcon.NONE,
    ButtonShape.ROUNDED to ButtonIcon.CHEVRON
)

private fun placesOf(index: Int, family: PlanType): Map<AspectClass, PicturePlace> {
    val own = placesOfPosition[index]

    return if (family == PlanType.FULLBLEED) own + roomyShapes.associateWith { PicturePlace.FULL } else own
}

/**
 * How the words are aligned in each shape for the position at [index]: position 1 left everywhere; position 2 right in
 * square and landscape and centered in the narrow shapes; position 3 centered everywhere.
 */
private fun alignOf(index: Int): Map<AspectClass, TextAlign> = planShapes.associateWith { shape ->
    val narrow = shape != AspectClass.SQUARE && shape != AspectClass.LANDSCAPE

    if (index == SECOND_POSITION_INDEX && narrow) TextAlign.CENTER else alignOfPosition[index]
}

/**
 * The tone of the picture asked of a candidate: null for a campaign with no photograph (there is no picture); none for a
 * pack shot, whose own photograph is never toned; for a product on its own backdrop mono for the candidate of
 * position 3 and none for the others; for a scene none, because the product is part of the photograph and would lose its
 * colors. A tinted ground keeps its tint, so its candidate is left to the model (null), except for a scene whose product is [located]: a product is never
 * toned, so that photograph is none whatever the ground.
 */
private fun toneOf(position: Int, kind: PictureKind?, ground: PlanGround?, located: Boolean): PictureTone? = when {
    kind == null -> null
    kind == PictureKind.SCENE && located -> PictureTone.NONE
    ground == PlanGround.TINTED && kind != PictureKind.PACK_SHOT -> null
    kind == PictureKind.PRODUCT && position == CENTRAL_POSITION -> PictureTone.MONO
    else -> PictureTone.NONE
}

/**
 * The stance of the candidate at [position] (1 to 3, the number of its position sentence; [positionSentence]) in
 * [round], for a campaign whose photograph is [kind] (null: none), a candidate of [family] with the [ground] it is
 * asked for. The place follows the position, except that a full-bleed design's picture covers most of the page in
 * square, portrait and landscape whatever the position; the alignment and the logo follow the position; the button form
 * is the position's turned on by one place for each round, so that the three candidates of a request have three forms
 * and a campaign's later requests have others ([buttonForms]); the tone follows the kind of photograph ([toneOf]).
 */
internal fun stanceFor(position: Int, round: Int, kind: PictureKind?, family: PlanType, ground: PlanGround?, located: Boolean = false): PlanStance {
    require(position in 1..POSITIONS) { "the position is from 1 to $POSITIONS, but is $position" }

    val index = position - 1
    val (shape, icon) = buttonForms[(index + round) % buttonForms.size]

    return PlanStance(
        place = placesOf(index, family),
        align = alignOf(index),
        logo = logoOfPosition[index],
        buttonShape = shape,
        buttonIcon = icon,
        tone = toneOf(position, kind, ground, located)
    )
}

/**
 * [this], the stance of a candidate that carries the system [spec], for a campaign whose photograph is [kind]: the system
 * plan is the art direction, so the picture lies where the system's own plan puts it in each shape, the button is the system's own, and the tone is the system's, dropped for a pack shot (whose own
 * photograph is never toned: a system whose only conflict is its tone is offered with it dropped, [systemsOffered]). The
 * alignment and the logo stay the position's.
 */
internal fun PlanStance.ofSystem(spec: SystemSpec, kind: PictureKind?): PlanStance {
    val layouts = spec.plan.layouts
    val button = layouts.square.button
    val own = planShapes.associateWith { shape ->
        layouts[shape]?.let { placeOf(it.picture, it.text.area) } ?: PicturePlace.NONE
    }

    return copy(
        place = own,
        buttonShape = button.shape,
        buttonIcon = button.icon,
        tone = when (kind) {
            null -> null
            PictureKind.PACK_SHOT -> PictureTone.NONE
            else -> spec.tone
        }
    )
}
