package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.localesOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The round button that straddles the picture (Button.straddle, ButtonShape.CIRCLE), as the calm round system draws it.
 */
class PlanStraddleTest {
    private val calm: LayoutPlan by lazy { assertIs<PlanResult.Ok<LayoutPlan>>(
        decodePlan(planText("src/main/resources/layouts/systems/calm-round.json"))
    ).value }

    private val shapes = listOf(
        AspectClass.SKYSCRAPER,
        AspectClass.TALL,
        AspectClass.PORTRAIT,
        AspectClass.SQUARE,
        AspectClass.LANDSCAPE
    )

    private fun layoutOf(plan: LayoutPlan, shape: AspectClass): ShapeLayout = with(plan.layouts) {
        when (shape) { AspectClass.SKYSCRAPER -> skyscraper; AspectClass.TALL -> tall; AspectClass.PORTRAIT -> portrait; AspectClass.SQUARE -> square; else -> landscape }
    }

    private fun shares(a: Area, b: Area) = a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h

    private fun inside(a: Area, b: Area) = b.x <= a.x && b.y <= a.y && b.x + b.w >= a.x + a.w && b.y + b.h >= a.y + a.h

    private fun problemsWith(change: (ShapeLayout) -> ShapeLayout): List<String> = checkPlan(
        calm.withShape(AspectClass.SQUARE, change)
    )

    @Test
    fun `the circle is the last button shape, so every plan written before it keeps its meaning`() {
        assertEquals(
            listOf("pill", "rounded", "square", "circle"),
            ButtonShape.entries.map { ButtonShape.serializer().descriptor.getElementName(it.ordinal) }
        )
        assertEquals(ButtonShape.CIRCLE, ButtonShape.entries.last())
    }

    @Test
    fun `the calm round button is a circle that straddles the picture, shares cells with it and does not lie wholly inside it, in all five shapes`() {
        assertEquals(emptyList(), checkPlan(calm))

        for (shape in shapes) {
            val layout = layoutOf(calm, shape)
            val button = layout.button
            assertEquals(ButtonShape.CIRCLE, button.shape, shape.name)
            assertTrue(button.straddle, shape.name)
            val area = checkNotNull(button.area) { shape.name }
            val picture = checkNotNull(layout.picture).area
            assertTrue(shares(area, picture), "$shape: the button shares cells with the picture")
            assertTrue(!inside(area, picture), "$shape: the button is not wholly inside the picture")
        }
    }

    @Test
    fun `a straddling button wholly inside the picture is refused with the sentence that says so`() {
        val picture = checkNotNull(calm.layouts.square.picture).area
        val refused = problemsWith { it.copy(button = it.button.copy(area = Area(maxOf(picture.x, 0) + 1, picture.y + 1, 2, 2))) }
        assertTrue(refused.any { it.endsWith("button: it straddles the picture and lies wholly inside it; move its area so that part of it lies beyond the picture's edge") }, refused.toString())
    }

    @Test
    fun `a straddling button wholly on the ground is refused with the sentence that says so`() {
        val refused = problemsWith { it.copy(button = it.button.copy(area = Area(0, 10, 3, 2))) }
        assertTrue(refused.any { it.endsWith("button: it straddles the picture and lies wholly on the ground; move its area so that it shares cells with the picture") }, refused.toString())
    }

    @Test
    fun `a straddling button needs an area of its own and a picture to straddle, and a circle needs an area`() {
        val noArea = problemsWith { it.copy(button = it.button.copy(area = null)) }
        assertTrue(
            noArea.any { it.endsWith("button: a straddling button needs an area of its own; give it one") },
            noArea.toString()
        )
        val noPicture = problemsWith { it.copy(picture = null) }
        assertTrue(noPicture.any { it.endsWith("button: it straddles the picture, and this shape has none; write straddle false") }, noPicture.toString())
        val plainCircle = problemsWith { it.copy(button = it.button.copy(area = null, straddle = false)) }
        assertTrue(plainCircle.any { it.endsWith("button: a circle needs an area of its own; give it one") }, plainCircle.toString())
    }

    @Test
    fun `a button that does not straddle is not held to the straddle rules, and is not written with the key`() {
        val plain = calm.withShape(AspectClass.SQUARE) { it.copy(button = it.button.copy(straddle = false)) }
        val text = encodePlan(plain)
        assertEquals(4, Regex("\"straddle\":true").findAll(text).count(), "four shapes still write it")
        assertEquals(4, Regex("straddle").findAll(text).count(), "the shape that does not has no key")
        assertEquals(plain, assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(text)).value)
        assertEquals(false, assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(text)).value.layouts.square.button.straddle)
    }

    @Test
    fun `the round button keeps an aspect of one at every size of the presets, in both languages of both example brands`() {
        val template = assertIs<PlanResult.Ok<AcceptedPlan>>(
            acceptPlan(planText("src/main/resources/layouts/systems/calm-round.json"), "system-calm-round")
        ).value.template
        var checked = 0

        for (brand in exampleBrands)
            for (locale in localesOf(brand)) {
                val content = proofCampaignOf(brand).copy.getValue(locale)

                for (format in builtInFormats()) {
                    val class_ = aspectClassOf(format)

                    // the banner sizes fall back to the family's own layout
                    if (class_ == AspectClass.WIDE || class_ == AspectClass.STRIP)
                        continue

                    val doc = assertIs<BuildResult.Built>(
                        buildDocument(template, format, content, brand.tokens, exampleFonts),
                        "${brand.id} $locale ${format.id}"
                    ).document
                    val cta = doc.layers.filterIsInstance<Layer.Cta>().single { it.visible }
                    assertTrue(
                        abs(cta.width - cta.height) < 0.5,
                        "${brand.id} $locale ${format.id}: the button is ${cta.width} by ${cta.height}"
                    )
                    checked++
                }
            }

        val sized = builtInFormats().count { aspectClassOf(it) != AspectClass.WIDE && aspectClassOf(it) != AspectClass.STRIP }
        assertEquals(sized * 4, checked, "the positive control: every roomy size of two brands in two languages was built")
        assertTrue(checked >= 40, "$checked builds were checked")
    }
}
