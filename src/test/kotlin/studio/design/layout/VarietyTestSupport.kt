package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanMotif
import io.github.clacy44.creative.pipeline.template.plan.concept.motifSentence
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.concept.positionSentence
import io.github.clacy44.creative.pipeline.template.plan.concept.stanceFor
import io.github.clacy44.creative.pipeline.template.plan.concept.wordsOfMotif
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.variety.PicturePlace
import io.github.clacy44.creative.pipeline.template.plan.variety.placeOf
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.unsplit
import kotlin.test.assertIs

/*
 * The answers of the tests that hold a candidate to its stance. The recorded answers are
 * written for their families and not for the stances, so each is adapted to the stance of the candidate that asks: the
 * picture where the stance puts it, and the candidate's motif drawn. Only the arch plan is mirrored safely, so the tests
 * that need a plan that passes ask for the first candidate of a campaign's first request, an arch with the first position.
 */

/** The recorded good answer of [family] as a plan. */
internal fun recordedPlanOf(family: String): LayoutPlan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(recordedText("good-$family-golden"))).value

private fun positionOf(input: String): Int = positionSentence.indexOfFirst { it in input } + 1

/** The motif of the candidate that [input] asks. */
internal fun motifOfInput(input: String): PlanMotif = PlanMotif.entries.first { motifSentence(it) in input }

private fun familyOf(input: String): PlanType = PlanType.entries.first { planTypeWord(it) == conceptOf(input) }

internal fun ShapeLayout.mirrored(across: Boolean): ShapeLayout {
    fun Area.flipped() = if (across) copy(x = 12 - x - w) else copy(y = 12 - y - h)

    fun Area.meets(other: Area) = x < other.x + other.w && other.x < x + w && y < other.y + other.h && other.y < y + h

    val window = picture?.let { it.copy(area = it.area.flipped()) }
    val flag = badge?.let { it.copy(area = it.area.flipped()) }
    val legalStays = !across && listOfNotNull(window?.area, flag?.area).none { legal.area.meets(it) }

    return copy(
        panels = panels.map { it.copy(area = it.area.flipped()) },
        picture = window,
        text = text.copy(area = text.area.flipped()),
        legal = if (legalStays) legal else legal.copy(area = legal.area.flipped()),
        badge = flag
    )
}

private fun ShapeLayout.at(place: PicturePlace): ShapeLayout {
    val window = picture ?: return this
    val now = placeOf(window, text.area)

    if (now == place || place == PicturePlace.NONE)
        return this

    val opposite = setOf(now, place)

    return when {
        opposite == setOf(PicturePlace.LEFT, PicturePlace.RIGHT) -> mirrored(across = true)
        opposite == setOf(PicturePlace.TOP, PicturePlace.BOTTOM) -> mirrored(across = false)
        else -> {
            val (picture, words) = when (place) {
                PicturePlace.RIGHT -> Area(6, 0, 6, 12) to Area(0, 3, 6, 6)
                PicturePlace.LEFT -> Area(0, 0, 6, 12) to Area(6, 3, 6, 6)
                PicturePlace.TOP -> Area(0, 0, 12, 5) to Area(0, 6, 12, 5)
                PicturePlace.BOTTOM -> Area(0, 7, 12, 5) to Area(0, 0, 12, 6)
                else -> Area(0, 0, 12, 9) to Area(0, 9, 12, 3)
            }

            copy(picture = window.copy(area = picture), text = text.copy(area = words))
        }
    }
}

private fun ShapeLayout.withMotif(motif: PlanMotif): ShapeLayout {
    val words = wordsOfMotif(motif)

    if (words.isEmpty() || panels.any { it.shape.word in words })
        return this

    return copy(panels = panels + Panel(PanelShape.entries.first { it.word in words }, Area(10, 10, 2, 2), Role.ACCENT, 30, false))
}

internal fun PlanLayouts.with(shape: AspectClass, one: ShapeLayout): PlanLayouts = when (shape) {
    AspectClass.SQUARE -> copy(square = one)
    AspectClass.PORTRAIT -> copy(portrait = one)
    AspectClass.LANDSCAPE -> copy(landscape = one)
    AspectClass.TALL -> copy(tall = one)
    else -> copy(skyscraper = one)
}

internal fun PlanLayouts.of(shape: AspectClass): ShapeLayout = checkNotNull(this[shape])

/** [plan] with the picture where the stance of the candidate that [input] asks puts it, and its motif drawn. */
internal fun adaptedTo(plan: LayoutPlan, input: String): LayoutPlan {
    val stance = stanceFor(positionOf(input), 0, null, familyOf(input), null)
    val motif = motifOfInput(input)
    val roomy = listOf(AspectClass.SQUARE, AspectClass.PORTRAIT, AspectClass.LANDSCAPE)
    val layouts = roomy.fold(plan.layouts) { all, shape -> all.with(shape, all.of(shape).at(stance.place.getValue(shape)).withMotif(motif)) }

    return plan.copy(layouts = layouts)
}

/** The plan as the reply of a model. */
internal fun answerOf(plan: LayoutPlan): HttpReply = modelReply(encodePlan(plan))

/** The answer that follows the stance and the motif of the candidate that [input] asks, from its family's recorded plan. */
internal fun stanceAnswer(input: String): HttpReply = answerOf(adaptedTo(recordedPlanOf(conceptOf(input)), input))

/** What a job says when it did not succeed: its error and every refusal with its reasons. */
internal fun whyNot(job: Job): String = job.error + job.events("layoutRefused").joinToString("\n") { "${it.data}" }

/** A campaign of its own, a copy of the seeded Golden Mornings with its product on its own photograph unsplit; returns its id. */
internal fun StudioApp.twinCampaign(): String {
    campaigns.write(campaigns.require(GOLDEN).copy(id = "twin", name = "Twin"))
    unsplit("twin")

    return "twin"
}

/** Makes the layout [layoutId] a design made for [campaignId]: the designs a campaign has made are the ones its requests are compared with. */
internal fun StudioApp.madeFor(layoutId: String, campaignId: String) {
    val layout = (layouts.lookup(layoutId) as LayoutLookup.Found).layout

    layouts.write(layout.copy(provenance = layout.provenance.copy(campaignId = campaignId)))
}
