package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.format.builtInFormats
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The guarantee of the layout engine: a user may pick any bundled font a brand's typography may name (every family but
 * the script face, which only the headline of the script type set is set in and the proof of each made layout covers),
 * or none (the studio then registers the brand's own file as family "brand", weight 600), and may write copy up to the
 * limits of the interface, and every template still builds every format. Optional slots may be left out and required
 * ones squeezed (both are listed in the report), but no format fails, and the copy keeps its distance (OverlapRules.kt)
 * with the example copy and at the limits.
 */
@Tag("slow")
class LayoutGuaranteeTest {
    @Test
    fun `every template builds every format with the derived default font, with each bundled family at its heaviest weight and with every typography pairing, at the copy limits`() {
        // The overlap rules apply at the campaign's own words and at the limits, the two cases the proof of a made
        // layout builds, so the bar is the same.
        val run = runGuarantee(builtInTemplates(), builtInFormats(), overlapCases = setOf("example copy", "limit copy"))
        TemplateReport.put(
            "2 guarantee",
            "GUARANTEE: built ${run.built} of ${run.attempts}\n\nGUARANTEE FAILURES (${run.failures.size})\n" + run.failures.joinToString("\n") +
                "\n\nGUARANTEE PROBLEMS (${run.problems.size})\n" + run.problems.joinToString("\n") +
                "\n\nNOT GUARANTEED, copy in capital M and W at the limits: ${run.notGuaranteed.size} formats that cannot be laid out\n" + run.notGuaranteed.joinToString("\n") +
                "\n\nSQUEEZED (${run.squeezed.size})\n" + run.squeezed.joinToString("\n") +
                "\n\nGUARANTEE DROPPED (${run.dropped.size})\n" + run.dropped.joinToString("\n") + "\n"
        )
        assertTrue(run.failures.isEmpty(), "layout failures (see build/template-report.txt): ${run.failures.size}\n" + run.failures.take(60).joinToString("\n"))
        assertTrue(run.problems.isEmpty(), "problems (see build/template-report.txt): ${run.problems.size}\n" + run.problems.take(60).joinToString("\n"))
    }
}
