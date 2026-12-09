package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.directionProblems

enum class PlanGround(val word: String) {
    FLAT("flat"),
    TINTED("tinted"),
    FADED("faded"),
    SPLIT("split"),
    WINDOWED("windowed")
}

/** The ground each family takes first, then the others. A candidate whose campaign has no photograph is given flat. */
internal val groundPreference = mapOf(
    PlanType.ARCH to listOf(
        PlanGround.WINDOWED,
        PlanGround.FLAT,
        PlanGround.SPLIT,
        PlanGround.TINTED,
        PlanGround.FADED
    ),
    PlanType.DIAGONAL to listOf(
        PlanGround.SPLIT,
        PlanGround.TINTED,
        PlanGround.FLAT,
        PlanGround.FADED,
        PlanGround.WINDOWED
    ),
    PlanType.ORBIT to listOf(
        PlanGround.WINDOWED,
        PlanGround.FLAT,
        PlanGround.TINTED,
        PlanGround.SPLIT,
        PlanGround.FADED
    ),
    PlanType.FULLBLEED to listOf(
        PlanGround.FADED,
        PlanGround.TINTED,
        PlanGround.SPLIT,
        PlanGround.FLAT,
        PlanGround.WINDOWED
    )
)

/**
 * The grounds a family can be asked for without contradicting itself: the arch is a window, so its photograph is never
 * most of the page; the orbit is a round window; the diagonal's block of color needs room beside the photograph; the
 * full-bleed's photograph covers most of the page, so it is never a flat or windowed ground. A concept takes its ground
 * from the family's preference list restricted to these, so that the direction the studio checks ([directionProblems])
 * can be met together with the family.
 */
internal val groundsOfFamily = mapOf(
    PlanType.ARCH to setOf(PlanGround.WINDOWED, PlanGround.FLAT),
    PlanType.DIAGONAL to setOf(PlanGround.SPLIT, PlanGround.FLAT),
    PlanType.ORBIT to setOf(PlanGround.WINDOWED, PlanGround.FLAT),
    PlanType.FULLBLEED to setOf(PlanGround.FADED, PlanGround.TINTED, PlanGround.SPLIT)
)

/**
 * The grounds the studio's worked plan of a family meets in square, portrait and landscape, and so the grounds the
 * studio checks ([directionProblems]). A ground outside this set is told to the candidate and not checked, because the
 * worked plan shown to that candidate does not have it, and a candidate must not be refused for copying the level of
 * finish it was shown.
 */
internal val checkedGroundsOfFamily = mapOf(
    PlanType.ARCH to setOf(PlanGround.WINDOWED, PlanGround.FLAT),
    PlanType.ORBIT to setOf(PlanGround.WINDOWED, PlanGround.FLAT),
    PlanType.DIAGONAL to setOf(PlanGround.FLAT),
    PlanType.FULLBLEED to emptySet()
)

/** Whether the studio checks the ground of [concept]: it has one, and the worked plan of its family meets it. */
internal fun groundIsChecked(concept: PlanConcept): Boolean =
    concept.ground?.let { it in checkedGroundsOfFamily.getValue(concept.family) } == true

internal val windowMasks = listOf(
    PictureMask.ARCH,
    PictureMask.ARCH_OUTLINED,
    PictureMask.CIRCLE,
    PictureMask.CIRCLE_OUTLINED,
    PictureMask.ELLIPSE,
    PictureMask.FRAMED
)

/**
 * The shapes in which two panels of the motif are asked for (one panel in each of the other two, and one panel or the
 * framed mask for the frames).
 */
internal val roomyShapes = listOf(AspectClass.SQUARE, AspectClass.PORTRAIT, AspectClass.LANDSCAPE)

internal const val ARTBOARD_CELLS = GRID * GRID

/** A photograph of a flat ground covers at most half of the artboard, in cells. */
internal const val FLAT_MAX_CELLS = ARTBOARD_CELLS / 2

/** The photograph of a tinted or faded ground covers at least 100 of the 144 cells. */
internal const val LARGE_PICTURE_CELLS = 100

internal fun Area.cellsOnArtboard(): Int {
    val columns = maxOf(0, minOf(x + w, GRID) - maxOf(x, 0))
    val rows = maxOf(0, minOf(y + h, GRID) - maxOf(y, 0))

    return columns * rows
}

internal fun Area.sharedCells(other: Area): Int {
    val columns = maxOf(0, minOf(x + w, other.x + other.w, GRID) - maxOf(x, other.x, 0))
    val rows = maxOf(0, minOf(y + h, other.y + other.h, GRID) - maxOf(y, other.y, 0))

    return columns * rows
}

internal fun Area.contains(other: Area) =
    x <= other.x && y <= other.y && x + w >= other.x + other.w && y + h >= other.y + other.h

/** What the model is told of a ground, in plain words. */
internal fun groundSentence(ground: PlanGround): String = when (ground) {
    PlanGround.FLAT -> "flat: the photograph covers at most half of the artboard, in square, portrait and landscape."
    PlanGround.TINTED -> {
        "tinted: the photograph covers $LARGE_PICTURE_CELLS or more of the $ARTBOARD_CELLS cells, and a rect panel " +
            "over it at opacity $MIN_OPACITY to ${MIN_COVER_OPACITY - 1} lies on at least half of it, or its tone is " +
            "\"tinted\", in square, portrait and landscape."
    }
    PlanGround.FADED -> {
        "faded: the photograph covers $LARGE_PICTURE_CELLS or more of the $ARTBOARD_CELLS cells, and a fade over it " +
            "holds the text area, in square, portrait and landscape."
    }
    PlanGround.SPLIT -> {
        "split: the photograph spans the full height or the full width of the artboard and covers 40 to 70 percent " +
            "of it, and the words sit on the background or on an opaque panel, in square, portrait and landscape."
    }
    PlanGround.WINDOWED -> {
        "windowed: the photograph is in a window with a mask of ${windowMasks.joinToString(", ") { it.maskWord() }}, " +
            "and the words sit on the background, in square, portrait and landscape."
    }
}

/** The first of [preference] that no earlier candidate has taken, or the first of all when every one is taken. */
internal fun <T> firstFree(preference: List<T>, taken: Collection<T>): T =
    preference.firstOrNull { it !in taken } ?: preference.first()
