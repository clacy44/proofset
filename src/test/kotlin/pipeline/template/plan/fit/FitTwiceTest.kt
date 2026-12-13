package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The sets of photographs the recorded answers are fitted for: the live run's located boxes and the variants the relay tests use. */
private val photographs: Map<String, List<LabeledFacts>> = mapOf(
    "strideon" to strideon,
    "flat strideon" to flatStrideon,
    "scorchline" to scorchline,
    "calm" to calm,
    "veil lab" to veilLab
)

private val answers = listOf(
    "strideon-1", "strideon-2", "strideon-3", "gstrideon-1", "gstrideon-2", "gstrideon-3", "veil-oai-1", "veil-oai-2", "veil-gem-2"
)

/**
 * The fit of a plan that is already fitted lays nothing anew: every recorded answer, taken through the stages the judging runs
 * and fitted for each set of photographs the relay tests use, is fitted a second time with the same inputs, and the second fit changes
 * no class of the plan, no zoom or focus, and tells no mend. The ladder's narrowed rule (a step that leaves the window alone is kept
 * when its judging fit lays the class anew) is true to the notes only while this holds, since the studio fits before the ladder.
 */
@Tag("slow")
class FitTwiceTest {
    private val brand = exampleBrands.first()
    private val formats = builtInFormats()
    private val content = brand.content(brand.products.first(), "en")

    /** The plan of the recorded answer [name] as the judging takes it to the fit of the windows. */
    private fun worded(name: String, pictures: List<LabeledFacts>): AcceptedPlan =
        wordedAnswer(name, pictures, "twice-$name", formats, content, brand.tokens)

    @Test
    fun `a plan that the fit has fitted is not changed or told again by a second fit with the same inputs`() {
        var cases = 0
        var changed = 0
        val failures = mutableListOf<String>()

        for ((set, pictures) in photographs)
            for (name in answers) {
                val words = worded(name, pictures)
                val once = fitPlan(words, formats, content, brand.tokens, exampleFonts, pictures)
                val twice = fitPlan(once.accepted, formats, content, brand.tokens, exampleFonts, pictures)
                cases++

                if (once.accepted.plan != words.plan || once.mends.isNotEmpty())
                    changed++

                if (twice.accepted.plan != once.accepted.plan || twice.shapes.isNotEmpty() || twice.mends.isNotEmpty()) {
                    val classes = AspectClass.entries.filter { twice.accepted.plan.layouts[it] != once.accepted.plan.layouts[it] }
                    val pictures = classes.map { it to (once.accepted.plan.layouts[it]?.picture to twice.accepted.plan.layouts[it]?.picture) }
                    failures += "$name for $set: second fit changed classes $classes, shapes ${twice.shapes}, told ${twice.mends}; pictures $pictures"
                }
            }

        assertTrue(changed > 0, "positive control: the first fit changed the plan or told a mend on some case ($changed of $cases)")
        assertEquals(emptyList(), failures, "$cases cases, $changed changed by the first fit")
    }
}
