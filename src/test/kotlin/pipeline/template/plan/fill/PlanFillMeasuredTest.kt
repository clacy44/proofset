package io.github.clacy44.creative.pipeline.template.plan.fill

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.ExampleProduct
import io.github.clacy44.creative.pipeline.template.SplitExample
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.locatedAt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private const val MEASURED_DIR = "src/test/resources/layout-fill-plans/"

private val measuredFixtures = listOf(
    "live1-1-arch.json",
    "live1-2-red-geometric.json",
    "live1-3-orbit.json",
    "live2-1-orbit.json",
    "live2-2-arch.json",
    "live2-3-diagonal-flash-script.json"
).map { MEASURED_DIR + it }

/** The plans the measured fill is held to: the six the model wrote and the four system plans. */
private val measuredPlans: List<Pair<String, LayoutPlan>> by lazy {
    buildList {
        measuredFixtures.mapTo(this) { it to readPlan(it) }
        systemSpecs.mapTo(this) { "system " + it.id to it.plan }
    }
}

private val examplesOfBrands: List<SplitExample> by lazy { exampleBrands.map { brand -> splitExamples.first { it.brand === brand } } }

/** The meter of the campaign [example] belongs to: every size, both languages. */
private fun meterOf(example: SplitExample): WordsMeter =
    campaignMeter(
        builtInFormats(),
        listOf("en", "es-MX").associateWith { example.content(it) },
        example.brand.tokens,
        exampleFonts
    )

private fun acceptedOf(plan: LayoutPlan): AcceptedPlan = AcceptedPlan(plan, compiled(plan))

private val stackedShapes = listOf(AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.PORTRAIT)

@Tag("slow")
class PlanFillMeasuredTest {
    @Test
    fun `the headline is no smaller at any size after the measured fill, and no line is left out or squeezed that was not before`() {
        for (example in examplesOfBrands) {
            val meter = meterOf(example)

            for ((name, plan) in measuredPlans) {
                val accepted = acceptedOf(plan)
                val filled = fillPlan(accepted, meter)

                for (shape in planShapes) {
                    val before = meter.read(accepted.template, shape)
                    val after = meter.read(filled.accepted.template, shape)
                    assertTrue(before.isNotEmpty(), "$name ${shape.word}: the meter read no size")
                    assertEquals(null, worsened(before, after), "$name ${shape.word} ${example.brand.id}")

                    for (was in before) {
                        val now = after.first { it.key == was.key }
                        assertTrue(now.headline >= was.headline - 0.01, "$name ${shape.word} ${was.key}: headline ${was.headline} became ${now.headline}")
                        assertTrue(now.subject >= was.subject * 0.98, "$name ${shape.word} ${was.key}: the picture's subject was ${was.subject} of the frame and became ${now.subject}")
                    }
                }
            }
        }
    }

    @Test
    fun `a plan filled with the meter passes the written rules, compiles, and is filled again to the same plan`() {
        val meter = meterOf(examplesOfBrands.first())

        for ((name, plan) in measuredPlans) {
            val once = fillPlan(acceptedOf(plan), meter)
            assertEquals(emptyList(), checkPlan(once.accepted.plan), name)
            assertNotNull(compilePlan(once.accepted.plan, "made-measured").takeIf { it is PlanResult.Ok }, name)
            val twice = fillPlan(once.accepted, meter)
            assertEquals(emptyList(), twice.shapes, "$name: a second fill changed ${twice.mends}")
            assertEquals(once.accepted.plan, twice.accepted.plan, name)
        }
    }

