package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.FormatGroup
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The px from the seam's edge at which the words begin in the build that gives the product room: any, the strips the test scans having the seam of their own plan. */
private const val ROOM_PX = 8.0

private val designs = listOf("live-strideon-diagonal-surge", "live-strideon-full-trail-poster", "live-strideon-crisp-trail-split")

/**
 * A strip of a directed design whose copy does not fit under its logo tries the words' column beside the logo before it fails: the 320 by 50 banner of the live designs at the longest copy, which was refused for a column
 * under the logo that is 24 px high (the stack needs 29 px at its smallest sizes), is laid with its column beside the logo, and no build that succeeded without the try is changed by it.
 */
class BesideStripTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val subject = strideon.first().facts.heroSubject()
    private val format = builtInFormats().first { it.id == "mobile-banner" }
    private val content = brand.content(brand.productIds.first(), "en").copy(heroSubject = subject)

    private fun ownOf(name: String): Template {
        val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value
        val campaign = DirectionCampaign(plan.name, plan.idea, plan.type, PictureKind.SCENE, roleColorsOf(brand.tokens), true)
        val expanded = expandDirection(checkNotNull(plan.direction), campaign).plan

        return assertIs<PlanResult.Ok<Template>>(compilePlan(plan.copy(layouts = plan.layouts.copy(wide = expanded.layouts.wide, strip = expanded.layouts.strip)), name)).value
    }

    private fun built(template: Template, words: CreativeContent, counts: BuildCounts? = null) =
        buildDocumentWith(template, format, words, brand.tokens, exampleFonts, BuildOptions(counts = counts))

    private val exampleBrand = exampleBrands.first()

    private val direction = ArtDirection(
        photo = PhotoDirection(tone = PictureTone.MONO),
        type = TypeDirection(set = TypeSet.EDITORIAL, align = AlignWord.START, accent = AccentTarget.FIRST_LINE),
        style = Style.EDITORIAL,
        density = Density.RICH
    )

    private val editorial: Template = run {
        val campaign = DirectionCampaign("Beside", "A strip with a long headline.", PlanType.DIAGONAL, PictureKind.SCENE, roleColorsOf(exampleBrand.tokens), true)

        assertIs<PlanResult.Ok<Template>>(compilePlan(expandDirection(direction, campaign).plan, "beside-strip")).value
    }

    @Test
    fun `a strip whose copy does not fit under its logo is laid with its words beside it where that fits, and one that fitted is built as it was`() {
        val words = limitCopy(exampleBrand.content(exampleBrand.products.first(), "en"))
        var rescued = 0
        var kept = 0

        for (width in 250..330)
            for (height in listOf(36, 40, 44, 50)) {
                val size = Format("scan-$width-$height", "Scan", FormatGroup.DISPLAY, width, height)

                if (aspectClassOf(size) != AspectClass.STRIP)
                    continue

                val alone = LayoutBuilder(editorial, size, words, exampleBrand.tokens, exampleFonts).run()
                val tried = buildDocumentWith(editorial, size, words, exampleBrand.tokens, exampleFonts)

                if (alone is BuildResult.Failed && tried is BuildResult.Built) {
                    rescued++
                    val logo = tried.document.layers.first { it is Layer.Logo }
                    val headline = tried.document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }

                    assertTrue(headline.x >= logo.x + logo.width || headline.x + headline.width <= logo.x, "$width x $height: the headline at ${headline.x} is beside the logo at ${logo.x}")
                    assertEquals(besideNote(size), tried.document.origin?.besideNote, "$width x $height: the words that moved beside the logo say so")
                }

                if (alone is BuildResult.Built) {
                    kept++
                    assertEquals(alone.document, assertIs<BuildResult.Built>(tried, "$width x $height").document, "$width x $height: a build that succeeded is not changed")
                    assertEquals(null, alone.document.origin?.besideNote, "$width x $height: a build that stayed under the logo carries no note of the retry")
                }
            }

        assertTrue(rescued > 0, "positive control: some strip is refused with the column under the logo and built with it beside ($rescued; $kept built as they were)")
        assertTrue(kept > 0)
    }

    @Test
    fun `a strip that built without the try is built as it was, with one build`() {
        var built = 0

        for (name in designs) {
            val counted = BuildCounts()
            val template = ownOf(name)
            val document = (built(template, content, counted) as? BuildResult.Built)?.document ?: continue
            val alone = assertIs<BuildResult.Built>(LayoutBuilder(template, format, content, brand.tokens, exampleFonts).run(), "$name: the first builder builds").document

            assertEquals(1, counted.builds, "$name: a build that succeeds at the first try is not retried")
            assertEquals(alone, document, "$name: the document is the one the first builder draws")
            built++
        }

        assertEquals(designs.size, built, "positive control: every live design builds at 320 by 50, so each one was compared")
    }

    @Test
    fun `the build that gives the product room at the seam is not tried beside the logo, whatever the plain build does`() {
        val words = limitCopy(exampleBrand.content(exampleBrand.products.first(), "en"))
        var checked = 0

        for (width in 250..330)
            for (height in listOf(36, 40, 44, 50)) {
                val size = Format("room-$width-$height", "Room", FormatGroup.DISPLAY, width, height)

                if (aspectClassOf(size) != AspectClass.STRIP)
                    continue

                val rescued = buildDocumentWith(editorial, size, words, exampleBrand.tokens, exampleFonts)
                val roomed = LayoutBuilder(editorial, size, words, exampleBrand.tokens, exampleFonts, seamRoom = ROOM_PX)

                if (rescued !is BuildResult.Built || roomed.run() !is BuildResult.Failed || roomed.logoWidened)
                    continue

                val counts = BuildCounts()
                val result = buildWithRetries(editorial, size, words, exampleBrand.tokens, exampleFonts, bannerShare = null, options = BuildOptions(counts = counts), seamRoom = ROOM_PX)

                assertIs<BuildResult.Failed>(result, "$width x $height: the build with the room fails as its first builder does")
                assertEquals(1, counts.builds, "$width x $height: the build with the room is not tried beside the logo")
                checked++
            }

        assertTrue(checked > 0, "positive control: some strip fails with the room and is built with no room ($checked)")
    }

    @Test
    fun `the crop the reader gives at a strip whose words stand beside the logo is the crop of the build that is drawn`() {
        val words = limitCopy(exampleBrand.content(exampleBrand.products.first(), "en")).copy(heroSubject = subject)
        var checked = 0

        for (width in 250..330)
            for (height in listOf(36, 40, 44, 50)) {
                val size = Format("crop-$width-$height", "Crop", FormatGroup.DISPLAY, width, height)

                if (aspectClassOf(size) != AspectClass.STRIP)
                    continue

                val alone = LayoutBuilder(editorial, size, words, exampleBrand.tokens, exampleFonts).run()
                val tried = buildDocumentWith(editorial, size, words, exampleBrand.tokens, exampleFonts, BuildOptions(productCloser = false))

                if (alone !is BuildResult.Failed || tried !is BuildResult.Built)
                    continue

                val hero = tried.document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" } ?: continue
                val spec = editorial.layouts.getValue(AspectClass.STRIP).hero ?: continue
                val planned = heroCropperAt(editorial, size, words, exampleBrand.tokens, exampleFonts).planned(Crop(spec.focusX, spec.focusY, spec.zoom))

                assertEquals(hero.crop, planned, "$width x $height: the reader draws the photograph as the build that put the words beside the logo does")
                checked++
            }

        assertTrue(checked > 0, "positive control: some strip is built with its words beside the logo and its photograph read ($checked)")
    }
}
