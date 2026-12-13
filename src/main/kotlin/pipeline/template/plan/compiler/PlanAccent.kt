package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.render.text.SCRIPT_FAMILY
import io.github.clacy44.creative.pipeline.template.AccentSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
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

/** The weight the bundled script face is set in: it has one. */
private const val SCRIPT_WEIGHT = 400

/**
 * The face a word accent is set in, from the art direction's accent face: null for the headline's own (same); the
 * brand's text face, at the weight [weight] of the headline, for text; the bundled script face for script.
 */
internal fun accentFont(face: AccentFace, weight: Int): FontRef? = when (face) {
    AccentFace.SAME -> null
    AccentFace.TEXT -> FontRef("brand:text", weight)
    AccentFace.SCRIPT -> FontRef(SCRIPT_FAMILY, SCRIPT_WEIGHT)
}

/**
 * [layout] with its headline asking for [accent]; [layout] itself, unchanged, for NONE. The engine decides at every
 * size whether the color shows. A word accent (FIRST_WORD, LAST_WORD) is set in [face] as well; a line accent has no
 * second face.
 */
internal fun withHeadlineAccent(layout: ClassLayout, accent: HeadlineAccent, face: AccentFace = AccentFace.SAME): ClassLayout {
    val (line, target) = when (accent) {
        HeadlineAccent.NONE -> return layout
        HeadlineAccent.FIRST_LINE -> AccentLine.FIRST to AccentTarget.LINE
        HeadlineAccent.MIDDLE_LINE -> AccentLine.MIDDLE to AccentTarget.LINE
        HeadlineAccent.LAST_LINE -> AccentLine.LAST to AccentTarget.LINE
        HeadlineAccent.FIRST_WORD -> AccentLine.FIRST to AccentTarget.FIRST_WORD
        HeadlineAccent.LAST_WORD -> AccentLine.LAST to AccentTarget.LAST_WORD
    }

    val stacks = layout.stacks.map { stack ->
        val items = stack.items.map { item ->
            val on = if (item.slot == "headline") groundOfWords(item.style.color) else null
            val font = if (target == AccentTarget.LINE) null else accentFont(face, item.style.weight)

            if (on == null) item else item.copy(style = item.style.copy(accent = AccentSpec(line, accentColors, on, target, font)))
        }
        stack.copy(items = items)
    }

    return layout.copy(stacks = stacks)
}
