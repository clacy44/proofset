package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isFade
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.concept.ARTBOARD_CELLS
import io.github.clacy44.creative.pipeline.template.plan.concept.FLAT_MAX_CELLS
import io.github.clacy44.creative.pipeline.template.plan.concept.LARGE_PICTURE_CELLS
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanGround
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanMotif
import io.github.clacy44.creative.pipeline.template.plan.concept.cellsOnArtboard
import io.github.clacy44.creative.pipeline.template.plan.concept.contains
import io.github.clacy44.creative.pipeline.template.plan.concept.groundIsChecked
import io.github.clacy44.creative.pipeline.template.plan.concept.maskWord
import io.github.clacy44.creative.pipeline.template.plan.concept.motifsOf
import io.github.clacy44.creative.pipeline.template.plan.concept.roomyShapes
import io.github.clacy44.creative.pipeline.template.plan.concept.sharedCells
import io.github.clacy44.creative.pipeline.template.plan.concept.windowMasks
import io.github.clacy44.creative.pipeline.template.plan.concept.wordsOfMotif
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes

/**
 * Why [plan] does not show the motif and the ground of [concept]: the sentences, each naming the shape and the axis,
 * empty when it does or when the concept asks for neither. The motif is checked in all five shapes, the ground in
 * square, portrait and landscape.
 */
internal fun axisProblems(plan: LayoutPlan, concept: PlanConcept): List<String> = buildList {
    concept.motif?.let { motif ->
        for (shape in planShapes) {
            plan.layouts[shape]?.let { addAll(motifProblems(shape, it, motif)) }
        }
    }

    concept.ground?.let { ground ->
        for (shape in roomyShapes) {
            plan.layouts[shape]?.let { addAll(groundProblems(shape, it, ground)) }
        }
    }
}

/**
 * Why [plan] ignores the composition direction [concept] gave it: the sentences, empty when it follows it, when the
 * concept asks for no ground or when its ground is not one the studio checks ([groundIsChecked]); only a checked ground
 * is refused. This is the part of [axisProblems] that is cheap and certain, and it is what the studio refuses a plan
 * for. The ground is checked in square, portrait and landscape by the facts its sentence states in numbers, and with
 * room: whether the photograph is clearly small or clearly large ([DIRECTION_FLAT_MAX_CELLS],
 * [DIRECTION_LARGE_MIN_CELLS]), whether it spans a side, whether it has a window mask. Whether a tint, a fade or a
 * words' panel is there, and what share of the page a split photograph takes, are left to [axisProblems]. The motif is
 * not checked: the recorded good answers of the studio and its finished designs mix the decoration of several motifs,
 * and a decoration that is a little off is no reason to refuse a design and ask again.
 */
fun directionProblems(plan: LayoutPlan, concept: PlanConcept): List<String> =
    concept.ground
        ?.takeIf { groundIsChecked(concept) }
        ?.let { groundDirectionProblems(plan, it) }
        ?: emptyList()

/**
 * Why [plan] does not have [ground] in square, portrait and landscape, by the cheap and certain facts of
 * [directionProblems]; empty when it has it.
 */
internal fun groundDirectionProblems(plan: LayoutPlan, ground: PlanGround): List<String> = buildList {
    for (shape in roomyShapes) plan.layouts[shape]?.let { addAll(groundDirection(shape, it, ground)) }
}

/**
 * The most cells of 144 the photograph of a flat ground may cover before the studio refuses the plan: three fifths of
 * the artboard. The sentence of the ground says half (72), and the studio's own recorded good answers, made for other
 * grounds, draw a photograph of 84 cells in the portrait shape; a plan is refused only when it is clearly not flat.
 */
private const val DIRECTION_FLAT_MAX_CELLS = ARTBOARD_CELLS * 3 / 5

/**
 * The fewest cells the photograph of a tinted or faded ground may cover before the studio refuses the plan: half of the
 * artboard. The sentence of the ground says 100; a plan is refused only when it is clearly not large.
 */
