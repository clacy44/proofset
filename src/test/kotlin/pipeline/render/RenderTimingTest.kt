package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.document.TextLayer
import kotlin.system.measureNanoTime
import kotlin.test.Test
import kotlin.test.assertTrue

class RenderTimingTest {
    @Test
    fun `rendering the B5 headline as a sprite takes under 60 ms at the median`() {
        val ctx = migasolContext()
        val headline = b5Document().layers.filterIsInstance<TextLayer>().first { it.id == "headline" }
        repeat(30) { renderLayer(headline, ctx, 1.0) } // warm-up: font loading, JIT, glyph caches
        val times = List(50) { measureNanoTime { renderLayer(headline, ctx, 1.0) } / 1e6 }.sorted()
        val median = (times[24] + times[25]) / 2
        println(
            "renderLayer(B5 headline, scale 1): median %.2f ms, min %.2f ms, max %.2f ms over 50 calls".format(
                median,
                times.first(),
                times.last()
            )
        )
        assertTrue(median < 60.0, "median %.2f ms must be under 60 ms".format(median))
    }

    @Test
    fun `a whole 1080 square document renders in a second`() {
        val ctx = migasolContext()
        val document = b5Document()
        repeat(3) { renderDocument(document, ctx) }
        val time = List(5) { measureNanoTime { renderDocument(document, ctx) } / 1e6 }.sorted()[2]
        println("renderDocument(B5, 1080 x 1080): median %.1f ms over 5 calls".format(time))
        assertTrue(time < 1000.0)
    }
}
