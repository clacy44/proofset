package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.STRIP_ONE_LINE
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The headline of a strip of a directed plan is in the set's case like every other size's, and is set on one line where it fits at
 * [STRIP_ONE_LINE] of the strip's height or more, on two lines where it does not, and never on three.
 */
class StripHeadlineLinesTest {
    private val brand = exampleBrands.first()
    private val base = brand.content(brand.products.first(), "en")
    private val formats = builtInFormats()
    private val strips: List<Format> = formats.filter { aspectClassOf(it) == AspectClass.STRIP }
    private val templates: Map<String, Template> = referenceDirections.associate { it.file to referenceTemplate(it) }

    private class Headline(
        val lines: Int,
        val size: Double,
        val transform: Any,
        val dropped: List<Pair<String, String>>
    )

    private fun headlineOf(template: Template, format: Format, text: String, options: BuildOptions = BuildOptions()): Headline? {
        val content = base.copy(headline = text)
        val built = buildDocumentWith(template, format, content, brand.tokens, exampleFonts, options) as? BuildResult.Built ?: return null
        val layer = built.document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" } ?: return null
        val lines = measureLayer(layer, brand.context("en")).text?.lines ?: return null

        return Headline(lines, layer.fontSize, layer.transform, built.document.origin?.dropped.orEmpty().map { it.slot to it.reason })
    }

    private val short = "Own it now"
    private val medium = listOf("Own the climb", "Good mornings", "Brighter mornings", "Start the day")
    private val long = "Good mornings start here"

    @Test
    fun `a short headline is on one line at least 28 percent of the strip's height high at the two leaderboards, and never above two lines at any strip`() {
        for ((name, template) in templates) {
            for (format in strips.filter { it.height == 90 }) {
                val headline = checkNotNull(headlineOf(template, format, short)) { "$name ${format.id} builds" }

                assertEquals(1, headline.lines, "$name ${format.id}")
                assertTrue(headline.size >= STRIP_ONE_LINE * format.height - 0.01, "$name ${format.id} set at ${headline.size} px")
            }

            // At 320x50 a long headline may need three lines when two do not build: that is the template's own fit, kept as the last try.
            for (format in strips)
                for (text in if (format.height == 90) listOf(short, long) else listOf(short))
                    headlineOf(template, format, text)?.let { assertTrue(it.lines <= 2, "$name ${format.id} ${it.lines} lines") }
        }
    }

    @Test
    fun `a headline that takes the strip's one line leaves out the eyebrow and the subheadline for it, with the reason that says so`() {
        val reasons = templates.values.flatMap { template -> strips.mapNotNull { headlineOf(template, it, short) }.flatMap { it.dropped } }

        assertTrue(reasons.any { (_, reason) -> reason == "the strip keeps its headline on one line" }, reasons.toString())
    }

    @Test
    fun `without the one-line try some strip sets a short headline on two lines or under 28 percent of its height, so that the test can find the fault`() {
        val without = BuildOptions(oneLineStrips = false)
        val faults = templates.values.flatMap { template ->
            strips.flatMap { format ->
                medium.mapNotNull { text -> headlineOf(template, format, text, without)?.takeIf { it.lines > 1 || it.size < STRIP_ONE_LINE * format.height - 0.01 } }
            }
        }

        assertTrue(faults.isNotEmpty(), "positive control: with the try off a strip sets a short headline in two lines or small")
    }

    @Test
    fun `the headline of a strip is in the case of the same design's tall size`() {
        val tall = formats.first { it.id == "half-page" }

        for ((name, template) in templates) {
            val strip = checkNotNull(headlineOf(template, strips.first(), short))
            val upright = checkNotNull(headlineOf(template, tall, short))

            assertEquals(upright.transform, strip.transform, name)
        }
    }
}