private const val DIRECTION_LARGE_MIN_CELLS = ARTBOARD_CELLS / 2

/**
 * What the studio refuses a plan for, in one shape, against [ground]: the size of the photograph for the flat, tinted
 * and faded grounds, and the span and the window mask as [groundBasics] has them.
 */
private fun groundDirection(shape: AspectClass, layout: ShapeLayout, ground: PlanGround): List<String> = buildList {
    val cells = layout.picture?.area?.cellsOnArtboard() ?: 0
    val where = groundWhere(shape)
    val own = groundOwn(ground)

    when (ground) {
        PlanGround.FLAT -> if (cells > DIRECTION_FLAT_MAX_CELLS) {
            add(
                "$where: $own; the photograph covers $cells of $ARTBOARD_CELLS cells; " +
                    "this ground asks for at most $FLAT_MAX_CELLS, " +
                    "and the studio refuses above $DIRECTION_FLAT_MAX_CELLS"
            )
        }
        PlanGround.TINTED, PlanGround.FADED -> {
            if (cells < DIRECTION_LARGE_MIN_CELLS) {
                add(
                    "$where: $own; the photograph covers $cells of $ARTBOARD_CELLS cells; " +
                        "this ground asks for $LARGE_PICTURE_CELLS or more, " +
                        "and the studio refuses below $DIRECTION_LARGE_MIN_CELLS"
                )
            } else if (ground == PlanGround.FADED && layout.picture?.tone == PictureTone.TINTED) {
                add(
                    "$where: $own; the photograph is toned \"tinted\", which is the tinted ground, " +
                        "and a faded one asks for a fade"
                )
            }
        }
        PlanGround.SPLIT, PlanGround.WINDOWED -> addAll(groundBasics(shape, layout, ground))
    }
}

private fun motifProblems(shape: AspectClass, layout: ShapeLayout, motif: PlanMotif): List<String> = buildList {
    val where = "${shape.word} motif"
    val framedPicture = motif == PlanMotif.FRAMES && layout.picture?.mask == PictureMask.FRAMED
    val own = layout.panels.count { motif in motifsOf(it.shape) } + if (framedPicture) 1 else 0
    val needed = when {
        motif == PlanMotif.QUIET -> 0
        motif == PlanMotif.FRAMES || shape !in roomyShapes -> 1
        else -> 2
    }

    if (own < needed) {
        val words = wordsOfMotif(motif).joinToString(", ")
        val orMask = if (motif == PlanMotif.FRAMES) " or the framed picture mask" else ""
        add(
            "$where: this candidate's motif is ${motif.word}; the layout has $own of its panels and needs at " +
                "least $needed; use $words$orMask"
        )
    }

    layout.panels.forEachIndexed { i, panel ->
        val belongs = motifsOf(panel.shape)
        if (belongs.isNotEmpty() && motif !in belongs && !panel.shape.isMark) {
            val belonging = belongs.joinToString(" and ") { it.word }
            add(
                "$where: panel ${i + 1} is a ${panel.shape.word}, a word of $belonging; " +
                    "this candidate's motif is ${motif.word}, so leave it out"
            )
        }
    }

    if (motif == PlanMotif.QUIET && layout.picture?.mask == PictureMask.FRAMED) {
        add(
            "$where: the picture mask is framed, a word of frames; this candidate's motif is quiet, so use another mask"
        )
    }
}

private fun groundProblems(shape: AspectClass, layout: ShapeLayout, ground: PlanGround): List<String> =
    groundBasics(shape, layout, ground) + groundExtras(shape, layout, ground)

/** The words a ground is told by: the shape's word, and the sentence that says whose ground it is. */
private fun groundWhere(shape: AspectClass) = "${shape.word} ground"

private fun groundOwn(ground: PlanGround) = "this candidate's ground is ${ground.word}"

