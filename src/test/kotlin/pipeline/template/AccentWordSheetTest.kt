package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertIs

private val sheetSizes = listOf("social-square", "social-portrait", "social-landscape", "billboard")
private const val SHEET_HEADLINE = "Make mornings\ngolden and\nwarm as sunshine"

/** One way to set the same headline: the accent word or line, and the face of the word. */
private class Way(
    val label: String,
    val accent: HeadlineAccent,
    val face: AccentFace
)

/** An example brand with the tokens it is set in: its own, or its colors under another typography. */
private class Variant(
    val id: String,
    val brand: ExampleBrand,
    val tokens: BrandTokens
)

private val variants: List<Variant> by lazy {
    val serif = Pairing("Playfair Display 900 / Inter 400", FontRef("Playfair Display", 900), FontRef("Inter", 400))

    exampleBrands.map { Variant(it.id, it, it.tokens) } + Variant("migasol-serif", migasol, migasol.under(serif))
}

private const val DETAIL_WIDTH = 760
private const val DETAIL_GAP = 10
private const val DETAIL_PAD = 24

/** The headline of a tile, cut out of its picture at full size with a little room round it, and the way it was set. */
private class Crop(
    val way: Way,
    val image: BufferedImage
)

private fun detailSheet(sections: List<Pair<String, List<Crop>>>): BufferedImage {
    val height = sections.sumOf { (_, crops) -> 30 + crops.sumOf { it.image.height * scaleOf(it.image) + 20 }.toInt() + DETAIL_GAP }
    val sheet = BufferedImage(DETAIL_WIDTH + 2 * DETAIL_GAP, height + DETAIL_GAP, BufferedImage.TYPE_INT_RGB)
    val g = sheet.createGraphics()
    g.color = Color.WHITE
    g.fillRect(0, 0, sheet.width, sheet.height)
    var y = DETAIL_GAP

    for ((title, crops) in sections) {
        g.color = Color.BLACK
        g.drawString(title, DETAIL_GAP, y + 16)
        y += 30

        for (crop in crops) {
            val scale = scaleOf(crop.image)
            g.color = Color.DARK_GRAY
            g.drawString(crop.way.label, DETAIL_GAP, y + 12)
            y += 16
            g.drawImage(crop.image, DETAIL_GAP, y, (crop.image.width * scale).toInt(), (crop.image.height * scale).toInt(), null)
            y += (crop.image.height * scale).toInt() + 4
        }

        y += DETAIL_GAP
    }

    g.dispose()

    return sheet
}

private fun scaleOf(image: BufferedImage): Double = min(1.0, DETAIL_WIDTH.toDouble() / image.width)

private val ways = listOf(
    Way("no accent", HeadlineAccent.NONE, AccentFace.SAME),
    Way("last line in the accent color", HeadlineAccent.LAST_LINE, AccentFace.SAME),
    Way("last word in the accent color", HeadlineAccent.LAST_WORD, AccentFace.SAME),
    Way("last word, brand text face", HeadlineAccent.LAST_WORD, AccentFace.TEXT),
    Way("last word, script face", HeadlineAccent.LAST_WORD, AccentFace.SCRIPT)
)

/**
 * The same headline set five ways (no accent, the last line, the last word, the last word in the brand's text face, the
 * last word in the script face) at the square, portrait, landscape and billboard sizes, for each example brand (and for
 * one of them under a serif display face with a sans text face, where the text face is another face) and each of the four
 * families. It writes build/ab/accent-word-<family>-<brand>.png, the tiles side by side, and
 * build/ab/accent-word-detail-<family>-<brand>.png, the headline of each tile at full size. Nothing is asserted about
 * pixels: every tile must be built.
 */
class AccentWordSheetTest {
    private val out: Path = Path.of("build/ab")

    private fun plan(family: String, way: Way): LayoutPlan =
        builtInPlan(family)!!.copy(headlineAccent = way.accent, direction = ArtDirection(type = TypeDirection(accentFace = way.face)))

    @Test
    fun `the same headline is drawn five ways at four sizes, for each brand and family, and the sheets are written for the eye`() {
        Files.createDirectories(out)
        val formats = builtInFormats().filter { it.id in sheetSizes }.sortedBy { sheetSizes.indexOf(it.id) }

        for (family in listOf("diagonal", "orbit", "arch", "fullbleed"))
            for (variant in variants) {
                val brand = variant.brand
                val locale = "en"
                val context = RenderContext(variant.tokens, exampleFonts, brand.images, Locale.forLanguageTag(locale))
                val content = campaignContent(brand, CopyVariant.STUDIO, briefOf(brand).products.first(), locale).copy(headline = SHEET_HEADLINE)
                val details = mutableListOf<Pair<String, List<Crop>>>()
                val sections = formats.map { format ->
                    val crops = mutableListOf<Crop>()
                    val tiles = ways.map { way ->
                        val built = assertIs<BuildResult.Built>(
                            buildDocument(compiled(plan(family, way)), format, content, variant.tokens, exampleFonts),
                            "$family ${variant.id} ${format.id} ${way.label}"
                        )
                        val headline = built.document.layers.filterIsInstance<Layer.Text>().single { it.slot == "headline" }
                        val shown = headline.accent != null || way.accent == HeadlineAccent.NONE
                        val note = way.label + if (shown) "" else " (no color stands out, so one color)"

                        val image = renderDocument(built.document, context, 1.0).image
                        val box = measureLayer(headline, context).bounds
                        val left = (box.x - DETAIL_PAD).toInt().coerceAtLeast(0)
                        val top = (box.y - DETAIL_PAD).toInt().coerceAtLeast(0)
                        val width = (box.width + 2 * DETAIL_PAD).toInt().coerceAtMost(image.width - left)
                        val height = (box.height + 2 * DETAIL_PAD).toInt().coerceAtMost(image.height - top)
                        crops += Crop(way, image.getSubimage(left, top, width, height))

                        SheetTile(format, image, note)
                    }
                    details += "${variant.id} $family, ${format.name} ${format.width}x${format.height}" to crops
                    SheetSection("${variant.id} $family, ${format.name} ${format.width}x${format.height}", tiles)
                }
                writeFlat(out.resolve("accent-word-$family-${variant.id}.png"), contactSheet(sections))
                writeFlat(out.resolve("accent-word-detail-$family-${variant.id}.png"), detailSheet(details))
            }
    }
}
