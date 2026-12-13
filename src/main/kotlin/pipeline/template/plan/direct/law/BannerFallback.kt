package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.mend.CorrectedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofFault
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** A sentence of the proof: "<size> (<shape>, <languages>, <copy cases> copy): <fault>". */
private val proofSentence = Regex("^(.+?) \\((?:wide|strip), [^)]*copy\\): (.+)$")

/** A sentence of the picture rules: "<shape> picture (<size>): <fault>", or of another of their kinds, "<shape> logo plate (<size>): <fault>". */
private val pictureSentence = Regex("^(?:wide|strip)(?: [a-z ]+)? \\((.+?)\\): (.+)$")

/**
 * [plan] without the wide or the strip layout that a fault of [faults] stands in, so that the family's banner draws that
 * class again (PlanBanner.kt), and one mend of kind [MendKind.BANNER_FAMILY] for each class given back, which names the
 * first size of the class that failed and what failed there. Only a class the plan writes is given back, and only when a
 * fault is filed under it ([ProofFault.shape], which the proof sets to the wide or the strip for a plan that writes them);
 * a fault of any other shape is not this function's to mend, and a plan with no such fault is returned as it is, with no
 * mend. Pure: the same arguments give the same answer, and nothing is ever dropped without its mend.
 */
fun fallBackToFamilyBanners(plan: LayoutPlan, faults: List<ProofFault>): CorrectedPlan {
    val given = listOf(AspectClass.WIDE, AspectClass.STRIP).filter { shape ->
        plan.layouts[shape] != null && faults.any { it.shape == shape }
    }

    if (given.isEmpty())
        return CorrectedPlan(plan = plan, mends = emptyList())

    val layouts = given.fold(plan.layouts) { layouts, shape ->
        if (shape == AspectClass.WIDE) layouts.copy(wide = null) else layouts.copy(strip = null)
    }
    val mends = given.map { shape ->
        Mend(
            shape = shape,
            kind = MendKind.BANNER_FAMILY,
            sentence = mendSentence(shape, faults.first { it.shape == shape }.sentence)
        )
    }

    return CorrectedPlan(plan = plan.copy(layouts = layouts), mends = mends)
}

/**
 * "Leaderboard 728x90: the headline does not fit the words' area; the studio drew its own banner for the strip sizes.":
 * the size and the fault as the [sentence] of the proof or of the picture rules says them (the whole sentence, under the
 * name of the shape, when it has neither form), and what the studio did.
 */
private fun mendSentence(shape: AspectClass, sentence: String): String {
    val parts = (proofSentence.matchEntire(sentence) ?: pictureSentence.matchEntire(sentence))?.destructured
    val size = parts?.component1()?.replace('\u00D7', 'x') ?: shape.word.replaceFirstChar { it.uppercase() }
    val fault = parts?.component2() ?: sentence

    return "$size: $fault; the studio drew its own banner for the ${shape.word} sizes."
}
