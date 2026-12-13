package io.github.clacy44.creative.studio.design.layout

internal sealed interface Outcome {
    class Saved(
        val layoutId: String,
        val index: Int,
        val name: String,
        val dropped: Int,
        val squeezed: Int,
        val campaignDropped: Int,
        val campaignSqueezed: Int,
        val richness: Double,
        val standard: Double,
        val gain: Double,
        val measured: Boolean,
        val alikeEarlier: Boolean,
        val arrangementNote: String? = null
    ) : Outcome
    data object Refused : Outcome
    class CallFailed(val sentence: String) : Outcome
    data object Unsaved : Outcome
    data object Stopped : Outcome
}
