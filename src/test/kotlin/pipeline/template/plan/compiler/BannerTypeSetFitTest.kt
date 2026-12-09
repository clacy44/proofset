package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.guaranteeFontCases
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.overlapProblems
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.planFamilyIds
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/** The two shapes whose layout a plan does not write. */
private val bannerClasses = listOf(AspectClass.WIDE, AspectClass.STRIP)

/**
 * The wide and strip sizes of every family in every type set: the family's own banner restyled as the set says
 * (PlanTypeSet.kt) builds every wide and strip preset with copy at the limits of the interface, under every font case,
 * for both example brands and both languages, with no text or button label over its box and its copy kept apart; and
 * the whole family passes the proof under both example campaigns in each set. A pairing that fails here gets a lower
 * factor in the table of PlanTypeSet.kt, or classic type in that banner class.
 */
@Tag("slow")
class BannerTypeSetFitTest {
    private val formats = builtInFormats().filter { aspectClassOf(it) in bannerClasses }

    private fun failures(family: String, typeSet: TypeSet): List<String> = buildList {
        val template = compiled(checkNotNull(builtInPlan(family)).copy(typeSet = typeSet))

        for (font in guaranteeFontCases)
            for (format in formats)
                for (brand in exampleBrands)
                    for (locale in exampleLocales) {
                        val where = "$family ${typeSet.name.lowercase()} ${format.id} ${brand.id} $locale [${font.name}]"
                        val tokens = font.tokens(brand)
                        val content = limitCopy(brand.content(brand.products[0], locale))

                        when (val result = buildDocument(template, format, content, tokens, font.fonts)) {
                            is BuildResult.Failed -> add("$where: does not build: ${result.failure.slot}: ${result.failure.reason}")
                            is BuildResult.Built -> {
                                val ctx = RenderContext(tokens, font.fonts, brand.images, Locale.forLanguageTag(locale))

                                for (layer in result.document.layers)
                                    when (layer) {
                                        is Layer.Text -> measureLayer(layer, ctx).text?.let { if (it.overflow || it.missingGlyphs) add("$where: ${layer.id} does not fit") }
                                        is Layer.Cta -> measureLayer(layer, ctx).text?.let { if (it.overflow) add("$where: the button label does not fit") }
                                        else -> {}
                                    }

                                if (font.name == guaranteeFontCases.first().name)
                                    overlapProblems(result.document, ctx, format).forEach { add("$where: copy too close: $it") }
                            }
                        }
                    }
    }

    private fun assertBannersFit(typeSet: TypeSet) {
        val bad = planFamilyIds.flatMap { failures(it, typeSet) }
        assertTrue(bad.isEmpty(), "wide and strip sizes that do not fit in ${typeSet.name.lowercase()} (${bad.size}):\n" + groupedProblems(bad))
    }

    @Test
    fun `every family's wide and strip sizes fit copy at the limits in poster type`() = assertBannersFit(TypeSet.POSTER)

    @Test
    fun `every family's wide and strip sizes fit copy at the limits in editorial type`() = assertBannersFit(TypeSet.EDITORIAL)

    @Test
    fun `every family's wide and strip sizes fit copy at the limits in kicker type`() = assertBannersFit(TypeSet.KICKER)

    @Test
    fun `every family's wide and strip sizes fit copy at the limits in caps type`() = assertBannersFit(TypeSet.CAPS)

    @Test
    fun `every family passes the proof, at every size, under both example campaigns, in every type set`() = runBlocking {
        val bad = buildList {
            for (family in planFamilyIds)
                for (typeSet in TypeSet.entries)
                    for (brand in exampleBrands) {
                        val template = compiled(checkNotNull(builtInPlan(family)).copy(typeSet = typeSet))
                        proveTemplate(template, proofCampaignOf(brand)).problems.forEach { add("$family ${typeSet.name.lowercase()} ${brand.id}: $it") }
                    }
        }
        assertTrue(bad.isEmpty(), "proof problems (${bad.size}):\n" + groupedProblems(bad))
    }
}
