package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.SplitExample
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The artboard's cells: where the photograph of a full layout stands. */
private val whole = Area(0, 0, GRID, GRID)

/**
 * The classes whose photograph stays over the whole frame for each example cut-out under the recorded direction of "Deep Scrim Corner" (a full photograph under a
 * scrim), as the clearing leaves them: the square keeps it by the short scrim for the citrus can only, the landscape for both, and every other class is set in a window.
 */
private val classesKeptFull: Map<String, Set<AspectClass>> = mapOf(
    "citrus-sparkling-water" to setOf(AspectClass.SQUARE, AspectClass.LANDSCAPE),
    "sea-salt-dark-chocolate" to setOf(AspectClass.LANDSCAPE)
)

/** The sizes that show the photograph over the whole frame for each example cut-out: those of the classes of [classesKeptFull]. */
private val sizesKeptFull: Map<String, Set<String>> = mapOf(
    "citrus-sparkling-water" to setOf("Square social", "Landscape social", "Widescreen", "Medium rectangle", "Large rectangle"),
    "sea-salt-dark-chocolate" to setOf("Landscape social", "Widescreen")
)

/**
 * A design written as a full photograph with the words over it under a scrim ("Deep Scrim Corner": the direction a model wrote, kept in the test resources), and a
 * product that is a cut-out standing on a backdrop photograph. Which classes keep the whole photograph, and where the product stands, are as the clearing has always
 * judged them (a fade counts as lying over the product); the one thing a build does for a cut-out on a full photograph is draw the fade beneath the product, so that
 * the product is never tinted by it.
 */
@Tag("slow")
class CutOutBesideScrimTest {
    private val answer = directedAnswerOf("/full-clear/deep-scrim-corner.json")
    private val formats = builtInFormats()
    private val examples = splitExamples.filter { it.brand.id == "larkwell" }

    private class Run(
        val example: SplitExample,
        val content: CreativeContent,
        val stage: FilledPlan
    ) {

        val template: Template = stage.accepted.template
    }

    private fun picturesOf(content: CreativeContent): List<LabeledFacts> {
        val cut = checkNotNull(content.product)
        val box = Frac(
            cut.x.toDouble() / cut.canvasWidth,
            cut.y.toDouble() / cut.canvasHeight,
            cut.width.toDouble() / cut.canvasWidth,
            cut.height.toDouble() / cut.canvasHeight
        )

        return listOf(LabeledFacts("product 1", cut.asset, PictureFacts(cut.canvasWidth, cut.canvasHeight, PictureKind.PRODUCT, box, null)))
    }

