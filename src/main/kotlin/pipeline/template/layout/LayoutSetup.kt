package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.Template

/**
 * What the engine builds at one format, decided in one place ([layoutSetupOf]): the [template] it lays out, the [format]
 * it lays that out at, the part of the real artboard that layout is built for ([artboard]), and whether the result is
 * carried into the real frame from a virtual one ([virtual], StoryFrame.kt).
 */
internal class LayoutSetup(
    val template: Template,
    val format: Format,
    val artboard: Box,
    val virtual: Boolean
)

/**
 * What the engine builds at [format] for [template]:
 * - a template with a story, at a format with a safe area of its own that is a tall size: the real frame, with the
 *   story's layout in the tall class's place;
 * - any other template that takes the virtual frame, at a format with a safe area of its own: the virtual frame
 *   ([virtualFormatOf]), laid out as the square-class size that remains once the covered bands are cut off;
 * - everything else: the template and the format as they are.
 * Every place that needs to know what is drawn at a size (the engine, the class a size is laid out as, the artboard a
 * layout is measured against, the picture window's shape and crop) reads this one answer.
 */
internal fun layoutSetupOf(template: Template, format: Format): LayoutSetup {
    val real = Box(
        x = 0.0,
        y = 0.0,
        width = format.width.toDouble(),
        height = format.height.toDouble()
    )
    val safeArea = format.safeArea
    val story = template.story

    if (safeArea == null)
        return LayoutSetup(template, format, real, virtual = false)

    if (story != null && aspectClassOf(format) == AspectClass.TALL)
        return LayoutSetup(template.copy(layouts = template.layouts + (AspectClass.TALL to story)), format, real, virtual = false)

    if (!template.virtualFrame)
        return LayoutSetup(template, format, real, virtual = false)

    val virtualFormat = virtualFormatOf(format) ?: return LayoutSetup(template, format, real, virtual = true)
    val inside = Box(
        x = 0.0,
        y = safeArea.top,
        width = virtualFormat.width.toDouble(),
        height = virtualFormat.height.toDouble()
    )

    return LayoutSetup(template, virtualFormat, inside, virtual = true)
}
