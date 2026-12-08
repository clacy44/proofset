package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.render.draw.galleryDocument
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Pictures for a person to look at, written under build/golden/ (the tests run from the repository root). */
private val goldenFolder = File("build/golden")

private fun writeGolden(name: String, image: BufferedImage) {
    goldenFolder.mkdirs()
    ImageIO.write(image, "png", File(goldenFolder, name))
}

class GoldenTest {
    @Test
    fun `the gallery sheet renders every drawing capability`() {
        val document = galleryDocument()
        val ids = document.layers.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "layer ids are unique")
        assertEquals(emptyList(), validateDocument(document))
        val rendered = renderDocument(document, migasolContext(), 1.0)
        writeGolden("gallery.png", rendered.image)
        val broken = rendered.metrics
            .filterValues { it.text?.let { t -> t.overflow || t.missingGlyphs || t.fontFallback } == true }
            .keys
        assertEquals(emptySet(), broken.filter { it.startsWith("cap-") }.toSet(), "captions fit")
    }

    @Test
    fun `the B5 example renders with the seed images`() {
        val rendered = renderDocument(b5Document(), migasolContext())
        writeGolden("b5.png", rendered.image)
        assertTrue(File(goldenFolder, "b5.png").length() > 10_000)
    }
}