/**
 * What a plan must show to be of [ground] at all, in one shape: how large the photograph is, whether it spans a side,
 * whether it has a window. These are the facts the sentence of the ground states in numbers, and each is a count or a
 * comparison of areas, so a plan that fails one has not the ground, whatever else it does.
 */
private fun groundBasics(shape: AspectClass, layout: ShapeLayout, ground: PlanGround): List<String> = buildList {
    val where = groundWhere(shape)
    val own = groundOwn(ground)
    val picture = layout.picture
    val cells = picture?.area?.cellsOnArtboard() ?: 0

    when (ground) {
        PlanGround.FLAT -> if (cells > FLAT_MAX_CELLS) {
            add(
                "$where: $own; the photograph covers $cells of $ARTBOARD_CELLS cells and at most $FLAT_MAX_CELLS are " +
                    "allowed"
            )
        }
        PlanGround.TINTED, PlanGround.FADED -> if (cells < LARGE_PICTURE_CELLS) {
            add(
                "$where: $own; the photograph covers $cells of $ARTBOARD_CELLS cells and at least " +
                    "$LARGE_PICTURE_CELLS are needed"
            )
        }
        PlanGround.SPLIT -> {
            val area = picture?.area
            val spansHeight = area != null && area.y <= 0 && area.y + area.h >= GRID
            val spansWidth = area != null && area.x <= 0 && area.x + area.w >= GRID
            val spans = spansHeight || spansWidth
            if (!spans) {
                add("$where: $own; the photograph does not span the full height or the full width of the artboard")
            }
        }
        PlanGround.WINDOWED -> if (picture == null || picture.mask !in windowMasks) {
            val masks = windowMasks.joinToString(", ") { it.maskWord() }
            add("$where: $own; the photograph needs a window with a mask of $masks")
        }
    }
}

/**
 * What else the sentence of a ground asks for in one shape: the tint, the fade, the share of the page, what the words
 * sit on.
 */
private fun groundExtras(shape: AspectClass, layout: ShapeLayout, ground: PlanGround): List<String> = buildList {
    val where = groundWhere(shape)
    val own = groundOwn(ground)
    val picture = layout.picture
    val cells = picture?.area?.cellsOnArtboard() ?: 0
    val under = underArea(shape.word, "text area", layout, layout.text.area)

    when (ground) {
        PlanGround.FLAT -> {}
        PlanGround.TINTED -> {
            // The photograph itself may be toned in the background color ("tone": "tinted"): no panel then lies over
            // it, so none can cover the product.
            val toned = picture?.tone == PictureTone.TINTED
            val covering = picture != null && layout.panels.any { panel ->
                panel.shape == PanelShape.RECT && panel.overPicture &&
                    panel.opacity in MIN_OPACITY until MIN_COVER_OPACITY &&
                    panel.area.sharedCells(picture.area) * 2 >= cells
            }
            val tint = toned || covering
            if (!tint) {
                add(
                    "$where: $own; no rect panel over the picture at opacity $MIN_OPACITY " +
                        "to ${MIN_COVER_OPACITY - 1} lies on at least half of it"
                )
            }
        }
        PlanGround.FADED -> {
            val fade = layout.panels.any { it.shape.isFade && it.overPicture && it.area.contains(layout.text.area) }
            if (!fade) add("$where: $own; no fade over the picture holds the text area")
        }
        PlanGround.SPLIT -> {
            if (cells * 100 < 40 * ARTBOARD_CELLS || cells * 100 > 70 * ARTBOARD_CELLS) {
                add(
                    "$where: $own; the photograph covers $cells of $ARTBOARD_CELLS cells and 40 to " +
                        "70 percent are needed"
                )
            }
            if (under !is Under.Color) {
                add(
                    "$where: $own; the words must sit on the background or on an opaque panel and " +
                        "not on the photograph"
                )
            }
        }
        PlanGround.WINDOWED -> if (under !is Under.Color || under.role != layout.background) {
            add("$where: $own; the words must sit on the background")
        }
    }
}
