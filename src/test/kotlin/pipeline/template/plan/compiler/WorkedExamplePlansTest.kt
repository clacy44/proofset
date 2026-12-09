package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.ExampleProduct
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.concept.workedPlanFor
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.locatedAt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.readWorkedPlans
import io.github.clacy44.creative.pipeline.template.plan.rules.DesignOnFile
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.fittedFor
import io.github.clacy44.creative.pipeline.template.plan.rules.ruleSentences
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.templateProblems
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

private const val WORKED_FOLDER = "src/main/resources/layouts/worked"

/**
 * The worked examples the model is shown beside the built-in ones: the file of each, whatever families have one, and
 * the family its name says.
 */
private val workedPlanFiles: Map<String, PlanType> = Files.list(Path.of(WORKED_FOLDER)).use { files ->
    files.map { it.toString().replace('\\', '/') }.filter { it.endsWith(".json") }.sorted().toList()
}.associateWith { file -> PlanType.entries.single { planTypeWord(it) == Path.of(file).fileName.toString().removeSuffix(".json") } }

/**
 * The formats the five shapes are drawn at for the sizes a campaign is looked at; the medium and large rectangles are
 * square-shaped but too small for a legal line.
 */
private val workedFormatIds = listOf(
    "story",
    "half-page",
    "social-portrait",
    "social-square",
    "social-landscape",
    "wide-skyscraper",
    "skyscraper"
)

/**
 * The worked plans, whichever families have one: each passes every check, the proof and the picture rules for both
 * example brands, with the seeded photograph of each of its products.
 */
@Tag("slow")
class WorkedExamplePlansTest {
    private val formats = builtInFormats()

    private fun accepted(file: String) = assertIs<PlanResult.Ok<AcceptedPlan>>(
        acceptPlan(planText(file), "worked-" + Path.of(file).fileName.toString().removeSuffix(".json")),
        file
    ).value

    @Test
    fun `each worked plan reads with the strict reader, is of its own family and names a second headline color`() {
        for ((file, type) in workedPlanFiles) {
            val plan = readPlan(file)
            assertEquals(type, plan.type, file)
            assertNotEquals(HeadlineAccent.NONE, plan.headlineAccent, file)
            assertTrue(plan.idea.isNotBlank(), file)
        }
    }

    @Test
    fun `each worked plan passes the plan rules and compiles`() {
        for (file in workedPlanFiles.keys) {
            val plan = readPlan(file)
            assertEquals(emptyList(), checkPlan(plan), file)
            assertEquals(emptyList(), templateProblems(compiled(plan)), file)
        }
    }

    @Test
    fun `each worked plan is layered, with at least six panels in the four large shapes and four in the skyscraper`() {
        for (file in workedPlanFiles.keys) {
            val layouts = readPlan(file).layouts
            assertTrue(layouts.skyscraper.panels.size >= 4, "$file skyscraper has ${layouts.skyscraper.panels.size} panels")

            for ((shape, layout) in listOf("tall" to layouts.tall, "portrait" to layouts.portrait, "square" to layouts.square, "landscape" to layouts.landscape))
                assertTrue(layout.panels.size >= 6, "$file $shape has ${layout.panels.size} panels")
        }
    }

    /**
     * The photograph of each example product as the studio seeds it: measured, and a scene's can located where the live
     * runs located it.
     */
    private fun seededFacts(product: ExampleProduct): PictureFacts =
        measurePicture(ImageIO.read(Path.of(product.picture).toFile())).let { if (product.id == "citrus-sparkling-water") it.locatedAt(Frac(0.415, 0.32, 0.17, 0.435)) else it }

    @Test
    fun `each worked plan passes the picture rules for each example product with its seeded photograph, fitted as the designer fits a plan, in both example brands`() {
        for (file in workedPlanFiles.keys) {
            val plan = readPlan(file)
            val design = DesignOnFile(file, compiled(plan), plan)

            for (brand in exampleBrands)
                for (product in brand.products)
                    for (locale in proofCampaignOf(brand).copy.keys) {
                        val pictures = listOf(LabeledFacts("product 1", "hero/${product.id}", seededFacts(product)))
                        val fitted = fittedFor(design, brand, pictures, locale)
                        assertEquals(
                            emptyList(),
                            ruleSentences(fitted, brand, pictures = pictures, locale = locale),
                            "$file ${brand.id} ${product.id} $locale"
                        )
                    }
        }
    }

    @Test
    fun `each worked plan passes the proof for both example campaigns and leaves out and squeezes nothing in the campaign's own copy at the formats it is looked at`() = runBlocking {
        assertEquals(
        workedFormatIds.size,
        formats.count { it.id in workedFormatIds },
        "every format named is a built-in one"
    )

        for (file in workedPlanFiles.keys) {
            val template = accepted(file).template

            for (brand in exampleBrands) {
                val campaign = proofCampaignOf(brand)
                assertEquals(emptyList(), proveTemplate(template, campaign).problems, "$file ${brand.id}")

                for ((locale, copy) in campaign.copy)
                    for (format in formats.filter { it.id in workedFormatIds }) {
                        val built = assertIs<BuildResult.Built>(
                            buildDocument(template, format, copy, brand.tokens, exampleFonts),
                            "$file ${brand.id} $locale ${format.id}"
                        )
                        val origin = checkNotNull(built.document.origin)
                        // No skyscraper has a badge, in any family, so the campaign's badge is the one thing a skyscraper
                        // leaves out.
                        val allowed = if (aspectClassOf(format) == AspectClass.SKYSCRAPER) setOf("badge") else emptySet()
                        assertEquals(
                            emptySet(),
                            origin.dropped.map { it.slot }.toSet() - allowed,
                            "$file ${brand.id} $locale ${format.id} leaves out"
                        )
                        assertEquals(
                            emptyList(),
                            origin.squeezed.map { it.slot },
                            "$file ${brand.id} $locale ${format.id} squeezes"
                        )
                    }
            }
        }
    }