    @Test
    fun `words that were given more rows than they reach hand them back to the picture, and the two meet`() {
        // A meter that reads the same headline at every size whatever the area (the picture is read as the engine draws
        // it): the words never gain from room, and every row they are given is one too many.
        val real = meterOf(examplesOfBrands.first())
        val meter = WordsMeter { template, shape -> real.read(template, shape).map { WordsReading(it.key, 50.0, 3.0, emptySet(), it.subject) } }
        var trimmed = 0
        var met = 0
        var kept = 0
        val seen = mutableListOf<String>()

        for ((name, plan) in measuredPlans)
            for (shape in stackedShapes) {
                val layout = plan.layouts[shape] ?: continue
                val picture = layout.picture?.area ?: continue
                val text = layout.text.area

                if (text.x >= picture.x + picture.w || picture.x >= text.x + text.w || picture.y + picture.h > text.y)
                    continue // only a picture above the words

                // The picture some rows shorter on the side of the words and the words as many rows taller on that side:
                // rows the words do not need and the picture lacks.
                val extra = (3 downTo 1).firstNotNullOfOrNull { rows -> planWithRowsGiven(plan, shape, rows) } ?: continue
                val before = checkNotNull(extra.layouts[shape])
                val filled = fillPlan(acceptedOf(extra), meter)
                val after = checkNotNull(filled.accepted.plan.layouts[shape])
                seen += "$name ${shape.word}: words ${before.text.area} -> ${after.text.area}, picture ${before.picture!!.area} -> ${after.picture!!.area}; ${filled.refusals.filter { it.shape == shape }}"

                if (after.text.area.h < before.text.area.h) {
                    trimmed++

                    if (deviceNextToPicture(after))
                        kept++
                    else {
                        met++
                        assertTrue(
                            after.picture.area.visibleCells() > before.picture.area.visibleCells(),
                            "$name ${shape.word}: the rows the words gave back went to the picture"
                        )
                        assertTrue(
                            after.text.area.y - (after.picture.area.y + after.picture.area.h) <= 1,
                            "$name ${shape.word}: the picture and the words meet"
                        )
                    }

                    assertEquals(emptyList(), checkPlan(filled.accepted.plan), name)
                }
            }

        assertTrue(trimmed > 0, "at least one of the plans gave rows back: ${seen.joinToString("\n")}")
        assertTrue(met > 0, "at least one of the plans proved the meeting: kept apart by a device $kept, trimmed $trimmed")
    }

    @Test
    fun `a device on the rows between the words and the picture keeps the two apart, and the fill does not grow the picture over it`() {
        val real = meterOf(examplesOfBrands.first())
        val meter = WordsMeter { template, shape -> real.read(template, shape).map { WordsReading(it.key, 50.0, 3.0, emptySet(), it.subject) } }
        val plan = readPlan(MEASURED_DIR + "live1-1-arch.json")
        val shape = AspectClass.PORTRAIT
        val given = checkNotNull(planWithRowsGiven(plan, shape, 2))
        val before = checkNotNull(given.layouts[shape])
        val filled = fillPlan(acceptedOf(given), meter)
        val after = checkNotNull(filled.accepted.plan.layouts[shape])
        val picture = checkNotNull(after.picture).area

        assertTrue(after.text.area.h < before.text.area.h, "the words gave rows back: ${before.text.area} -> ${after.text.area}")
        assertTrue(after.text.area.y - picture.bottom > 1, "the words and the picture are kept apart: picture $picture, words ${after.text.area}")
        assertTrue(deviceNextToPicture(after), "a device lies on the row next to the picture: ${after.panels}")
        assertEquals(emptyList(), checkPlan(filled.accepted.plan))
    }

    /**
     * [plan] with the picture of [shape] [rows] shorter on the side of the words and the words as many rows taller on
     * that side, when that leaves the picture three rows and the written rules accept it; null otherwise.
     */
    private fun planWithRowsGiven(plan: LayoutPlan, shape: AspectClass, rows: Int): LayoutPlan? {
        val layout = plan.layouts[shape] ?: return null
        val picture = layout.picture?.area ?: return null
        val text = layout.text.area

        if (picture.h - rows < 3 || text.y - rows < picture.y + picture.h - rows)
            return null

        return plan.withShape(shape) {
            it.copy(
                picture = it.picture!!.copy(area = picture.copy(h = picture.h - rows)),
                text = it.text.copy(area = text.copy(y = text.y - rows, h = text.h + rows))
            )
        }.takeIf { checkPlan(it).isEmpty() }
    }

