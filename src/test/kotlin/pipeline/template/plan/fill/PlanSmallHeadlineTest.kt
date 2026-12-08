package io.github.clacy44.creative.pipeline.template.plan.fill

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.SplitExample
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.GRID
import io.github.clacy44.creative.pipeline.template.plan.HEADLINE_LAW
import io.github.clacy44.creative.pipeline.template.plan.HEADLINE_LAW_TALL
import io.github.clacy44.creative.pipeline.template.plan.HeadlineReach
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.TextValign
import io.github.clacy44.creative.pipeline.template.plan.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.fillPlan
import io.github.clacy44.creative.pipeline.template.plan.headlineLawOf
import io.github.clacy44.creative.pipeline.template.plan.headlineReaches
import io.github.clacy44.creative.pipeline.template.plan.holdsReference
import io.github.clacy44.creative.pipeline.template.plan.holdsReferenceBySize
import io.github.clacy44.creative.pipeline.template.plan.logoRowsTaken
import io.github.clacy44.creative.pipeline.template.plan.minimumTextArea
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.referenceCopy
import io.github.clacy44.creative.pipeline.template.plan.referenceWords
import io.github.clacy44.creative.pipeline.template.plan.rules.logoCells
import io.github.clacy44.creative.pipeline.template.plan.smallHeadlineProblems
import io.github.clacy44.creative.pipeline.template.plan.smallHeadlineSentence
import io.github.clacy44.creative.pipeline.template.plan.with
import io.github.clacy44.creative.pipeline.template.plan.word
import io.github.clacy44.creative.pipeline.template.plan.worstHeadline
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private const val SMALL_DIR = "src/test/resources/layout-fill-plans/"

private val modelFixtures = listOf(
    "live1-1-arch.json",
    "live1-2-red-geometric.json",
    "live1-3-orbit.json",
    "live2-1-orbit.json",
    "live2-2-arch.json",
    "live2-3-diagonal-flash-script.json"
).map { SMALL_DIR + it }

/** The six plans the model wrote, then the four system plans of this lane. */
private val smallPlans: List<Pair<String, LayoutPlan>> by lazy {
    buildList {
        modelFixtures.mapTo(this) { it.substringAfterLast('/') to readPlan(it) }
        systemSpecs.mapTo(this) { "system " + it.id to it.plan }
    }
}

private val smallExamples: List<SplitExample> by lazy { exampleBrands.map { brand -> splitExamples.first { it.brand === brand } } }

/** The meter of the campaign [example] belongs to: every size, both languages. */
private fun smallMeterOf(example: SplitExample): WordsMeter =
    campaignMeter(
        builtInFormats(),
        listOf("en", "es-MX").associateWith { example.content(it) },
        example.brand.tokens,
        exampleFonts
    )

private fun acceptedSmall(plan: LayoutPlan) = AcceptedPlan(plan, compiled(plan))

/**
 * The square of the first model plan: the words in a column of 5 by 6 on the left, the picture in a column of 5 on the
 * right, which is what the model writes.
 */
private val twoColumnPlan: LayoutPlan get() = readPlan(SMALL_DIR + "live1-1-arch.json")

/**
 * The same plan with its square stacked: the picture across the top, the words under it in the whole width, the legal
 * line at the foot.
 */
private val stackedPlan: LayoutPlan
    get() {
        val plan = twoColumnPlan
        val layout = plan.layouts.square
        val stacked = layout.copy(
            panels = emptyList(),
            picture = checkNotNull(layout.picture).copy(area = Area(0, 0, 12, 5), mask = PictureMask.NONE),
            text = layout.text.copy(area = Area(0, 5, 12, 6), align = TextAlign.LEFT, valign = TextValign.MIDDLE),
            legal = layout.legal.copy(area = Area(0, 11, 12, 1))
        )
        return plan.copy(layouts = plan.layouts.copy(square = stacked))
    }

@Tag("slow")
class PlanSmallHeadlineTest {
    @Test
    fun `the reference areas are legal areas of the rules, and the laws are the ones the references set`() {
        for (shape in planShapes) {
            val reference = checkNotNull(referenceWords[shape])
            val least = checkNotNull(minimumTextArea[shape])
            assertTrue(
                reference.cols >= least.cols && reference.rows >= least.rows,
                "${shape.word}: the reference $reference is under the smallest text area $least, which the rules refuse"
            )
            assertTrue(
                reference.cols <= GRID && reference.rows <= GRID,
                "${shape.word}: the reference $reference does not fit the grid"
            )
        }
        assertEquals(
            "7 by 6, 10 by 5, 10 by 5, 6 by 8, 12 by 5",
            listOf(
                AspectClass.SQUARE,
                AspectClass.PORTRAIT,
                AspectClass.TALL,
                AspectClass.LANDSCAPE,
                AspectClass.SKYSCRAPER
            ).joinToString { checkNotNull(referenceWords[it]).toString() }
        )
        assertEquals(
            listOf(HEADLINE_LAW, HEADLINE_LAW, HEADLINE_LAW, HEADLINE_LAW_TALL, null),
            listOf(
                AspectClass.SQUARE,
                AspectClass.PORTRAIT,
                AspectClass.LANDSCAPE,
                AspectClass.TALL,
                AspectClass.SKYSCRAPER
            ).map { headlineLawOf(it) }
        )
    }

