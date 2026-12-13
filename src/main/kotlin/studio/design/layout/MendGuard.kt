package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.codec.encodeShape
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.richness.band
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.studio.design.distanceToBand
import io.github.clacy44.creative.studio.design.exceedsStep
import io.github.clacy44.creative.studio.design.look.poorerClause
import io.github.clacy44.creative.studio.design.look.wordsOf

/** The reason a mended layout is not used: its [word], and the [sentence] the answer file keeps. */
internal data class MendGuard(
    val word: String,
    val sentence: String
)

/**
 * Why a mended layout that passed every check is still not used, as the word of the reason and the sentence the
 * answer file keeps, or null when it may replace the one that passed: it is the same layout, or it changes the
 * family or a shape that was not named, or it leaves out or squeezes more than the one that passed.
 */
internal fun guardOf(passed: ToSave, judged: Judged, named: List<AspectClass>): MendGuard? {
    val accepted = judged.accepted ?: return null
    val proof = judged.proof ?: return null

    if (planDigest(accepted.plan) == planDigest(passed.accepted.plan))
        return MendGuard(
            word = "same",
            sentence = "The mended layout was the same as the one that passed."
        )

    val unnamed = planShapes.filter { it !in named }
    val changedShapes = unnamed.filter { shape ->
        val written = accepted.plan.layouts[shape]?.let { encodeShape(it) }
        val before = passed.accepted.plan.layouts[shape]?.let { encodeShape(it) }

        written != before
    }
    val changedType = listOfNotNull("type".takeIf { accepted.plan.type != passed.accepted.plan.type })
    val changed = changedShapes.map { it.word } + changedType

    if (changed.isNotEmpty())
        return MendGuard(
            word = "changedOthers",
            sentence = "The mended layout changed shapes that were not named: ${wordsOf(changed)}."
        )

    if (proof.dropped > passed.proof.dropped || proof.squeezed > passed.proof.squeezed)
        return MendGuard(
            word = "worse",
            sentence = "The mended layout leaves out or squeezes more than the one that passed."
        )

    return null
}

/**
 * The guard on a mended layout that looks like another design: [alike] is true when it is nearer than its floor to a
 * candidate of the request that has passed, or newly nearer than the shown floor to a design already made for the
 * campaign. Null when it is not.
 */
internal fun alikeGuard(alike: Boolean): MendGuard? {
    if (!alike)
        return null

    return MendGuard(
        word = "alike",
        sentence = "The mended layout looks like another design of this campaign."
    )
}

/**
 * The last guard on a mended layout: the look can only take things away, so a layout whose gain over its standard
 * design is lower than the gain of the one that passed ([passed]) by more than one richness step is not used. For a
 * request of a [density] the guard compares the distances of the two gains to the density's band instead: a mended
 * layout that is further from the band by more than one step is not used, and one that is closer is. Null when the
 * mended layout is as rich (or as near the band) within a step, or when either richness is not known: no score, or a
 * score that was not measured.
 */
internal fun poorerGuard(passed: PlanScore?, mended: PlanScore?, density: Density? = null): MendGuard? {
    if (passed == null || mended == null || !passed.measured || !mended.measured)
        return null

    val band = density?.band

    val loss = if (band == null)
        passed.richness.gain - mended.richness.gain
    else
        distanceToBand(mended.richness.gain, band) - distanceToBand(passed.richness.gain, band)

    if (!exceedsStep(loss))
        return null

    return MendGuard(
        word = "poorer",
        sentence = "The mended layout ${poorerClause(density)}."
    )
}
