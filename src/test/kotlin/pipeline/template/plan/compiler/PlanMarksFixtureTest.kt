package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.ExampleProduct
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.PRODUCT_EDGE_BAND
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MAX_LAYOUT_SHAPES
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMarkSlot
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.overlapsBy
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.locatedAt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.DesignOnFile
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.fittedFor
import io.github.clacy44.creative.pipeline.template.plan.rules.ruleSentences
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.splitExamples
import io.github.clacy44.creative.pipeline.template.templateProblems
import io.github.clacy44.creative.pipeline.template.writeFlat
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

private const val MARKS_PLAN = "src/test/resources/layout-plans/marks-every-word.json"

/** Where the contact sheets of the fixture are written, for a person to look at. */
private const val MARKS_SHEETS = "build/contact-sheet/marks"

/** The formats the five shapes are drawn at for the sizes a campaign is looked at, as the worked plans are tried. */
private val markFormatIds = listOf(
    "story",
    "half-page",
    "social-portrait",
    "social-square",
    "social-landscape",
    "wide-skyscraper",
    "skyscraper"
)

/**
 * The fixture plan that uses every new word (the eight marks and the two leans): it passes the plan rules, the proof
 * and the picture rules for both example brands, in both of their languages and with the photograph of each of their
 * products, as a worked plan does, and its contact sheets are written for a person to look at.
 */
@Tag("slow")
class PlanMarksFixtureTest {
    private val plan: LayoutPlan by lazy { readPlan(MARKS_PLAN) }

    private val words = listOf(
        PanelShape.DOTS,
        PanelShape.HATCH,
        PanelShape.PERFORATION,
        PanelShape.BARCODE,
        PanelShape.RAYS,
        PanelShape.RULE,
        PanelShape.CORNER_MARKS,
        PanelShape.CHEVRONS,
        PanelShape.LEAN_RIGHT,
        PanelShape.LEAN_LEFT
    )

    @Test
    fun `the fixture reads with the strict reader, is classic type, and names every one of the ten new words`() {
        assertEquals(TypeSet.CLASSIC, plan.typeSet)
        assertEquals(
            words.toSet(),
            planShapes
                .flatMap { shape -> checkNotNull(plan.layouts[shape]).panels.map { it.shape } }
                .toSet()
                .intersect(words.toSet())
        )
        assertTrue(plan.idea.isNotBlank())
    }

    @Test
    fun `the fixture passes the plan rules and the template check, and every mark word is drawn in at least one shape`() {
        assertEquals(emptyList(), checkPlan(plan))
        val template = compiled(plan)
        assertEquals(emptyList(), templateProblems(template))
        val drawn = mutableMapOf<PanelShape, Int>()

        for (shape in planShapes) {
            val layout = checkNotNull(plan.layouts[shape])
            val shapes = template.layouts.getValue(shape).shapes
            assertTrue(shapes.size <= MAX_LAYOUT_SHAPES, "${shape.word}: ${shapes.size} shapes")

            for ((i, panel) in layout.panels.withIndex().filter { it.value.shape in words }) {
                val count = if (panel.shape.isMark) shapes.count { it.slot.startsWith("panel-${i + 1}-m") } else shapes.count { it.slot == "panel-${i + 1}" }
                drawn[panel.shape] = (drawn[panel.shape] ?: 0) + count
            }
        }

        println("MEASURED shapes drawn by each new word in the fixture: $drawn")
        assertEquals(words.toSet(), drawn.filterValues { it > 0 }.keys, "every word draws something: $drawn")
    }

    @Test
    fun `the fixture is accepted by the studio's reader and passes the proof for both example campaigns, in every language`() = runBlocking {
        val accepted = assertIs<PlanResult.Ok<AcceptedPlan>>(acceptPlan(planText(MARKS_PLAN), "worked-marks-every-word")).value

        for (brand in exampleBrands)
            assertEquals(
                emptyList(),
                proveTemplate(accepted.template, proofCampaignOf(brand)).problems,
                brand.id
            )
    }