    /**
     * True when a device ([isDevice], the fill's own test) lies on the row of cells next to the picture on the side of
     * the words, across the picture's columns: the fill grows the picture over no device (FillObstacles.kt), so the
     * picture stops there and the device sits between the two.
     */
    private fun deviceNextToPicture(layout: ShapeLayout): Boolean {
        val picture = checkNotNull(layout.picture).area
        val next = Area(x = picture.x, y = picture.bottom, w = picture.w, h = 1)

        return layout.panels.any { isDevice(it, layout) && it.area.shares(next) }
    }

    @Test
    fun `a legal line between the words and the picture follows the words when they give rows back, and the picture takes the rows`() {
        val meter = meterOf(examplesOfBrands.first { it.brand.id == "larkwell" })
        val plan = readPlan(MEASURED_DIR + "live1-3-orbit.json")
        val before = checkNotNull(plan.layouts[AspectClass.SKYSCRAPER])
        val after = checkNotNull(fillPlan(acceptedOf(plan), meter).accepted.plan.layouts[AspectClass.SKYSCRAPER])
        assertTrue(after.text.area.h < before.text.area.h, "the words gave rows back: ${before.text.area} -> ${after.text.area}")
        assertTrue(after.legal.area.y + after.legal.area.h == after.text.area.y + after.text.area.h || after.legal.area.y == after.text.area.y + after.text.area.h, "the legal line lies against the words: legal ${after.legal.area}, words ${after.text.area}")
        val picture = checkNotNull(after.picture).area
        assertTrue(
            picture.visibleCells() > checkNotNull(before.picture).area.visibleCells(),
            "the picture took the rows"
        )
        assertTrue(
            picture.y == after.legal.area.y + after.legal.area.h || picture.y + picture.h == after.legal.area.y,
            "the picture meets the legal line: picture $picture, legal ${after.legal.area}"
        )
    }

    @Test
    fun `where a button or the badge lies between the words and the picture the rows are not handed over, and the refusal says why`() {
        val meter = meterOf(examplesOfBrands.first())
        val plan = systemSpecs.first { it.id == "calm-round" }.plan
        val filled = fillPlan(acceptedOf(plan), meter)
        val refusals = filled.refusals.filter { it.shape == AspectClass.SKYSCRAPER && it.step == FillStep.TRIM }
        assertTrue(refusals.any { "between the words and the picture" in it.reason }, refusals.toString())
        assertEquals(
            checkNotNull(plan.layouts[AspectClass.SKYSCRAPER]).text.area.h,
            checkNotNull(filled.accepted.plan.layouts[AspectClass.SKYSCRAPER]).text.area.h
        )
    }

    /**
     * A meter for one photograph of [product] as the campaign shows it uncut: the example's own words, the hero set,
     * and the photograph's [facts] given to the meter.
     */
    private fun uncutMeter(brand: ExampleBrand, product: ExampleProduct, facts: PictureFacts?): WordsMeter =
        campaignMeter(
            builtInFormats(),
            listOf("en", "es-MX").associateWith { brand.content(product, it) },
            brand.tokens,
            exampleFonts,
            listOfNotNull(facts?.let { LabeledFacts("product 1", "hero/${product.id}", it) })
        )

    private fun portraitPicture(filled: FilledPlan): Area? = filled.accepted.plan.layouts[AspectClass.PORTRAIT]
        ?.picture
        ?.area

