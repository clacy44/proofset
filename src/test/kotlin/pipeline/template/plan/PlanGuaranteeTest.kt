package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.TemplateReport
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.runGuarantee
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The guarantee loop the four built-in templates pass (LayoutGuaranteeTest), run for each good plan: every preset size,
 * both example brands, both languages, the derived default font, every bundled family and every typography pairing,
 * with the example copy and with copy at the limits, no failure, no text or button label over its box, a valid
 * document, and the overlap rules kept for both copy cases.
 */
@Tag("slow")
class PlanGuaranteeTest {
    @Test
    fun `every good plan builds every preset with every font case, at the copy limits, and keeps its copy apart`() {
        val report = StringBuilder()
        val failures = mutableListOf<String>()

        for (file in goodPlanFiles) {
            val template = compiled(readPlan(file), "made-guarantee")
            val run = runGuarantee(listOf(template), builtInFormats(), setOf("example copy", "limit copy"))
            report.appendLine("$file: built ${run.built} of ${run.attempts}; failures ${run.failures.size}; problems ${run.problems.size}; squeezed ${run.squeezed.size}; dropped ${run.dropped.size}")
            run.failures.mapTo(failures) { "$file: $it" }
            run.problems.mapTo(failures) { "$file: $it" }
        }

        TemplateReport.put("5 plan guarantee", report.toString())
        assertTrue(failures.isEmpty(), "plans that fail the guarantee (see build/template-report.txt): ${failures.size}\n" + failures.take(40).joinToString("\n"))
    }
}
