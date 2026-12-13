package io.github.clacy44.creative.pipeline.template.plan.compiler.marks

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * A panel of marks that stands against the legal line is moved clear of it as one piece, not thinned: the hatch under the
 * legal line of the skyscrapers and the chevrons under it in the half-page keep every part.
 */
@Tag("slow")
class MarksMovedClearTest {
    private val plan = readPlan("src/test/resources/layout-plans/marks-every-word.json")
    private val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "made-test")).value

    private fun movedPanel(formatId: String, word: PanelShape) {
        val brand = exampleBrands.first()
        val format = builtInFormats().first { it.id == formatId }
        val shape = aspectClassOf(format.width, format.height)
        val number = checkNotNull(plan.layouts[shape]).panels.indexOfFirst { it.shape == word } + 1
        val wanted = template.layouts.getValue(shape).shapes.count { it.slot.startsWith("panel-$number-m") }
        val copy = proofCampaignOf(brand).copy.getValue("en")
        val built = assertIs<BuildResult.Built>(buildDocument(template, format, copy, brand.tokens, exampleFonts), formatId)
        val parts = built.document.layers.filterIsInstance<Layer.Shape>().filter { it.slot?.startsWith("panel-$number-m") == true }
        val legal = built.document.layers.first { it.slot == "legal" }
        val room = CLEARANCE * frameOf(format).u

        assertTrue(wanted > 0, "$formatId has parts to draw")
        assertEquals(wanted, parts.size, "$formatId keeps every part of its ${word.name}")
        assertTrue(parts.all { it.y >= legal.y + legal.height + room }, "$formatId: the panel stands a clearance under the legal line")
        assertTrue(parts.all { it.y <= legal.y + legal.height + 2 * room }, "$formatId: and moved by at most two clearances")
    }

    @Test
    fun `the hatch of the skyscrapers and the chevrons of the half-page move a clearance off the legal line and keep every part`() {
        movedPanel("skyscraper", PanelShape.HATCH)
        movedPanel("wide-skyscraper", PanelShape.HATCH)
        movedPanel("half-page", PanelShape.CHEVRONS)
    }
}
