package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.template.AccentSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.Role

/**
 * The colors a headline's accent line may take, in the order the engine tries them: the brand's accent, then its
 * secondary color (HeadlineAccent.kt).
 */
internal val accentColors: List<String> = listOf(brand(Role.ACCENT), brand(Role.SECONDARY))

/**
 * The color the words of a template item sit on, read back from the color the compiler gave them: the inverse of
 * textColorOn (PlanCompiler.kt) and of textOn (PlanBanner.kt). Null for a color neither gives; such an item gets no
 * accent.
 */
internal fun groundOfWords(textColor: String): String? = when (textColor) {
    "brand:onPrimary" -> "brand:primary"
    "brand:onAccent" -> "brand:accent"
    "brand:ink" -> "brand:surface"
    "brand:surface" -> "brand:ink"
    else -> null
}

/**
 * [layout] with its headline asking for [accent]; [layout] itself, unchanged, for NONE. The engine decides at every
 * size whether the color shows.
 */
internal fun withHeadlineAccent(layout: ClassLayout, accent: HeadlineAccent): ClassLayout {
    val line = when (accent) {
        HeadlineAccent.NONE -> return layout
        HeadlineAccent.FIRST_LINE -> AccentLine.FIRST
        HeadlineAccent.LAST_LINE -> AccentLine.LAST
    }

    val stacks = layout.stacks.map { stack ->
        val items = stack.items.map { item ->
            val on = if (item.slot == "headline") groundOfWords(item.style.color) else null

            if (on == null) item else item.copy(style = item.style.copy(accent = AccentSpec(line, accentColors, on)))
        }
        stack.copy(items = items)
    }

    return layout.copy(stacks = stacks)
}