    /**
     * The system plan flash-script with the band behind the picture of its portrait taken out. The fill does not grow a
     * picture over a device (FillObstacles.kt), and that band is one, so the picture of the plan as written keeps its
     * width; without the band the fill can widen it, which is what the two tests below measure the cut of.
     */
    private fun flashScriptWithoutPortraitBand(): AcceptedPlan = acceptedOf(
        systemSpecs.first { it.id == "flash-script" }.plan.withShape(AspectClass.PORTRAIT) { layout ->
            layout.copy(panels = layout.panels.filter { it.shape != PanelShape.BAND_UP })
        }
    )

    @Test
    fun `the fill never cuts the subject more, so flash-script, without the band the picture would grow over, is left as it is for each uncut pack shot that a wider window would cut, and no size cuts more after the fill than before`() {
        val plan = flashScriptWithoutPortraitBand()
        val written = checkNotNull(plan.plan.layouts[AspectClass.PORTRAIT]?.picture?.area)
        var widenedWithoutFacts = 0
        var checked = 0

        for (brand in exampleBrands)
            for (product in brand.products) {
                val facts = measurePicture(ImageIO.read(Path.of(product.picture).toFile())).let {
                    if (product.id == "citrus-sparkling-water") it.locatedAt(Frac(0.415, 0.32, 0.17, 0.435)) else it
                }

                if (facts.subject == null)
                    continue

                val meter = uncutMeter(brand, product, facts)
                val filled = fillPlan(plan, meter)
                val bare = fillPlan(plan, uncutMeter(brand, product, null))

                for (shape in planShapes) {
                    val before = meter.read(plan.template, shape)
                    val after = meter.read(filled.accepted.template, shape)
                    assertTrue(before.isNotEmpty(), "${brand.id}/${product.id} ${shape.word}: the meter read no size")

                    for (was in before) {
                        val now = after.first { it.key == was.key }
                        assertTrue(now.cut <= was.cut + 0.005, "${brand.id}/${product.id} ${shape.word} ${was.key}: the pack shot was cut ${was.cut} and became ${now.cut}")
                    }
                }

                // Positive control: without the photograph's facts the same fill does widen this picture, so it is the cut
                // that is refused, not the step that is out of reach. A pack shot is the case the rule is for: its window
                // may not be widened where that cuts it. A located scene is measured by its box and may still widen where
                // the box stays in view.
                if (portraitPicture(bare) != written && facts.kind == PictureKind.PACK_SHOT) {
                    widenedWithoutFacts++
                    assertEquals(written, portraitPicture(filled), "${brand.id}/${product.id}: the fill widened the portrait picture of flash-script, which cuts the pack shot more")
                }

                println("FILL-CUT ${brand.id}/${product.id} kind=${facts.kind} bareWidened=${portraitPicture(bare) != written} meteredPortrait=${portraitPicture(filled)}")
                checked++
            }

        assertTrue(checked >= 2, "positive control: $checked photographs checked")
        println("FILL-CUT checked=$checked widenedWithoutFacts=$widenedWithoutFacts")
        assertTrue(widenedWithoutFacts >= 1, "positive control: at least one photograph would have had the picture widened without the facts")
    }

    @Test
    fun `a picture that can grow without cutting its subject still grows when the meter knows the photograph`() {
        val plan = flashScriptWithoutPortraitBand()
        val written = checkNotNull(plan.plan.layouts[AspectClass.PORTRAIT]?.picture?.area)
        val brand = exampleBrands.first()
        val product = brand.products.first()
        // A small subject in the lower half of a square photograph (the plan's focus is bottom) stays in view in any
        // window the fill can give it.
        val centered = PictureFacts(1200, 1200, PictureKind.PACK_SHOT, Frac(0.35, 0.6, 0.3, 0.3), null)
        val filled = fillPlan(plan, uncutMeter(brand, product, centered))
        val bare = fillPlan(plan, uncutMeter(brand, product, null))
        assertNotEquals(written, portraitPicture(bare), "positive control: the picture of the portrait can grow")
        assertEquals(
            portraitPicture(bare),
            portraitPicture(filled),
            "a subject that is never cut does not hold the picture back"
        )
    }
}
