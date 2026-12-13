package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.guaranteeFontCases
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Button
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.EyebrowCase
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineSize
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TextBlock
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign
import io.github.clacy44.creative.pipeline.template.plan.rules.minimumTextArea
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * How the smallest text areas of PlanRules.kt were chosen. A plan whose text column is that size and nothing else
 * builds every format of its shape with copy at the limits of the interface, under every font case, for both example
 * brands and both languages, with no text or button label over its box; and the same column two rows shorter still
 * does, which is the margin: the areas are above the measured smallest by at least one row (tall) or two (the others).
 * The wide and the strip, which a plan may write, are measured the same way with the button of their own that the class
 * laws give them (the text area holds the words alone); the second test writes the measured least rows at each width to
 * build/banner-minimum-areas.txt and holds the two areas of PlanLimits.kt to them.
 */
/** The width of the button of its own in a probe of a text area: wide enough that the label is never what fails. */
private const val ROOMY_BUTTON_COLS = 5

@Tag("slow")
class PlanMinimumAreaTest {
    private val formats = builtInFormats()

    /**
     * A plan whose five shapes and whose wide hold the text area and the button under the words in the text stack, as the
     * class laws write them (the families' own wide banners keep the button there), and whose strip holds the button
     * of its own that the laws give it ([buttonCols] by 10 cells, ending at the ninth column where the picture begins), so
     * that the text area is measured as the laws write it.
     */
    private fun probe(text: Area, buttonCols: Int): PlanResult<Template> {
        fun layout(button: Area?) = ShapeLayout(
            Role.PRIMARY,
            emptyList(),
            null,
            TextBlock(text, TextAlign.LEFT, TextValign.TOP, HeadlineSize.LARGE, EyebrowCase.UPPER),
            Button(button, FillRole.ACCENT, ButtonShape.PILL, ButtonIcon.ARROW),
            LegalBlock(Area(0, 11, 12, 1)),
            PlanLogo(LogoCorner.BOTTOM_RIGHT, LogoSize.REGULAR),
            null
        )

        val column = layout(null)
        val layouts = PlanLayouts(column, column, column, column, column, column, layout(Area(9 - buttonCols, 1, buttonCols, 10)))

        return compilePlan(LayoutPlan("Probe", "", PlanType.DIAGONAL, layouts), "made-test")
    }

    /**
     * Every build of [shape]'s formats at the limits that fails or has a text or label over its box, as sentences, one
     * at a time and as far as they are asked for.
     */
    private fun failureSequence(shape: AspectClass, text: Area, buttonCols: Int = ROOMY_BUTTON_COLS): Sequence<String> = sequence {
        val template = when (val compiledProbe = probe(text, buttonCols)) {
            is PlanResult.Ok -> compiledProbe.value
            is PlanResult.Refused -> {
                yield("${shape.word}: the probe does not compile: ${compiledProbe.problems.joinToString()}")
                return@sequence
            }
        }

        for (font in guaranteeFontCases)
            for (format in formats.filter { aspectClassOf(it) == shape })
                for (brand in exampleBrands)
                    for (locale in exampleLocales) {
                        val where = "${shape.word} ${format.id} ${brand.id} $locale [${font.name}]"
                        val tokens = font.tokens(brand)
                        val content: CreativeContent = limitCopy(brand.content(brand.products[0], locale))
                        val result = buildDocument(template, format, content, tokens, font.fonts)

                        if (result !is BuildResult.Built) {
                            yield("$where: does not build" + (result as? BuildResult.Failed)?.let { ": ${it.failure.slot}: ${it.failure.reason}" }.orEmpty())
                            continue
                        }

                        val ctx = RenderContext(tokens, font.fonts, brand.images, Locale.forLanguageTag(locale))

                        for (layer in result.document.layers)
                            when (layer) {
                                is Layer.Text -> measureLayer(layer, ctx).text?.let { if (it.overflow || it.missingGlyphs) yield("$where: ${layer.id} does not fit") }
                                is Layer.Cta -> measureLayer(layer, ctx).text?.let { if (it.overflow) yield("$where: the button label does not fit") }
                                else -> {}
                            }
                    }
    }

    private fun failures(shape: AspectClass, text: Area): List<String> = failureSequence(shape, text).toList()

    private fun fits(shape: AspectClass, text: Area): Boolean = failureSequence(shape, text).none()

    /** The fewest columns of the button of its own, as high as the class laws make it, at which its label fits every size of [shape]. */
    private fun leastButtonCols(shape: AspectClass): Int? {
        val text = Area(0, 0, 6, 11)

        return (1..6).firstOrNull { failureSequence(shape, text, it).none() }
    }

    /** The fewest rows of a text area [cols] wide at which copy at the limits fits [shape]; null when twelve rows do not. */
    private fun leastRows(shape: AspectClass, cols: Int): Int? {
        if (!fits(shape, Area(0, 0, cols, 12)))
            return null

        var low = 1
        var high = 12

        while (low < high) {
            val middle = (low + high) / 2

            if (fits(shape, Area(0, 0, cols, middle)))
                high = middle
            else
                low = middle + 1
        }

        return low
    }

    @Test
    fun `copy at the limits fits a text area of the smallest size, and one of two rows less, in every format of every shape`() {
        val bad = mutableListOf<String>()

        for (shape in minimumTextArea.keys) {
            val minimum = checkNotNull(minimumTextArea[shape])
            bad += failures(shape, Area(0, 0, minimum.cols, minimum.rows))
            val margin = if (shape == AspectClass.TALL) 1 else 2
            bad += failures(shape, Area(0, 0, minimum.cols, minimum.rows - margin)).map { "with the margin of $margin rows taken off: $it" }
        }

        assertTrue(bad.isEmpty(), "text areas that do not fit (${bad.size}):\n" + bad.take(30).joinToString("\n"))
    }

    @Test
    fun `the minimum text areas of the wide and strip shapes are the measured least rows at their columns plus the margin, and the table of the class laws is held against them`() {
        val lines = mutableListOf<String>()

        for (shape in listOf(AspectClass.WIDE, AspectClass.STRIP)) {
            if (shape == AspectClass.STRIP)
                lines += "strip button of its own: least cols ${leastButtonCols(shape) ?: "none up to 6"}"

            for (cols in 2..8) {
                val rows = leastRows(shape, cols)
                lines += "${shape.word} text area $cols cols wide: least rows ${rows ?: "none up to 12"}"

                if (rows == null)
                    lines += failureSequence(shape, Area(0, 0, cols, 12)).take(2).map { "    $it" }.toList()
            }
        }

        Files.createDirectories(Path.of("build"))
        Files.writeString(Path.of("build/banner-minimum-areas.txt"), lines.joinToString("\n") + "\n")

        for (shape in listOf(AspectClass.WIDE, AspectClass.STRIP)) {
            val minimum = checkNotNull(minimumTextArea[shape])
            val least = leastRows(shape, minimum.cols)
            assertEquals(least?.plus(2), minimum.rows, "${shape.word}: the minimum is the least rows at its columns plus two")
        }
    }
}
