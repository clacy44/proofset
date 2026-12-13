package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.decodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import kotlin.test.assertIs

/** The answer stored in the test resource [resource], read as the studio reads a model's answer. */
internal fun directedAnswerOf(resource: String): DirectedAnswer {
    val text = checkNotNull(PlanResult::class.java.getResource(resource)) { "no test resource $resource" }.readText()

    return assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(text)).value
}

/** The saved design of a live run: Pepper Blackout, a full photograph under an ink scrim with the share compact. */
internal fun pepperBlackout(): DirectedAnswer = directedAnswerOf("/full-clear/pepper-blackout.json")

/** The direction of the other model's second refused answer in the same system: the photograph at the foot of the story. */
internal fun blazingPepperFrame(): DirectedAnswer = directedAnswerOf("/full-clear/blazing-pepper-frame.json")
