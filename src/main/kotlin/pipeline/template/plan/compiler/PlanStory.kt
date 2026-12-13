package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Axis
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Placement
import io.github.clacy44.creative.pipeline.template.plan.direct.law.mirrored
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.StoryCrop
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_STORY_ROWS

/** The row the words of a story end at, and its legal line takes: the last of the safe rows, 3 to 8 of 12 (1920 px). */
internal const val STORY_LEGAL_ROW = 8

/**
 * The row the words of a story laid for a photograph at the foot end at before it is turned over: turned over, row 9 is row 2, the first row
 * that reaches the safe area (the covered head band ends at 333.6 px, inside row 2), so that the words start at the safe top.
 */
internal const val STORY_FOOT_LAST_ROW = 9

/** The row a story's button of its own takes, above the legal line. */
internal const val STORY_BUTTON_ROW = 7

/** The most rows the photograph of a story takes, so that the words keep at least a 900 by 480 px area under it. */
internal const val STORY_MAX_PHOTO_ROWS = 4

/** The rows of a story turned over: the photograph at the foot, as the tall layouts turn theirs. */
private val storyAtFoot = Placement(Axis.UPRIGHT, flipRows = true)

/**
 * The story of a plan expanded from an art direction, as a layout: [storyShapeOf] its tall layout, with the photograph's rows the
 * plan names ([LayoutPlan.storyRows]) or else those it derives, compiled on the family as a tall layout is (compileShape, the type set and the accent). Null when the tall layout has no story, when the
 * story's words would not take the colors the tall layout's do (the compiler refuses the layout: the plan then keeps the
 * virtual frame, as a plan with no direction does), or when the plan has no direction (it keeps the virtual frame and its
 * bytes).
 */
internal fun compiledStory(plan: LayoutPlan, family: Template): ClassLayout? {
    if (plan.direction == null)
        return null

    val shape = storyShapeOf(plan.layouts.tall, plan.storyRows, plan.storyAtFoot, plan.storyCrop, plan.storyAtTop) ?: return null
    val tall = AspectClass.TALL

    val compiled = try {
        compileShape(
            shape = tall,
            layout = shape,
            base = family.layouts.getValue(tall).withStylesFrom(family.layouts.getValue(AspectClass.WIDE)),
            type = plan.type,
            typeSet = plan.typeSet,
            angle = plan.angle
        )
    } catch (_: Refusal) {
        return null
    }

    // The exact anchor of the story's crop (LayoutPlan.storyCrop) is the image layer's own focus; without one the named focus stands.
    val crop = plan.storyCrop
    val anchored = if (crop?.anchorX != null && crop.anchorY != null) compiled.copy(hero = compiled.hero?.copy(focusX = crop.anchorX, focusY = crop.anchorY, exact = true)) else compiled

    // The story's own logo scale (LayoutPlan.storyLogoScale) shrinks the logo's box in both dimensions; its plate follows in the engine's proportion.
    val factor = plan.storyLogoScale
    val sized = if (factor == null) anchored else anchored.copy(logo = placedLogoBox(shape.logo.place, scaled(anchored.logo.w, factor), scaled(anchored.logo.h, factor)))

    return plan.styled(sized, tall)
}

/**
 * The story laid out from [tall], in twelfths of the story's own 1080 by 1920 frame, whose safe rows are 3 to 8 (the top
 * band the apps cover is 2.085 rows, so row 3 starts at 480 px; the bottom band starts at 1471 px, inside row 9):
 * - the photograph takes rows 0 to P across the whole width, under the covered top band; P is the tall photograph's rows less
 *   one, at most [STORY_MAX_PHOTO_ROWS] (measured: at 5 the words' area is 900 by 416 px and the subheadline is left out of most
 *   seeded copies, at 4 it is kept). A cut-out product is not placed by this layout but by the builder (ProductClear.kt): it
 *   stands on the floor of the window's clear part, its box below the covered top band where the window allows it with the
 *   product at no less than PRODUCT_KEPT_SIZE of the height it has without the band, and else drawn at that share of it, with
 *   its center in the safe rows (a single photograph's product is where the photograph has it);
 * - the words take the rows from P to 8, the legal line row 8, in the columns of the tall layout; words above a button of their own
 *   are bottom-aligned, so that their column reaches the button, and a stack that carries its button is centered in its
 *   rows, so that the room the copy leaves over is shared above and below it;
 * - a button of its own takes row 7 (and the words stop above it); a button that straddles the seam moves with it, and
 *   the words start below it as they do in the tall layout;
 * - the logo, the seam, the riders and the badge are the tall layout's;
 * - a panel that lies under the words in the tall layout (a scrim) follows the words with the same insets, so that they
 *   keep their ground; any other panel follows the rows (the photograph's rows to P, the rest to the legal line), and is
 *   left out only where its place would cover the words, the legal line or the button that it did not cover in the tall
 *   layout (storyPanelsOf).
 * The photograph's rows are [photoRows] when the plan names them (the fit of the words does, up to [MAX_STORY_ROWS], so that the
 * window follows the copy; for a photograph at the foot they count from the foot); the words keep the rows from there to the legal
 * line or the button and end where the rows say, with the alignment above. A count of 0 derives no story (null), so that the story follows
 * the square's layout in its own frame. A tall photograph at the foot of the frame is laid out the same way and turned over: the covered top band is ground, the
 * words start at the head of the safe rows with the legal line under them, and the photograph runs from under them to the foot of
 * the frame, with its seam and riders as the tall layout mirrored has them; a cut-out product stands in the part of the window above
 * the covered band at the foot (ProductClear.kt). Null when the tall photograph is not across the top or the foot.
 */
