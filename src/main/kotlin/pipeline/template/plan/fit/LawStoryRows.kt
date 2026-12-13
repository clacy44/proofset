package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.focusPointOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.derivedStoryRows
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.safeAreaOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.compiler.isWindowAcrossTop
import io.github.clacy44.creative.pipeline.template.plan.compiler.isWindowAtFoot
import io.github.clacy44.creative.pipeline.template.plan.compiler.isWindowFull
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.StoryCrop
import io.github.clacy44.creative.pipeline.template.plan.fill.HEADLINE_TOLERANCE
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsReading
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_STORY_ANCHOR
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_STORY_ROWS
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_COVERED
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_MASKED
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.sizeFloor
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import java.util.Locale
import io.github.clacy44.creative.pipeline.template.layout.plateEdgeFloor
import kotlin.math.min
import kotlin.math.roundToInt

// The fit of the story's window. The story is not a shape of the plan: its photograph takes the rows the tall layout
// gives it, less one, at most four (PlanStory.kt), whatever the copy is. Where the campaign's copy is short, the words need less
// than the rows they are given, and a taller window shows more of the photograph and stands a cut-out product lower, below the
// band the apps cover. So the stage tries the story at each row count from [MAX_STORY_ROWS] down to the rows the derived story
// has, and keeps the largest at which the built story (the campaign's own copy, in every language, at every story size; not the
// interface's limit copy, which the classes' fit also reads) leaves out no line that the derived story keeps, sets no smaller headline and does
// not lose its product. A photograph at the foot counts from the foot.

/**
 * What the fit of the story's rows decided: the rows the derived story has ([given]), the rows the stage kept ([chosen]), why each
 * larger count was refused ([refused], by count, in a sentence), and the smallest share of the derived story's headline that the
 * chosen story keeps over the story sizes ([headlineShare], 1.0 when the derived story is kept).
 */
class LawStoryLine(
    val given: Int,
    val chosen: Int,
    val refused: Map<Int, String>,
    val headlineShare: Double = 1.0,
    /** True when the story lays its photograph at the foot ([LayoutPlan.storyAtFoot]); [footNote] says so, or says why it keeps the top. */
    val atFoot: Boolean = false,
    val footNote: String? = null,
    /** Says where the geometry's choice of an exact anchor was refused by the meter, and why; null when no geometric choice was refused. */
    val meterNote: String? = null
)

/** [accepted] with the story rows of the line, and that line; the plan is [accepted] itself when the derived story stays. */
internal class StoryRowsChoice(
    val accepted: AcceptedPlan,
    val line: LawStoryLine
)

private fun AcceptedPlan.withStoryRows(
    rows: Int?,
    atFoot: Boolean = plan.storyAtFoot,
    crop: StoryCrop? = plan.storyCrop,
    logoScale: Double? = plan.storyLogoScale,
    atTop: Boolean = plan.storyAtTop
): AcceptedPlan? {
    val plan = plan.copy(storyRows = rows, storyAtFoot = atFoot, storyCrop = crop, storyLogoScale = logoScale, storyAtTop = atTop)

    if (checkPlan(plan).isNotEmpty())
        return null

    val template = (compilePlan(plan, template.id) as? PlanResult.Ok)?.value ?: return null

    return AcceptedPlan(plan, template).takeIf { template.story != null }
}

/**
 * The first way [candidate] is worse than [base] at a story size: a line left out or squeezed that [base] keeps, a size not built, a
 * headline set smaller (the taller window must not be paid for in type), or the product lost; null when it is worse in none.
 */
private fun lostAgainst(base: List<WordsReading>, candidate: List<WordsReading>): String? {
    for (was in base) {
        val reading = candidate.firstOrNull { it.key == was.key } ?: return "${was.key} is not built"
        val added = reading.leftOut - was.leftOut

        if (added.isNotEmpty())
            return "${was.key} has ${added.first()}"

        if (reading.headline < was.headline - HEADLINE_TOLERANCE)
            return "the headline is smaller at ${was.key}"
    }

    return if (productLost(base, candidate)) "the product is cut, covered or drawn smaller" else null
}

/** What the story's laws say of a photograph laid at the foot. */
internal const val STORY_AT_FOOT_NOTE =
    "The story sets the photograph at the foot, across the bottom of the frame that the platform covers, which only the photograph may fill; the words begin at the top of the safe area."

/** The share below which the headline of a candidate is said to be set smaller than in the story as given: a share within rounding of the whole size is no shrink. */
private const val HEADLINE_SHRINK_TOLD = 0.995

/**
 * [line] with the size the story's headline took told in its sentence, once, for every candidate the law takes (a window one row deeper, a photograph moved to the other side, a story at the foot, an anchored
 * crop): "; the headline is set at 80 percent of its size", in place of the sentence's full stop. A story whose headline keeps its size is told as it was.
 */
internal fun toldWithHeadline(line: LawStoryLine): LawStoryLine {
    val note = line.footNote

    if (note == null || line.headlineShare >= HEADLINE_SHRINK_TOLD)
        return line

    val percent = (line.headlineShare * 100).roundToInt()

    return LawStoryLine(line.given, line.chosen, line.refused, line.headlineShare, line.atFoot, note.removeSuffix(".") + "; the headline is set at $percent percent of its size.", line.meterNote)
}

/** A story laid at the foot with its readings: the share of the product under a covered band, the largest cut and the smallest headline in px. */
private class FootCandidate(val plan: AcceptedPlan, val readings: List<WordsReading>) {
    val platform: Double = readings.maxOf { it.platform }
    val cut: Double = readings.maxOf { it.cut }
    val headline: Double = readings.minOf { it.headline }
}

