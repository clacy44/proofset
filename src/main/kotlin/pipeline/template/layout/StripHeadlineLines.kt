package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.template.ItemSpec
import kotlin.math.min

/** The smallest size, as a share of the strip's height, at which the headline of a strip is set on one line: 25 px at 90 px, 14 px at 50 px. */
internal const val STRIP_ONE_LINE = 0.28

/** What a strip says when it sets its headline in the family's case: the set's case does not fit these words. */
internal const val STRIP_FAMILY_NOTE = "the strip sets its headline in the family's case: the set's case does not fit these words"

/** What a strip says when it sets its headline in the set's capitals in one face, with no second face, script word or plate. */
internal const val STRIP_PLAIN_NOTE = "the strip sets its headline in the set's capitals in one face: the set's type contrast does not fit these words"

/** Why a slot is left out of a strip so that its headline keeps one line. */
internal const val ONE_LINE_REASON = "the strip keeps its headline on one line"

/** The slots a strip leaves out, in this order, so that its headline is set on one line before it is allowed a second. */
internal val stripLeaveOut = listOf("eyebrow", "subheadline")

/** This item with at most [lines] lines for its text: the same item back when it already has no more. */
internal fun ItemSpec.keptToLines(lines: Int): ItemSpec = if (style.maxLines <= lines) this else copy(style = style.copy(maxLines = min(style.maxLines, lines)))
