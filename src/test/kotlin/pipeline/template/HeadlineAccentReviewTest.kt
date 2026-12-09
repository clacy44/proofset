package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.of
import io.github.clacy44.creative.pipeline.check.review
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import java.awt.Color
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val accentCandidates = listOf("brand:accent", "brand:secondary")

/** The receiver with its headline asking for [line]: the brand's accent, then its secondary color, on [ground]. */
private fun Template.withAccentOn(line: AccentLine, ground: String): Template = copy(
    layouts = layouts.mapValues { (_, layout) ->
        layout.copy(stacks = layout.stacks.map { stack ->
            stack.copy(items = stack.items.map { item ->
                if (item.slot != "headline") item
                else item.copy(style = item.style.copy(accent = AccentSpec(line, accentCandidates, ground)))
            })
        })
    }
)

private fun reviewFormat(): Format = builtInFormats().first { it.width == 1080 && it.height == 1080 }

private fun buildFor(template: Template): CreativeDocument {
    val content = campaignContent(migasol, CopyVariant.STUDIO, briefOf(migasol).products.first(), "en")
    return (buildDocument(template, reviewFormat(), content, migasol.tokens, exampleFonts) as BuildResult.Built).document
}

private fun headlineOfBuilt(document: CreativeDocument) = document.layers.filterIsInstance<Layer.Text>().single { it.slot == "headline" }

private fun contrastOutcomes(document: CreativeDocument): List<CheckOutcome> {
    val ctx = RenderContext(
        migasol.tokens,
        exampleFonts,
        flatHeroes(migasol, Color(0x80, 0x80, 0x80)),
        Locale.forLanguageTag("en")
    )
    return review(document, ctx, migasol.kit).of("text_contrast")
}

private fun accentLineOutcomes(outcomes: List<CheckOutcome>) = outcomes.filter { it.message.startsWith("The accent line of") }

/**
 * The review agrees with the choice the engine makes on each ground of an example brand: it never warns about an accent
 * line the engine drew.
 */
class HeadlineAccentReviewTest {
    @Test
    fun `an accent line on the primary color is the brand's accent color, and the review has no warning about it`() {
        val document = buildFor(builtInTemplate("diagonal")!!.withAccentOn(AccentLine.LAST, "brand:primary"))
        assertEquals(TextAccent(AccentLine.LAST, "brand:accent"), headlineOfBuilt(document).accent)
        assertTrue(accentLineOutcomes(contrastOutcomes(document)).isEmpty())
    }

    @Test
    fun `an accent line on the surface color is the brand's secondary color, and the review has no warning about it`() {
        val document = buildFor(builtInTemplate("arch")!!.withAccentOn(AccentLine.LAST, "brand:surface"))
        assertEquals(TextAccent(AccentLine.LAST, "brand:secondary"), headlineOfBuilt(document).accent)
        assertTrue(accentLineOutcomes(contrastOutcomes(document)).isEmpty())
    }

    @Test
    fun `where neither color stands out the headline has no accent, and the review says what it says of the plain build`() {
        val plain = builtInTemplate("arch")!!
        val document = buildFor(plain.withAccentOn(AccentLine.LAST, "brand:accent"))
        assertNull(headlineOfBuilt(document).accent)
        assertEquals(contrastOutcomes(buildFor(plain)), contrastOutcomes(document))
    }
}