/** The share of its top-story size that the headline of a story at the foot keeps at least: the foot's words area is shorter, so the headline may give a little. */
private const val FOOT_HEADLINE_KEEP = 0.5

/**
 * The share of its size in the story as the tall layout gives it that the headline of a story with a product's cut-out over its backdrop at the top keeps at least: the window the product needs takes room from the words.
 * Where the story it replaces already sets the headline smaller, the top keeps that size instead ([splitTopChoice]): the top never costs the headline more than the foot does.
 */
internal const val SPLIT_TOP_HEADLINE_KEEP = 0.75

/** The smallest headline, in px at the story's 1080 wide, that still reads: a story headline under this is refused. */
private const val FOOT_HEADLINE_LEAST_PX = 60.0

/** The first way the words at the foot are worse than at the top beyond what the shorter area costs: a size not built, a line left out, a headline under [FOOT_HEADLINE_KEEP]. */
private fun footLoss(base: List<WordsReading>, candidate: List<WordsReading>): String? {
    for (was in base) {
        val reading = candidate.firstOrNull { it.key == was.key } ?: return "${was.key} is not built"
        val added = reading.leftOut - was.leftOut

        if (added.isNotEmpty())
            return "${was.key} has ${added.first()}"

        if (reading.headline < was.headline * FOOT_HEADLINE_KEEP - HEADLINE_TOLERANCE || reading.headline < FOOT_HEADLINE_LEAST_PX)
            return "the headline is smaller at ${was.key}"
    }

    return null
}

/** The slots the longest copy the interface allows may leave out at a story at the foot, in the order it leaves them: the subheadline, then the eyebrow. */
private val LIMIT_OPTIONAL = listOf("subheadline", "eyebrow")

/** How a reading's entry for a line the build left out starts; the other entries are a squeezed line, and a build that failed. */
private const val LEFT_OUT_PREFIX = "left out "

/** The slot a reading's left-out entry names: "left out subheadline" is "subheadline". */
private fun String.slotOf(): String = substringAfterLast(' ')

/**
 * The first way the story is worse at the longest copy than at the top, beyond what the foot's rule allows: the product comes before the optional lines at the limit
 * copy, which may newly leave out the subheadline and then the eyebrow, in that order, and nothing else. It is an allow-list: a headline, a button, a legal line, a badge
 * or a rider newly left out or squeezed, and a story that does not build at the longest copy, are each a loss. [top] and [candidate] are the readings of the limit copy at
 * the story; null when the candidate keeps to that rule. The campaign's own copy is held to more, by [footLoss].
 */
internal fun footLimitLoss(top: List<WordsReading>, candidate: List<WordsReading>): String? {
    for (was in top) {
        val reading = candidate.firstOrNull { it.key == was.key } ?: return "${was.key} is not built"
        val lost = (reading.leftOut - was.leftOut).firstOrNull { !it.startsWith(LEFT_OUT_PREFIX) || it.slotOf() !in LIMIT_OPTIONAL }

        if (lost != null)
            return "${was.key} has $lost"

        val out = reading.leftOut.map { it.slotOf() }

        if (LIMIT_OPTIONAL[1] in out && LIMIT_OPTIONAL[0] !in out)
            return "${was.key} has left out the eyebrow with the subheadline kept"
    }

    return null
}

/**
 * The first way a story's reading has a picture finding of a kind [base], the top as given, does not have, at the measures the picture rules read at the story: the share of a product the
 * window's mask hides ([PICTURE_MAX_MASKED]) and, for a pack shot, the margin to the window's edge ([PICTURE_MIN_MARGIN]). The cover, the cut and the band are held by [coverLoss] and the readings'
 * own tests. A kind the top already has is not held against the candidate: the law does not tell a story fixed that it did not change.
 */
private fun pictureLoss(base: List<WordsReading>, candidate: List<WordsReading>): String? {
    for (reading in candidate) {
        val was = base.firstOrNull { it.key == reading.key }

        if (reading.masked > PICTURE_MAX_MASKED && (was == null || was.masked <= PICTURE_MAX_MASKED))
            return "${reading.key} has its window hide ${(reading.masked * 100).toInt()} percent of the product"

        val margin = reading.margin

        if (margin != null && margin < PICTURE_MIN_MARGIN && (was?.margin ?: Double.MAX_VALUE) >= PICTURE_MIN_MARGIN)
            return "${reading.key} leaves the product less than ${(PICTURE_MIN_MARGIN * 100).toInt()} percent clear of the window's edge"
    }

    return null
}

/** What the story says when it keeps its photograph at the top with a crop of its own that stands the product below the band the apps cover at the head. */
internal const val STORY_TOP_CROP_NOTE = "The story keeps its photograph at the top with a crop that stands the product below the band the apps cover."

/**
 * The first way [candidate] covers a product of any picture by more than the picture rules let a picture be covered ([PICTURE_MAX_COVERED]): the studio refuses a story
 * whose logo, plate, words or badge lie over a product by more, and turns away the whole fill that carries it (a new kind of fault), so the law never chooses one. The
 * rule is absolute: a story that covers less than the top story does is still refused when it covers more than the limit. The readings count every layer, the badge
 * included, for every picture of the campaign in a document of its own ([WordsReading.coveredAll]).
 */
internal fun coverLoss(candidate: List<WordsReading>): String? {
    for (reading in candidate)
        if (reading.coveredAll > PICTURE_MAX_COVERED)
            return "${reading.key} covers ${(reading.coveredAll * 100).toInt()} percent of the product"

    return null
}

