package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.evaluateLength

/** The slots of the landscape whose size keeps the square's share: the button and the small text. */
private val floored = setOf("cta", "eyebrow", "subheadline")

/**
 * [landscape] with the minimum size of its button, eyebrow and subheadline raised to the maximum size of the same slot in
 * [square], measured at the first built-in landscape size, so that the stack fit of a short artboard cannot set the button
 * and the small text smaller than the square sets them. Only a slot whose minimum is under the square's maximum changes: its
 * minimum becomes the square's maximum, and its maximum the larger of the two.
 */
internal fun withSquareFloor(landscape: ClassLayout, square: ClassLayout): ClassLayout {
    val nominal = builtInFormats().first { aspectClassOf(it) == AspectClass.LANDSCAPE }
    val squareItems = square.stacks.flatMap { it.items }.filter { it.slot in floored }.associateBy { it.slot }

    fun px(length: String): Double = evaluateLength(length, nominal.width.toDouble(), nominal.height.toDouble())

    fun raised(item: ItemSpec): ItemSpec {
        val style = squareItems[item.slot]?.style ?: return item

        if (px(style.maxSize) <= px(item.style.minSize))
            return item

        val larger = if (px(item.style.maxSize) >= px(style.maxSize)) item.style.maxSize else style.maxSize

        return item.copy(style = item.style.copy(minSize = style.maxSize, maxSize = larger))
    }

    return landscape.copy(stacks = landscape.stacks.map { stack -> stack.copy(items = stack.items.map(::raised)) })
}

/**
 * [template] with the floor of [withSquareFloor] written into its landscape layout, for a directed template laid out at a
 * landscape class size; null for any other template or size, and when the floor changes nothing. Whether the floored layout
 * is the one that is drawn is decided where the copy is known ([floorDecided]).
 */
internal fun flooredAt(template: Template, format: Format): Template? {
    val built = layoutSetupOf(template, format).format

    if (!template.directed || aspectClassOf(built) != AspectClass.LANDSCAPE)
        return null

    val landscape = template.layouts[AspectClass.LANDSCAPE] ?: return null
    val square = template.layouts[AspectClass.SQUARE] ?: return null
    val raised = withSquareFloor(landscape, square)

    return if (raised == landscape) null else template.copy(layouts = template.layouts + (AspectClass.LANDSCAPE to raised))
}
