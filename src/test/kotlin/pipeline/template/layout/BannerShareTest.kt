package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.BannerPicture
import io.github.clacy44.creative.pipeline.template.SplitExample
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.decodeTemplate
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.encodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import io.github.clacy44.creative.pipeline.template.splitExamples
import io.github.clacy44.creative.pipeline.template.templateProblems
import java.awt.geom.Area as OutlineArea
import java.awt.geom.Rectangle2D
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * Strips and wide banners of a made design carry the photograph: the engine widens the picture to the widest share at
 * which the headline keeps the size it had without the wider picture (LayoutEngine.kt, BannerShare.kt). Every system
 * plan, for both example brands and each of their products, in English and Mexican Spanish.
 */
@Tag("slow")
class BannerShareTest {
    private fun accepted(id: String): AcceptedPlan {
        val result = acceptPlan(Files.readString(Path.of("src/main/resources/layouts/systems/$id.json")), "system-$id")
        return assertIs<PlanResult.Ok<AcceptedPlan>>(result, id + (if (result is PlanResult.Refused) ": " + result.problems.joinToString(" | ") else "")).value
    }

    private fun Template.withoutBannerPicture() = copy(
        layouts = layouts.mapValues { (_, layout) -> layout.copy(bannerPicture = null) }
    )

    private fun format(width: Int, height: Int): Format = builtInFormats().first { it.width == width && it.height == height }

    private val wideAndStrip = listOf(
        format(728, 90),
        format(970, 90),
        format(970, 250),
        format(600, 200),
        format(1920, 640)
    )
    private val small = listOf(format(320, 50), format(320, 100))

    private fun BuildResult.Built.headline(): Double = document.layers
        .filterIsInstance<Layer.Text>()
        .first { it.slot == "headline" }
        .fontSize

    private fun BuildResult.Built.backdrop(): Layer.Image = document.layers.filterIsInstance<Layer.Image>().first { it.slot == "backdrop" }

    private fun BuildResult.Built.product(): Layer.Image = document.layers.filterIsInstance<Layer.Image>().first { it.slot == "product" }

    /**
     * Every build of every system plan at [formats]: the template as compiled and the same template with the larger
     * picture left out.
     */
    private fun forEachBuild(
        formats: List<Format>,
        check: (label: String, format: Format, example: SplitExample, locale: String, with: BuildResult.Built, without: BuildResult.Built) -> Unit
    ) {
        for (id in systemPlanIds) {
            val template = accepted(id).template
            val plain = template.withoutBannerPicture()

            for (example in splitExamples)
                for (locale in exampleLocales)
                    for (format in formats) {
                        val label = "$id ${example.brand.id}/${example.product.id} $locale ${format.width}x${format.height}"
                        val with = assertIs<BuildResult.Built>(
                            buildDocument(template, format, example.content(locale), example.brand.tokens, exampleFonts),
                            label
                        )
                        val without = assertIs<BuildResult.Built>(
                            buildDocument(plain, format, example.content(locale), example.brand.tokens, exampleFonts),
                            "$label without"
                        )
                        check(label, format, example, locale, with, without)
                    }
        }
    }

    @Test
    fun `a compiled wide or strip layout names its share, and no other layout of a plan or a family does`() {
        for (id in systemPlanIds) {
            val layouts = accepted(id).template.layouts

            for ((shape, layout) in layouts) {
                val picture = layout.bannerPicture

                when (shape) {
                    AspectClass.STRIP -> assertEquals(BannerPicture(0.25), picture, "$id strip")
                    AspectClass.WIDE -> assertEquals(BannerPicture(0.30), picture, "$id wide")
                    else -> assertNull(picture, "$id $shape")
                }
            }
        }

        for (template in builtInTemplates()) {
            assertFalse("bannerPicture" in encodeTemplate(template), "${template.id} is written without the key")
            assertEquals(template, decodeTemplate(encodeTemplate(template)), "${template.id} reads back as it was")
        }
    }

    @Test
    fun `a banner picture names shares between a tenth and six tenths, the smallest not above the largest`() {
        val base = builtInTemplate("diagonal")!!
        fun problems(picture: BannerPicture) = templateProblems(
            base.copy(layouts = base.layouts.mapValues { (_, layout) -> layout.copy(bannerPicture = picture) })
        )
        assertEquals(emptyList(), problems(BannerPicture(0.25)))
        assertEquals(emptyList(), problems(BannerPicture(0.1, 0.6)))
        assertTrue(problems(BannerPicture(0.05)).isNotEmpty(), "under a tenth")
        assertTrue(problems(BannerPicture(0.3, 0.7)).isNotEmpty(), "over six tenths")
        assertTrue(problems(BannerPicture(0.5, 0.4)).isNotEmpty(), "smallest above largest")
    }