/** What the story says when it gives a cut-out product's photograph the rows the product needs to stand whole below the band the apps cover. */
internal const val STORY_PRODUCT_ROWS_NOTE =
    "The story gives the photograph more rows, so that the product stands whole below the band the apps cover at the size it needs."

/** The least share of the product that may lie under the band the apps cover for a story to turn: none, within a sliver of rounding. */
internal const val PLATFORM_NONE = 0.02

/** The start of the reason that the product would not stand whole in the safe part of the window at the foot. */
private const val PRODUCT_UNDER_BAND = "the product would stand"

/** What the story says when it keeps the photograph at the top because the product would not stand clear of the covered foot band. */
internal const val STORY_AT_TOP_NOTE = "The story keeps its photograph at the top: at the foot the product would stand under the band the apps cover."

/** Why the product would not stand whole in the safe part of the window at the foot: any of it lies under a band the apps cover. */
private fun platformLoss(@Suppress("UNUSED_PARAMETER") base: List<WordsReading>, candidate: List<WordsReading>): String? = candidate.firstNotNullOfOrNull { reading ->
    if (reading.platform > PLATFORM_NONE)
        "$PRODUCT_UNDER_BAND under the band the apps cover (${(reading.platform * 100).toInt()} percent of it at ${reading.key})"
    else
        null
}

private fun headlineShareOf(base: List<WordsReading>, candidate: List<WordsReading>): Double = base.filter { it.headline > 0.0 }
    .mapNotNull { was -> candidate.firstOrNull { it.key == was.key }?.let { it.headline / was.headline } }
    .minOrNull() ?: 1.0

/** A story with its readings at the story's sizes, the campaign's copy and the longest copy. */
private class Read(val plan: AcceptedPlan, val readings: List<WordsReading>, val limit: List<WordsReading>)

/**
 * What a call of the fit reads of the stories it tries: the story of a plan is read once ([meter]'s [WordsMeter.readStory], at the story's sizes only), and the same plan asked again in the call
 * (the top as given, a window two ways of choosing meet at) is the reading already made.
 */
private class StoryReads(val meter: WordsMeter) {
    private val made = mutableMapOf<LayoutPlan, Read>()

    fun of(plan: AcceptedPlan): Read = made.getOrPut(plan.plan) {
        val read = meter.readStory(plan.template)

        Read(plan, read.filter { !it.isLimit }, read.filter { it.isLimit })
    }
}

/**
 * The story rows for [accepted]: the largest count from [MAX_STORY_ROWS] down to the rows the derived story has, at which the story
 * built with [meter]'s copy loses no line the derived story keeps and keeps the product whole ([productLost]). Null when the plan has
 * no direction, no story or no photograph in it, or the meter reads no story size (the job has none). The derived count is kept
 * unset (the plan's field stays null), so the plan keeps its bytes; the same plan and meter give the same answer, and the story's
 * three fields are read from the tall layout's story and never from the plan's own (the top as given has them all reset). A story whose logo or plate covers a
 * product by more than the picture rules allow is refused. A product's cut-out over a full photograph whose derived window leaves the product under the
 * band the apps cover, or under the size the picture rules need, takes the fewest rows at which it stands whole at that size and every line is kept,
 * though its headline is set smaller for it ([productRowsChoice]).
 */
internal fun fitStoryRows(accepted: AcceptedPlan, meter: WordsMeter): StoryRowsChoice? {
    val refused = mutableListOf<String>()
    val choice = chosenStoryRows(accepted, meter, refused)?.let { StoryRowsChoice(it.accepted, toldWithHeadline(it.line)) } ?: return null

    if (refused.isEmpty())
        return choice

    val line = choice.line

    return StoryRowsChoice(choice.accepted, LawStoryLine(line.given, line.chosen, line.refused, line.headlineShare, line.atFoot, line.footNote, refused.joinToString(" ")))
}

/**
 * The story the law lays for [accepted]: the story as the law would otherwise lay it ([laidStoryRows]), and, for a product's cut-out over its backdrop whose tall window is across the top or at the foot, the story with the
 * photograph at the top ([splitTopChoice]) where its headline is no smaller than the headline of the story it replaces and no smaller than three quarters of the size it has as given. Where it is not taken, a story that
 * stays at the foot with nothing under a band says why in its sentence.
 */
private fun chosenStoryRows(accepted: AcceptedPlan, meter: WordsMeter, disagreements: MutableList<String>): StoryRowsChoice? {
    if (accepted.plan.direction == null)
        return null

    val given = derivedStoryRows(accepted.plan.layouts.tall) ?: return null
    val top = accepted.withStoryRows(null, atFoot = false, crop = null, logoScale = null, atTop = false) ?: return null
    val reads = StoryReads(meter)
    val topRead = reads.of(top)
    val otherwise = laidStoryRows(accepted, meter, disagreements, reads)
    val across = isWindowAcrossTop(accepted.plan.layouts.tall)
    val footWindow = isWindowAtFoot(accepted.plan.layouts.tall)

    if (meter.pictureKind != PictureKind.PRODUCT || !(across || footWindow) || topRead.readings.isEmpty())
        return otherwise

    val split = splitTopChoice(accepted, reads, topRead, given, footWindow, otherwise?.let { reads.of(it.accepted).readings })
    split.choice?.let { return it }

    val line = otherwise?.line ?: return otherwise

    if (split.why == null || line.footNote != STORY_AT_FOOT_NOTE)
        return otherwise

    return StoryRowsChoice(otherwise.accepted, LawStoryLine(line.given, line.chosen, line.refused, line.headlineShare, line.atFoot, "The story keeps its photograph at the foot: ${split.why}.", line.meterNote))
}

