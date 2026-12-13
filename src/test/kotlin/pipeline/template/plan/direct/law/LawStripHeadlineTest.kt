package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * In the strips of a directed plan the headline is set at least as large as the label of the button: the label goes down to
 * its least before the headline is set under it, and then the subheadline and the eyebrow are left out. Held at 728x90, 970x90 and
 * 320x50 for the four references, with a headline of one word and of many, which sets it at its largest and squeezes it to its least.
 */
class LawStripHeadlineTest {
    private val brand = exampleBrands.first()
    private val base = brand.content(brand.products.first(), "en")
    private val strips: List<Format> = builtInFormats().filter { aspectClassOf(it) == AspectClass.STRIP }
    private val tolerance = 0.01
    private val templates: Map<String, Template> = referenceDirections.associate { it.file to referenceTemplate(it) }

    private class Sizes(
        val headline: Double,
        val label: Double,
        val dropped: List<String>
    )

    private fun sizes(template: Template, format: Format, words: Int): Sizes? {
        val content = base.copy(headline = List(words) { "Brighter" }.joinToString(" "))
        val built = buildDocument(template, format, content, brand.tokens, exampleFonts) as? BuildResult.Built
        val document: CreativeDocument = built?.document ?: return null
        val headline = document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" } ?: return null
        val button = document.layers.filterIsInstance<Layer.Cta>().firstOrNull() ?: return null

        return Sizes(headline.fontSize, button.fontSize, document.origin?.dropped.orEmpty().map { it.slot })
    }

    @Test
    fun `the strips of the four references set the headline at least as large as the button's label, at every headline length`() {
        assertEquals(listOf("leaderboard", "large-leaderboard", "mobile-banner"), strips.map { it.id })

        var cells = 0
        val failures = templates.flatMap { (name, template) ->
            strips.flatMap { format ->
                listOf(1, 3, 5, 8).mapNotNull { words ->
                    val size = sizes(template, format, words) ?: return@mapNotNull null

                    cells++
                    "$name ${format.id} ${words} words: headline ${size.headline} under label ${size.label}".takeIf { size.headline < size.label - tolerance }
                }
            }
        }

        assertEquals(emptyList(), failures)
        assertEquals(templates.size * strips.size * 4, cells, "positive control: every strip of every reference is measured")
    }

    @Test
    fun `without the law the headline of a long text is set under the label, so that the test can find the fault`() {
        val faults = templates.values.flatMap { template ->
            strips.mapNotNull { format -> sizes(template.copy(directed = false), format, 8) }
        }.filter { it.headline < it.label - tolerance }

        assertTrue(faults.isNotEmpty(), "positive control: a plan that is not directed sets some strip's headline under its label")
    }
}