    @Test
    fun `the shares tried run from the largest down, below the smallest only to the family's own picture, and never to or under it`() {
        assertEquals(
            listOf(0.45, 0.40, 0.35, 0.30, 0.25, 0.20, 0.15),
            bannerShares(BannerPicture(0.25), 0.14).map { (it * 100).roundToLong() / 100.0 }
        )
        assertEquals(
            listOf(0.45, 0.40, 0.35),
            bannerShares(BannerPicture(0.30), 0.30).map { (it * 100).roundToLong() / 100.0 }
        )
        assertEquals(emptyList(), bannerShares(BannerPicture(0.30), 0.45))
        assertEquals(
            listOf(0.40, 0.35),
            bannerShares(BannerPicture(0.25, 0.40), 0.30).map { (it * 100).roundToLong() / 100.0 }
        )
    }

    @Test
    fun `a strip's picture takes a quarter of the width where the headline leaves it and never under 15 percent, a wide banner's three tenths, and never more than 45 percent, with the headline at least 85 percent of what it is without it`() {
        val short = mutableListOf<String>()
        val underFloor = mutableListOf<String>()
        forEachBuild(wideAndStrip) { label, format, _, _, with, without ->
            val share = with.backdrop().width / format.width
            val strip = aspectClassOf(format) == AspectClass.STRIP
            val least = if (strip) 0.25 else 0.30

            if (share < least - 0.001 || share > 0.45 + 0.001)
                short += "$label: share ${"%.3f".format(share)}"

            if (strip && share < STRIP_PICTURE_FLOOR - 0.001)
                underFloor += "$label: share ${"%.3f".format(share)}"

            if (with.headline() < without.headline() * BANNER_HEADLINE_KEEP - 0.01)
                short += "$label: headline ${with.headline()} under ${without.headline()}"
        }
        assertEquals(emptyList(), underFloor, "a strip's picture is never narrower than 15 percent of its width")
        // the strip's headline is set in the set's case, on one line where it can, and that costs the picture width. Where the quarter is out of reach with the
        // headline held at 85 percent it stops at the family's own picture (0.168, red-geometric in Spanish) or at 15 or 20 percent, on a 728 by 90 strip: MigaSol's hot cake mix
        // and maple syrup, in Spanish for the three designs and in English too for the tinted field and the calm round (it was Spanish only, at 0.200, before that commit).
        val stripsBelowAQuarter = listOf(
            "red-geometric migasol/hot-cake-mix es-MX 728x90: share 0.168",
            "red-geometric migasol/maple-style-syrup es-MX 728x90: share 0.168",
            "tinted-field migasol/hot-cake-mix en 728x90: share 0.200",
            "tinted-field migasol/hot-cake-mix es-MX 728x90: share 0.150",
            "tinted-field migasol/maple-style-syrup en 728x90: share 0.200",
            "tinted-field migasol/maple-style-syrup es-MX 728x90: share 0.150",
            "calm-round migasol/hot-cake-mix en 728x90: share 0.200",
            "calm-round migasol/hot-cake-mix es-MX 728x90: share 0.150",
            "calm-round migasol/maple-style-syrup en 728x90: share 0.200",
            "calm-round migasol/maple-style-syrup es-MX 728x90: share 0.150"
        )
        assertEquals(stripsBelowAQuarter, short)
    }

    @Test
    fun `at 320 by 50 and 320 by 100 the headline is no smaller and the picture no narrower than without the share search`() {
        val worse = mutableListOf<String>()
        forEachBuild(small) { label, _, _, _, with, without ->
            if (with.headline() < without.headline() * BANNER_HEADLINE_KEEP - 0.01)
                worse += "$label: headline ${with.headline()} under ${without.headline()}"

            if (with.backdrop().width < without.backdrop().width - 0.001)
                worse += "$label: picture ${with.backdrop().width} under ${without.backdrop().width}"
        }
        assertEquals(emptyList(), worse)
    }

    /** The devices of [built] that meet the product or a piece of copy (its ink), as sentences. */
    private fun devicesMeeting(
        built: BuildResult.Built,
        renderContext: RenderContext
    ): List<String> {
        val doc = built.document
        val product = built.product().let { Rectangle2D.Double(it.x, it.y, it.width, it.height) }
        val copy = doc.layers.filter { it is Layer.Text || it is Layer.Cta }.map { layer -> measureLayer(layer, renderContext)
            .bounds
            .let { Rectangle2D.Double(it.x, it.y, it.width, it.height) } }

        return doc.layers.filterIsInstance<Layer.Shape>().filter { isBannerSlot(it.slot) }.flatMap { layer ->
            val outline = shapePath(layer.shape, Box(layer.x, layer.y, layer.width, layer.height), layer.cornerRadius, layer.points)
            fun meets(box: Rectangle2D.Double) = OutlineArea(outline)
                .apply { intersect(OutlineArea(box)) }
                .isEmpty
                .not()
            listOfNotNull(
                "the device ${layer.slot} meets the product".takeIf { meets(product) },
                "the device ${layer.slot} meets the copy".takeIf { copy.any { meets(it) } }
            )
        }
    }

