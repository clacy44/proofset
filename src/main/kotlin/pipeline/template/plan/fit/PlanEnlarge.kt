package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Finding
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.shares

// A plan whose only fault is a product drawn under the size floor is mended by the studio and not sent back to the
// model: the window grows into the room the plan leaves free, one cell at a time, until the product is drawn at the
// floor. The same growth mends a product that the window cuts or leaves too near an edge, on the side the fault names
// (PlanMend.kt). Nothing here lowers a limit; the caller runs every check again on what this makes.

/** One picture window that was enlarged: the [shape] it is in, and its area [before] and [after] in cells. */
data class WindowGrowth(
    val shape: AspectClass,
    val before: Area,
    val after: Area
) {

    val cellsBefore: Int get() = before.w * before.h
    val cellsAfter: Int get() = after.w * after.h
}

/**
 * A plan with its small windows enlarged: [accepted] is the plan as the studio fitted it, and [growth] says which
 * windows grew and by how much.
 */
class EnlargedPlan(
    val accepted: AcceptedPlan,
    val growth: List<WindowGrowth>
)

/** The sides of a picture window that may grow. */
internal enum class Side { LEFT, RIGHT, TOP, BOTTOM }

/** What the picture rules are asked about: the sizes, the copy, the brand, the fonts and the photographs of a job. */
internal class PictureJob(
    val formats: List<Format>,
    val content: CreativeContent,
    val tokens: BrandTokens,
    val fonts: FontRegistry,
    val pictures: List<LabeledFacts>
) {

    /** The sizes of [formats] that [template] lays out as [shape] (the story of a directed plan is a tall size). */
    fun sizesOf(template: Template, shape: AspectClass): List<Format> = formats.filter { layoutClassOf(template, it) == shape }

    /** The faults the picture rules find in [template] in [sizes] (every size of the job when none is given). */
    fun findings(template: Template, sizes: List<Format> = formats): List<Finding> = pictureFindings(
        template = template,
        formats = sizes,
        content = content,
        tokens = tokens,
        fonts = fonts,
        pictures = pictures
    )

    /** [accepted] with zoom and focus fitted again for [sizes] (every size of the job when none is given). */
    fun fitted(accepted: AcceptedPlan, sizes: List<Format> = formats): AcceptedPlan = fitPlan(
        accepted = accepted,
        formats = sizes,
        content = content,
        tokens = tokens,
        fonts = fonts,
        pictures = pictures
    ).accepted
}

/**
 * The plan [accepted] with every picture window that draws the product under the size floor enlarged, or null. Null
 * when the plan has no fault in its pictures, when it has any fault other than the size floor (the floor is then not
 * the only reason it is refused), when a window has no room to grow, and when a plan with the larger windows does not
 * pass the written rules and compile or still draws the product too small. A window grows by one cell on each side that
 * is free (inside the artboard and not sharing a cell with the text, the legal line, the button or the badge), and zoom
 * and focus are fitted again after each step. The first size at which the shape has no fault at all is the one taken,
 * so a window is never larger than it needs to be. The caller runs the written rules, the concept, the picture rules
 * and the proof on the plan returned, as it does for any answer. [mendPictures] is the wider call, which also mends a
 * cut and a margin; this one stays for the callers that ask for the floor alone.
 */
fun enlargeToSizeFloor(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): EnlargedPlan? {
    val job = PictureJob(formats, content, tokens, fonts, pictures)
    val findings = job.findings(accepted.template)

    if (findings.isEmpty() || findings.any { it.kind != Kind.SIZE })
        return null

    val shapes = findings
        .map { it.shape }
        .distinct()
    val allSides = Side.entries.toSet()
    val growth = shapes.map { shape ->
        val window = enlargedWindow(job = job, accepted = accepted, shape = shape, sides = allSides) { it.isEmpty() }
        window ?: return null
    }

    val grownPictures = growth.associate { window ->
        val picture = checkNotNull(accepted.plan.layouts[window.shape]?.picture)
        window.shape to picture.copy(area = window.after)
    }
    val plan = accepted.plan.withPictures(grownPictures)
    val enlarged = acceptedOrNull(plan, accepted) ?: return null

    return EnlargedPlan(job.fitted(enlarged), growth)
}

/**
 * The growth of the window of [shape] in [accepted], or null when no size of it within the room draws the product with
 * the fault mended. The window grows one cell at a time on the [sides] that have room; the first size at which
 * [settled] says yes to the faults of the shape's own sizes is the one taken.
 */
internal fun enlargedWindow(
    job: PictureJob,
    accepted: AcceptedPlan,
    shape: AspectClass,
    sides: Set<Side>,
    settled: (List<Finding>) -> Boolean
): WindowGrowth? {
    val layout = accepted.plan.layouts[shape] ?: return null
    val picture = layout.picture ?: return null

    val sizes = job.sizesOf(accepted.template, shape)
    val room = listOfNotNull(layout.text.area, layout.legal.area, layout.button.area, layout.badge?.area)
    var area = picture.area
    repeat(GRID) {
        area = area.grownInto(room, sides) ?: return null

        val trialPlan = accepted.plan.withPictures(mapOf(shape to picture.copy(area = area)))
        val trial = acceptedOrNull(trialPlan, accepted) ?: return null
        val fitted = job.fitted(trial, sizes)

        if (settled(job.findings(fitted.template, sizes)))
            return WindowGrowth(shape, picture.area, area)
    }

    return null
}

/**
 * [plan] checked by the written rules and compiled under the id of [like]'s template, or null when either refuses it.
 */
internal fun acceptedOrNull(plan: LayoutPlan, like: AcceptedPlan): AcceptedPlan? {
    if (checkPlan(plan).isNotEmpty())
        return null

    return (compilePlan(plan, like.template.id) as? PlanResult.Ok)?.let { AcceptedPlan(plan, it.value) }
}

/**
 * This area with one more cell on each of [sides] that has one to give: a side that lies inside the artboard and whose
 * new row or column shares no cell with [room]. Null when no side can grow. The sides are tried in the order left,
 * right, top, bottom, each on the area as the sides before it left it, so that a corner is counted too.
 */
internal fun Area.grownInto(room: List<Area>, sides: Set<Side>): Area? {
    var next = this

    fun grow(side: Side, strip: Area, change: (Area) -> Area) {
        if (side in sides && room.none { it.shares(strip) })
            next = change(next)
    }

    if (next.x > 0)
        grow(Side.LEFT, Area(x = next.x - 1, y = next.y, w = 1, h = next.h)) { it.copy(x = it.x - 1, w = it.w + 1) }

    if (next.x + next.w < GRID)
        grow(Side.RIGHT, Area(x = next.x + next.w, y = next.y, w = 1, h = next.h)) { it.copy(w = it.w + 1) }

    if (next.y > 0)
        grow(Side.TOP, Area(x = next.x, y = next.y - 1, w = next.w, h = 1)) { it.copy(y = it.y - 1, h = it.h + 1) }

    if (next.y + next.h < GRID)
        grow(Side.BOTTOM, Area(x = next.x, y = next.y + next.h, w = next.w, h = 1)) { it.copy(h = it.h + 1) }

    return next.takeIf { it != this }
}
