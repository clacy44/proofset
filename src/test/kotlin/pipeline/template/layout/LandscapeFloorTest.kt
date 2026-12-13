package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.evaluateLength
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.seam.DISC_MIN_SHARE
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.encodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The slots whose landscape size keeps the square's share. */
private val floored = listOf("cta", "eyebrow", "subheadline")

class LandscapeFloorTest {
    private val brand = exampleBrands.first()
    private val content = brand.content(brand.products.first(), "en")
    private val nominal = builtInFormats().first { aspectClassOf(it) == AspectClass.LANDSCAPE }
    private val widescreen = builtInFormats().first { it.id == "widescreen" }

    private fun familyOf(file: String): PlanType = when (file) {
        "ref-4-curve" -> PlanType.ORBIT
        "ref-2-navy" -> PlanType.FULLBLEED
        else -> PlanType.DIAGONAL
    }

    private fun px(length: String): Double = evaluateLength(length, nominal.width.toDouble(), nominal.height.toDouble())

    private fun reference(file: String, type: PlanType): Template {
        val answer = referenceDirections.first { it.file == file }.answer
        val plan = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, type)).plan

        return compiled(plan, "floor-$file")
    }

    private fun compiled(plan: LayoutPlan, id: String): Template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, id), id).value

    private fun build(template: Template, format: Format): CreativeDocument =
        assertIs<BuildResult.Built>(buildDocument(template, format, content, brand.tokens, exampleFonts), template.id).document

    private fun CreativeDocument.headline(): Layer.Text = layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }

    private fun CreativeDocument.button(): Layer.Cta = layers.filterIsInstance<Layer.Cta>().first { it.slot == "cta" }

    private fun ClassLayout.item(slot: String) = stacks.flatMap { it.items }.firstOrNull { it.slot == slot }

    @Test
    fun `a layout whose minimum is under the square's maximum is raised to it, and one that is not is left as it is`() {
        val family = checkNotNull(builtInTemplate("diagonal"))
        val landscape = family.layouts.getValue(AspectClass.LANDSCAPE)
        val square = family.layouts.getValue(AspectClass.SQUARE)
        val raised = withSquareFloor(landscape, square)

        for (slot in floored) {
            val before = assertNotNull(landscape.item(slot)).style
            val after = assertNotNull(raised.item(slot)).style
            val share = assertNotNull(square.item(slot)).style

            if (px(share.maxSize) > px(before.minSize)) {
                assertEquals(share.maxSize, after.minSize, slot)
                assertTrue(px(after.maxSize) >= px(before.maxSize), slot)
            } else
                assertEquals(before, after, slot)
        }

        assertEquals(raised, withSquareFloor(raised, square))
        assertEquals(landscape.item("headline"), raised.item("headline"))
    }

    @Test
    fun `the compiler writes no floor into the landscape layout of a directed plan`() {
        for (direction in referenceDirections) {
            val template = reference(direction.file, familyOf(direction.file))
            val landscape = template.layouts.getValue(AspectClass.LANDSCAPE)
            val square = template.layouts.getValue(AspectClass.SQUARE)

            val minimum = px(assertNotNull(landscape.item("cta")).style.minSize)

            assertTrue(template.directed, direction.file)
            assertNotNull(flooredAt(template, nominal), direction.file)
            assertTrue(minimum < px(assertNotNull(square.item("cta")).style.maxSize), direction.file)
        }
    }

    @Test
    fun `Red Cut at 1200 x 628 keeps the floor because the headline is no smaller, and the button and the small text are larger`() {
        val template = reference("ref-5-red", PlanType.DIAGONAL)
        val (drawn, _) = floorDecided(template, nominal, content, brand.tokens, exampleFonts)
        val plain = build(template.copy(directed = false), nominal)
        val raised = build(template, nominal)

        assertNotSame(template, drawn)
        assertTrue(raised.headline().fontSize >= plain.headline().fontSize - 0.01)
        assertTrue(raised.button().fontSize > plain.button().fontSize, "${raised.button().fontSize} and ${plain.button().fontSize}")

        for (slot in floored) {
            val minimum = px(assertNotNull(drawn.layouts.getValue(AspectClass.LANDSCAPE).item(slot)).style.minSize)
            val share = px(assertNotNull(template.layouts.getValue(AspectClass.SQUARE).item(slot)).style.maxSize)

            assertTrue(minimum >= share - 1e-9, slot)
        }
    }

    @Test
    fun `Navy at 1200 x 628 and at widescreen drops the floor because the headline would shrink, and is built as without it`() {
        val template = reference("ref-2-navy", PlanType.FULLBLEED)

        for (format in listOf(nominal, widescreen)) {
            val (drawn, built) = floorDecided(template, format, content, brand.tokens, exampleFonts)
            val plain = build(template.copy(directed = false), format)
            val without = build(template, format)
            val raised = build(assertNotNull(flooredAt(template, format)), format)

            assertSame(template, drawn, format.id)
            assertTrue(without.headline().fontSize >= plain.headline().fontSize - 0.01, "a directed build's headline is no smaller than a plain one's at ${format.id}")
            assertTrue(raised.headline().fontSize < without.headline().fontSize - 0.01, "the floor shrinks the headline at ${format.id}")
            assertEquals(without.headline().fontSize, assertIs<BuildResult.Built>(built).document.headline().fontSize, 0.01, format.id)
            assertEquals(without.button().width, assertIs<BuildResult.Built>(built).document.button().width, 0.01, format.id)
        }
    }

    @Test
    fun `the floor is kept only where the headline is no smaller and no line is left out or squeezed that the build without it draws`() {
        val landscapes = builtInFormats().filter { aspectClassOf(it) == AspectClass.LANDSCAPE }
        var witnesses = 0

        for (direction in referenceDirections) {
            val template = reference(direction.file, familyOf(direction.file))

            for (brand in exampleBrands) {
                for (locale in exampleLocales) {
                    val campaign = brand.content(brand.products.first(), locale)

                    for (words in listOf(campaign, limitCopy(campaign))) {
                        for (format in landscapes) {
                            val plain = assertIs<BuildResult.Built>(buildAsDesigned(template, format, words, brand.tokens, exampleFonts)).document
                            val floored = flooredAt(template, format) ?: continue
                            val raised = assertIs<BuildResult.Built>(buildAsDesigned(floored, format, words, brand.tokens, exampleFonts)).document
                            val (drawn, _) = floorDecided(template, format, words, brand.tokens, exampleFonts)
                            val where = "${direction.file} ${brand.id} $locale ${format.id}"

                            val larger = raised.headline().fontSize >= plain.headline().fontSize - 0.01
                            val left = raised.origin?.dropped.orEmpty().map { it.slot }.filter { it != "badge" }
                            val squeezed = raised.origin?.squeezed.orEmpty().map { it.slot }
                            val loses = !plain.origin?.dropped.orEmpty().map { it.slot }.containsAll(left) ||
                                !plain.origin?.squeezed.orEmpty().map { it.slot }.containsAll(squeezed)

                            assertEquals(larger && !loses, drawn !== template, where)

                            if (larger && loses)
                                witnesses++
                        }
                    }
                }
            }
        }

        assertTrue(witnesses > 0, "no reference, brand, copy and size makes the floor leave out a line with the headline no smaller")
    }

    @Test
    fun `only a directed template at a landscape class size is floored`() {
        val directed = reference("ref-5-red", PlanType.DIAGONAL)
        val square = builtInFormats().first { it.id == "social-square" }

        assertNull(flooredAt(directed, square))
        assertNull(flooredAt(directed.copy(directed = false), nominal))
        assertNull(flooredAt(checkNotNull(builtInTemplate("diagonal")), nominal))
    }

    @Test
    fun `a directed Soft Arc build at 1200 x 628 draws the button as a disc of at least the disc minimum of the short side, or as a pill`() {
        val button = build(reference("ref-4-curve", PlanType.ORBIT), nominal).button()
        val small = DISC_MIN_SHARE * minOf(nominal.width, nominal.height)

        if (button.width > button.height + 0.5)
            assertTrue(button.cornerRadius >= button.height / 2 - 0.5, "a pill is round at its ends")
        else
            assertTrue(button.width >= small - 0.5, "a disc of ${button.width} px is under $small px")
    }

    @Test
    fun `a plan with no direction compiles to a template that is not directed, is never floored, and builds as it did`() {
        val template = compiled(basePlan, "floor-legacy")

        assertNull(basePlan.direction)
        assertFalse(template.directed)
        assertFalse(encodeTemplate(template).contains("directed"))
        assertNull(flooredAt(template, nominal))
        assertSame(template, floorDecided(template, nominal, content, brand.tokens, exampleFonts).first)
    }
}
