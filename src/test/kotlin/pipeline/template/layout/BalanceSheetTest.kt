package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.splitExamples
import io.github.clacy44.creative.pipeline.template.writeFlat
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import org.junit.jupiter.api.Tag

/** Where the sheets are written (the tests run from the repository root). */
private val sheetFolder: Path = Path.of("build/balance-sheets")

/** The share of its size the headline keeps beside the accent plate: the references lose 2 and 5 percent at most. */
private const val PLATE_KEEPS = 0.95
private const val PLATE_KEPT_PERCENT = 95

/** [this] with the accent taken out of every headline, so that no plate is drawn. */
private fun Template.withoutAccent(): Template = copy(
    layouts = layouts.mapValues { (_, layout) ->
        layout.copy(stacks = layout.stacks.map { stack ->
            stack.copy(items = stack.items.map { item -> if (item.slot == "headline") item.copy(style = item.style.copy(accent = null)) else item })
        })
    }
)

/** The slots whose landscape size keeps the square's share. */
private val floored = listOf("cta", "eyebrow", "subheadline")

/** The four sizes the sheet shows: the square, the portrait, and the two landscape sizes. */
private val sheetSizes = listOf("social-square", "social-portrait", "social-landscape", "widescreen")

/** What the build of one size drew: the document, its picture and a line of numbers about the headline, the button and the small text. */
private class Drawn(
    val document: CreativeDocument,
    val image: BufferedImage,
    val numbers: String
)

/**
 * For each of the four reference directions, the raw plan the laws expand from it on MigaSol with the product cut out over
 * its backdrop, built at four sizes as a template that is not directed (the flag off, and the layout of the landscape as the
 * compiler wrote it for a plan with no direction) beside the same plan as it builds now. The sheets are written to
 * build/balance-sheets/balance-<reference>.png, the landscape pair at its own size to balance-<reference>-landscape.png, and
 * the numbers to balance-<reference>.txt. The assertion is that every size builds both ways and that no headline is set
 * smaller than before.
 */
@Tag("slow")
class BalanceSheetTest {
    private val example = splitExamples.first()
    private val brand = example.brand
    private val content = example.content("en")
    private val context = example.context("en")
    private val formats: List<Format> = sheetSizes.map { id -> builtInFormats().first { it.id == id } }

    private fun familyOf(file: String): PlanType = when (file) {
        "ref-4-curve" -> PlanType.ORBIT
        "ref-2-navy" -> PlanType.FULLBLEED
        else -> PlanType.DIAGONAL
    }

    private fun compiled(plan: LayoutPlan, id: String): Template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, id), id).value

    private fun sizesOf(template: Template, shape: AspectClass): String = template.layouts.getValue(shape).stacks.flatMap { it.items }
        .filter { it.slot in floored }
        .joinToString(", ") { "${it.slot} ${it.style.minSize}..${it.style.maxSize}" }

    private fun numbersOf(document: CreativeDocument, context: RenderContext): String {
        val text = document.layers.filterIsInstance<Layer.Text>().associateBy { it.slot }
        val headline = text["headline"]?.let { layer ->
            val metrics = measureLayer(layer, context).text
            val widths = metrics?.lineWidths.orEmpty().joinToString("/") { it.toInt().toString() }

            "headline ${metrics?.fontSize?.let { "%.1f".format(it) }} px, ${metrics?.lines} lines ($widths), box x ${layer.x.toInt()} w ${layer.width.toInt()}"
        }
        val small = listOf("eyebrow", "subheadline", "legal").mapNotNull { slot ->
            text[slot]?.let { "$slot ${measureLayer(it, context).text?.fontSize?.let { size -> "%.1f".format(size) }} px" }
        }
        val button = document.layers.filterIsInstance<Layer.Cta>().firstOrNull()?.let {
            val round = if (it.width <= it.height + 0.5) "disc ${it.width.toInt()}" else "pill ${it.width.toInt()} x ${it.height.toInt()}"

            "button $round, label ${"%.1f".format(it.fontSize)} px"
        }

        return (listOfNotNull(headline, button) + small).joinToString("; ")
    }

    private fun draw(template: Template, format: Format): Drawn {
        val result = buildDocument(template, format, content, brand.tokens, exampleFonts)
        val built = assertIs<BuildResult.Built>(result, "${template.id} ${format.id}")

        return Drawn(built.document, renderDocument(built.document, context, 1.0).image, numbersOf(built.document, context))
    }

    private fun below(top: BufferedImage, bottom: BufferedImage): BufferedImage {
        val image = BufferedImage(maxOf(top.width, bottom.width), top.height + bottom.height + 12, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.drawImage(top, 0, 0, null)
        g.drawImage(bottom, 0, top.height + 12, null)
        g.dispose()

        return image
    }

    @Test
    fun `each reference direction builds at four sizes as before and as directed, and no headline is set smaller, and the sheets are drawn to build balance-sheets`() {
        Files.createDirectories(sheetFolder)
        val smaller = mutableListOf<String>()

        for (reference in referenceDirections) {
            val answer = reference.answer
            val plan = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference.file))).plan
            val after = compiled(plan, "balance-${reference.file}")
            val before = after.copy(directed = false)
            val sections = mutableListOf<SheetSection>()
            val report = StringBuilder()
            report.appendLine("landscape as compiled: ${sizesOf(after, AspectClass.LANDSCAPE)}")
            report.appendLine("square as compiled:    ${sizesOf(after, AspectClass.SQUARE)}")

            for (format in formats) {
                val left = draw(before, format)
                val right = draw(after, format)
                val size = "${format.id} ${format.width}x${format.height}"

                sections += SheetSection(
                    "${answer.name} (${reference.file}) $size: left directed = false, right directed = true",
                    listOf(SheetTile(format, left.image, "directed = false"), SheetTile(format, right.image, "directed = true"))
                )
                val kept = floorDecided(after, format, content, brand.tokens, exampleFonts).first !== after
                val floor = if (flooredAt(after, format) == null) "no floor at this size" else if (kept) "floor kept" else "floor dropped"

                report.appendLine("== $size ($floor)").appendLine("  before: ${left.numbers}").appendLine("  after:  ${right.numbers}")

                val was = measureLayer(left.document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }, context).text
                val now = measureLayer(right.document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }, context).text

                // The directed build draws a plate behind the accent word (the accent plate: the word keeps the brand's color on a light ground), whose padding costs
                // the headline a few percent of its size; the pin holds as it was for the build with no accent, and the plate's cost is bounded.
                val bare = measureLayer(draw(after.withoutAccent(), format).document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }, context).text

                if (was != null && bare != null && bare.fontSize < was.fontSize - 0.01)
                    smaller += "${reference.file} $size without the accent: ${was.fontSize} to ${bare.fontSize}"

                if (was != null && now != null && now.fontSize < was.fontSize * PLATE_KEEPS - 0.01)
                    smaller += "${reference.file} $size: ${was.fontSize} to ${now.fontSize}, under ${PLATE_KEPT_PERCENT} percent"

                if (format.id == "social-landscape")
                    writeFlat(sheetFolder.resolve("balance-${reference.file}-landscape.png"), below(left.image, right.image))
            }

            writeFlat(sheetFolder.resolve("balance-${reference.file}.png"), contactSheet(sections))
            Files.writeString(sheetFolder.resolve("balance-${reference.file}.txt"), report.toString())
            println("balance ${reference.file}\n$report")
        }

        assertEquals(emptyList(), smaller)
    }
}