/** The story as the law would lay it with its photograph where the tall layout has it or at the foot, for [accepted] read with [reads]. */
private fun laidStoryRows(accepted: AcceptedPlan, meter: WordsMeter, disagreements: MutableList<String>, reads: StoryReads): StoryRowsChoice? {
    val given = derivedStoryRows(accepted.plan.layouts.tall) ?: return null
    val top = accepted.withStoryRows(null, atFoot = false, crop = null, logoScale = null, atTop = false) ?: return null
    val topRead = reads.of(top)
    val topBase = topRead.readings

    if (topBase.isEmpty())
        return null

    // A story whose tall photograph is across the top lays it at the foot where the product stands whole inside the safe part of the window and
    // nothing the top story keeps is lost: the window takes the rows from R to the foot, with R the smallest row at which the words keep their
    // floor, so that the band the apps cover at the foot is the photograph's and not bare ground. The largest window is tried first (the words'
    // area under it is the story's safe top to its top, 626 px at 6 rows, over the 480 px floor).
    var footNote: String? = null
    // A full photograph's story derives a window across the top as well; a cut-out product over a full photograph is placed by the engine in the clear part of that window, so only a photograph the
    // product stands in is judged there.
    val across = isWindowAcrossTop(accepted.plan.layouts.tall) || (isWindowFull(accepted.plan.layouts.tall) && meter.pictureKind != PictureKind.PRODUCT)
    val footWindow = isWindowAtFoot(accepted.plan.layouts.tall)

    // The story as the tall layout gives it stands when it is clean. Otherwise its photograph is drawn at an exact anchor that geometry finds, at the rows it has and then one more, with
    // the logo as it is and then one size smaller, and then the same on the other side of the frame (a photograph across the top moved to the foot, one at the foot moved to the top),
    // before the foot's own windows and crops are tried.
    val topClean = topBase.all { it.platform <= PLATFORM_NONE && it.cut <= PRODUCT_TOLERANCE } && coverLoss(topBase) == null

    if ((across || footWindow) && !topClean && meter.pictureKind != PictureKind.PRODUCT) {
        // A candidate whose plate stands nearer a located product than the words' gap from the plate is kept aside: the first candidate that keeps its distance is taken, on either side, and where none does the
        // first of those kept aside is taken, with the distance told.
        val near = mutableListOf<StoryRowsChoice>()
        anchoredChoice(top, topRead, reads, given, topRead, disagreements, near)?.let { return it }

        val other = accepted.withStoryRows(null, atFoot = across, crop = null, logoScale = null, atTop = footWindow)

        if (other != null)
            anchoredChoice(other, topRead, reads, given, reads.of(other), disagreements, near)?.let { return it }

        near.firstOrNull()?.let { return it }
    }

    // A story the tall layout gives that is clean keeps its side, its crop and its logo on every side: the foot's windows and crops are tried only where the story as given is not clean. What a clean
    // story may still take is the rows the copy leaves it, in the last loop below, which is told by its own sentence and by no sentence about the foot.
    if ((across || footWindow) && !topClean) {
        val atFoot = across || accepted.plan.storyAtFoot
        val candidates = mutableListOf<FootCandidate>()
        val topLimit = topRead.limit

        // The platform share of a plan's story when its words keep their lines (a crop is built only for a window whose words keep them), else null;
        // the plan is a candidate when it also covers no product by more than the limit.
        fun consider(plan: AcceptedPlan?): Double? {
            val read = plan?.let { reads.of(it) }

            if (read == null || read.readings.isEmpty() || footLoss(topBase, read.readings) != null || footLimitLoss(topLimit, read.limit) != null)
                return null

            if (coverLoss(read.readings) == null && pictureLoss(topBase, read.readings) == null)
                candidates += FootCandidate(read.plan, read.readings)

            return read.readings.maxOf { it.platform }
        }

        // In a story the product comes before the headline's size: every window from 6 rows down is tried as it is and with every crop that a
        // single photograph may take, and of those that lose no line and keep the product out of the covered bands the one with the largest
        // headline wins; where none keeps it out, the one with the least of it under a band.
        for (rows in MAX_STORY_ROWS downTo given) {
            val plain = accepted.withStoryRows(rows.takeIf { it != given }, atFoot = atFoot, crop = null, logoScale = null, atTop = false)
            val platform = consider(plain)

            if (platform != null && meter.pictureKind != PictureKind.PRODUCT && platform > PLATFORM_NONE)
                for (crop in cropsToBuild(meter, rows))
                    consider(accepted.withStoryRows(rows.takeIf { it != given }, atFoot = atFoot, crop = crop, logoScale = null, atTop = false))
        }

        val clean = candidates.filter { it.platform <= PLATFORM_NONE && it.cut <= PRODUCT_TOLERANCE }
        val topPlatform = topBase.maxOf { it.platform }
        val clearest = candidates.filter { it.cut <= PRODUCT_TOLERANCE }.minByOrNull { it.platform }

        fun footChoice(chosen: FootCandidate): StoryRowsChoice {
            val rows = chosen.plan.plan.storyRows ?: given

            val note = if (chosen.platform <= PLATFORM_NONE) STORY_AT_FOOT_NOTE else
                "The story sets the photograph at the foot with the least of the product under the band the apps cover that a window and a crop allow: ${(chosen.platform * 100).toInt()} percent of it."

            return StoryRowsChoice(chosen.plan, LawStoryLine(given, rows, emptyMap(), headlineShareOf(topBase, chosen.readings), true, note))
        }

        clean.maxByOrNull { it.headline }?.let { return footChoice(it) }

        // No foot clears the product. A crop of the top window that does, with every required line kept, comes before a foot that leaves part of it under a band.
        if (across)
            topCropChoice(top, reads, topBase, topLimit, given)?.let { return it }

        clearest?.takeIf { it.platform < topPlatform - PLATFORM_NONE }?.let { return footChoice(it) }

        footNote = when {
            across -> "The story keeps its photograph at the top: at the foot the words would not keep their size, or the product would stand no clearer of the band the apps cover."
            else -> "The story keeps its window at the foot as it has it: no taller window or crop leaves the product clearer of the band the apps cover."
        }
    }

    productRowsChoice(top, topRead, reads, given, meter)?.let { return it }

    val start = top
    val base = topBase

    val refused = mutableMapOf<Int, String>()

    for (rows in MAX_STORY_ROWS downTo given + 1) {
        val candidate = start.withStoryRows(rows)

        if (candidate == null) {
            refused[rows] = "the plan with these rows does not compile"
            continue
        }

        val read = reads.of(candidate)
        val readings = read.readings
        val reason = lostAgainst(base, readings) ?: footLimitLoss(topRead.limit, read.limit) ?: deeperLoss(base, readings)

        if (reason == null)
            return StoryRowsChoice(candidate, LawStoryLine(given, rows, refused, headlineShareOf(base, readings), start.plan.storyAtFoot, footNote))

        refused[rows] = reason
    }

    return StoryRowsChoice(if (start.plan.storyRows == null) start else top, LawStoryLine(given, given, refused, 1.0, start.plan.storyAtFoot, footNote))
}

