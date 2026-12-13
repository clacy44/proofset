package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.product.breakoutRun
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * What one build of the 320 by 50 strip costs, counted by a counter the test owns ([BuildCounts], handed to the build as an option): the builders run (the widened logo's retries, each
 * step of the giving way, the closing up of the words) and the stacks fitted, for the bold reference with a cut-out and for the live Strideon plan, and the time of the build.
 */
@Tag("slow")
class StripCostTest {
    private val strip = builtInFormats().first { it.width == 320 && it.height == 50 }
    private val example = splitExamples.first()

    private fun measured(label: String, template: Template, words: String?): Pair<Int, Int> {
        val content = example.content("en").let { if (words == null) it else it.copy(headline = words) }
        val counts = BuildCounts()
        val trace = mutableListOf<String>()
        val options = BuildOptions(counts = counts, stripTrace = trace)

        buildDocumentWith(template, strip, content, example.brand.tokens, exampleFonts, options)
        repeat(3) { buildDocumentWith(template, strip, content, example.brand.tokens, exampleFonts) }
        val runs = 5
        val start = System.nanoTime()
        repeat(runs) { buildDocumentWith(template, strip, content, example.brand.tokens, exampleFonts) }
        val ms = (System.nanoTime() - start) / 1e6 / runs

        System.err.println("COST $label: ${counts.builds} builders, ${counts.fits} stack fits, ${"%.1f".format(ms)} ms a build")

        return counts.builds to counts.fits
    }

    @Test
    fun `a build of the 320 by 50 strip runs a bounded number of builders and fits`() {
        val bold = breakoutRun("ref-3-flash", Style.BOLD).accepted.template
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(Files.readString(Path.of("src/test/resources/layout-live/live-strideon-diagonal-surge.json")), PlanForm.STORED)).value
        val live = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "live-strideon")).value
        val (boldBuilds, boldFits) = measured("bold reference, cut-out, as written", bold, null)
        val (liveBuilds, liveFits) = measured("live Strideon, 'Own the climb'", live, "Own the climb")

        // Measured before the tries that cannot change the result were cut: 5 builders and 43 fits, 10 builders and 38 fits; a column too narrow for a word fits no try but the plain capitals.
        assertTrue(boldBuilds <= 5 && boldFits <= 43, "the bold reference: $boldBuilds builders, $boldFits fits")
        assertTrue(liveBuilds <= 10 && liveFits <= 34, "the live Strideon: $liveBuilds builders, $liveFits fits")
    }
}
