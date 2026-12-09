package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.snapshotLine
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test

/**
 * Writes every gallery build's layer boxes, at the example words and at the limits, one line each in a fixed order, to
 * the file GALLERY_SNAPSHOT_OUT names; it does nothing when that is not set. Two snapshots, before and after an engine
 * change, show which builds it moved.
 */
class GallerySnapshotProbeTest {
    @Test
    fun `the gallery snapshot is written when asked`() {
        val out = System.getenv("GALLERY_SNAPSHOT_OUT") ?: return
        val formats = builtInFormats().filter { it.inDefaultSet }
        val lines = buildList {
            for (brand in galleryBrands)
                for (template in builtInTemplates())
                    for (format in formats)
                        for (locale in brand.locales)
                            for (product in brand.productIds) {
                                val content = brand.content(product, locale)

                                for ((copy, words) in listOf("example" to content, "limit" to limitCopy(content)))
                                    add(
                                        snapshotLine(
                                            "$copy|${brand.id}|${template.id}|${format.id}|$locale|$product",
                                            buildDocument(template, format, words, brand.tokens, exampleFonts)
                                        )
                                    )
                            }
        }
        Files.write(Path.of(out), lines)
    }
}