internal fun storyShapeOf(tall: ShapeLayout, photoRows: Int? = null, atFoot: Boolean = false, crop: StoryCrop? = null, atTop: Boolean = false): ShapeLayout? =
    storyLayoutOf(tall, photoRows, atFoot, atTop)?.let { story -> if (crop == null) story else story.copy(picture = story.picture?.copy(focus = crop.focus, zoom = crop.zoom)) }

private fun storyLayoutOf(tall: ShapeLayout, photoRows: Int?, atFoot: Boolean, atTop: Boolean): ShapeLayout? {
    if (photoRows == 0)
        return null

    // A tall photograph at the foot that the story lays across the top (LayoutPlan.storyAtTop): the tall layout turned over is a layout with its photograph across the top, and the story is laid for the
    // top from it, so that the words start under the photograph and the legal line ends them.
    if (atTop && isWindowAtFoot(tall))
        return topStoryOf(tall.mirrored(storyAtFoot), photoRows, STORY_LEGAL_ROW)

    // A tall photograph across the top that the story lays at the foot (LayoutPlan.storyAtFoot): the story laid for the top, with the words
    // running to row 9, turned over, so that the words start at the safe top and the photograph fills the band the apps cover at the foot.
    if (atFoot && (isWindowAcrossTop(tall) || isWindowFull(tall)))
        return topStoryOf(tall, photoRows, STORY_FOOT_LAST_ROW)?.mirrored(storyAtFoot)?.withLegalUnderWords()

    val window = tall.picture?.area

    if (window != null && window.x == 0 && window.w == GRID && window.y > 0 && window.y + window.h == GRID)
        // The words run to row 9 before the turn, so that turned they start at the safe top, as in a story that the field turns (STORY_FOOT_LAST_ROW).
        return topStoryOf(tall.mirrored(storyAtFoot), photoRows, STORY_FOOT_LAST_ROW)?.mirrored(storyAtFoot)?.withLegalUnderWords()

    if (window != null && (window.x != 0 || window.y != 0 || window.w != GRID))
        return null

    return topStoryOf(tall, photoRows, STORY_LEGAL_ROW)
}

/** True when the tall layout has a photograph window across the whole width at the foot of the frame. */
internal fun isWindowAtFoot(tall: ShapeLayout): Boolean {
    val window = tall.picture?.area ?: return false

    return window.x == 0 && window.w == GRID && window.y > 0 && window.y + window.h == GRID
}

/** True when the tall layout has a photograph window across the whole width at the top of the frame, and not the whole frame. */
internal fun isWindowAcrossTop(tall: ShapeLayout): Boolean {
    val window = tall.picture?.area ?: return false

    return window.x == 0 && window.y == 0 && window.w == GRID && window.h < GRID
}

/** True when the tall layout's photograph window is the whole frame (a full photograph under a scrim), whose story derives a window across the top. */
internal fun isWindowFull(tall: ShapeLayout): Boolean {
    val window = tall.picture?.area ?: return false

    return window.x == 0 && window.y == 0 && window.w == GRID && window.h == GRID
}

/** The story of [tall] with its photograph across the top and its words and legal line ending at [lastRow]. */
private fun topStoryOf(tall: ShapeLayout, photoRows: Int?, lastRow: Int): ShapeLayout? {
    val window = tall.picture?.area

    if (window != null && (window.x != 0 || window.y != 0 || window.w != GRID))
        return null

    val rows = if (window != null && window.h < GRID) window.h else tall.text.area.y
    val button = tall.button.area
    val photo = photoRows?.coerceIn(1, MAX_STORY_ROWS) ?: (rows - 1).coerceIn(1, STORY_MAX_PHOTO_ROWS)
    val text = tall.text.area
    val shift = photo - rows
    val ownButton = button != null && !tall.button.straddle
    val textTop = if (button != null && tall.button.straddle) maxOf(photo, text.y + shift) else photo
    val textBottom = if (ownButton) lastRow - 1 else lastRow

    if (textBottom - textTop < 1)
        return null

    val words = Area(text.x, textTop, text.w, textBottom - textTop)
    val legal = Area(tall.legal.area.x, lastRow, tall.legal.area.w, 1)

    val placed = when {
        button == null -> null
        tall.button.straddle -> button.copy(y = maxOf(0, button.y + shift))
        else -> button.copy(y = lastRow - 1, h = 1)
    }

    return tall.copy(
        panels = storyPanelsOf(tall, rows, photo, listOfNotNull(words, legal, placed)),
        picture = tall.picture?.copy(area = Area(0, 0, GRID, photo)),
        text = tall.text.copy(area = words, valign = if (ownButton) TextValign.BOTTOM else TextValign.MIDDLE),
        button = tall.button.copy(area = placed),
        legal = LegalBlock(legal)
    )
}

/** The rows the photograph of the story derived from [tall] takes; null when [tall] has no story or its story has no photograph. */
internal fun derivedStoryRows(tall: ShapeLayout): Int? = storyShapeOf(tall)?.picture?.area?.h

/**
 * This story, turned over, with its legal line under the words and the button, as every story has it: turned over, the legal line is
 * the row above them, so the words and the button move up by its height and the legal line takes the rows they leave at the foot.
 */
private fun ShapeLayout.withLegalUnderWords(): ShapeLayout {
    val window = picture?.area ?: return this
    val head = legal.area
    val above = listOfNotNull(text.area, button.area).filter { it.y >= head.y + head.h && it.y + it.h <= window.y }

    if (above.isEmpty())
        return this

    val foot = above.maxOf { it.y + it.h }
    fun raised(area: Area): Area = if (area in above) area.copy(y = area.y - head.h) else area

    return copy(
        text = text.copy(area = raised(text.area)),
        button = button.copy(area = button.area?.let(::raised)),
        legal = LegalBlock(head.copy(y = foot - head.h))
    )
}
