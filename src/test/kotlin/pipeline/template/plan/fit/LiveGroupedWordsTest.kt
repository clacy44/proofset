package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeterWith
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag

/** The environment variable that names a folder of saved designs (a replay's workspace, layouts/made-*.json) to read besides the plans the repository holds. */
private const val MADE_VARIABLE = "LIVE_MADE_DIR"

/**
 * The words stage chooses the rows of a skyscraper's photograph on the words as they stood, with no grouping, and the drawn build groups them. What the stage kept in that reading must hold in the
 * drawn one: on the live plans, at both skyscrapers and at the longest copy, the grouped build leaves out and squeezes no line the ungrouped build kept, sets no headline smaller and draws no product
 * smaller. The test prints the headline, the legal line and the product of both builds for each plan.
 */
@Tag("slow")
class LiveGroupedWordsTest {
    private val skyscrapers = builtInFormats().filter { it.id == "skyscraper" || it.id == "wide-skyscraper" }
    private val strideonBrand = galleryBrands.first { it.id == "strideon" }

    private class Live(val name: String, val template: Template, val content: CreativeContent, val tokens: BrandTokens)

    private fun templateOf(stored: String, name: String): Template {
        val decoded = decodePlan(stored, PlanForm.STORED)
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decoded, "$name: ${(decoded as? PlanResult.Refused)?.problems}").value
        val compiled = compilePlan(plan, name)

        return assertIs<PlanResult.Ok<Template>>(compiled, "$name: ${(compiled as? PlanResult.Refused)?.problems}").value
    }

    private fun strideonContent(): CreativeContent = strideonBrand.content(strideonBrand.productIds.first(), strideonBrand.locales.first()).heroedBy(strideon.first())

    private fun repository(): List<Live> {
        val named = listOf("live-strideon-diagonal-surge", "live-strideon-full-trail-poster", "live-strideon-crisp-trail-split", "live-summer-refresh-full-frame-tide", "live-summer-refresh-strip")

        return named.map { name ->
            val template = templateOf(Files.readString(Path.of("src/test/resources/layout-live/$name.json")), name)

            if (name.startsWith("live-strideon"))
                Live(name, template, strideonContent(), strideonBrand.tokens)
            else
                Live(name, template, larkwell.content(larkwell.products.first(), "en"), larkwell.tokens)
        }
    }

    private fun made(dir: Path): List<Live> = Files.list(dir).use { files -> files.filter { it.fileName.toString().startsWith("made-") }.sorted().toList() }.map { file ->
        val stored = Json.parseToJsonElement(Files.readString(file)).jsonObject
        val name = stored.getValue("name").toString().trim('"')
        val plan = stored.getValue("plan").toString()
        val template = templateOf(plan, stored.getValue("id").toString().trim('"'))

        if (name in setOf("Diagonal Surge", "Full Trail Poster", "Crisp Trail Split"))
            Live("made $name", template, strideonContent(), strideonBrand.tokens)
        else
            Live("made $name", template, larkwell.content(larkwell.products.first(), "en"), larkwell.tokens)
    }

    private fun CreativeDocument.slotted(slot: String): Layer? = layers.firstOrNull { it.slot == slot }

    private fun box(layer: Layer?): String = layer?.let { "${it.x.toInt()},${it.y.toInt()},${it.width.toInt()},${it.height.toInt()}" } ?: "none"

    private fun productArea(document: CreativeDocument): Double = document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "product" }?.let { it.width * it.height } ?: 0.0

    private fun compare(lives: List<Live>): Int {
        var compared = 0

        for (live in lives)
            for (format in skyscrapers)
                for ((name, words) in listOf("campaign" to live.content, "limit" to limitCopy(live.content))) {
                    val grouped = buildDocumentWith(live.template, format, words, live.tokens, exampleFonts, BuildOptions()) as? BuildResult.Built ?: continue
                    val stood = buildDocumentWith(live.template, format, words, live.tokens, exampleFonts, BuildOptions().ungrouped()) as? BuildResult.Built ?: continue
                    val where = "${live.name} ${format.id} $name"
                    val headline = { document: CreativeDocument -> (document.slotted("headline") as? Layer.Text)?.fontSize }
                    val left = { document: CreativeDocument -> document.origin?.dropped.orEmpty().map { it.slot }.toSet() }
                    val squeezed = { document: CreativeDocument -> document.origin?.squeezed.orEmpty().map { it.slot }.toSet() }

                    System.err.println(
                        "LIVE-GROUP $where: headline ${headline(stood.document)} -> ${headline(grouped.document)}; legal ${box(stood.document.slotted("legal"))} -> ${box(grouped.document.slotted("legal"))}; product ${box(stood.document.slotted("product"))} -> ${box(grouped.document.slotted("product"))}; left out ${left(stood.document)} -> ${left(grouped.document)}; squeezed ${squeezed(stood.document)} -> ${squeezed(grouped.document)}"
                    )

                    assertTrue((headline(grouped.document) ?: 0.0) >= (headline(stood.document) ?: 0.0) - 0.01, "$where: the headline is set smaller for grouping the words")
                    assertTrue(left(grouped.document).all { it in left(stood.document) }, "$where: a line is left out that the ungrouped build kept: ${left(grouped.document)} against ${left(stood.document)}")
                    assertTrue(squeezed(grouped.document).all { it in squeezed(stood.document) }, "$where: a line is squeezed that the ungrouped build did not squeeze")
                    assertTrue(productArea(grouped.document) >= productArea(stood.document) - 0.5, "$where: the product is drawn smaller for grouping the words")

                    compared++
                }

        return compared
    }

    @Test
    fun `the live plans' drawn skyscrapers lose no line and no product size that the words as they stood kept`() {
        val compared = compare(repository())

        assertTrue(compared >= 20, "positive control: $compared builds were compared (five plans, two sizes, two copies)")
    }

    @Test
    fun `the stage reads the live Strideon plan's skyscrapers with the words as they stood`() {
        val live = repository().first { it.name == "live-strideon-diagonal-surge" }
        val copy = mapOf("en" to live.content)
        val limited = copy.entries.associate { (language, content) -> (language + LIMIT_SUFFIX) to limitCopy(content) }
        fun headlines(meter: WordsMeter) = meter.read(live.template, AspectClass.SKYSCRAPER).map { it.key to it.headline }.sortedBy { it.first }

        val stood = headlines(campaignMeterWith(skyscrapers, copy + limited, live.tokens, exampleFonts, emptyList(), seeProduct = true, options = BuildOptions().ungrouped().unframed()))
        val grouped = headlines(campaignMeterWith(skyscrapers, copy + limited, live.tokens, exampleFonts, emptyList(), seeProduct = true, options = BuildOptions()))
        val read = headlines(lawWordsMeter(skyscrapers, copy, live.tokens, exampleFonts))

        assertTrue(stood.isNotEmpty(), "positive control: the meter read the skyscrapers")
        assertEquals(stood, read, "the stage reads the words as they stood")
        System.err.println("LIVE-GROUP meter readings of the headline, as they stood: $stood; grouped: $grouped")
    }

    @Test
    fun `the designs saved by a replay lose no line and no product size to the grouping of their words`() {
        val dir = System.getenv(MADE_VARIABLE)?.let { Path.of(it) }
        assumeTrue(dir != null, "Set $MADE_VARIABLE to the layouts folder of a replayed workspace.")

        val compared = compare(made(checkNotNull(dir)))

        assertTrue(compared > 0, "positive control: some saved design was compared")
    }
}
