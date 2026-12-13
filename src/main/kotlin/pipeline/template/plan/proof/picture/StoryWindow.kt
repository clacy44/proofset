package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.compiler.box
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID

/** The box a photograph's window has when it is the whole frame, as the plan compiler writes it. */
private val fullFrameWindow = box(Area(0, 0, GRID, GRID))

/** What the sentence about a product's size asks of the model where the window is a story's whole frame: the words, which the direction sets, take less of it. */
internal const val STORY_SIZE_ADVICE = "the photograph already fills the frame, so the words must take less of it: use a smaller headline type"

/**
 * True when [format] is a story (a format with a safe area of its own) that [template] lays out with a story of its own, and the photograph's window at the
 * tall class is the whole frame: the story's window then is the studio's to size, and nothing a direction says moves it.
 */
internal fun isFullStory(template: Template, format: Format): Boolean {
    val window = template.layouts[AspectClass.TALL]?.hero?.box ?: return false

    return format.safeArea != null && template.story != null && window.copy(aspect = null) == fullFrameWindow
}
