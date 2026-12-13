package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend

/**
 * What the fit of the words came to for one class. [band] is the cells the photograph may take, [given] the cells the laws wrote,
 * [chosen] the cells the stage kept. [worst] says, for each cell count that was built, the size where the headline falls shortest
 * of its target (its key) and the share of the target it reaches there; a count with no deciding size has no entry. [floorStopped]
 * is true when no count reached the words' target and the stage kept the band's floor. [fixed] are the sizes whose headline does
 * not move with the photograph's cells, which never decide. [refused] are the counts the stage did not consider because they cost the
 * product (LawProduct.kt), and [productSize] is the smallest share, over the sizes of the class, that the product keeps of its size at
 * the given cells when it is drawn at the chosen cells (1.0 when the given cells are kept or no size draws a product).
 */
class LawWordsLine(
    val shape: AspectClass,
    val band: IntRange,
    val given: Int,
    val chosen: Int,
    val worst: Map<Int, Pair<String, Double>>,
    val floorStopped: Boolean,
    val fixed: List<String>,
    val refused: List<Int> = emptyList(),
    val productSize: Double = 1.0
)

/**
 * The plan [accepted] after the fit of the words (fitLawWords): [mends] say which classes changed their photograph's cells, and
 * [lines] say what was measured in each class the stage decided, changed or not, and [story] what the stage decided for the rows of the
 * story's photograph (null when the plan has no story or the job draws none).
 */
class LawWordsFit(
    val accepted: AcceptedPlan,
    val mends: List<Mend>,
    val lines: List<LawWordsLine>,
    val story: LawStoryLine? = null
) {

    /** This fit as the fill reports its work, so that the studio's judging reads both the same way; no step is refused. */
    fun asFilled(): FilledPlan = FilledPlan(
        accepted = accepted,
        shapes = mends.mapNotNull { it.shape },
        mends = mends,
        refusals = emptyList()
    )
}
