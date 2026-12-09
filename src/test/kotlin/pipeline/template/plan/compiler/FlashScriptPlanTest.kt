package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.templateProblems
import io.github.clacy44.creative.pipeline.template.writeFlat
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

private const val FLASH_SCRIPT_PLAN = "src/main/resources/layouts/systems/flash-script.json"

/** Where the contact sheets of the plan are written, for a person to look at. */
private const val SYSTEM_SHEETS = "build/system-sheets"

/** The offer of each language: the words a campaign's badge field would carry for a sale. */
private val offerWords = mapOf("en" to listOf("Up to 40% off"), "es-MX" to listOf("Hasta 40% de descuento"))

/**
 * The system plan "Flash Script": a bright field, brush strokes and a bar at one angle, the photograph in a white
 * frame, a script headline and the offer on a level pill. It is read from the file the studio will ship, accepted as a
 * model's answer is, proved for both example brands in both languages with badge words (the offer) in the content, and
 * drawn at every preset size for a person to look at.
 */
class FlashScriptPlanTest {
    private val plan: LayoutPlan by lazy { readPlan(FLASH_SCRIPT_PLAN) }

    /** [brand]'s own words with the offer as its badge words. */
    private fun offered(brand: ExampleBrand, locale: String) = brand
        .content(brand.products.first(), locale)
        .copy(badge = offerWords.getValue(locale))

    private fun offerCampaign(brand: ExampleBrand): ProofCampaign = proofCampaignOf(brand).let { base ->
        ProofCampaign(
            base.tokens,
            base.fonts,
            base.locales,
            base.customFormats,
            base.locales.associateWith { offered(brand, it).copy(hero = null) }
        )
    }

    /** The plan as the studio reads a model's answer; the sentences of a refusal are the failure message. */
    private fun accepted(): AcceptedPlan = when (val result = acceptPlan(planText(FLASH_SCRIPT_PLAN), "made-flash-script")) {
        is PlanResult.Ok -> result.value
        is PlanResult.Refused -> error("the plan is refused: ${result.problems.joinToString(" | ")}")
    }

    @Test
    fun `the plan is read by the strict reader, is of the script type set, and its five shapes carry brush strokes, a bar and a level pill`() {
        assertEquals(TypeSet.SCRIPT, plan.typeSet)
        assertEquals(PlanType.DIAGONAL, plan.type)

        for (shape in planShapes) {
            val layout = checkNotNull(plan.layouts[shape])
            assertTrue(layout.panels.any { it.shape == PanelShape.BRUSH }, "${shape.word} has brush strokes")
            assertTrue(layout.panels.any { it.shape == PanelShape.BAND_UP }, "${shape.word} has a bar")
            assertEquals(PictureMask.FRAMED, layout.picture?.mask, "${shape.word} frames its photograph")
            layout.badge?.let { badge ->
                assertEquals(BadgeStyle.PILL, badge.shape, shape.word)
                assertEquals(0, badge.tilt, shape.word)
                assertTrue(badge.area.w >= 2 * badge.area.h, "${shape.word}: the pill is level and wide: ${badge.area}")
            }
        }

        assertEquals(null, plan.layouts.skyscraper.badge)
    }

    @Test
    fun `the plan passes the plan rules and the template check, and is accepted as a model's answer is`() {
        assertEquals(
        emptyList(),
        checkPlan(plan)
    )
        val accepted = accepted()
        assertEquals(emptyList(), templateProblems(accepted.template))
    }

    @Test
    fun `the proof passes for both example campaigns, in both languages, with the offer as the badge words`() = runBlocking {
        val accepted = accepted()

        for (brand in exampleBrands) {
            val proof = proveTemplate(accepted.template, offerCampaign(brand))
            println("MEASURED flash-script ${brand.id}: ${proof.builds} builds, dropped ${proof.dropped}, squeezed ${proof.squeezed}, notes ${proof.notes}")
            assertEquals(emptyList(), proof.problems, brand.id)
            assertEquals(emptyList(), proof.engineErrors, brand.id)
        }
    }

    @Test
    fun `the headline is drawn in the script face at every preset size, and the sheets of both brands are written`() {
        val template = accepted().template
        val out = Path.of(SYSTEM_SHEETS)
        Files.createDirectories(out)

        for (brand in listOf(larkwell, migasol))
            for (locale in listOf("en", "es-MX")) {
                val context = RenderContext(brand.tokens, exampleFonts, brand.images, Locale.forLanguageTag(locale))
                val tiles = builtInFormats().map { format ->
                    when (val result = buildDocument(template, format, offered(brand, locale), brand.tokens, exampleFonts)) {
                        is BuildResult.Failed -> SheetTile(format, null, "cannot lay out: ${result.failure.reason}")
                        is BuildResult.Built -> {
                            val headline = result.document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }
                            assertEquals("Kaushan Script", headline.font.family, "${brand.id} ${format.id}")
                            val origin = checkNotNull(result.document.origin)
                            SheetTile(
                                format,
                                renderDocument(result.document, context, 1.0).image,
                                origin.dropped.joinToString { "left out: ${it.slot}" }
                            )
                        }
                    }
                }
                assertEquals(emptyList(), tiles.filter { it.image == null }.map { "${it.format.id} ${it.note}" })
                val suffix = if (locale == "en") "" else "-$locale"
                val path = out.resolve("flash-script-${brand.id}$suffix.png")
                writeFlat(
                    path,
                    contactSheet(listOf(SheetSection(brand.products.first().name, tiles)))
                )
                assertTrue(Files.size(path) > 10_000, "the sheet has content: $path")
            }

        assertEquals(17, builtInFormats().size)
        assertEquals(
            planShapes.toSet(),
            builtInFormats().map { aspectClassOf(it) }.toSet().intersect(planShapes.toSet())
        )
    }
}