    /** The design stage on the recorded direction for [example]'s product: the laws, the fit of the words, the clearing of the full photographs. */
    private fun run(example: SplitExample): Run {
        val content = example.content("en")
        val pictures = picturesOf(content)
        val campaign = DirectionCampaign(answer.name, answer.idea, PlanType.FULLBLEED, PictureKind.PRODUCT)
        val corrected = mendPlan(expandDirection(answer.direction, campaign).plan).plan
        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "cut-out-beside-scrim")).value
        val meter = lawWordsMeter(formats, mapOf("en" to content), example.brand.tokens, exampleFonts, pictures)
        val laws = fitLawWords(AcceptedPlan(corrected, first), meter).accepted

        return Run(example, content, clearFullPhotographs(laws, formats, content, example.brand.tokens, exampleFonts, pictures))
    }

    private val runs: List<Run> by lazy { examples.map { run(it) } }

    private fun documentOf(run: Run, format: Format): CreativeDocument =
        assertIs<BuildResult.Built>(buildDocument(run.template, format, run.content, run.example.brand.tokens, exampleFonts)).document

    private fun CreativeDocument.productLayer(): Layer.Image? = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "product" && it.visible }

    private fun CreativeDocument.isFull(format: Format): Boolean {
        val backdrop = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "backdrop" } ?: return false

        return backdrop.x <= 0.5 && backdrop.y <= 0.5 && backdrop.width >= format.width - 0.5 && backdrop.height >= format.height - 0.5
    }

    /** The fades (a panel with a gradient fill) of [this] document drawn above its product. */
    private fun CreativeDocument.fadesAboveProduct(): List<String> {
        val product = productLayer() ?: return emptyList()

        return layers.drop(layers.indexOf(product) + 1)
            .filterIsInstance<Layer.Shape>()
            .filter { it.visible && it.slot.orEmpty().startsWith("panel-") && it.fill is Fill.Linear }
            .mapNotNull { it.slot }
    }

    @Test
    fun `on a full photograph with a cut-out no fade is drawn above the product at any size, and the fade is drawn beneath it`() {
        var full = 0

        for (run in runs) {
            for (format in formats) {
                val document = documentOf(run, format)

                if (!document.isFull(format))
                    continue

                val product = checkNotNull(document.productLayer())
                val beneath = document.layers.take(document.layers.indexOf(product)).filterIsInstance<Layer.Shape>()
                    .filter { it.slot.orEmpty().startsWith("panel-") && it.fill is Fill.Linear }

                assertEquals(emptyList(), document.fadesAboveProduct(), "${run.example.product.id} ${format.name}: a fade is drawn above the product")
                assertTrue(beneath.isNotEmpty(), "${run.example.product.id} ${format.name}: the fade is drawn beneath the product")
                full++
            }
        }

        assertEquals(7, full, "positive control: the full sizes of both products were read")
    }

    @Test
    fun `a fade panel put above the product is found, so the check reads what it says`() {
        val run = runs.first()
        val format = formats.first { it.name == "Square social" }
        val document = documentOf(run, format)
        val fade = document.layers.filterIsInstance<Layer.Shape>().first { it.slot.orEmpty().startsWith("panel-") && it.fill is Fill.Linear }

        assertEquals(emptyList(), document.fadesAboveProduct())
        assertEquals(listOf(fade.slot), document.copy(layers = document.layers + fade).fadesAboveProduct())
    }

    @Test
    fun `the classes that keep the whole photograph and the sizes that show it are the ones recorded before the fade was drawn beneath the product`() {
        for (run in runs) {
            val id = run.example.product.id
            val layouts = run.stage.accepted.plan.layouts
            val kept = AspectClass.entries.filter { layouts[it]?.picture?.area == whole }.toSet()
            val sizes = formats.filter { documentOf(run, it).isFull(it) }.map { it.name }.toSet()

            assertEquals(classesKeptFull.getValue(id), kept, "$id: the classes that keep the whole photograph")
            assertEquals(sizesKeptFull.getValue(id), sizes, "$id: the sizes that show it")
        }
    }

    /** What the clearing does of the located scene of the photo-led design of FullPlacementTest: for each class whether it keeps the whole frame, and what is told of it. */
    private fun sceneOutcome(): List<String> {
        val brand = exampleBrands.first()
        val content = brand.content(brand.products.first(), "en")
        val scenes = listOf(LabeledFacts("product 1", "hero/scene-1", PictureFacts(2048, 2048, PictureKind.SCENE, Frac(0.438, 0.415, 0.127, 0.29), null)))
        val scenesAnswer = directedAnswerOf("/photo-led/full-frame-tide.json")
        val direction = scenesAnswer.direction.copy(style = Style.PHOTO_LED)
        val campaign = DirectionCampaign(scenesAnswer.name, scenesAnswer.idea, PlanType.DIAGONAL, PictureKind.SCENE, located = true)
        val corrected = mendPlan(expandDirection(direction, campaign).plan).plan
        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "scene-control")).value
        val meter = lawWordsMeter(formats, mapOf("en" to content), brand.tokens, exampleFonts, scenes)
        val laws = fitLawWords(AcceptedPlan(corrected, first), meter).accepted
        val stage = clearFullPhotographs(laws, formats, content, brand.tokens, exampleFonts, scenes)
        val plan = stage.accepted.plan

        return AspectClass.entries.map { shape ->
            val picture = plan.layouts[shape]?.picture

            "${shape.name}: ${if (picture?.area == whole) "whole" else "window"} zoom ${picture?.zoom} anchor ${plan.pictureAnchors?.get(shape)?.let { "%.2f,%.2f".format(Locale.ROOT, it.x, it.y) }}"
        } + stage.mends.map { "${it.shape}: ${it.sentence}" }
    }

    @Test
    fun `a located scene keeps exactly the classes and the sentences it kept before`() {
        assertEquals(sceneOutcomeBefore, sceneOutcome())
    }
}

/** What the clearing of the located scene of the photo-led fixture did, class by class, before the scrim was drawn under a cut-out. */
private val sceneOutcomeBefore: List<String> = listOf(
    "SKYSCRAPER: whole zoom 125 anchor 0.50,0.40",
    "TALL: window zoom 135 anchor null",
    "PORTRAIT: whole zoom 125 anchor 0.50,0.40",
    "SQUARE: whole zoom 135 anchor 0.35,0.50",
    "LANDSCAPE: whole zoom 135 anchor 0.65,0.55",
    "WIDE: window zoom 100 anchor null",
    "STRIP: window zoom 100 anchor null",
    "SKYSCRAPER: The skyscraper ends its scrim just past the words and sets the photograph at zoom 125 so that the product stands clear of the scrim.",
    "TALL: The tall sets the photograph in a window beside the words, so that the product stands clear of them.",
    "PORTRAIT: The portrait ends its scrim just past the words and sets the photograph at zoom 125 so that the product stands clear of the scrim.",
    "SQUARE: The square ends its scrim just past the words and sets the photograph at zoom 135 so that the product stands clear of the scrim.",
    "LANDSCAPE: The landscape ends its scrim just past the words and sets the photograph at zoom 135 so that the product stands clear of the scrim."
)