/**
 * True when the product of this reading stands under a band the apps cover, or is drawn under the size the picture rules need of it at the tall shape
 * (a reading that draws no product is neither).
 */
private fun WordsReading.productShort(): Boolean = platform > PLATFORM_NONE || (size > 0.0 && size < sizeFloor(AspectClass.TALL))

/**
 * The story of a product's cut-out over a full photograph, whose window the words leave too shallow for the product: the first row count above the derived
 * one at which the product stands whole below the band the apps cover at the size the picture rules need of it, with every line the top story keeps still
 * there (the headline's size is the price: the product comes before it) and nothing covered. It is tried only where the top story has the product under a
 * band or under that size; the headline's share is told in the sentence ([toldWithHeadline]). Null where no count gives all of it, and the rows are then
 * decided as they always were.
 */
private fun productRowsChoice(top: AcceptedPlan, topRead: Read, reads: StoryReads, given: Int, meter: WordsMeter): StoryRowsChoice? {
    if (meter.pictureKind != PictureKind.PRODUCT || !isWindowFull(top.plan.layouts.tall) || topRead.readings.none { it.productShort() })
        return null

    for (rows in given + 1..MAX_STORY_ROWS) {
        val candidate = top.withStoryRows(rows) ?: continue
        val read = reads.of(candidate)
        val readings = read.readings
        val whole = readings.isNotEmpty() && readings.none { it.productShort() }
        val kept = lostLine(topRead.readings, readings) == null && footLimitLoss(topRead.limit, read.limit) == null

        if (whole && kept && coverLoss(readings) == null && pictureLoss(topRead.readings, readings) == null) {
            val line = LawStoryLine(given, rows, emptyMap(), headlineShareOf(topRead.readings, readings), false, STORY_PRODUCT_ROWS_NOTE)

            return StoryRowsChoice(candidate, line)
        }
    }

    return null
}

/**
 * The first way a window of more rows ([candidate]) is worse than the one the story has ([base]) where the bands and the covers are concerned: more than 5 percent of a product covered by the layers
 * over the picture, badge included ([coverLoss]), a kind of picture finding the story as given lacks ([pictureLoss]), or more of a product under a band the apps cover than the story as given has.
 * A deeper window scales and centers the photograph again, so a product that stood clear can come to stand in a band or under the badge.
 */
private fun deeperLoss(base: List<WordsReading>, candidate: List<WordsReading>): String? {
    coverLoss(candidate)?.let { return it }
    pictureLoss(base, candidate)?.let { return it }

    val was = base.maxOfOrNull { it.platform } ?: 0.0
    val now = candidate.firstOrNull { it.platform > was + PLATFORM_NONE }

    return now?.let { "${it.key} has the product under a band the apps cover (${(it.platform * 100).toInt()} percent of it)" }
}

/** What the story adds when no candidate keeps the logo's plate at the words' gap from a located product: the plate stands nearer it than that. */
internal const val STORY_PLATE_NEAR_CLAUSE = "; the logo's plate stands nearer the product than the words keep from it, which no other candidate avoids."

/** What the story says when it sets its photograph at an exact anchor, at the rows it has, so that the product stands whole below the band the apps cover. */
internal const val STORY_ANCHOR_NOTE = "The story sets its photograph so that the product stands whole below the band the apps cover."

/** What the story says when it sets its photograph at an exact anchor in a window one row deeper. */
internal const val STORY_ANCHOR_DEEPER_NOTE = "The story sets its photograph one row deeper, so that the product stands whole below the band the apps cover."

/** What the story adds when it also draws its logo one size smaller, in place of the full stop. */
internal const val STORY_SMALLER_LOGO_CLAUSE = ", and draws its logo one size smaller so that it covers no product."