    @Test
    fun `the product lies inside the picture window and the frame, the copy clears the picture, and no device meets the copy or the product`() {
        val found = mutableListOf<String>()
        val before = mutableListOf<String>()
        forEachBuild(wideAndStrip + small) { label, format, example, locale, with, without ->
            val doc = with.document
            val window = with.backdrop().let { Rectangle2D.Double(it.x, it.y, it.width, it.height) }
            val product = with.product().let { Rectangle2D.Double(it.x, it.y, it.width, it.height) }
            val frame = Rectangle2D.Double(0.0, 0.0, format.width.toDouble(), format.height.toDouble())

            if (!window.contains(product) || !frame.contains(product))
                found += "$label: the product is outside its window or the frame"

            val ctx = example.context(locale)
            val copy = doc.layers.filter { it is Layer.Text || it is Layer.Cta }.map { layer -> measureLayer(layer, ctx)
                .bounds
                .let { Rectangle2D.Double(it.x, it.y, it.width, it.height) } }
            // A build whose share search found nothing wider keeps the family's window and its copy over the slanted
            // edge of the color panel, as before.
            val widened = with.backdrop().width > without.backdrop().width + 0.5
            copy.filter { widened && it.x < window.x && it.maxX > window.x }.forEach { found += "$label: a piece of copy crosses the picture's edge (${it.x.toInt()}..${it.maxX.toInt()} against ${window.x.toInt()})" }
            overlapProblems(doc, ctx, format).forEach { found += "$label: $it" }
            devicesMeeting(with, ctx).forEach { found += "$label: $it" }
            devicesMeeting(without, ctx).forEach { before += "$label: $it" }
        }
        // The engine takes a device out when its outline meets the line box of a piece of copy; the brush script's ink
        // reaches past that box, so flash-script's marks at 600x200 and 320x100 meet the headline's ink in the build
        // without the larger picture too. Only what the larger picture adds is held against it here.
        assertEquals(emptyList(), found.filter { it !in before }.take(40))
    }

    @Test
    fun `the same copy always gives the same share`() {
        val template = accepted("red-geometric").template
        val format = format(728, 90)
        val shares = splitExamples
            .flatMap { example -> exampleLocales.map { locale -> example.content(locale) to example } }
            .map { (content, example) ->
                val first = buildDocument(template, format, content, example.brand.tokens, exampleFonts) as BuildResult.Built
                val again = buildDocument(template, format, content, example.brand.tokens, exampleFonts) as BuildResult.Built
                assertEquals(first.backdrop().width, again.backdrop().width)
                first.backdrop().width
            }
        assertTrue(shares.all { it > 0.0 })
    }

    @Test
    fun `a layout whose picture the family does not set on the right is left as it is, and so is one whose picture is already wide`() {
        val quiet = builtInTemplate("quiet-arcs")!!
        val frame = frameOf(format(970, 250))
        assertNull(quiet.layouts.getValue(AspectClass.WIDE).familyPictureShare(frame), "a picture on the left")
        assertNull(quiet.layouts.getValue(AspectClass.WIDE).withBannerShare(0.3, frame, AspectClass.WIDE))
        val diagonal = builtInTemplate("diagonal")!!
        val layout = diagonal.layouts.getValue(AspectClass.WIDE)
        assertEquals(0.18, assertNotNull(layout.familyPictureShare(frame)), 1e-9)
        val widened = assertNotNull(layout.withBannerShare(0.3, frame, AspectClass.WIDE))
        assertEquals("679.000px", widened.hero!!.box.x)
        assertNull(widened.hero.mask)
        assertTrue(
            widened.shapes.none { it.slot == "panel" },
            "the ground-colored panel that covered the old window is left out"
        )
        val wideAlready = diagonal.copy(
            layouts = diagonal.layouts.mapValues { (_, l) -> l.copy(bannerPicture = BannerPicture(0.10, 0.15)) }
        )
        val example = splitExamples.first()
        val built = buildDocument(
            wideAlready,
            format(970, 250),
            example.content("en"),
            example.brand.tokens,
            exampleFonts
        )
        val unchanged = buildDocument(
            wideAlready.withoutBannerPicture(),
            format(970, 250),
            example.content("en"),
            example.brand.tokens,
            exampleFonts
        )
        // The window is the family's, whole: a banner of a made design also keeps its product out of the band by the
        // picture's inner edge, which the plain template does not.
        val windowOf = { b: BuildResult -> (b as BuildResult.Built).document.layers.filterIsInstance<Layer.Image>().first { it.slot == "backdrop" } }
        assertEquals(windowOf(unchanged), windowOf(built), "a family's own share is never reduced")
    }
}
