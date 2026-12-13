package io.github.clacy44.creative.pipeline

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.decodeDocument
import io.github.clacy44.creative.pipeline.document.encodeDocument
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.hero.HeroMode
import io.github.clacy44.creative.pipeline.hero.HeroSubjectLookup
import io.github.clacy44.creative.pipeline.localize.localizedMessages
import io.github.clacy44.creative.pipeline.model.loadBrief
import io.github.clacy44.creative.pipeline.render.color.brandTokens
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import io.github.clacy44.creative.pipeline.report.CreativeReport
import io.github.clacy44.creative.pipeline.storage.impl.LocalStorage
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.defaultContentSource
import io.github.clacy44.creative.pipeline.template.layout.seam.drawnBySeam
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.builtFor
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** A generator whose pictures are not placeholders: a plain square of 1024 pixels for every ratio. */
private object PlainGenerator : ImageGenerator {
    override val id = "plain"
    override val usesReference = false

    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray {
        val bytes = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(1024, 1024, BufferedImage.TYPE_INT_RGB), "png", bytes)

        return bytes.toByteArray()
    }
}

/**
 * A production draws a creative as the design's proof measured it: for a design whose stored plan writes a seam and a
 * single photograph whose product is located, the document a run saves for a size is the document the proof builds for
 * that size, and with nothing known of the product it is the document it always was.
 */
@Tag("slow")
class PipelineHeroSubjectTest {
    @TempDir
    lateinit var dir: Path

    private val brief = loadBrief(Path.of("examples/larkwell/brief.json"))
    private val format = builtInFormats().first { it.id == "social-square" }
    private val fonts = bundledFonts()
    private val tokens = brandTokens(exampleBrandKit)
    private val messages = localizedMessages(brief)

    /** The example plan with a diagonal seam and a regular band on the photograph's side in its square shape, as stored. */
    private val template: Template by lazy {
        val plan = readPlan("src/main/resources/layouts/built-in/arch.json").withShape(AspectClass.SQUARE) {
            it.copy(
                picture = it.picture?.copy(area = Area(6, 0, 5, 12), mask = PictureMask.NONE),
                seam = Seam(SeamShape.DIAGONAL, lean = 24),
                riders = listOf(Rider(RiderKind.BAND, RiderSide.PHOTO, Role.ACCENT, RiderWeight.REGULAR))
            )
        }
        val stored = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(encodePlan(plan), PlanForm.STORED))

        compiled(stored.value)
    }

    private fun run(folder: String, lookup: HeroSubjectLookup): List<CreativeReport> = runBlocking {
        val config = PipelineConfig(
            brand = exampleBrandKit,
            assets = LocalStorage(dir.resolve("$folder-assets")),
            output = LocalStorage(dir.resolve(folder)),
            generator = PlainGenerator,
            heroMode = HeroMode.SINGLE,
            template = template,
            formats = listOf(format),
            fonts = fonts,
            heroSubjects = lookup
        )

        runPipeline(brief, config).creatives
    }

    private fun savedOf(folder: String, creative: CreativeReport): String =
        Files.readString(dir.resolve("$folder/${brief.campaignId}/${creative.document}"))

    private fun heroOf(document: CreativeDocument): Layer.Image = document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }

    private fun contentOf(creative: CreativeReport, hero: String) = defaultContentSource(exampleBrandKit.brand)
        .content(brief.products.first { it.id == creative.product }, creative.locale, messages.getValue(creative.locale))
        .copy(hero = hero)

    /** The template's own crop of the single photograph in the square shape, which the builder keeps when nothing is known. */
    private val ownCrop: Crop by lazy {
        val spec = checkNotNull(template.layouts.getValue(AspectClass.SQUARE).hero)

        Crop(spec.focusX, spec.focusY, spec.zoom)
    }

    @Test
    fun `the document a production saves for a size is the document the proof measured, seam and crop included`() {
        val seen = CopyOnWriteArrayList<Pair<Int, Int>>()
        val located = HeroSubjectLookup { hero ->
            seen += hero.image.width to hero.image.height

            HeroSubject(hero.image.width, hero.image.height, 0.425, 0.4, 0.15, 0.2)
        }

        val made = run("with", located)
        val size = seen.distinct().single()
        val facts = PictureFacts(size.first, size.second, PictureKind.PACK_SHOT, Frac(0.425, 0.4, 0.15, 0.2), null)
        var moved = 0

        assertTrue(made.isNotEmpty(), "the run made creatives")

        for (creative in made) {
            val saved = savedOf("with", creative)
            val drawn = decodeDocument(saved)
            val asset = heroOf(drawn).asset
            val proof = assertNotNull(
                builtFor(template, format, contentOf(creative, asset).heroedBy(listOf(LabeledFacts("product 1", asset, facts))), tokens, fonts),
                "the proof builds ${creative.product} ${creative.locale}"
            )

            assertEquals(heroOf(proof).crop, heroOf(drawn).crop, "${creative.product} ${creative.locale}: the hero's crop")
            assertEquals(
                proof.layers.filter { drawnBySeam(it.slot) },
                drawn.layers.filter { drawnBySeam(it.slot) },
                "${creative.product} ${creative.locale}: the seam's layers"
            )
            assertEquals(encodeDocument(proof), saved, "${creative.product} ${creative.locale}: the document")

            if (heroOf(drawn).crop != ownCrop)
                moved++
        }

        assertTrue(moved > 0, "positive control: the seam moved the photograph in some creative")
    }

    @Test
    fun `a run that is told nothing of the product saves the document it always saved`() {
        val made = run("without", HeroSubjectLookup { null })

        assertTrue(made.isNotEmpty(), "the run made creatives")

        for (creative in made) {
            val saved = savedOf("without", creative)
            val drawn = decodeDocument(saved)
            val before = assertNotNull(builtFor(template, format, contentOf(creative, heroOf(drawn).asset), tokens, fonts))

            assertEquals(encodeDocument(before), saved, "${creative.product} ${creative.locale}")
            assertEquals(ownCrop, heroOf(drawn).crop, "the template's own crop")
        }
    }
}