/** The scale of the logo's box at the story when it is drawn one size smaller: 0.8, as the engine's small logo is of a regular one (PlanSpecs.kt). */
internal const val STORY_LOGO_SCALE = 0.8

/** The first way the story [read] disagrees with what the geometry found, or null when it confirms it: no line lost, nothing covered over the limit, no new picture finding, the product clear of the bands and whole. */
private fun disagreement(topBase: List<WordsReading>, topLimit: List<WordsReading>, read: Read): String? = when {
    read.readings.isEmpty() -> "the story is not read"
    else -> footLoss(topBase, read.readings) ?: footLimitLoss(topLimit, read.limit) ?: coverLoss(read.readings) ?: pictureLoss(topBase, read.readings) ?: platformLoss(topBase, read.readings)
        ?: if (read.readings.maxOf { it.cut } > PRODUCT_TOLERANCE) "the product is cut" else null
}

/**
 * What the story says of a photograph the law set at an exact anchor: [atFoot] says where it stands now, [moved] that it crossed the frame to get there, [deeper] that it took one row
 * more and [smaller] that the logo was drawn one size smaller. The band the product stands clear of is the one on that side.
 */
internal fun anchorNote(atFoot: Boolean, moved: Boolean, deeper: Boolean, smaller: Boolean): String {
    val where = when {
        moved && atFoot -> "at the foot"
        moved -> "across the top"
        else -> null
    }

    val rows = if (deeper) "one row deeper" else null
    val clear = if (atFoot) "so that the product stands whole above the band the apps cover" else "so that the product stands whole below the band the apps cover"
    val head = listOfNotNull(where, rows).joinToString(", ")
    val sentence = "The story sets its photograph" + (if (head.isEmpty()) " " else " $head, ") + clear + "."

    return if (smaller) sentence.removeSuffix(".") + STORY_SMALLER_LOGO_CLAUSE else sentence
}

/**
 * The story with its photograph at an exact anchor of the photograph, found by geometry ([cleanAnchors]: no build) and confirmed by the meter before it is taken, on the side of the frame [base] lays it:
 * at the rows [base] has, the words untouched, with the logo as the tall layout draws it, then with the logo one size smaller ([STORY_LOGO_SCALE]); then one row more, refused when the words lose a line
 * ([footLoss]) or more than the longest copy may lose ([footLimitLoss]), in the same two ways. A [base] on the other side than the one the tall layout gives is held to those words rules at the rows it
 * has as well, against [baseline], the story as the tall layout gives it. The smaller logo is tried only where the logo stands over the photograph and is above small. Each way is given one
 * candidate, the nearest clean anchor at the least zoom that has one, so at most four are confirmed in a call (two row counts, two logos); each the meter refuses is told in [disagreements]. The geometry
 * models a window the mask does not clip (none, or a frame, which is the rectangle itself) and scenes whose product the picture rules judge for the cut, the mask and the cover alone: a clipped window
 * and a pack shot (whose margin to the window's edge the geometry does not count) are left to the paths they had. The smaller logo's layers are read from one build of the story with its scale, as the
 * engine draws them. [baseRead] is the reading of [base]. Null when none is found or confirmed.
 */
private fun anchoredChoice(
    base: AcceptedPlan,
    baseline: Read,
    reads: StoryReads,
    given: Int,
    baseRead: Read,
    disagreements: MutableList<String>,
    near: MutableList<StoryRowsChoice>
): StoryRowsChoice? {
    val meter = reads.meter
    val picture = base.plan.layouts.tall.picture ?: return null

    if (picture.mask in CLIPPING_MASKS || meter.pictures.none { it.facts.subject != null } || meter.pictures.any { it.facts.subject != null && it.facts.kind != PictureKind.SCENE })
        return null

    val focus = focusPointOf(picture.focus)
    val format = storyFrame
    val moved = base.plan.storyAtFoot || base.plan.storyAtTop
    val atFoot = base.plan.storyAtFoot || (!base.plan.storyAtTop && isWindowAtFoot(base.plan.layouts.tall))

    for (rows in given..minOf(MAX_STORY_ROWS, given + 1)) {
        val laid = if (rows == given) base else base.withStoryRows(rows, atFoot = base.plan.storyAtFoot, crop = null, logoScale = null, atTop = base.plan.storyAtTop) ?: continue
        val read = if (rows == given) baseRead else reads.of(laid)
        val wordsChecked = rows != given || moved

        if (read.readings.isEmpty() || (wordsChecked && (footLoss(baseline.readings, read.readings) != null || footLimitLoss(baseline.limit, read.limit) != null)))
            continue

        val over = (read.readings + read.limit).flatMap { it.over }.distinct()
        val overEach = overOfEach(read.readings + read.limit)
        val window = anchorPlaceOf(laid.template, format, over, overEach)?.window ?: continue
        val standsOver = over.filterIsInstance<Layer.Logo>().any { layer -> layerBox(layer).let { it.x < window.x + window.width && it.x + it.width > window.x && it.y < window.y + window.height && it.y + it.height > window.y } }
        val ways = listOf<Double?>(null) + listOfNotNull(STORY_LOGO_SCALE.takeIf { standsOver && base.plan.layouts.tall.logo.size != LogoSize.SMALL })

        for (scale in ways) {
            val shownRead = if (scale == null) read else base.withStoryRows(rows.takeIf { it != given }, atFoot = base.plan.storyAtFoot, crop = null, logoScale = scale, atTop = base.plan.storyAtTop)?.let { reads.of(it) } ?: continue
            val shown = if (scale == null) over else (shownRead.readings + shownRead.limit).flatMap { it.over }.distinct()
            val place = anchorPlaceOf(laid.template, format, shown, overOfEach(shownRead.readings + shownRead.limit)) ?: continue

            // One candidate for each way the story may be drawn: the meter that refuses it would refuse its neighbors for the same reason, so the reads are not spent on them.
            val anchor = ANCHOR_ZOOMS.firstNotNullOfOrNull { zoom -> cleanAnchors(meter.pictures, place, zoom, focus).firstOrNull() } ?: continue
            val plan = base.withStoryRows(rows.takeIf { it != given }, atFoot = base.plan.storyAtFoot, crop = anchor.cropWith(picture.focus), logoScale = scale, atTop = base.plan.storyAtTop) ?: continue
            val confirm = reads.of(plan)
            val reason = disagreement(baseline.readings, baseline.limit, confirm)

            if (reason == null) {
                val close = confirm.readings.any { it.plateNear }
                val note = anchorNote(atFoot, moved, rows != given, scale != null).let { if (close) it.removeSuffix(".") + STORY_PLATE_NEAR_CLAUSE else it }
                val choice = StoryRowsChoice(plan, LawStoryLine(given, rows, emptyMap(), headlineShareOf(baseline.readings, confirm.readings), base.plan.storyAtFoot, note))

                if (!close)
                    return choice

                near += choice
                continue
            }

            disagreements += "The geometry's anchor (${"%.2f".format(Locale.ROOT, anchor.focusX)}, ${"%.2f".format(Locale.ROOT, anchor.focusY)}) at zoom ${anchor.zoom} for $rows rows${if (scale == null) "" else " with the smaller logo"} was refused: $reason."
        }
    }

    return null
}

