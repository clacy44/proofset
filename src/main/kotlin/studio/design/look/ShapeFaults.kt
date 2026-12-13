package io.github.clacy44.creative.studio.design.look

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/**
 * One fault the studio found in an answer, filed under the [shape] that has to mend it: null for a fault of the plan as
 * a whole (its name, its idea, its family). Every stage of the judging gives its faults in this form, so that a shape
 * that has none of them from any stage can be kept as it is (see [keptShapes]).
 */
internal class Fault(
    val shape: AspectClass?,
    val sentence: String
)

/** The two banner classes, which are no shape of the plan: a plan writes them only in its banners, and the family draws them else. */
private val bannerClasses = listOf(AspectClass.WIDE, AspectClass.STRIP)

/**
 * The shape a sentence of the rules, the concept, the picture rules or the look is about: its first word, when that is
 * the word of a shape or of a banner class. A sentence of the picture rules at a banner ("strip picture (...)", "strip logo
 * plate (...)", "wide picture (...)") is filed under that banner class, which is how the fall-back to the family's banner
 * finds it (BannerFallback.kt). Null for a sentence about the plan as a whole.
 */
internal fun shapeOfSentence(sentence: String): AspectClass? =
    (planShapes + bannerClasses).firstOrNull { sentence.startsWith(it.word + " ") || sentence.startsWith(it.word + ":") }

/** [sentences] as faults, each filed under the shape its first word names. */
internal fun faultsOf(sentences: List<String>): List<Fault> = sentences.map { Fault(shapeOfSentence(it), it) }

/**
 * True for a sentence about the plan's name or idea: faults the model mends in those words and that leave every shape
 * as judged.
 */
private fun String.isNameOrIdea() = startsWith("name:") || startsWith("idea:")

/**
 * The faults of the written rules in [plan], every shape judged on its own. [checkPlan] stops after the bounds of the
 * numbers when any is wrong, so that one wrong number hides the other shapes' faults; here the rules are asked about
 * each shape with the other four replaced by the family's own known-good layouts, so that every shape's rules are
 * judged whatever the others hold. Nothing is reported twice, and a sentence that [checkPlan] gives for the plan and
 * the shapes do not is kept.
 */
internal fun rulesFaults(plan: LayoutPlan): List<Fault> {
    val whole = checkPlan(plan)

    if (whole.isEmpty())
        return emptyList()

    val base = builtInPlan(planTypeWord(plan.type)) ?: return faultsOf(whole)
    val own = base.copy(name = plan.name, idea = plan.idea)
    val named = checkPlan(own).filter { shapeOfSentence(it) == null }
    val byShape = planShapes.flatMap { shape ->
        val layout = plan.layouts[shape] ?: return@flatMap emptyList()
        val mixed = own.copy(name = base.name, idea = base.idea, layouts = base.layouts.replacing(shape, layout))

        checkPlan(mixed).filter { shapeOfSentence(it) == shape }
    }

    val faults = buildList {
        addAll(named)
        addAll(byShape)
        addAll(whole)
    }.distinct()

    return faultsOf(faults)
}

private fun PlanLayouts.replacing(shape: AspectClass, layout: ShapeLayout): PlanLayouts = when (shape) {
    AspectClass.SKYSCRAPER -> copy(skyscraper = layout)
    AspectClass.TALL -> copy(tall = layout)
    AspectClass.PORTRAIT -> copy(portrait = layout)
    AspectClass.SQUARE -> copy(square = layout)
    AspectClass.LANDSCAPE -> copy(landscape = layout)
    AspectClass.WIDE, AspectClass.STRIP -> this
}

/**
 * The shapes every stage judged on this answer and found nothing in: those with no fault, when the plan compiled (the
 * picture rules and the proof run only then) and when no fault is about the plan as a whole other than its name or idea
 * (a wrong family means every shape was judged against the wrong one) or about a banner (the wide and the strip follow the
 * family, which only a new family changes). Empty otherwise.
 */
internal fun keptShapes(faults: List<Fault>, compiled: Boolean): Set<AspectClass> {
    if (!compiled || faults.any { (it.shape == null && !it.sentence.isNameOrIdea()) || (it.shape != null && it.shape !in planShapes) })
        return emptySet()

    return planShapes.filter { shape -> faults.none { it.shape == shape } }.toSet()
}

/**
 * [answer] with the shapes in [kept] taken from [previous] as they were, so that a change the model made to a shape
 * that passed is ignored, and with its family, its type set and its headline accent taken from [previous] too: the
 * shapes that passed were judged under them. Name and idea are the answer's.
 */
internal fun keepShapes(previous: LayoutPlan, answer: LayoutPlan, kept: Set<AspectClass>): LayoutPlan {
    fun pick(shape: AspectClass): ShapeLayout {
        val source = if (shape in kept) previous else answer
        return checkNotNull(source.layouts[shape]) { "a plan has the shape ${shape.word}" }
    }

    return answer.copy(
        type = previous.type,
        typeSet = previous.typeSet,
        headlineAccent = previous.headlineAccent,
        layouts = PlanLayouts(
            skyscraper = pick(AspectClass.SKYSCRAPER),
            tall = pick(AspectClass.TALL),
            portrait = pick(AspectClass.PORTRAIT),
            square = pick(AspectClass.SQUARE),
            landscape = pick(AspectClass.LANDSCAPE)
        )
    )
}
