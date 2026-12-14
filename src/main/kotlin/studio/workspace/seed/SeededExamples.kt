package io.github.clacy44.creative.studio.workspace.seed

import io.github.clacy44.creative.studio.campaign.model.Campaign

/** What steps 1 to 4 of the first start wrote: the [campaigns], and the ids of those of them that are [finishedLater]. */
internal class SeededExamples(
    val campaigns: List<Campaign>,
    val finishedLater: Set<String>
)
