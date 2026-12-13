package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.direct.law.forPicture
import io.github.clacy44.creative.pipeline.template.plan.direct.law.lawLayoutAt
import io.github.clacy44.creative.pipeline.template.plan.direct.law.resolveSystem
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsReading
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LawWordsFitTest {
    private val cases = wordsCases()

    @Test
    fun `a plan with no direction is returned as it was, with no mends, and the meter is never read`() {
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(basePlan, "fit-legacy")).value
        val accepted = AcceptedPlan(basePlan, template)
        val fit = fitLawWords(accepted, WordsMeter { _, _ -> error("a plan with no direction is not measured") })

        assertSame(accepted, fit.accepted)
        assertEquals(emptyList(), fit.mends)
        assertEquals(emptyList(), fit.lines)
        assertEquals(emptyList(), fit.asFilled().refusals)
    }

    @Test
    fun `every reference on both brands, with the photograph and with the cut-out, keeps a cell count of its band, reaches its words or stops at the floor, and loses no line`() {
        for (case in cases) {
            val meter = case.meter()
            val fit = fitLawWords(case.given, meter)

            // The story's rows are told by a mend of no class (LawStoryRowsTest holds them).
            val classMends = fit.mends.filter { it.shape != null }

            assertEquals(classMends.size, fit.lines.count { it.chosen != it.given }, case.name)
            assertEquals(classMends.map { it.shape }, fit.lines.filter { it.chosen != it.given }.map { it.shape }, case.name)

            for (line in fit.lines) {
                val where = "${case.name} ${line.shape}"

                assertTrue(line.chosen in line.band, where)

                if (line.worst.isNotEmpty()) {
                    // The counts the stage may keep: the given one, and those that lose no line, in the product nothing, and
                    // no reach of the headline against the given one.
                    val reach = { cells: Int -> line.worst[cells]?.second ?: Double.MAX_VALUE }
                    val given = line.worst[line.given]?.second ?: Double.MAX_VALUE
                    val admissible = line.band.filter { cells ->
                        cells == line.given ||
                            (cells !in line.refused && reach(cells) >= given - REACH_EPSILON && !addsLine(case, line.shape, cells))
                    }
                    val reaching = admissible.filter { reach(it) >= WORDS_REACH }

                    assertTrue(line.chosen in admissible, "$where keeps ${line.chosen}, which loses a line or the product")

                    if (reaching.isNotEmpty())
                        assertEquals(reaching.max(), line.chosen, "$where keeps the largest photograph that reaches its words")
                    else {
                        // Short of its target the stage keeps the largest photograph within REACH_SLACK of the best reach.
                        val best = admissible.maxOf(reach)

                        assertTrue(reach(line.chosen) >= best - REACH_SLACK, "$where reaches ${reach(line.chosen)}, the best is $best")
                        assertTrue(admissible.none { it > line.chosen && reach(it) >= best - REACH_SLACK }, "$where keeps a smaller photograph than it needs")
                    }
                }
            }

            for (mend in fit.mends)
                assertEquals(MendKind.FILL, mend.kind, case.name)

            for (shape in planShapes) {
                val before = meter.read(case.given.template, shape).associateBy { it.key }

                for (after in meter.read(fit.accepted.template, shape)) {
                    // the story's rows are decided on the campaign's own copy, so the limit copy of the story may lose a line
                    // where the rows grew; LawStoryRowsTest holds the campaign's copy.
                    if (after.story && after.isLimit && fit.story?.let { it.chosen != it.given } == true)
                        continue

                    val added = after.leftOut - before.getValue(after.key).leftOut

                    assertEquals(emptySet(), added, "${case.name} ${after.key} leaves out $added that the plan as given kept")
                }
            }
        }
    }

    @Test
    fun `no class keeps a photograph that costs the product, and the Red Cut portrait cut-out on MigaSol refuses the share that hid the pack`() {
        for (case in cases) {
            val fit = fitLawWords(case.given, case.meter())

            for (line in fit.lines) {
                assertTrue(line.chosen !in line.refused, "${case.name} ${line.shape}")
                assertTrue(line.productSize >= PRODUCT_KEPT_SIZE, "${case.name} ${line.shape} keeps the product at ${line.productSize} of its size")
            }
        }

        val case = cases.first { it.reference.file == "ref-5-red" && it.brand.id == "migasol" && it.cutout }
        val line = fitLawWords(case.given, case.meter()).lines.first { it.shape == AspectClass.PORTRAIT }

        assertTrue(5 in line.refused, "refused ${line.refused}")
        assertNotEquals(5, line.chosen)

        // The control: at 5 cells the meter reads the pack drawn well under the given size. The seam's ground no longer covers it: the seam
        // lies beneath the Product of a cut-out, which stands over it, so the share is refused for its size alone.
        val resolved = resolveSystem(checkNotNull(case.given.plan.direction), mutableListOf()).forPicture(case.meter().pictureKind)
        val plan = mendPlan(case.given.plan.with(AspectClass.PORTRAIT, lawLayoutAt(AspectClass.PORTRAIT, resolved, 5))).plan
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, case.id)).value
        val meter = case.meter()
        val given = meter.read(case.given.template, AspectClass.PORTRAIT).first { it.key == "social-portrait/en" }
        val five = meter.read(template, AspectClass.PORTRAIT).first { it.key == "social-portrait/en" }

        assertTrue(five.covered <= given.covered + PRODUCT_TOLERANCE, "covered ${five.covered}, given ${given.covered}")
        assertTrue(five.size < given.size * PRODUCT_KEPT_SIZE, "size ${five.size}, given ${given.size}")
        assertTrue(productLost(listOf(given), listOf(five)))
    }

    @Test
    fun `the stage never keeps a share whose reach is below the reach of the plan as given`() {
        for (case in cases) {
            val fit = fitLawWords(case.given, case.meter())

            for (line in fit.lines) {
                val given = line.worst[line.given]?.second ?: continue
                val chosen = line.worst[line.chosen]?.second ?: Double.MAX_VALUE

                assertTrue(chosen >= given - REACH_EPSILON, "${case.name} ${line.shape} keeps ${line.chosen} at $chosen, the given ${line.given} reaches $given")
            }
        }
    }

    @Test
    fun `a class whose readings are all fixed keeps the largest photograph that loses no line and passes the product guard`() {
        var fixedClasses = 0

        for (case in cases) {
            val fit = fitLawWords(case.given, case.meter())

            for (line in fit.lines.filter { it.worst.isEmpty() }) {
                fixedClasses++
                val admissible = line.band.filter { cells ->
                    cells == line.given || (cells !in line.refused && !addsLine(case, line.shape, cells))
                }

                assertEquals(admissible.max(), line.chosen, "${case.name} ${line.shape} keeps ${line.chosen} of $admissible")
                assertEquals(false, line.floorStopped, "${case.name} ${line.shape}")
            }
        }

        // The control: the story's headline does not move with the photograph, so some class of some case has only fixed readings.
        assertTrue(fixedClasses > 0, "no class had only fixed readings")
    }

    @Test
    fun `a photograph share costs the product when it cuts or covers more of it, or draws it under four fifths of its size`() {
        val was = WordsReading("size/en", 80.0, 1.0, emptySet(), cut = 0.01, size = 0.4, covered = 0.02)

        assertEquals(false, productLost(listOf(was), listOf(WordsReading("size/en", 90.0, 1.0, emptySet(), cut = 0.01, size = 0.33, covered = 0.02))))
        assertEquals(true, productLost(listOf(was), listOf(WordsReading("size/en", 90.0, 1.0, emptySet(), cut = 0.02, size = 0.4, covered = 0.02))))
        assertEquals(true, productLost(listOf(was), listOf(WordsReading("size/en", 90.0, 1.0, emptySet(), cut = 0.01, size = 0.4, covered = 0.03))))
        assertEquals(true, productLost(listOf(was), listOf(WordsReading("size/en", 90.0, 1.0, emptySet(), cut = 0.01, size = 0.31, covered = 0.02))))
        assertEquals(false, productLost(listOf(WordsReading("size/en", 80.0, 1.0, emptySet())), listOf(WordsReading("size/en", 90.0, 1.0, emptySet()))))
    }

    /** True when the laws' layout of [shape] at [cells] cells is refused, or leaves out a line that the plan as given kept. */
    private fun addsLine(case: WordsCase, shape: AspectClass, cells: Int): Boolean {
        val resolved = resolveSystem(checkNotNull(case.given.plan.direction), mutableListOf()).forPicture(case.meter().pictureKind)
        val plan = mendPlan(case.given.plan.with(shape, lawLayoutAt(shape, resolved, cells))).plan
        val template = (compilePlan(plan, case.id) as? PlanResult.Ok)?.value ?: return true

        if (checkPlan(plan).isNotEmpty())
            return true

        val meter = case.meter()
        val before = meter.read(case.given.template, shape).associateBy { it.key }

        return meter.read(template, shape).any { (it.leftOut - before.getValue(it.key).leftOut).isNotEmpty() }
    }

    /** [this] told nothing of the picture's kind, as a meter of an older caller is. */
    private fun WordsMeter.unread(): WordsMeter {
        val meter = this

        return object : WordsMeter by meter {
            override val pictureKind: PictureKind? = null
        }
    }

    @Test
    fun `for a pack shot the stage keeps what the pack shot law wrote in every class it lays again, the tone none and a window, and told no kind it does not`() {
        val packs = cases.filter { !it.cutout && it.meter().pictureKind == PictureKind.PACK_SHOT }
        var laidAgain = 0
        var tonedWithoutKind = 0

        for (case in packs) {
            val fit = fitLawWords(case.given, case.meter())
            laidAgain += fit.mends.size

            for (shape in planShapes) {
                val picture = checkNotNull(fit.accepted.plan.layouts[shape]?.picture)

                assertEquals(PictureTone.NONE, picture.tone, "${case.name} ${shape.name}")
                assertTrue(picture.area.w < GRID || picture.area.h < GRID, "${case.name} ${shape.name}: the photograph is not the whole artboard")
            }

            val unread = fitLawWords(case.given, case.meter().unread())
            tonedWithoutKind += planShapes.count { unread.accepted.plan.layouts[it]?.picture?.tone != PictureTone.NONE }
        }

        assertTrue(packs.size >= referenceDirections.size, "positive control: a seeded brand's photograph of its product is a pack shot")
        assertTrue(laidAgain > 0, "positive control: the stage lays at least one class again")
        assertTrue(tonedWithoutKind > 0, "positive control: a stage that is not told the kind lays a class with a tone")
    }

    @Test
    fun `two runs give equal plans`() {
        for (case in cases.filter { it.brand === cases.first().brand && !it.cutout }) {
            val first = fitLawWords(case.given, case.meter())
            val second = fitLawWords(case.given, case.meter())

            assertEquals(encodePlan(first.accepted.plan), encodePlan(second.accepted.plan), case.name)
            assertEquals(first.mends, second.mends, case.name)
        }
    }
}
