package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private val spaces = Regex("\\s+")

class HeadlineBalanceTest {
    private val brand = exampleBrands.first()
    private val content = brand.content(brand.products.first(), "en")
    private val context = brand.context("en")
    private val portrait = builtInFormats().first { it.id == "social-portrait" }

    private fun reference(file: String, type: PlanType): Template {
        val answer = referenceDirections.first { it.file == file }.answer
        val plan = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, type)).plan

        return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "balance-$file"), file).value
    }

    private fun build(template: Template): CreativeDocument {
        val result = buildDocument(template, portrait, content, brand.tokens, exampleFonts)

        return assertIs<BuildResult.Built>(result, template.id).document
    }

    private fun CreativeDocument.text(slot: String): Layer.Text? = layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == slot }

    @Test
    fun `the balanced width is within one step and the slack of the narrowest width that fits`() {
        val threshold = 412.3
        val slack = 6.0
        val width = balancedWidth(900.0, 2, slack) { it >= threshold }

        assertTrue(width >= threshold + slack, "$width")
        assertTrue(width < threshold + slack + BALANCE_STEP_PX, "$width")
    }

    @Test
    fun `a text of one line, and a text that does not fit the full width, keep the full width`() {
        assertEquals(900.0, balancedWidth(900.0, 1, 6.0) { it >= 100.0 })
        assertEquals(900.0, balancedWidth(900.0, 0, 6.0) { it >= 100.0 })
        assertEquals(900.0, balancedWidth(900.0, 3, 6.0) { false })
    }

    @Test
    fun `the slack never takes the width past the full width`() {
        assertEquals(900.0, balancedWidth(900.0, 2, 6.0) { it >= 897.0 })
    }

    @Test
    fun `the headline of a directed Red Cut build is set in a narrower box, over the same lines and at the same size, and ends on two words or more`() {
        val directed = reference("ref-5-red", PlanType.DIAGONAL)
        assertTrue(directed.directed)

        val wide = build(directed.copy(directed = false))
        val balanced = build(directed)
        val column = assertNotNull(wide.text("headline"))
        val narrow = assertNotNull(balanced.text("headline"))

        // The directed build sets its headline larger than the plain one (it grows into the height its column leaves over), so the
        // headline that is not balanced is the same layer in the whole width of the column.
        val full = narrow.copy(width = column.width)
        val before = assertNotNull(measureLayer(full, context).text)
        val after = assertNotNull(measureLayer(narrow, context).text)

        assertTrue(narrow.width < full.width, "balanced ${narrow.width}, column ${full.width}")
        assertEquals(full.text, narrow.text)
        assertEquals(before.lines, after.lines)
        assertTrue(abs(before.fontSize - after.fontSize) < 0.01, "${before.fontSize} and ${after.fontSize}")
        assertTrue(!after.overflow)
        assertEquals(full.fit?.maxLines, narrow.fit?.maxLines)
        assertEquals(wide.origin?.dropped, balanced.origin?.dropped)

        val lastWord = narrow.text.trim().split(spaces).last()
        val alone = assertNotNull(measureLayer(narrow.copy(text = lastWord, width = 100_000.0, fit = null), context).text)

        assertTrue(after.lineWidths.last() > alone.lineWidths.last() + 1.0, "last line ${after.lineWidths.last()}, last word ${alone.lineWidths.last()}")
    }

    @Test
    fun `the box of a balanced headline holds the lines and keeps the edge its alignment holds`() {
        val directed = reference("ref-5-red", PlanType.DIAGONAL)
        val full = assertNotNull(build(directed.copy(directed = false)).text("headline"))
        val narrow = assertNotNull(build(directed).text("headline"))
        val widest = assertNotNull(measureLayer(narrow, context).text).lineWidths.max()

        assertTrue(narrow.width >= widest, "box ${narrow.width}, widest line $widest")
        assertTrue(narrow.x >= full.x - 0.01 && narrow.x + narrow.width <= full.x + full.width + 0.01)
    }

    @Test
    fun `a built-in family build keeps the headline in the whole column`() {
        val document = build(checkNotNull(builtInTemplate("arch")))
        val headline = assertNotNull(document.text("headline"))
        val column = assertNotNull(document.text("eyebrow") ?: document.text("subheadline"))

        assertEquals(column.width, headline.width, 0.0)
        assertEquals(column.x, headline.x, 0.0)
    }
}
