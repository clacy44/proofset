package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fit.FittedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_ZOOM
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** How far, in pixels, a box may lie outside another and still be inside it: the rounding of the layout. */
private const val SLACK = 0.75

/**
 * The wide banner and the strip are fitted like the five shapes of the plan: the laws write them with center focus and
 * zoom 100, the studio's fit finds the pair that shows the whole product, and the product is whole in the built documents, at the
 * three sizes of the strip (728 by 90, 970 by 90 and 320 by 50) and the four sizes of the wide banner, for the four reference
 * directions, with the single photograph of a pack shot (as the plain laws write them, and as the laws write them for a pack shot)
 * and with the product cut out.
 */
@Tag("slow")
class LawBannerFitTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val facts = measurePicture(ImageIO.read(Path.of(product.picture).toFile()))
    private val pictures = listOf(LabeledFacts("product 1", "hero/" + product.id, facts))
    private val photograph = brand.content(product, "en").copy(heroSubject = facts.heroSubject())
    private val cutout = splitExamples.first().content("en")
    private val formats = builtInFormats()
    private val banners = formats.filter { aspectClassOf(it) in listOf(AspectClass.WIDE, AspectClass.STRIP) }

    private fun familyOf(file: String): PlanType = when (file) {
        "ref-4-curve" -> PlanType.ORBIT
        "ref-2-navy" -> PlanType.FULLBLEED
        else -> PlanType.DIAGONAL
    }

    /** What the laws wrote for a reference with a picture of one kind, and the fit of it. */
    private class Fit(
        val label: String,
        val written: AcceptedPlan,
        val fitted: FittedPlan
    )

    private fun fits(kind: PictureKind?): List<Fit> = referenceDirections.map { reference ->
        val answer = reference.answer
        val plan = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference.file), kind)).plan
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "law-${reference.file}"), reference.file).value
        val written = AcceptedPlan(plan, template)

        Fit("${reference.file} ${kind}", written, fitPlan(written, formats, photograph, brand.tokens, exampleFonts, pictures))
    }

    private val plain = fits(null)
    private val packShot = fits(PictureKind.PACK_SHOT)

    private fun Box.inside(outer: Box): Boolean =
        x >= outer.x - SLACK && y >= outer.y - SLACK && x + width <= outer.x + outer.width + SLACK && y + height <= outer.y + outer.height + SLACK

    private fun Format.board(): Box = Box(0.0, 0.0, width.toDouble(), height.toDouble())

    private fun built(accepted: AcceptedPlan, format: Format, content: CreativeContent): List<Layer> =
        assertIs<BuildResult.Built>(buildDocument(accepted.template, format, content, brand.tokens, exampleFonts), format.id).document.layers

    @Test
    fun `the fit walks the wide banner, so the pair the laws wrote for it is replaced, for every reference and both kinds of expansion`() {
        for (fit in plain + packShot) {
            val written = checkNotNull(fit.written.plan.layouts.wide?.picture)

            assertEquals(PictureFocus.CENTER, written.focus, fit.label)
            assertEquals(MIN_ZOOM, written.zoom, fit.label)
            assertTrue(AspectClass.WIDE in fit.fitted.shapes, "positive control: the wide banner is among the shapes the fit changed in ${fit.label}")
        }
    }

    @Test
    fun `the product is whole in every size of the strip and the wide banner, for the four references with the photograph of a pack shot`() {
        val failures = mutableListOf<String>()
        var drawn = 0

        for (fit in plain + packShot)
            for (format in banners) {
                val layers = built(fit.fitted.accepted, format, photograph)
                val hero = checkNotNull(layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" && it.visible })
                val window = layerBox(hero)
                val product = subjectBox(checkNotNull(photograph.heroSubject), window, hero.crop)
                drawn++

                if (!product.inside(window) || !product.inside(format.board()))
                    failures += "${fit.label} ${format.name} ${format.width}x${format.height}: the product ${product} is not inside its window ${window}"
            }

        assertEquals((plain + packShot).size * banners.size, drawn)
        assertEquals(emptyList(), failures)
    }

    /**
     * A residual the pack step cures: the window of the strip as the laws write it is two columns wide and 161 pixels wide at 970 by
     * 90, and the photograph, a square, is drawn to fill it, so the product is drawn as tall as the window and cut at its foot where the crop is the
     * pair of focus and zoom the plan names. The fit lays the strip again with a window of one column, which the plan rules allow in the strip, and
     * the product is whole there. The navy reference keeps its two columns: the strip's crop is set from the product's box (seam/StripProduct.kt), which
     * centers the pack in the window and stands it whole at the least zoom, so no window needs laying again and the wider picture, the larger product, stays.
     */
    @Test
    fun `at 970 by 90 the fit lays the strip's window one column wide and the product is whole`() {
        val large = banners.first { aspectClassOf(it) == AspectClass.STRIP && it.width == 970 }

        for (fit in plain + packShot) {
            val kept = fit.label.startsWith("ref-2-navy")

            assertEquals(2, fit.written.plan.layouts.strip?.picture?.area?.w, fit.label)
            assertEquals(if (kept) 2 else 1, fit.fitted.accepted.plan.layouts.strip?.picture?.area?.w, fit.label)

            if (!kept) {
                assertTrue(AspectClass.STRIP in fit.fitted.shapes, fit.label)
                assertTrue(fit.fitted.mends.any { it.shape == AspectClass.STRIP }, fit.label)
            }

            val layers = built(fit.fitted.accepted, large, photograph)
            val hero = checkNotNull(layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" && it.visible })
            val window = layerBox(hero)
            val product = subjectBox(checkNotNull(photograph.heroSubject), window, hero.crop)

            assertTrue(product.inside(window), "${fit.label}: the product ${product} is not inside its window ${window}")
        }
    }

    @Test
    fun `the product cut out is whole in the strip and the wide banner, and the fit leaves a plan with no picture facts as it is`() {
        for (fit in plain) {
            val untouched = fitPlan(fit.written, formats, cutout, brand.tokens, exampleFonts, emptyList())

            assertEquals(emptyList(), untouched.shapes, fit.label)

            for (format in banners) {
                val layers = built(untouched.accepted, format, cutout)
                val cut = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "product" && it.visible }

                assertTrue(cut != null, "positive control: ${fit.label} ${format.id} draws the cut-out product")
                assertTrue(layerBox(cut).inside(format.board()), "${fit.label} ${format.name} ${format.width}x${format.height}: the product is cut by the artboard")
            }
        }
    }
}