/** What the story says when it stands the photograph of a product's cut-out over its backdrop at the top of the frame. */
internal const val STORY_SPLIT_TOP_STEM = "The story stands its photograph at the top, so that the product stands on the ground of its backdrop"

/** What the story says when it stands the photograph of a product's cut-out over its backdrop at the top, before the size its headline took is told ([toldWithHeadline]). */
internal const val STORY_SPLIT_TOP_NOTE = STORY_SPLIT_TOP_STEM + "."

/** What [splitTopChoice] found: the story it takes, or the reason no story at the top is taken. */
private class SplitTop(val choice: StoryRowsChoice?, val why: String?)

/** Why a story at the top is not taken where the headline would be set smaller than in the story as the tall layout gives it. */
private const val SPLIT_TOP_HEADLINE = "at the top the headline would be set smaller than at the foot and under three quarters of its size"

/**
 * The story of a product's cut-out over its backdrop with the photograph at the top, its backdrop drawn to its own lower edge (the crop's anchor at the foot of the backdrop, its
 * named focus and zoom as the tall layout has them) so that the product, which stands on the floor of the window's clear part, stands on what the backdrop shows at its foot, as it does at every other size.
 * The rows tried are the largest count first, down to the rows the derived story has, and the first story is taken that loses no line at the campaign's copy that the story as the tall layout gives it keeps (a line only the longest copy would lose there does not decide), sets the headline no smaller than the top story does, covers no product by more than the picture rules allow and stands the product whole below the band the apps cover
 * at the head. The foot band keeps the ground. Where none stands the story is laid as it was, and [SplitTop.why] says why.
 */
private fun splitTopChoice(accepted: AcceptedPlan, reads: StoryReads, topRead: Read, given: Int, footWindow: Boolean, foot: List<WordsReading>?): SplitTop {
    val picture = accepted.plan.layouts.tall.picture ?: return SplitTop(null, null)
    val crop = StoryCrop(picture.focus, picture.zoom, focusPointOf(picture.focus).first, MAX_STORY_ANCHOR)
    val reasons = mutableMapOf<Int, String>()
    var best: FootCandidate? = null

    for (rows in MAX_STORY_ROWS downTo given) {
        val plan = accepted.withStoryRows(rows.takeIf { it != given }, atFoot = false, crop = crop, logoScale = null, atTop = footWindow)

        if (plan == null) {
            reasons[rows] = "the plan with these rows does not compile"
            continue
        }

        val read = reads.of(plan)

        if (read.readings.isEmpty()) {
            reasons[rows] = "the story is not read"
            continue
        }

        // The top never costs the headline more than the story it replaces does, and never more than a quarter.
        val smaller = topRead.readings.any { was ->
            val least = min(was.headline * SPLIT_TOP_HEADLINE_KEEP, foot?.firstOrNull { it.key == was.key }?.headline ?: Double.MAX_VALUE)

            read.readings.firstOrNull { it.key == was.key }?.let { it.headline < least - HEADLINE_TOLERANCE } == true
        }
        // The top costs the words no line at the campaign's own copy against the story as the tall layout gives it. A line that only the longest copy loses there does not decide: the words table names it.
        val lost = lostLine(topRead.readings, read.readings)

        if (lost != null || smaller) {
            reasons[rows] = if (lost != null) "at the top the words would lose a line" else SPLIT_TOP_HEADLINE
            continue
        }

        if (coverLoss(read.readings) != null || pictureLoss(topRead.readings, read.readings) != null) {
            reasons[rows] = "at the top the product would be covered"
            continue
        }

        val candidate = FootCandidate(plan, read.readings)

        if (candidate.platform > PLATFORM_NONE || candidate.cut > PRODUCT_TOLERANCE) {
            reasons[rows] = "at the top the product would stand under the band the apps cover"
            continue
        }

        // The largest headline wins, and at the same headline the story with the most rows, which is tried first.
        if (best == null || candidate.headline > best.headline + HEADLINE_TOLERANCE) {
            best?.let { reasons[it.plan.plan.storyRows ?: given] = "its headline is set smaller than at a window of fewer rows" }
            best = candidate
        } else
            reasons[rows] = "its headline is set no larger than at a window of more rows"
    }

    best?.let { chosen ->
        val rows = chosen.plan.plan.storyRows ?: given
        val refused = reasons.filterKeys { it > rows }

        return SplitTop(StoryRowsChoice(chosen.plan, LawStoryLine(given, rows, refused, headlineShareOf(topRead.readings, chosen.readings), false, STORY_SPLIT_TOP_NOTE)), null)
    }

    return SplitTop(null, if (SPLIT_TOP_HEADLINE in reasons.values) SPLIT_TOP_HEADLINE else reasons.values.firstOrNull())
}

