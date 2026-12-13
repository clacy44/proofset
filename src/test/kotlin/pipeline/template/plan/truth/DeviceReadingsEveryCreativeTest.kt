package io.github.clacy44.creative.pipeline.template.plan.truth

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentFinishedWith
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.seam.PictureSet
import io.github.clacy44.creative.pipeline.template.layout.seam.cellContent
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The sizes of a class are read once for each creative the campaign draws, with that creative's own words. */
class DeviceReadingsEveryCreativeTest {
    private val formats = builtInFormats()
    private val accepted = AcceptedPlan(basePlan, compiled(basePlan))
    private val short = cellContent(PictureSet.PHOTO).copy(locale = "en", headline = "Go")
    private val long = short.copy(
        locale = "es-MX",
        headline = "Una frase mucho mas larga de lo que cabe en una sola linea de este tamano, para que las palabras ocupen otro lugar"
    )

    @Test
    fun `each size of a class is read once for each of two languages whose words differ in length, with that language's own build`() {
        val shapes = setOf(AspectClass.SKYSCRAPER, AspectClass.SQUARE, AspectClass.WIDE)
        val read = deviceReadings(accepted, formats, listOf(short, long), migasol.tokens, exampleFonts, shapes)

        for (shape in shapes) {
            val sizes = formats.filter { layoutClassOf(accepted.template, it) == shape }
            val expected = sizes.flatMap { format ->
                listOf(short, long).map { content ->
                    val built = assertIs<BuildResult.Built>(buildDocumentFinishedWith(accepted.template, format, content, migasol.tokens, exampleFonts))

                    readDevices(built.document, "${format.width}x${format.height}")
                }
            }
            val got = read.getValue(shape)

            assertEquals(sizes.size * 2, got.size, "$shape: one reading of each size for each language")
            assertEquals(expected.map { it.size }, got.map { it.size }, "$shape: sizes in order, each for both languages")
            assertEquals(expected.map { it.corners }, got.map { it.corners }, "$shape: the corners of each language's own build")
        }
    }
}