    /**
     * The photograph of each example product as the studio seeds it: measured, and a scene's can located where the live
     * runs located it.
     */
    private fun seededFacts(product: ExampleProduct): PictureFacts =
        measurePicture(ImageIO.read(Path.of(product.picture).toFile())).let { if (product.id == "citrus-sparkling-water") it.locatedAt(Frac(0.415, 0.32, 0.17, 0.435)) else it }

    @Test
    fun `the fixture passes the picture rules for each example product with its seeded photograph, fitted as the designer fits a plan, in both example brands and languages`() {
        val design = DesignOnFile(MARKS_PLAN, compiled(plan), plan)

        for (brand in exampleBrands)
            for (product in brand.products)
                for (locale in proofCampaignOf(brand).copy.keys) {
                    val pictures = listOf(LabeledFacts("product 1", "hero/${product.id}", seededFacts(product)))
                    val fitted = fittedFor(design, brand, pictures, locale)
                    assertEquals(
                        emptyList(),
                        ruleSentences(fitted, brand, pictures = pictures, locale = locale),
                        "${brand.id} ${product.id} $locale"
                    )
                }
    }

    /**
     * The plan with its marks taken out: every panel that is a mark is dropped, and what is left is what the marks must
     * not change.
     */
    private val withoutMarks: LayoutPlan by lazy {
        planShapes.fold(plan) { acc, shape -> acc.withShape(shape) { layout -> layout.copy(panels = layout.panels.filterNot { it.shape.isMark }) } }
    }

    @Test
    fun `the fixture leaves out and squeezes exactly what the same plan without its marks does in the campaign's own copy, so its marks take nothing from the words`() {
        val template = compiled(plan)
        val bare = compiled(withoutMarks)
        val extra = mutableListOf<String>()

        for (brand in exampleBrands)
            for ((locale, copy) in proofCampaignOf(brand).copy)
                for (format in builtInFormats().filter { it.id in markFormatIds }) {
                    val label = "${brand.id} $locale ${format.id}"
                    val built = assertIs<BuildResult.Built>(buildDocument(template, format, copy, brand.tokens, exampleFonts), label)
                    val plain = assertIs<BuildResult.Built>(buildDocument(bare, format, copy, brand.tokens, exampleFonts), label)
                    val origin = checkNotNull(built.document.origin)
                    val plainOrigin = checkNotNull(plain.document.origin)
                    assertEquals(plainOrigin.dropped.map { it.slot }, origin.dropped.map { it.slot }, "$label leaves out")
                    assertEquals(plainOrigin.squeezed.map { it.slot }, origin.squeezed.map { it.slot }, "$label squeezes")
                    val allowed = if (format.id.endsWith("skyscraper")) setOf("badge") else emptySet()
                    assertEquals(
                        emptySet(),
                        origin.dropped.map { it.slot }.toSet() - allowed,
                        "$label: only the badge of a skyscraper is left out"
                    )

                    if (origin.dropped.isNotEmpty())
                        extra += "$label drops ${origin.dropped.map { it.slot }} with or without marks"
                }

        println("MEASURED left out in the plan itself (not by the marks): $extra")
    }

    @Test
    fun `the fixture compiles to the same columns of words, boxes included, as the same plan without its marks, in every shape`() {
        val withMarks = compiled(plan)
        val bare = compiled(withoutMarks)

        for (shape in planShapes) {
            assertEquals(
                bare.layouts.getValue(shape).stacks,
                withMarks.layouts.getValue(shape).stacks,
                "${shape.word}: a mark beside the words does not move their edges in"
            )
            assertEquals(bare.layouts.getValue(shape).hero, withMarks.layouts.getValue(shape).hero, "${shape.word}: nor the picture")
        }
    }

    /**
     * What each small shape of a mark in [document] lies on by more than half a pixel on both axes: a text layer, the
     * button, the logo or the badge's turned box.
     */
    private fun marksOnTheWords(label: String, document: CreativeDocument): List<String> {
        val marks = document.layers.filterIsInstance<Layer.Shape>().filter { isMarkSlot(it.slot) }
        val named = document.layers.mapNotNull { layer ->
            val box = Box(layer.x, layer.y, layer.width, layer.height)

            when (layer) {
                is Layer.Text, is Layer.Cta, is Layer.Logo -> layer.id to box
                is Layer.Badge -> layer.id to turned(box, layer.rotation)
                else -> null
            }
        }

        return marks.flatMap { mark -> named
            .filter { (_, box) -> overlapsBy(Box(mark.x, mark.y, mark.width, mark.height), box) }
            .map { (id, _) -> "$label: ${mark.slot} lies on $id" } }
    }

