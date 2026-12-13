package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildCounts
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * What the story's law costs in builds, counted by a counter the test owns ([BuildCounts], handed to every build of the meter as [BuildOptions.counts]): the builds the whole fit of the words
 * runs for each of the four bold references on MigaSol with the photograph, and the builds the story's law alone runs on the plan the fit returns (the same choice is made again, so the same
 * reads are made). A story that has been read once in a call is not read again.
 */
@Tag("slow")
class StoryCostTest {
    private val cases = wordsCases().filter { it.brand.id == "migasol" && !it.cutout }

    private fun counted(case: WordsCase, counts: BuildCounts) = lawWordsMeterWith(case.formats, case.copy, case.brand.tokens, exampleFonts, case.pictures, BuildOptions(counts = counts))

    /** What the story's law alone cost, in builds, before the reads were shared, per reference: the bound it may not pass. */
    private val bounds = mapOf("ref-5-red" to 136, "ref-4-curve" to 136, "ref-3-flash" to 120, "ref-2-navy" to 136)

    @Test
    fun `the story's law runs no more builds than it did before its reads were shared, and a story read twice in one meter's life is built once`() {
        for (case in cases) {
            val whole = BuildCounts()
            val fit = fitLawWords(case.given, counted(case, whole))
            val alone = BuildCounts()
            val meter = counted(case, alone)
            fitStoryRows(fit.accepted, meter)
            val first = alone.builds

            println("COUNT ${case.name} fitLawWords builds=${whole.builds} story's law alone builds=$first")
            assertTrue(first > 0, "${case.name}: positive control: the story's law builds")
            assertTrue(first <= bounds.getValue(case.reference.file), "${case.name}: $first builds, no more than ${bounds.getValue(case.reference.file)}")

            fitStoryRows(fit.accepted, meter)

            assertEquals(first, alone.builds, "${case.name}: the same story read again in the meter's life is not built again")
        }
    }
}
