package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.overlapProblems
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.jupiter.api.Tag

private val everyDefaultFormat = builtInFormats().filter { it.inDefaultSet }

/**
 * Every gallery build: brand, design, size, language and product, 8 brands x every standard design x 15 sizes x 2
 * languages x 2 products.
 */
private val galleryBuilds = 8 * builtInTemplateIds.size * 15 * 2 * 2

/**
 * A model's plan is proved at every size with the example words and with the words at the limits of the interface, and
 * its wide, strip and skyscraper sizes are laid out from the family's standard design. So every standard design must
 * build for every gallery brand at every default size, in each of its languages and for each product, at both copies,
 * and no two pieces of copy may be closer than the spacing rules allow (every pair, not only those that name the logo):
 * a refusal or a spacing problem here refuses every plan of that brand.
 */
@Tag("slow")
class GalleryEveryBuildTest {
    /**
     * Every refusal and every spacing problem of the gallery builds at the words [copyOf] makes, one sentence each, and
     * how many were built.
     */
    private fun problems(copyOf: (CreativeContent) -> CreativeContent): Pair<Int, List<String>> {
        val found = mutableListOf<String>()
        var built = 0

        for (brand in galleryBrands)
            for (template in builtInTemplates())
                for (format in everyDefaultFormat)
                    for (locale in brand.locales)
                        for (product in brand.productIds) {
                            val where = "${brand.id} ${template.id} ${format.id} $locale $product"

                            when (val result = buildDocument(template, format, copyOf(brand.content(product, locale)), brand.tokens, exampleFonts)) {
                                is BuildResult.Built -> {
                                    built++
                                    overlapProblems(result.document, brand.context(locale), format).forEach { found += "$where: copy too close: $it" }
                                }
                                is BuildResult.Failed -> found += "$where: refused: ${result.failure.slot}: ${result.failure.reason}"
                            }
                        }

        return built to found
    }

    @Test
    fun `with the example words every gallery build is laid out and keeps its spacing`() {
        val (built, found) = problems { it }
        assertEquals(emptyList<String>(), found, "${found.size} problems with the example words")
        assertEquals(galleryBuilds, built)
    }

    @Test
    fun `with the words at the limits every gallery build is laid out and keeps its spacing`() {
        val (built, found) = problems { limitCopy(it) }
        assertEquals(emptyList<String>(), found, "${found.size} problems at the limits of the copy")
        assertEquals(galleryBuilds, built)
    }
}
