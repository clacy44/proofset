package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.guaranteeFontCases
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.Button
import io.github.clacy44.creative.pipeline.template.plan.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.EyebrowCase
import io.github.clacy44.creative.pipeline.template.plan.FillRole
import io.github.clacy44.creative.pipeline.template.plan.HeadlineSize
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.PlanType
import io.github.clacy44.creative.pipeline.template.plan.Role
import io.github.clacy44.creative.pipeline.template.plan.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.TextBlock
import io.github.clacy44.creative.pipeline.template.plan.TextValign
import io.github.clacy44.creative.pipeline.template.plan.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.minimumTextArea
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.word
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * PlanMinimumAreaTest for every type set: a plan whose text column is the smallest area of its shape, set in the type
 * of each set, builds every format of the shape with copy at the limits of the interface, under every font case, for
 * both example brands and both languages, with no text or button label over its box; and the same column two rows
 * shorter (one for the tall shape) still does. The size factors of PlanTypeSet.kt are the ones that make this true; a
 * set that fails here gets a lower factor, never a looser test.
 */
@Tag("slow")
class PlanTypeSetFitTest {
    private val formats = builtInFormats()

    private fun probe(text: Area, typeSet: TypeSet): Template {
        val layout = ShapeLayout(
            Role.PRIMARY, emptyList(), null, TextBlock(text, TextAlign.LEFT, TextValign.TOP, HeadlineSize.LARGE, EyebrowCase.UPPER),
            Button(null, FillRole.ACCENT, ButtonShape.PILL, ButtonIcon.ARROW), LegalBlock(Area(0, 11, 12, 1)),
            PlanLogo(LogoCorner.BOTTOM_RIGHT, LogoSize.REGULAR), null
        )
        return compiled(LayoutPlan("Probe", "", PlanType.DIAGONAL, PlanLayouts(layout, layout, layout, layout, layout), typeSet = typeSet))
    }

    /**
     * Every build of [shape]'s formats in [typeSet] at the limits that fails or has a text or label over its box, as
     * sentences.
     */
    private fun failures(shape: AspectClass, text: Area, typeSet: TypeSet): List<String> = buildList {
        val template = probe(text, typeSet)
        for (font in guaranteeFontCases) for (format in formats.filter { aspectClassOf(it) == shape }) for (brand in exampleBrands) for (locale in exampleLocales) {
            val where = "${typeSet.name.lowercase()} ${shape.word} ${format.id} ${brand.id} $locale [${font.name}]"
            val tokens = font.tokens(brand)
            val content: CreativeContent = limitCopy(brand.content(brand.products[0], locale))
            val result = buildDocument(template, format, content, tokens, font.fonts)
            if (result !is Built) { add("$where: does not build"); continue }
            val ctx = RenderContext(tokens, font.fonts, brand.images, Locale.forLanguageTag(locale))
            for (layer in result.document.layers) when (layer) {
                is TextLayer -> measureLayer(layer, ctx).text?.let { if (it.overflow || it.missingGlyphs) add("$where: ${layer.id} does not fit") }
                is CtaLayer -> measureLayer(layer, ctx).text?.let { if (it.overflow) add("$where: the button label does not fit") }
                else -> {}
            }
        }
    }

    private fun failuresOf(typeSet: TypeSet): List<String> = buildList {
        for (shape in planShapes) {
            val minimum = checkNotNull(minimumTextArea[shape])
            addAll(failures(shape, Area(0, 0, minimum.cols, minimum.rows), typeSet))
            val margin = if (shape == AspectClass.TALL) 1 else 2
            addAll(failures(shape, Area(0, 0, minimum.cols, minimum.rows - margin), typeSet).map { "with the margin of $margin rows taken off: $it" })
        }
    }

    private fun assertFits(typeSet: TypeSet) {
        val bad = failuresOf(typeSet)
        assertTrue(
            bad.isEmpty(),
            "text areas that do not fit in ${typeSet.name.lowercase()} (${bad.size}):\n" + groupedProblems(bad)
        )
    }

    @Test
    fun `copy at the limits fits a text area of the smallest size, and one of less rows, in every format of every shape, in poster type`() = assertFits(TypeSet.POSTER)

    @Test
    fun `copy at the limits fits a text area of the smallest size, and one of less rows, in every format of every shape, in editorial type`() = assertFits(TypeSet.EDITORIAL)

    @Test
    fun `copy at the limits fits a text area of the smallest size, and one of less rows, in every format of every shape, in kicker type`() = assertFits(TypeSet.KICKER)

    @Test
    fun `copy at the limits fits a text area of the smallest size, and one of less rows, in every format of every shape, in caps type`() = assertFits(TypeSet.CAPS)
}
