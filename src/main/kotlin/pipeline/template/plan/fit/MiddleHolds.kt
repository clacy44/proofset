package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import kotlin.math.abs

/** The artboard's height is cut into this many rows. */
private const val ROWS = 12

/**
 * Whether the words of [template] stand in the middle of the rows between the window and the foot of the frame at every size of [shape] among [formats], as the build the plan reads draws them: the
 * ground from the window's foot to the first line of words and the ground from the last line (the legal line included, where it follows the button) to the frame's foot differ by one row, a twelfth of
 * the artboard's height, or less. A size that does not build, has no window or has no words does not hold it, and a class with no size does not either. The sentence [MIDDLE_SENTENCE] is told only
 * where this holds, because the legal line follows the button up (the build's StackFollow.kt) and the free rows then lie under it and not between it and the words.
 */
internal fun middleHolds(
    template: Template,
    shape: AspectClass,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): Boolean {
    val sizes = formats.filter { layoutClassOf(template, it) == shape }
    val shown = content.heroedBy(pictures)

    return sizes.isNotEmpty() && sizes.all { format ->
        val built = buildDocument(template, format, shown, tokens, fonts) as? BuildResult.Built

        gapsHold(built?.document?.gapsAroundWords(), format.height.toDouble())
    }
}

/** Whether the two [gaps] (the ground above the words and under them, in px) differ by one row of a frame [height] px high, or less; absent gaps do not hold. */
internal fun gapsHold(gaps: Pair<Double, Double>?, height: Double): Boolean = gaps != null && abs(gaps.first - gaps.second) <= height / ROWS

/** The ground above the first line of words under the photograph's window, and the ground under the last line to the frame's foot, in px; null where the document has no window or no words. */
internal fun CreativeDocument.gapsAroundWords(): Pair<Double, Double>? {
    val window = layers.filterIsInstance<Layer.Image>().firstOrNull { it.visible && (it.slot == "hero" || it.slot == "backdrop") } ?: return null
    val words = layers.filter { (it is Layer.Text || it is Layer.Cta) && it.slot != null && it.visible && it.y >= window.y + window.height - 1.0 }

    if (words.isEmpty())
        return null

    return words.minOf { it.y } - (window.y + window.height) to artboard.height - words.maxOf { it.y + it.height }
}
