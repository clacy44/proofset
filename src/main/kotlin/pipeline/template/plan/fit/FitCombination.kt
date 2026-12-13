package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan

// The relays of one fit are laid on the plan as it was written, each alone; this stage puts them together. The square is settled
// first: the story that follows the square's layout (unbornStory) is proven again on the square as it will be saved, and the plan rules
// run on the combination. Where the combination does not hold, the relays are dropped one at a time, the story's first and the square's
// last, until a plan holds; the square is kept longest because it is the class the story is proven on and the one a viewer sees most, and
// the story that follows it is the last resort of a class. Relays laid together must pass the plan rules; picture changes alone need
// only compile, so a plan that breaks a rule of its own still has its zoom and focus fitted. A plan that is not checked is never returned.

/** [this] with [relays] laid: the relays that own other classes (the story that follows the square) last, so that what they proved stands. */
internal fun LayoutPlan.withRelays(relays: Map<AspectClass, RelaidWindow>): LayoutPlan =
    relays.entries.sortedBy { it.value.others.isNotEmpty() }.fold(this) { plan, (shape, window) ->
        val laid = window.others.entries.fold(plan.withLayout(shape, window.layout)) { each, (other, layout) -> each.withLayout(other, layout) }

        window.storyRows?.let { laid.copy(storyRows = it) } ?: laid
    }

/**
 * The plan of [accepted] with the zoom and focus [changes] and the [relaid] windows put together as one plan that compiles and, where any
 * relay is laid, that the plan rules pass; the story that follows the square is proven on the square that is saved. Where the whole does
 * not hold, the relays are dropped (the story's first, the square's last) until what is left does, and with none left the changes alone
 * (which need only compile, whatever rule the plan broke before), or the plan as it was.
 */
internal fun combinedFit(
    accepted: AcceptedPlan,
    changes: Map<AspectClass, Picture>,
    relaid: Map<AspectClass, RelaidWindow>,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): FittedPlan {
    val base = accepted.plan.withPictures(changes)
    val settled = storyOnTheSquare(accepted, base, relaid, formats, content, tokens, fonts, pictures)
    val order = settled.keys.sortedBy { if (it == AspectClass.SQUARE) 1 else 0 }

    for (dropped in 0..order.size) {
        val kept = order.drop(dropped).associateWith { settled.getValue(it) }
        val plan = base.withRelays(kept)

        if (kept.isNotEmpty() && checkPlan(plan).isNotEmpty())
            continue

        val compiled = compilePlan(plan, accepted.template.id) as? PlanResult.Ok ?: continue

        if (kept.isEmpty() && changes.isEmpty())
            break

        val shapes = changes.keys + kept.keys + kept.values.flatMap { it.others.keys }

        return FittedPlan(AcceptedPlan(plan, compiled.value), shapes.toList(), kept.values.map { it.mend })
    }

    return FittedPlan(accepted = accepted, shapes = emptyList())
}

/**
 * [relaid] with the story that follows the square laid on the square as it will be saved: when the tall class's relay is the one that takes
 * the square's layout (its [RelaidWindow.others] holds the square) and the square is relaid too, the story is proven again on [base] with the
 * square's relay laid, and its proof is what is kept; where it does not hold there, the story's relay is dropped and the square's is kept.
 */
private fun storyOnTheSquare(
    accepted: AcceptedPlan,
    base: LayoutPlan,
    relaid: Map<AspectClass, RelaidWindow>,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): Map<AspectClass, RelaidWindow> {
    val story = relaid[AspectClass.TALL]
    val square = relaid[AspectClass.SQUARE]

    if (story == null || square == null || AspectClass.SQUARE !in story.others)
        return relaid

    val plan = base.withRelays(mapOf(AspectClass.SQUARE to square))
    val compiled = compilePlan(plan, accepted.template.id) as? PlanResult.Ok ?: return relaid - AspectClass.TALL
    val again = unbornStory(AcceptedPlan(plan, compiled.value), formats, content, tokens, fonts, pictures)

    return if (again == null) relaid - AspectClass.TALL else relaid + (AspectClass.TALL to again)
}