    @Test
    fun `the fault fires on a square split into two narrow columns and not on the same square stacked`() {
        assertEquals(emptyList(), checkPlan(stackedPlan), "the stacked fixture is a plan the rules accept")
        for (example in smallExamples) {
            val meter = smallMeterOf(example)
            val split = smallHeadlineProblems(acceptedSmall(twoColumnPlan), meter).filter { it.startsWith("square:") }
            assertEquals(1, split.size, "${example.brand.id}: $split")
            val stacked = acceptedSmall(stackedPlan)
            assertEquals(
                emptyList(),
                smallHeadlineProblems(stacked, meter).filter { it.startsWith("square:") },
                example.brand.id
            )
            // The stacked square is set larger, against the same measure, than the split one at the size where each
            // falls shortest.
            val worst = checkNotNull(worstHeadline(stacked, AspectClass.SQUARE, meter))
            val worstSplit = checkNotNull(worstHeadline(acceptedSmall(twoColumnPlan), AspectClass.SQUARE, meter))
            assertTrue(worst.ratio > worstSplit.ratio + 0.15, "${example.brand.id}: stacked ${worst.ratio} at ${worst.key}, split ${worstSplit.ratio} at ${worstSplit.key}")
        }
    }

    @Test
    fun `the sentence names the shape, the size the headline is set at, the size it can be, the area and the way to it`() {
        val example = smallExamples.first()
        val meter = smallMeterOf(example)
        val accepted = acceptedSmall(twoColumnPlan)
        val worst = checkNotNull(worstHeadline(accepted, AspectClass.SQUARE, meter))
        val sentence = smallHeadlineProblems(accepted, meter).first { it.startsWith("square:") }
        val have = "%.1f".format(Locale.ROOT, 100 * worst.have / worst.shortSide)
        val target = "%.1f".format(Locale.ROOT, 100 * worst.target / worst.shortSide)
        assertEquals(
            "square: the headline is set at $have% of the short side at the ${worst.key.substringBefore('/')} size, and this copy can be set at $target%; " +
                "make the words area at least 7 columns wide and 6 rows high, by putting the picture above, below or behind the words (on a panel) instead of beside them in a narrow column.",
            sentence
        )
        for (shape in planShapes) {
            val reference = checkNotNull(referenceWords[shape])
            val fake = HeadlineReach(shape, "size/en", 10.0, 20.0, 20.0, 100.0)
            assertEquals(
                "${shape.word}: the headline is set at 10.0% of the short side at the size size, and this copy can be set at 20.0%; make the words area at least ${reference.cols} columns wide and ${reference.rows} rows high, " +
                    "by putting the picture above, below or behind the words (on a panel) instead of beside them in a narrow column.",
                smallHeadlineSentence(fake)
            )
        }
    }

    @Test
    fun `nothing is measured without a meter, and a banner shape is never named`() {
        assertEquals(emptyList(), smallHeadlineProblems(acceptedSmall(twoColumnPlan), null))
        val meter = smallMeterOf(smallExamples.first())
        for ((name, plan) in smallPlans) for (sentence in smallHeadlineProblems(acceptedSmall(plan), meter)) {
            assertTrue(planShapes.any { sentence.startsWith(it.word + ": ") }, "$name: $sentence")
        }
    }

    @Test
    fun `a shape whose words area already holds the reference passes, and the target never exceeds what the copy can be`() {
        for (example in smallExamples) {
            val meter = smallMeterOf(example)
            for ((name, plan) in smallPlans) {
                val accepted = acceptedSmall(plan)
                val said = smallHeadlineProblems(accepted, meter)
                for (shape in planShapes) {
                    val reaches = headlineReaches(accepted, shape, meter)
                    assertTrue(reaches.isNotEmpty() || name.endsWith("script.json"), "$name ${shape.word} ${example.brand.id}: the meter read no size")
                    for (reach in reaches) assertTrue(reach.target <= reach.can + 1e-9, "$name ${shape.word} ${reach.key}: target ${reach.target} is over what the copy can be, ${reach.can}")
                    if (holdsReference(plan, shape)) assertTrue(said.none { it.startsWith(shape.word + ":") }, "$name ${shape.word}: the area holds the reference, so nothing is said")
                }
            }
        }
    }

