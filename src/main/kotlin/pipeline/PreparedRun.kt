package io.github.clacy44.creative.pipeline

import io.github.clacy44.creative.pipeline.check.LegalFlag
import io.github.clacy44.creative.pipeline.hero.Hero
import io.github.clacy44.creative.pipeline.localize.LocalizedMessage
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.Brief
import io.github.clacy44.creative.pipeline.template.CreativeContent
import java.time.Instant

/**
 * Stages 2 to 4 of a run, done: what [finishRun] needs. Made only by [prepareRun] and held in memory for the length of
 * one run. [heroes] is the hero of each product and generation shape; it is empty when the copy is legally flagged,
 * because nothing is generated then.
 */
class PreparedRun internal constructor(
    internal val brief: Brief,
    internal val config: PipelineConfig,
    internal val startedAt: Instant,
    internal val preparedMs: Long,
    internal val messages: Map<String, LocalizedMessage>,
    internal val contents: Map<String, List<CreativeContent>>,
    internal val flags: List<LegalFlag>,
    internal val failures: List<String>,
    internal val warnings: List<String>,
    internal val heroMs: Long,
    val heroes: Map<Pair<String, AspectRatio>, Hero>
)
