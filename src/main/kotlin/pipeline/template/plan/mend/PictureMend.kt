package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isLine
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.fit.PictureJob
import io.github.clacy44.creative.pipeline.template.plan.fit.Side
import io.github.clacy44.creative.pipeline.template.plan.fit.acceptedOrNull
import io.github.clacy44.creative.pipeline.template.plan.fit.enlargedWindow
import io.github.clacy44.creative.pipeline.template.plan.fit.withPictures
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Finding
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_CUT
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePictureRules
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.word

// The pictures.

/** What one shape's picture mend made: the plan [accepted] and the [mends]. */
internal class PictureMend(
    val accepted: AcceptedPlan,
    val mends: List<Mend>
)

/** The kinds of fault a window that grows can mend. */
private val windowKinds = setOf(Kind.SIZE, Kind.CUT, Kind.MARGIN)

private val panelOfFinding = Regex("^\\w+ panel (\\d+) \\(")

/**
 * [current] with panels over the picture of [shape] put behind it, one at a time, when the picture rules find a panel
 * covering the product or a line crossing it ([findings] are the faults of the shape). A panel is moved only when it
 * shares no cell with a word area; the panels the faults name come first. The change is kept only when the shape then
 * has no such fault and no kind of fault it did not have before. Null when there is no such fault, no panel to move or
 * no set of panels that clears it.
 */
internal fun mendLayering(
    job: PictureJob,
    current: AcceptedPlan,
    shape: AspectClass,
    findings: List<Finding>
): PictureMend? {
    val faults = findings.filter { it.kind == Kind.COVER || it.kind == Kind.LINE }
    val layout = current.plan.layouts[shape]
    if (faults.isEmpty() || layout == null) return null

    val named = faults.mapNotNull { fault ->
        val match = panelOfFinding.find(fault.sentence)
        val number = match?.groupValues?.get(1)
        number?.toInt()
    }
    val words = wordAreas(layout)
    val candidates = layout.panels
        .withIndex()
        .filter { (_, panel) ->
            val overPicture = panel.overPicture && !panel.shape.isMark
            val covers = panel.shape.isLine || panel.opacity >= MIN_COVER_OPACITY
            overPicture && covers && words.none { panel.area.shares(it.area) }
        }
        .sortedBy { (i, _) -> if (i + 1 in named) 0 else 1 }
    val kinds = findings.map { it.kind }.toSet()
    val sizes = job.sizesOf(shape)

    var trial: ShapeLayout = layout
    val moved = mutableListOf<Int>()
    for ((index, _) in candidates) {
        val behind = trial.panels.mapIndexed { i, panel -> if (i == index) panel.copy(overPicture = false) else panel }
        trial = trial.copy(panels = behind)
        moved += index + 1

        val accepted = acceptedOrNull(current.plan.with(shape, trial), current) ?: return null
        val fitted = job.fitted(accepted, sizes)
        val after = job.findings(fitted.template, sizes)
        val coverGone = after.none { it.kind == Kind.COVER || it.kind == Kind.LINE }
        if (coverGone && after.all { it.kind in kinds }) {
            val mends = moved.map {
                Mend(
                    shape,
                    MendKind.DECOR_OVER_PICTURE,
                    "${shape.word}: panel $it now lies behind the picture, so it no longer covers the product or " +
                        "crosses it with a line."
                )
            }
            return PictureMend(fitted, mends)
        }
    }

    return null
}

/**
 * [current] with the button of [shape] drawn in the other color, when the picture rules find it the color of what
 * lies under it (its contrast with that is too low, which can be so for a brand whose two button colors are near to
 * its ground). Kept only when the shape then has no such fault and no kind of fault it did not have before; null
 * otherwise.
 */
internal fun mendPictureButton(
    job: PictureJob,
    current: AcceptedPlan,
    shape: AspectClass,
    findings: List<Finding>
): PictureMend? {
    val layout = current.plan.layouts[shape]
    if (findings.none { it.kind == Kind.BUTTON } || layout == null) return null

    val color = layout.button.color
    val other = if (color == FillRole.PRIMARY) FillRole.ACCENT else FillRole.PRIMARY
    val recolored = layout.copy(button = layout.button.copy(color = other))
    val accepted = acceptedOrNull(current.plan.with(shape, recolored), current) ?: return null

    val sizes = job.sizesOf(shape)
    val fitted = job.fitted(accepted, sizes)
    val kinds = findings.map { it.kind }.toSet()
    val after = job.findings(fitted.template, sizes)
    if (after.any { it.kind == Kind.BUTTON || it.kind !in kinds }) return null

    val sentence = "${shape.word}: the button was ${color.name.lowercase()}, too near the color under it to be seen " +
        "as a button; it is now ${other.name.lowercase()}."

    return PictureMend(fitted, listOf(Mend(shape, MendKind.BUTTON_COLOR, sentence)))
}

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
    if (Kind.SIZE in kinds) return Side.entries.toSet()

    val heroes = measurePictureRules(
        template = accepted.template,
        formats = job.sizesOf(shape),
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
                    if (measure.cutHigh >= measure.cutWide) {
                        listOf(if (measure.cutTop > measure.cutBottom) Side.TOP else Side.BOTTOM)
                    } else {
                        listOf(if (measure.cutLeft > measure.cutRight) Side.LEFT else Side.RIGHT)
                    }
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
    val sizes = job.sizesOf(shape)
    val before = job.findings(current.template, sizes)
    val kinds = before.map { it.kind }.toSet()
    val targeted = kinds.filter { it in windowKinds }.toSet()
    val layout = current.plan.layouts[shape]
    val picture = layout?.picture
    if (targeted.isEmpty() || picture == null) return null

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
    val sentence = "${shape.word}: the picture window grew from ${growth.before.w} by ${growth.before.h} cells " +
        "to ${growth.after.w} by ${growth.after.h}, so the product $mendedPhrases."

    return PictureMend(job.fitted(accepted, sizes), listOf(Mend(shape, kind, sentence)))
}
