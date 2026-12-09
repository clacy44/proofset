package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.limitCopy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The formats of the default set: the sizes the product lays out first. */
private val presetFormats = builtInFormats().filter { it.inDefaultSet }

/** The designs that shipped first; where they build the required legal line, every later design has to build it too. */
private val firstFour = listOf("diagonal", "orbit", "arch", "fullbleed")

/**
 * A brief can mark the legal line required, and then a layout that cannot place it fails the format instead of leaving
 * it out. Every design is built with a required legal line for both example brands, with the example words and with the
 * words at their limits, in every format of the default set. A design may have no place for the line in a format that
 * none of the first four can build either (the strips, say), but where the first four build it, the other eight build
 * it as well, and the line is in the layout, not left out.
 */
class RequiredLegalLineTest {
    /** The key of one build: design, format, brand and which words. */
    private fun key(id: String, format: Format, brand: String, copy: String) = "$id ${format.id} $brand $copy"

    /** Every build of the twelve designs with a required legal line: the result by key. */
    private fun buildAll(): Map<String, BuildResult> {
        val results = linkedMapOf<String, BuildResult>()

        for (template in builtInTemplates())
            for (format in presetFormats)
                for (brand in exampleBrands) {
                    val content = brand.content(brand.products.first(), "en").copy(legalRequired = true)

                    for ((copy, words) in listOf("example" to content, "limit" to limitCopy(content)))
                        results[key(template.id, format, brand.id, copy)] = buildDocument(
                            template,
                            format,
                            words,
                            brand.tokens,
                            exampleFonts
                        )
                }

        return results
    }

    @Test
    fun `the built-in designs are the twelve, the first four among them`() {
        assertEquals(12, builtInTemplates().size)
        assertTrue(builtInTemplates().map { it.id }.containsAll(firstFour), "the first four are built in")
    }

    @Test
    fun `where the first four lay out a required legal line the other eight lay it out too, and it is not left out`() {
        val results = buildAll()
        val others = builtInTemplates().map { it.id }.filter { it !in firstFour }
        val refusedWhereFourBuild = mutableListOf<String>()
        var checked = 0

        for (format in presetFormats)
            for (brand in exampleBrands)
                for (copy in listOf("example", "limit")) {
                    val fourBuild = firstFour.all { results.getValue(key(it, format, brand.id, copy)) is BuildResult.Built }

                    if (!fourBuild)
                        continue

                    for (id in others) {
                        checked++

                        when (val result = results.getValue(key(id, format, brand.id, copy))) {
                            is BuildResult.Failed -> refusedWhereFourBuild += "${key(id, format, brand.id, copy)}: ${result.failure.slot}: ${result.failure.reason}"
                            is BuildResult.Built -> {
                                val origin = result.document.origin!!
                                assertTrue(
                                    origin.legalRequired,
                                    "${key(id, format, brand.id, copy)} records that the legal line is required"
                                )
                                assertTrue(
                                    origin.dropped.none { it.slot == "legal" },
                                    "${key(id, format, brand.id, copy)} does not leave the legal line out"
                                )
                            }
                        }
                    }
                }

        println("required legal line: ${results.size} builds, $checked builds of the other eight where all four build, refused: ${refusedWhereFourBuild.size}")
        assertEquals(emptyList<String>(), refusedWhereFourBuild, "refused where the first four build")
    }

    @Test
    fun `every design lays out a required legal line in the square, the story, the half page and the wide formats`() {
        val roomy = listOf("social-square", "story", "half-page", "large-rectangle", "wide-skyscraper", "billboard")
        val results = buildAll()
        val missing = mutableListOf<String>()

        for (template in builtInTemplates())
            for (format in presetFormats.filter { it.id in roomy })
                for (brand in exampleBrands) {
                    val built = results.getValue(key(template.id, format, brand.id, "example"))

                    if (built !is BuildResult.Built)
                        missing += "${key(template.id, format, brand.id, "example")}: ${(built as BuildResult.Failed).failure.reason}"
                }

        assertEquals(emptyList<String>(), missing, "a required legal line that a roomy format cannot place")
    }
}
