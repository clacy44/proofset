package io.github.clacy44.creative.pipeline

import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.model.Brief
import io.github.clacy44.creative.pipeline.model.loadBrandKit
import io.github.clacy44.creative.pipeline.report.RunReport
import java.nio.file.Path

/**
 * The Larkwell brand kit shipped in examples/larkwell/, loaded the first time a test asks for it and then shared by all
 * tests.
 */
internal val exampleBrandKit: BrandKit by lazy { loadBrandKit(Path.of("examples/larkwell/brand.json")) }

/**
 * Stages 2 to 7 of the design for a validated [brief]: [prepareRun] and then [finishRun]. The report is written before
 * it is returned. Only tests run the stages in one call; the studio calls the two halves itself.
 */
internal suspend fun runPipeline(brief: Brief, config: PipelineConfig): RunReport = finishRun(prepareRun(brief, config))