/** The first line the story [candidate] leaves out or squeezes that [base] keeps, or a size it does not build; null when it keeps every line. */
private fun lostLine(base: List<WordsReading>, candidate: List<WordsReading>): String? {
    for (was in base) {
        val reading = candidate.firstOrNull { it.key == was.key } ?: return "${was.key} is not built"
        val added = reading.leftOut - was.leftOut

        if (added.isNotEmpty())
            return "${was.key} has ${added.first()}"
    }

    return null
}

/** The layers over each picture's product, in the order of the pictures the geometry reads: each picture's own document draws its own plate, badge and riders over it, at the sizes of [readings]. */
private fun overOfEach(readings: List<WordsReading>): List<List<Layer>> {
    val count = readings.maxOfOrNull { it.overByPicture.size } ?: 0

    return (0 until count).map { index -> readings.flatMap { it.overByPicture.getOrNull(index).orEmpty() }.distinct() }
}

/** The masks that cut the corners of the picture's window away, which the geometry does not model: the rest draw the whole rectangle. */
private val CLIPPING_MASKS = setOf(PictureMask.ELLIPSE, PictureMask.ARCH, PictureMask.ARCH_OUTLINED, PictureMask.CIRCLE, PictureMask.CIRCLE_OUTLINED)

/**
 * The story with its photograph across the top and a crop of that window of its own that stands the product below the band the apps cover at the head: of the
 * best two crops of each window ([rankedStoryCrops], the geometry the foot is ranked by), built and read to confirm, those that keep every required line of the
 * campaign's copy ([footLoss]: the product comes before the headline's size) and at the limit copy only the optional lines ([footLimitLoss]), cover no product
 * ([coverLoss]) and clear the band with the product whole, the one with the
 * largest headline. Null for a cut-out product, which stands clear already, for a top story that stands clear, and when no crop clears it. [top] is the story as the
 * tall layout derives it, with none of the four fields set.
 */
private fun topCropChoice(top: AcceptedPlan, reads: StoryReads, topBase: List<WordsReading>, topLimit: List<WordsReading>, given: Int): StoryRowsChoice? {
    val meter = reads.meter

    if (meter.pictureKind == PictureKind.PRODUCT || topBase.maxOf { it.platform } <= PLATFORM_NONE)
        return null

    val clear = mutableListOf<FootCandidate>()

    // The rows the top window may take are the given ones and one more: a taller window costs the words room they have none to spare of, and each count read is a build.
    for (rows in minOf(MAX_STORY_ROWS, given + 1) downTo given) {
        for (crop in cropsToBuild(meter, rows, atFoot = false)) {
            val plan = top.withStoryRows(rows.takeIf { it != given }, atFoot = false, crop = crop) ?: continue
            val read = reads.of(plan)

            if (read.readings.isNotEmpty() && footLoss(topBase, read.readings) == null && footLimitLoss(topLimit, read.limit) == null && coverLoss(read.readings) == null &&
                pictureLoss(topBase, read.readings) == null
            )
                clear += FootCandidate(plan, read.readings)
        }
    }

    val best = clear.filter { it.platform <= PLATFORM_NONE && it.cut <= PRODUCT_TOLERANCE }.maxByOrNull { it.headline } ?: return null

    return StoryRowsChoice(best.plan, LawStoryLine(given, best.plan.plan.storyRows ?: given, emptyMap(), headlineShareOf(topBase, best.readings), false, STORY_TOP_CROP_NOTE))
}

/** How many of the best-ranked crops of a window the fit builds and reads to confirm. */
private const val CROPS_CONFIRMED = 2

/** The story format's frame and covered bands, which the geometry ranks the crops against. */
private val storyFrame by lazy { builtInFormats().first { it.id == "story" } }

/** The crops to build for the story with [rows] rows, its photograph at the foot or across the top: the best two by arithmetic ([rankedStoryCrops]). */
private fun cropsToBuild(meter: WordsMeter, rows: Int, atFoot: Boolean = true): List<StoryCrop> {
    val format = storyFrame
    val safe = safeAreaOf(format)
    val height = format.height.toDouble()
    val window = Box(0.0, if (atFoot) height * (GRID - rows) / GRID else 0.0, format.width.toDouble(), height * rows / GRID)

    // each band is read grown by the air a product keeps from its line (the floor the logo's plate keeps)
    val air = plateEdgeFloor(minOf(format.width, format.height).toDouble())

    return rankedStoryCrops(meter.pictures, window, height, safe.top + air, safe.bottom + air).take(CROPS_CONFIRMED).map { it.crop }
}
