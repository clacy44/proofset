package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The floor of a corner stroke of the wide banner decides nothing in the strip: a strip is drawn the same with it on and off, and a wide banner is not. */
class WideStrokeFloorStripTest {
    private val case = wordsCases().first { it.brand === exampleBrands.first() && it.reference.file == "ref-3-flash" && !it.cutout }

    private fun differing(shape: AspectClass): List<String> = case.formats.filter { aspectClassOf(it) == shape }.filter { format ->
        val content = case.copy.getValue("en")
        val on = buildDocumentWith(case.given.template, format, content, case.brand.tokens, exampleFonts, BuildOptions())
        val off = buildDocumentWith(case.given.template, format, content, case.brand.tokens, exampleFonts, BuildOptions().withoutWideStrokeFloor())

        on is BuildResult.Built && off is BuildResult.Built && on.document != off.document
    }.map { it.id }

    @Test
    fun `the flash reference's strip documents are equal with the floor of the wide banner's stroke on and off`() {
        assertEquals(emptyList(), differing(AspectClass.STRIP), "the strips whose document differs with the floor on and off")
    }

    @Test
    fun `positive control, the flash reference's wide banners are drawn differently with the floor on and off`() {
        assertTrue(differing(AspectClass.WIDE).isNotEmpty(), "a wide size whose stroke the floor changes")
    }
}
