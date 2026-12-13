package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.direct.law.LARGE_DEVICE_FLOOR
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.mix
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A wash is drawn at a mix at which it can be told from its ground: at least 1.30 to 1 against it. The ground is the ink of a dark
 * brand and the words are white, so that no copy decides the mix: the swath's color decides, from one that reaches the floor at the
 * mix a wash starts at, through one that needs more, to one that no mix lifts.
 */
class WashFloorTest {
    private val brand = migasol
    private val format = builtInFormats().first { it.id == "social-square" }
    private val content = brand.content(brand.products.first(), "en")
    private val ink = Color(11, 11, 15)

    private fun template(swathHex: String): Template {
        val swath = riderOf(1, RiderShape.SWATH, RiderPlace.ACROSS).copy(color = swathHex)
        val base = seamTemplate(seamOf(SeamKind.STRAIGHT, riders = listOf(swath)), circleButton = false)

        return base.copy(
            layouts = base.layouts.mapValues { (_, layout) ->
                layout.copy(
                    background = "#0b0b0f",
                    stacks = layout.stacks.map { stack ->
                        stack.copy(items = stack.items.map { item -> item.copy(style = item.style.copy(color = "#ffffff", accent = null)) })
                    }
                )
            }
        )
    }

    private fun built(swathHex: String): CreativeDocument =
        assertIs<BuildResult.Built>(buildDocument(template(swathHex), format, content, brand.tokens, exampleFonts)).document

    private fun washes(document: CreativeDocument): List<Layer> = document.layers.filter { it.slot.orEmpty().startsWith("wash-") }

    private fun contrastAt(swath: Color, opacity: Double): Double = contrastRatio(mix(swath, opacity, ink), ink)

    @Test
    fun `a swath that is too near the ground at the starting mix is drawn at the least mix that reaches the wash floor, and a sentence says so`() {
        val swath = Color(0x5a, 0x5f, 0x6a)
        val document = built("#5a5f6a")
        val opacity = washes(document).map { it.opacity }.distinct().single()

        assertTrue(contrastAt(swath, WASH_MIX) < LARGE_DEVICE_FLOOR, "positive control: the starting mix is not seen")
        assertTrue(contrastAt(swath, opacity) >= LARGE_DEVICE_FLOOR, "the mix chosen is seen: $opacity")
        assertTrue(contrastAt(swath, opacity - WASH_MIX_STEP) < LARGE_DEVICE_FLOOR, "and no lower step is: $opacity")
        assertTrue(opacity > WASH_MIX && opacity <= WASH_MIX_MAX, "the mix rose within its limit: $opacity")
        assertTrue(document.origin?.washNote.orEmpty().startsWith("The wash is drawn at"), document.origin?.washNote.toString())
    }

    @Test
    fun `a swath that reaches the wash floor at the starting mix keeps it and says nothing`() {
        val swath = Color(0xc6, 0xf4, 0x32)
        val document = built("#c6f432")

        assertTrue(contrastAt(swath, WASH_MIX) >= LARGE_DEVICE_FLOOR, "positive control: the starting mix is seen")
        assertEquals(listOf(WASH_MIX), washes(document).map { it.opacity }.distinct())
        assertNull(document.origin?.washNote)
    }

    @Test
    fun `a swath that no mix lifts to the wash floor leaves its wash out with a sentence`() {
        val swath = Color(0x14, 0x14, 0x1a)
        val document = built("#14141a")

        assertTrue(contrastAt(swath, WASH_MIX_MAX) < LARGE_DEVICE_FLOOR, "positive control: the most mix is not seen")
        assertEquals(emptyList(), washes(document))
        assertTrue(assertNotNull(document.origin?.washNote).startsWith("The wash is left out: at 50 percent"), document.origin?.washNote.toString())
    }
}