    @Test
    fun `the folder holds at least the arch and orbit examples, and a family's file is named by the family's word`() {
        assertTrue(
            workedPlanFiles.values.containsAll(listOf(PlanType.ARCH, PlanType.ORBIT)),
            workedPlanFiles.toString()
        )
    }

    @Test
    fun `a concept's worked plan is the worked plan of its family where it has a file, and the built-in plan of the family where it has none`() {
        val withFile = workedPlanFiles.values.toSet()

        for (concept in conceptsFor(4, PictureKind.PACK_SHOT, exampleBrands.first().tokens)) {
            val expected = if (concept.family in withFile) readPlan(workedPlanFiles.entries.single { it.value == concept.family }.key) else builtInPlan(planTypeWord(concept.family))
            assertEquals(expected, workedPlanFor(concept), concept.id)
        }

        for (type in listOf(PlanType.ARCH, PlanType.ORBIT)) {
            val concept = conceptsFor(4, PictureKind.PACK_SHOT, exampleBrands.first().tokens).single { it.family == type }
            assertNotEquals(
                builtInPlan(planTypeWord(type)),
                workedPlanFor(concept),
                "the worked plan of $type is not its built-in plan"
            )
            assertEquals(readPlan("$WORKED_FOLDER/${planTypeWord(type)}.json"), workedPlanFor(concept), type.toString())
        }
    }

    @Test
    fun `a family whose worked plan is missing is given its built-in plan, for each of the four families`() {
        for (type in PlanType.entries) {
            val concept = PlanConcept("x-1", type, Role.SURFACE, FillRole.ACCENT, "")
            assertSame(builtInPlan(planTypeWord(type)), workedPlanFor(concept) { null }, type.toString())
        }
    }

    @Test
    fun `a reader that finds no file gives no worked plan`() {
        assertEquals(emptyMap(), readWorkedPlans { null })
    }

    @Test
    fun `a worked file that is not a plan fails with the path of the file`() {
        val failure = assertFailsWith<IllegalStateException> { readWorkedPlans { path -> if (path == "/layouts/worked/arch.json") "not json" else null } }
        assertTrue(
            failure.message.orEmpty().startsWith("the worked plan /layouts/worked/arch.json cannot be read"),
            failure.message
        )
    }

    @Test
    fun `a worked file of another family than its name says fails with both families`() {
        val orbit = planText("$WORKED_FOLDER/orbit.json")
        val failure = assertFailsWith<IllegalStateException> { readWorkedPlans { path -> if (path == "/layouts/worked/arch.json") orbit else null } }
        assertTrue(failure.message.orEmpty().endsWith("is of the family orbit, not arch"), failure.message)
        assertTrue(failure.message.orEmpty().startsWith("the worked plan /layouts/worked/arch.json "), failure.message)
    }

    /**
     * The words that end a block of color that lies below the photograph: a slant, or a corner whose slanted edge is
     * its upper one.
     */
    private val endsBlockBelow = setOf(
        PanelShape.SLANT_UP,
        PanelShape.SLANT_DOWN,
        PanelShape.CORNER_BOTTOM_LEFT,
        PanelShape.CORNER_BOTTOM_RIGHT
    )

    @Test
    fun `in skyscraper, tall and portrait, where the worked diagonal's block lies below the photograph, a bottom corner in the block's color lies over the photograph's last rows with overPicture true`() {
        val layouts = readPlan("$WORKED_FOLDER/diagonal.json").layouts
        val below = listOf(AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.PORTRAIT)

        // The sentence is about the shapes where the words lie below the photograph: those are these three, and in
        // square and landscape the block lies beside it.
        for (shape in planShapes) {
            val layout = layouts[shape]!!
            val picture = layout.picture!!.area
            assertEquals(shape in below, layout.text.area.y >= picture.y + picture.h, "the words lie below the photograph in ${shape.word}")
        }

        for (shape in below) {
            val layout = layouts[shape]!!
            val picture = layout.picture!!.area
            val ends = layout.panels.filter { it.shape in endsBlockBelow && it.overPicture && it.color == layout.background && it.area.y < picture.y + picture.h && it.area.y + it.area.h > picture.y }
            val end = ends.singleOrNull() ?: error("${shape.word}: expected one panel that ends the block, found ${ends.map { it.shape.word }}")
            assertEquals(PanelShape.CORNER_BOTTOM_RIGHT, end.shape, shape.word)
            assertTrue(end.area.h >= 2, "${shape.word}: the corner is at least two rows high")
            assertTrue(end.area.y >= picture.y, "${shape.word}: the corner starts inside the photograph")
            assertEquals(
                picture.y + picture.h,
                end.area.y + end.area.h,
                "${shape.word}: the corner's last row is the photograph's last row"
            )
            assertTrue(
                end.area.x < picture.x + picture.w && end.area.x + end.area.w > picture.x,
                "${shape.word}: the corner shares columns with the photograph"
            )
        }
    }
}
