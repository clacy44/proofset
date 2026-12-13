package io.github.clacy44.creative.pipeline.template.plan.richness

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.builtFor
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The share of the richness that is the mean of the sizes' scores. */
internal const val MEAN_SHARE = 0.5

/** The share of the richness that is the score of the weakest class, so that a bare class halves the score. */
internal const val WEAKEST_SHARE = 0.5

private const val ROUNDING = 1000.0

/**
 * How rich a design is: [richness] from 0 to 1, rounded to
 * three decimals; [standard], the richness of the built-in plan of the same plan type, built with the same sizes,
 * content, tokens and fonts; [gain], richness less standard, which is what selection, the look-repair guard and the
 * density bands read; [classes], the mean score of the sizes of each class that has a size; [terms], the mean of each of
 * the five terms over every size.
 */
class PlanRichness(
    val richness: Double,
    val standard: Double,
    val gain: Double,
    val classes: Map<AspectClass, Double>,
    val terms: Map<RichnessTerm, Double>
)

/** The richness of one design before it is set against its standard: what [richnessOfSizes] combines the sizes into. */
internal class SizedRichness(
    val richness: Double,
    val classes: Map<AspectClass, Double>,
    val terms: Map<RichnessTerm, Double>
)

/**
 * The richness of [accepted], built at every format of [formats] with [content], [tokens] and [fonts], and its gain
 * over the standard design of its plan type, the built-in plan of that type scored the same way. The mean of the sizes'
 * scores and the score of the weakest class count half each, so that a design rich in the square and bare in the strips
 * is not rich. A size that does not build scores 0. [content] must carry the picture, as the proof's does. Nothing is
 * rendered to pixels: every term is box and shape geometry. Builds on the default dispatcher, one size at a time, and
 * stops between two builds when the caller is cancelled. The standard is scored here, so that this is 34 builds of
 * the sizes; a caller that scores many designs of one plan type scores the standard once ([standardRichnessOf]) and
 * passes it to the other [richnessOf].
 */
suspend fun richnessOf(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): PlanRichness {
    val standard = standardRichnessOf(planTypeWord(accepted.plan.type), formats, content, tokens, fonts)

    return richnessOf(accepted, formats, content, tokens, fonts, standard)
}

/**
 * The richness of [accepted] as [richnessOf] gives it, with the [standard] of its plan type already known
 * ([standardRichnessOf]): one scoring is one build for each of [formats].
 */
suspend fun richnessOf(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    standard: Double
): PlanRichness = withContext(Dispatchers.Default) {
    val own = sizedRichnessOf(accepted.template, accepted.plan, formats, content, tokens, fonts)

    PlanRichness(
        richness = own.richness,
        standard = standard,
        gain = ((own.richness - standard) * ROUNDING).roundToInt() / ROUNDING,
        classes = own.classes,
        terms = own.terms
    )
}

/**
 * The richness of the standard design of the plan type named [planType] (the built-in plan of that type), built at every
 * format of [formats] with [content], [tokens] and [fonts]: the same for every design of that plan type scored with the
 * same sizes, content, tokens and fonts, so a job that scores several designs needs it once.
 */
suspend fun standardRichnessOf(
    planType: String,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): Double = withContext(Dispatchers.Default) {
    val standard = standardOf(planType)

    sizedRichnessOf(standard.template, standard.plan, formats, content, tokens, fonts).richness
}

/** The standard design of the plan type named [family]: its built-in plan, compiled. */
private fun standardOf(family: String): AcceptedPlan {
    val plan = checkNotNull(builtInPlan(family)) { "there is no built-in plan of the family $family" }

    val template = when (val compiled = compilePlan(plan, "standard-$family")) {
        is PlanResult.Ok -> compiled.value
        is PlanResult.Refused -> {
            error("the built-in plan of $family does not compile: ${compiled.problems.joinToString(" ")}")
        }
    }

    return AcceptedPlan(plan, template)
}

/** [plan] built from [template] at every format of [formats] and scored, one size at a time. */
private suspend fun CoroutineScope.sizedRichnessOf(
    template: Template,
    plan: LayoutPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): SizedRichness {
    val sizes = formats.map { format ->
        ensureActive()

        val shape = layoutClassOf(template, format)
        val document = builtFor(template, format, content, tokens, fonts)
        val where = "${format.name} ${format.width}x${format.height}"
        val artboard = layoutArtboardOf(template, format)

        shape to (document?.let { sizeRichnessOf(it, plan, shape, where, artboard) } ?: UNBUILT_SIZE)
    }

    return richnessOfSizes(sizes)
}

/**
 * The richness of a design whose sizes scored [sizes], each with the class it belongs to: half the mean over all sizes
 * and half the lowest mean of a class. No sizes score 0.
 */
internal fun richnessOfSizes(sizes: List<Pair<AspectClass, SizeRichness>>): SizedRichness {
    val byClass = sizes.groupBy({ it.first }, { it.second })
    val classes = AspectClass.entries.filter { it in byClass }.associateWith { shape ->
        byClass.getValue(shape).map { it.value }.average()
    }
    val terms = RichnessTerm.entries.associateWith { term ->
        if (sizes.isEmpty()) 0.0 else sizes.map { it.second.terms.getValue(term) }.average()
    }
    val mean = if (sizes.isEmpty()) 0.0 else sizes.map { it.second.value }.average()
    val weakest = classes.values.minOrNull() ?: 0.0

    return SizedRichness(
        richness = ((MEAN_SHARE * mean + WEAKEST_SHARE * weakest) * ROUNDING).roundToInt() / ROUNDING,
        classes = classes,
        terms = terms
    )
}