    @Test
    fun `no small shape of a mark lies on a text layer, the button, the logo or the badge in any document of the fixture, for both brands, both languages and every size`() {
        val template = compiled(plan)
        var marks = 0
        var badges = 0
        val problems = mutableListOf<String>()

        for (brand in exampleBrands)
            for (locale in listOf("en", "es-MX"))
                for (product in brand.products)
                    for (format in builtInFormats()) {
                        val label = "${brand.id} ${product.id} $locale ${format.id}"
                        val built = assertIs<BuildResult.Built>(
                            buildDocument(template, format, brand.content(product, locale), brand.tokens, exampleFonts),
                            label
                        )
                        marks += built.document.layers.count { it is Layer.Shape && isMarkSlot(it.slot) }
                        badges += built.document.layers.count { it is Layer.Badge }
                        problems += marksOnTheWords(label, built.document)
                    }

        println("MEASURED checked $marks marks and $badges badges in the documents of the fixture")
        assertEquals(emptyList(), problems)
        assertTrue(marks > 0 && badges > 0, "there were marks and badges to keep apart: $marks $badges")
    }

    @Test
    fun `no small shape of a mark of the fixture meets the Product of a split creative, grown by the edge band, for both brands and every size`() {
        val template = compiled(plan)
        var marks = 0

        for (example in splitExamples)
            for (format in builtInFormats()) {
                val label = "${example.brand.id} ${example.product.id} ${format.id}"
                val built = assertIs<BuildResult.Built>(
                    buildDocument(template, format, example.content("en"), example.brand.tokens, exampleFonts),
                    label
                )
                val product = built.document.layers.filterIsInstance<Layer.Image>().first { it.slot == "product" }
                val box = Box(product.x, product.y, product.width, product.height)
                val band = PRODUCT_EDGE_BAND * format.width

                for (mark in built.document.layers.filterIsInstance<Layer.Shape>().filter { isMarkSlot(it.slot) }) {
                    marks++
                    assertTrue(!turned(Box(mark.x, mark.y, mark.width, mark.height), mark.rotation).overlaps(box, band), "$label: ${mark.slot} meets the product")
                }
            }

        println("MEASURED checked $marks marks against the Product of split creatives")
        assertTrue(marks > 0, "there were marks to keep off the product: $marks")
    }

    @Test
    fun `contact sheets of the fixture are written for both example brands and both languages at every preset size`() {
        val out = Path.of(MARKS_SHEETS)
        Files.createDirectories(out.resolve("full"))
        val template = compiled(plan)
        var written = 0

        for (brand in exampleBrands)
            for (locale in listOf("en", "es-MX")) {
                val context = RenderContext(brand.tokens, exampleFonts, brand.images, Locale.forLanguageTag(locale))
                val sections = brand.products.map { product ->
                    SheetSection(product.name, builtInFormats().map { format ->
                        when (val result = buildDocument(template, format, brand.content(product, locale), brand.tokens, exampleFonts)) {
                            is BuildResult.Failed -> SheetTile(format, null, "cannot lay out: ${result.failure.reason}")
                            is BuildResult.Built -> SheetTile(format, renderDocument(result.document, context, 1.0).image.also { image ->
                                if (locale == "en")
                                    writeFlat(out.resolve("full/${brand.id}-${product.id}-${format.id}.png"), image)
                            }, "")
                        }
                    })
                }
                assertEquals(emptyList(), sections.flatMap { s -> s.tiles.filter { it.image == null }.map { "${s.title} ${it.format.id} ${it.note}" } })
                sections.forEachIndexed { i, section ->
                    val path = out.resolve("marks-${brand.id}-$locale-p${i + 1}.png")
                    writeFlat(path, contactSheet(listOf(section)))
                    assertTrue(Files.size(path) > 10_000, "the sheet has content: $path")
                    written++
                }
            }

        println("MEASURED wrote $written contact sheets under $MARKS_SHEETS")
    }
}
