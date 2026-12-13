package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.FamilyType
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.LengthTerm
import io.github.clacy44.creative.pipeline.template.LengthUnit
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.StrokeSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.TextStyleSpec
import io.github.clacy44.creative.pipeline.template.parseLength
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * [layout], a compiled shape or a banner layout of [shape], with the type of its eyebrow, headline and button and the
 * width of the lines it draws restyled as [typeSet] says; [layout] itself, the same object, for classic. [shape] picks
 * the size factors; without it the sizes keep the family's. The subheadline and the legal line are the family's in
 * every set. In the skyscraper the eyebrow keeps the set's weight and case but no tracking, because tracked capitals of
 * a 15-letter eyebrow do not fit the 106 px column at the 9 px floor. Apply it once to a layout: sizes and spaces
 * change each time. A line that is already a hairline is left as it is.
 */
internal fun withTypeSet(layout: ClassLayout, typeSet: TypeSet, shape: AspectClass? = null): ClassLayout {
    val style = typeSetStyles[typeSet] ?: return layout
    val factor = shape?.let { typeSetFactors[typeSet]?.get(it) } ?: unchanged

    val hero = layout.hero?.let {
        val stroke = it.stroke?.withWidth(OUTLINE_WIDTH, style.line(OUTLINE_WIDTH))
        it.copy(stroke = stroke)
    }

    return layout.copy(
        shapes = layout.shapes.map { it.withLines(style) },
        hero = hero,
        stacks = layout.stacks.map { stack ->
            stack.copy(items = stack.items.map { it.withType(style, factor, shape) })
        }
    )
}

/** [length] with [extra] units more: the same length back for none. */
private fun widened(length: String, extra: Double): String =
    if (extra == 0.0) length else lengthOf(parseLength(length).terms + LengthTerm(extra, LengthUnit.U))

/** This shape with its stroke, if it has one, drawn in the line width of [style]. */
private fun ShapeSpec.withLines(style: TypeSetStyle) = copy(
    stroke = stroke?.withWidth(RING_WIDTH, style.line(RING_WIDTH))
)

/**
 * This stroke with [to] as its width where its width is [from]; any other width is a line the set does not own and
 * stays.
 */
private fun StrokeSpec.withWidth(from: String, to: String) = if (width == from) copy(width = to) else this

/**
 * This item with the type of [style] for its slot (eyebrow, headline, button), sized by [factor] in [shape]; any other
 * slot is returned as it is.
 */
private fun ItemSpec.withType(style: TypeSetStyle, factor: SizeFactor, shape: AspectClass?): ItemSpec = when (slot) {
    "eyebrow" -> {
        val eyebrow = if (shape == AspectClass.SKYSCRAPER) style.eyebrow.copy(tracking = 0.0) else style.eyebrow

        copy(style = this.style.restyled(eyebrow, factor.eyebrow))
    }
    "headline" -> {
        val type = if (shape == AspectClass.STRIP) style.headline.inStrip() else style.headline

        // The strip also carries the family's own type, which its last try falls back to when the set's case does not fit the words.
        val family = if (shape == AspectClass.STRIP) FamilyType(gapBefore, this.style.restyled(style.headline.weightOnly(), factor.headline)) else null

        copy(
            gapBefore = widened(gapBefore, type.gap * headlineShare(this.style.maxSize, this.style.headroom)),
            style = this.style.restyled(type, factor.headline),
            familyType = family
        )
    }
    "cta" -> copy(style = this.style.restyled(style.button, 1.0))
    else -> this
}

/**
 * This text style with the face, weight, case, tracking and line height of [type] where it sets them, and both of its
 * sizes scaled by [factor] (the largest also by the scale of [type]).
 */
private fun TextStyleSpec.restyled(type: SlotType, factor: Double) = copy(
    font = type.font ?: font,
    weight = type.weight ?: weight,
    transform = type.transform ?: transform,
    letterSpacing = type.tracking ?: letterSpacing,
    lineHeight = type.lineHeight ?: lineHeight,
    maxSize = scaled(maxSize, factor * type.scale),
    minSize = scaled(minSize, factor)
)

/** [template] with every layout restyled as [typeSet] in its own shape; [template] itself for classic. */
internal fun typedTemplate(template: Template, typeSet: TypeSet): Template {
    if (typeSet == TypeSet.CLASSIC)
        return template

    val layouts = template.layouts.mapValues { (shape, layout) -> withTypeSet(layout, typeSet, shape) }

    return template.copy(layouts = layouts)
}

private val numberPattern = Regex("-?[0-9]+(\\.[0-9]+)?")

/** A problem sentence with its numbers taken out, so that the same fault found in two proofs reads the same. */
private fun faultOf(problem: String): String = problem.replace(numberPattern, "N")

/**
 * The type sets whose type fits the campaign's own words on the family's standard design [base]: the design is proved
 * in each set (every size, every language, the campaign's words and copy at the limits) and a set is kept when its
 * proof finds no fault that the proof of [base] in the family's own type does not already find: a fault the family has
 * in every set (a wide logo at the smallest size, say) is not the set's doing. Classic is always kept, as it is the
 * family's own type. The proofs run side by side (one to two seconds, measured on the gallery brands) and the answer
 * keeps the order of [TypeSet.entries].
 */
suspend fun provedTypeSets(base: Template, campaign: ProofCampaign): List<TypeSet> = coroutineScope {
    val own = async(Dispatchers.Default) { proveTemplate(base, campaign).problems.map(::faultOf).toSet() }
    val proofs = (TypeSet.entries - TypeSet.CLASSIC).associateWith { typeSet ->
        async(Dispatchers.Default) { proveTemplate(typedTemplate(base, typeSet), campaign) }
    }
    val familyFaults = own.await()

    TypeSet.entries.filter { typeSet ->
        typeSet == TypeSet.CLASSIC || proofs.getValue(typeSet).await().problems.all { faultOf(it) in familyFaults }
    }
}
