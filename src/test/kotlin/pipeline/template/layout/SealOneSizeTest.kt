package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.BadgeSpec
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.migasol
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A seal (a round or a burst badge) of a directed design is one relative size, a sixth of the short side, at every size; a freehand plan's badge keeps its cells. */
class SealOneSizeTest {
    private val content = migasol.content(migasol.products.first(), "en")
    private val formats: List<Format> = listOf(1080 to 1080, 1080 to 1350, 1920 to 640, 1080 to 1920).map { (w, h) ->
        builtInFormats().first { it.width == w && it.height == h }
    }

    /** The diagonal template with a burst badge in the top right corner whose cell is a tenth of the short side across, not a sixth. */
    private fun templateOf(directed: Boolean): Template {
        val base = checkNotNull(builtInTemplate("diagonal"))
        val badge = BadgeSpec(
            box = BoxSpec("0.98w - 0.25u", "0.03h", "0.25u", "0.1u"),
            shape = BadgeShape.BURST,
            fill = "brand:accent",
            textColor = "brand:ink",
            font = "Inter",
            weight = 700,
            maxSize = "0.05u"
        )

        return base.copy(directed = directed, layouts = base.layouts.mapValues { (_, layout) -> layout.copy(badge = badge) })
    }

    private fun badgeOf(template: Template, format: Format): Layer.Badge? =
        assertIs<BuildResult.Built>(buildDocument(template, format, content, migasol.tokens, exampleFonts), format.id).document.layers
            .filterIsInstance<Layer.Badge>()
            .firstOrNull()

    @Test
    fun `a seal of a directed design is a square of a sixth of the short side at every size`() {
        var drawn = 0

        for (format in formats) {
            val badge = badgeOf(templateOf(directed = true), format) ?: continue

            assertEquals(min(format.width, format.height) / 6.0, badge.width, 0.5, "${format.id}: width")
            assertEquals(min(format.width, format.height) / 6.0, badge.height, 0.5, "${format.id}: height")
            drawn++
        }

        assertTrue(drawn >= 3, "positive control: the seal is drawn at $drawn of the four sizes")
    }

    @Test
    fun `a freehand plan's badge keeps the cell it was written in`() {
        var drawn = 0

        for (format in formats) {
            val badge = badgeOf(templateOf(directed = false), format) ?: continue

            assertEquals(0.1 * min(format.width, format.height), min(badge.width, badge.height), 0.5, format.id)
            drawn++
        }

        assertTrue(drawn >= 3, "positive control: the badge is drawn at $drawn of the four sizes")
    }
}
