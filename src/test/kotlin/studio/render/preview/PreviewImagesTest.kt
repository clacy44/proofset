package io.github.clacy44.creative.studio.render.preview

import io.github.clacy44.creative.pipeline.render.ImageSource
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

class PreviewImagesTest {
    @Test
    fun `the plain backdrop answers for its own reference and the source for every other`() {
        val stored = BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB)
        val plain = BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB)

        val source = ImageSource { ref -> if (ref == "ast_aaaaaaaaaaaa") stored else null }.withPlain(plain)

        assertSame(plain, source.image(PLAIN_BACKDROP_REF))
        assertSame(stored, source.image("ast_aaaaaaaaaaaa"))
        assertNull(source.image("ast_bbbbbbbbbbbb"))
    }
}
