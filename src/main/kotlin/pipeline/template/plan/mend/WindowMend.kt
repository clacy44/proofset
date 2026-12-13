package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.PictureJob
import io.github.clacy44.creative.pipeline.template.plan.fit.Side
import io.github.clacy44.creative.pipeline.template.plan.fit.acceptedOrNull
import io.github.clacy44.creative.pipeline.template.plan.fit.enlargedWindow
import io.github.clacy44.creative.pipeline.template.plan.fit.withPictures
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_CUT
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePictureRules
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** The kinds of fault a window that grows can mend. */
private val windowKinds = setOf(Kind.SIZE, Kind.CUT, Kind.MARGIN)

/**
 * The shares of the product's width or height that the window leaves out, below which a side is not named by the
 * picture rule; the same as the rule uses to name the sides of a cut.
 */
private const val CUT_SIDE_SHARE = 0.005

/**
 * The sides of the window of [shape] that a cut or a margin fault names, as the rule's sentence names them: for a cut
 * the sides the product runs out of view on, or the side of the larger share when none is above [CUT_SIDE_SHARE]; for a
 * margin the edge the product comes too near. Every side for the size floor.
 */
private fun namedSides(job: PictureJob, accepted: AcceptedPlan, shape: AspectClass, kinds: Set<Kind>): Set<Side> {
    if (Kind.SIZE in kinds)
        return Side.entries.toSet()

    val heroes = measurePictureRules(
        template = accepted.template,
        formats = job.sizesOf(accepted.template, shape),
        content = job.content,
        tokens = job.tokens,
        fonts = job.fonts,
        pictures = job.pictures
    ).heroes

    return heroes.flatMap { measure ->
        when {
            Kind.CUT in kinds && measure.cut > PICTURE_MAX_CUT -> {
                val shares = listOf(
                    Side.LEFT to measure.cutLeft,
                    Side.RIGHT to measure.cutRight,
                    Side.TOP to measure.cutTop,
                    Side.BOTTOM to measure.cutBottom
                )
                val named = shares
                    .filter { (_, share) -> share > CUT_SIDE_SHARE }
                    .map { (side, _) -> side }
                named.ifEmpty {
                    if (measure.cutHigh >= measure.cutWide)
                        listOf(if (measure.cutTop > measure.cutBottom) Side.TOP else Side.BOTTOM)
                    else
                        listOf(if (measure.cutLeft > measure.cutRight) Side.LEFT else Side.RIGHT)
                }
            }

            Kind.MARGIN in kinds && measure.cut <= PICTURE_MAX_CUT && (measure.margin ?: 1.0) < PICTURE_MIN_MARGIN ->
                listOfNotNull(measure.marginSide?.let { Side.valueOf(it.uppercase()) })
            else -> emptyList()
        }
    }.toSet()
}

/** The phrase that says what a growth of the window mended, for each kind of fault it was asked to. */
private fun mended(kind: Kind): String = when (kind) {
    Kind.SIZE -> "is drawn at the size floor"
    Kind.CUT -> "is no longer cut off"
    else -> "keeps clear of the window's edge"
}

/**
 * [current] with the window of [shape] grown when the product is drawn under the size floor, cut off or too near an
 * edge there: on the sides the fault names, one cell at a time, to the first size at which none of those faults is left
 * and no other kind of fault has come in. Null when the shape has none of them, when no side has room, and when no size
 * within the room does it.
 */
internal fun mendWindow(job: PictureJob, current: AcceptedPlan, shape: AspectClass): PictureMend? {
    val sizes = job.sizesOf(current.template, shape)
    val before = job.findings(current.template, sizes)
    val kinds = before.map { it.kind }.toSet()
    val targeted = kinds.filter { it in windowKinds }.toSet()
    val layout = current.plan.layouts[shape]
    val picture = layout?.picture

    if (targeted.isEmpty() || picture == null)
        return null

    val named = namedSides(job = job, accepted = current, shape = shape, kinds = targeted)
    val sides = named.takeIf { it.isNotEmpty() } ?: return null
    val enlarged = enlargedWindow(job = job, accepted = current, shape = shape, sides = sides) { after ->
        after.none { it.kind in windowKinds } && after.all { it.kind in kinds }
    }
    val growth = enlarged ?: return null
    val grown = current.plan.withPictures(mapOf(shape to picture.copy(area = growth.after)))
    val accepted = acceptedOrNull(grown, current) ?: return null

    val kind = when {
        Kind.SIZE in targeted -> MendKind.WINDOW_SIZE
        Kind.CUT in targeted -> MendKind.WINDOW_CUT
        else -> MendKind.WINDOW_MARGIN
    }

    val mendedPhrases = targeted.sortedBy { it.ordinal }.joinToString(" and ") { mended(it) }
    val sentence = "${shape.word}: the picture window grew from ${growth.before.w} by ${growth.before.h} cells to ${growth.after.w} by ${growth.after.h}, so the product $mendedPhrases."

    val fitting = job.refit(accepted, sizes)

    if (fitting.laysAnew(shape))
        return null

    return PictureMend(fitting.accepted, listOf(Mend(shape, kind, sentence)))
}
