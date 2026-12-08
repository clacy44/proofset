package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.document.AccentLine
import io.github.clacy44.creative.pipeline.template.AccentSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout

/**
 * The colours a headline's accent line may take, in the order the engine tries them: the brand's accent, then its
 * secondary colour (HeadlineAccent.kt).
 */
internal val accentColours: List<String> = listOf(brand(Role.ACCENT), brand(Role.SECONDARY))

/**
 * The colour the words of a template item sit on, read back from the colour the compiler gave them: the inverse of
 * textColour (PlanCompiler.kt) and of textOn (PlanBanner.kt). Null for a colour neither gives; such an item gets no
 * accent.
 */
internal fun groundOfWords(textColour: String): String? = when (textColour) {
    "brand:onPrimary" -> "brand:primary"
    "brand:onAccent" -> "brand:accent"
    "brand:ink" -> "brand:surface"
    "brand:surface" -> "brand:ink"
    else -> null
}

/**
 * [layout] with its headline asking for [accent]; [layout] itself, unchanged, for NONE. The engine decides at every
 * size whether the colour shows.
 */
internal fun withHeadlineAccent(layout: ClassLayout, accent: HeadlineAccent): ClassLayout {
    val line = when (accent) {
        HeadlineAccent.NONE -> return layout
        HeadlineAccent.FIRST_LINE -> AccentLine.FIRST
        HeadlineAccent.LAST_LINE -> AccentLine.LAST
    }
    return layout.copy(stacks = layout.stacks.map { stack ->
        stack.copy(items = stack.items.map { item ->
            val on = if (item.slot == "headline") groundOfWords(item.style.color) else null
            if (on == null) item else item.copy(style = item.style.copy(accent = AccentSpec(line, accentColours, on)))
        })
    })
}