    @Test
    fun `widening the words to the reference area by hand makes the fault vanish`() {
        for (example in smallExamples) {
            val meter = smallMeterOf(example)
            var faults = 0
            for ((name, plan) in smallPlans) {
                val accepted = acceptedSmall(plan)
                for (shape in planShapes) {
                    if (smallHeadlineProblems(accepted, meter).none { it.startsWith(shape.word + ":") }) continue
                    faults++
                    val reference = checkNotNull(referenceWords[shape])
                    val layout = checkNotNull(plan.layouts[shape])
                    val own = layout.text.area
                    // As large as the reference and, where the logo takes the top rows of it, that many rows more (the
                    // repair sentence of the logo asks for the same).
                    var wide = Area(
                        0.coerceAtLeast(minOf(own.x, GRID - maxOf(own.w, reference.cols))),
                        minOf(own.y, GRID - maxOf(own.h, reference.rows)),
                        maxOf(own.w, reference.cols),
                        maxOf(own.h, reference.rows)
                    )
                    repeat(3) {
                        val taken = logoRowsTaken(
                            plan.copy(
                                layouts = plan.layouts.with(shape, layout.copy(text = layout.text.copy(area = wide)))
                            ),
                            shape
                        )
                        val rows = maxOf(wide.h, reference.rows + taken).coerceAtMost(GRID)
                        wide = wide.copy(y = minOf(wide.y, GRID - rows), h = rows)
                    }
                    // The copy for measuring: the words alone in the larger area (the picture and the panels would lie
                    // under them), which is what the repair sentence asks the model for.
                    val enlarged = plan.copy(layouts = plan.layouts.with(shape, layout.copy(picture = null, panels = emptyList(), text = layout.text.copy(area = wide), button = layout.button.copy(straddle = false))))
                    val made = (compilePlan(enlarged, accepted.template.id) as? PlanOk)?.let { AcceptedPlan(enlarged, it.value) }
                    assertNotNull(made, "$name ${shape.word}: the enlarged copy compiles")
                    assertTrue(holdsReference(enlarged, shape), "$name ${shape.word}: $wide holds $reference")
                    assertEquals(
                        emptyList(),
                        smallHeadlineProblems(made, meter).filter { it.startsWith(shape.word + ":") },
                        "$name ${shape.word} ${example.brand.id}"
                    )
                }
            }
            assertTrue(faults > 0, "${example.brand.id}: at least one of the plans has a fault to mend")
        }
    }

    /**
     * Not an assertion of what the check should say: the numbers the chair needs, written to
     * build/small-headline-table.txt (have, can, target, ratio at the size where the shortfall is largest).
     */
    @Test
    fun `the measure of the six model plans and the four system plans is written to a table`() {
        val out = StringBuilder("brand | plan | filled | shape | own words | worst size | have px | can px | target px | have/short | can/short | target/short | have/target | fault\n")
        for (example in smallExamples) {
            val meter = smallMeterOf(example)
            for ((name, plan) in smallPlans) {
                val filled = fillPlan(acceptedSmall(plan), meter).accepted
                for ((label, accepted) in listOf("as written" to acceptedSmall(plan), "filled" to filled)) {
                    val said = smallHeadlineProblems(accepted, meter)
                    for (shape in planShapes) {
                        val worst = worstHeadline(accepted, shape, meter) ?: continue
                        val own = checkNotNull(accepted.plan.layouts[shape]).text.area
                        out.appendLine(
                            "${example.brand.id} | $name | $label | ${shape.word} | ${own.w}x${own.h} | ${worst.key} | %.1f | %.1f | %.1f | %.4f | %.4f | %.4f | %.3f | %s".format(
                                Locale.ROOT,
                                worst.have,
                                worst.can,
                                worst.target,
                                worst.have / worst.shortSide,
                                worst.can / worst.shortSide,
                                worst.target / worst.shortSide,
                                worst.ratio,
                                said.any { it.startsWith(shape.word + ":") }
                            )
                        )
                    }
                }
            }
        }
        File("build/small-headline-table.txt").writeText(out.toString())
        assertTrue(out.lines().size > 40)
    }

    @Test
    fun `a words area that holds the reference but starts under the logo's rows faults with the logo's sentence, and one that starts below the logo does not`() {
        val example = smallExamples.first { it.brand.id == "larkwell" }
        val meter = smallMeterOf(example)
        val plan = readPlan(SMALL_DIR + "live2-2-arch.json")
        val filled = fillPlan(acceptedSmall(plan), meter).accepted
        val shape = AspectClass.PORTRAIT
        assertTrue(
            holdsReferenceBySize(filled.plan, shape),
            "the words area is ${filled.plan.layouts.portrait.text.area}"
        )
        val taken = logoRowsTaken(filled.plan, shape)
        assertTrue(taken > 0, "the logo takes rows of the area")
        assertTrue(!holdsReference(filled.plan, shape))
        val sentence = smallHeadlineProblems(filled, meter).single { it.startsWith("portrait:") }
        assertTrue(sentence.contains("the logo takes the top $taken rows of the words area") && sentence.endsWith("start the words below the logo, or give the area $taken more rows."), sentence)
        assertTrue("at least" !in sentence, sentence)
        // The words start below the logo: the area holds the reference in the rows the logo leaves.
        val logo = checkNotNull(logoCells(filled.plan.type, shape, filled.plan.layouts.portrait.logo))
        val below = checkNotNull(referenceCopy(filled, shape, checkNotNull(referenceWords[shape]), 1, logo.y + logo.h))
        assertEquals(0, logoRowsTaken(below.plan, shape))
        assertTrue(holdsReference(below.plan, shape))
        assertEquals(emptyList(), smallHeadlineProblems(below, meter).filter { it.startsWith("portrait:") })
    }
}
