package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.studio.design.DesignAsk
import io.github.clacy44.creative.studio.design.SavedDesign
import io.github.clacy44.creative.studio.design.model.FallbackReason

/**
 * The sentence that closes the ask stage of a production: how many of the [asked] designs were made in [seconds], and
 * when the studio stopped asking, why ([budget] is the seconds the stage may ask).
 */
internal fun askSummaryOf(outcomes: List<Outcome>, asked: Int, seconds: Long, budget: Long): String {
    val saved = outcomes.count { it is Outcome.Saved }
    val stopped = outcomes.count { it is Outcome.Stopped }

    return when {
        stopped == 0 -> "Made $saved of $asked designs in $seconds s."
        saved > 0 -> "Made $saved of $asked designs in $seconds s. The $budget s were over, so the studio stopped asking for $stopped more."
        else -> "Made 0 of $asked designs in $seconds s. None had passed the checks within $budget s, so the studio stopped asking."
    }
}

/**
 * What asking for a production's designs came to, from the [outcomes] of its candidates: the designs saved, or when
 * none was, why and the sentence (the provider's for CALLS_FAILED, the studio's for TIME_LIMIT, which names the
 * [budget] in seconds).
 */
internal fun designAskOf(outcomes: List<Outcome>, budget: Long): DesignAsk {
    val saved = outcomes.filterIsInstance<Outcome.Saved>().map {
        SavedDesign(
            layoutId = it.layoutId,
            index = it.index,
            name = it.name,
            dropped = it.dropped,
            squeezed = it.squeezed,
            campaignDropped = it.campaignDropped,
            campaignSqueezed = it.campaignSqueezed,
            richness = it.richness,
            standard = it.standard,
            gain = it.gain,
            measured = it.measured,
            alikeEarlier = it.alikeEarlier,
            arrangementNote = it.arrangementNote
        )
    }
    val stopped = outcomes.count { it is Outcome.Stopped }

    if (saved.isNotEmpty())
        return DesignAsk(
            saved = saved,
            reason = null,
            sentence = null,
            stopped = stopped
        )

    val failures = outcomes.filterIsInstance<Outcome.CallFailed>()

    return when {
        failures.size == outcomes.size -> DesignAsk(
            saved = saved,
            reason = FallbackReason.CALLS_FAILED,
            sentence = failures.last().sentence,
            stopped = stopped
        )
        outcomes.any { it is Outcome.Unsaved } -> DesignAsk(
            saved = saved,
            reason = FallbackReason.LIMIT,
            sentence = null,
            stopped = stopped
        )
        stopped > 0 -> DesignAsk(
            saved = saved,
            reason = FallbackReason.TIME_LIMIT,
            sentence = "No design by the model passed the checks within $budget s, so the studio stopped asking.",
            stopped = stopped
        )
        else -> DesignAsk(
            saved = saved,
            reason = FallbackReason.NONE_PASSED,
            sentence = null,
            stopped = stopped
        )
    }
}
