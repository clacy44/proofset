package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** How far, in px, a foot may lie from the one asked for: the rounding of a layer's box. */
private const val FOOT_ROUNDING = 1.0

/** How far, in px, a type size may be under its control's and still count as the same size. */
private const val SIZE_SLACK = 0.01

/**
 * The room a skyscraper the plan wrote gives its photograph in the finished build (WrittenBannerFinish.kt, TallWindowRoom.kt): the window is drawn down toward the first line of words, to the foot
 * that [firstLackOf] admits, the words staying where they are. The recorded shoe designs at 160 by 600 and 120 by 600, with the brand's copy and the place of the product in its photograph.
 */
@Tag("slow")
class TallWindowRoomTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val copy = brand.content(brand.productIds.first(), brand.locales.first()).copy(heroSubject = strideon.first().facts.heroSubject())
    private val context = RenderContext(brand.tokens, exampleFonts, { null }, Locale.forLanguageTag(copy.locale))
    private val sizes = builtInFormats().filter { it.height == 600 && (it.width == 160 || it.width == 120) }
    private val plans = listOf("live-strideon-diagonal-surge", "live-strideon-full-trail-poster", "live-strideon-crisp-trail-split")
    private val named = setOf("live-strideon-full-trail-poster", "live-strideon-crisp-trail-split")
    private val report = mutableListOf<String>()

    private fun templateOf(name: String): Template = liveTemplate(name)

    private fun finished(template: Template, format: Format, roomy: Boolean, content: CreativeContent = copy): CreativeDocument =
        (buildDocumentFinishedWith(template, format, content, brand.tokens, exampleFonts, roomy = roomy) as BuildResult.Built).document

    private fun CreativeDocument.band(): Double = checkNotNull(firstWordTop()) - checkNotNull(photographFoot())

    private fun CreativeDocument.size(slot: String): Double? = layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == slot }?.fontSize

    private fun CreativeDocument.buttonSize(): Double? = layers.filterIsInstance<Layer.Cta>().firstOrNull()?.fontSize

    private fun write(name: String) = Files.writeString(Path.of("build/tall-room-$name.txt"), report.joinToString("\n"))

    @Test
    fun `the bare band between the photograph's foot and the first line is at most the words' gap, the product is larger and nothing is smaller`() {
        assertEquals(setOf(160, 120), sizes.map { it.width }.toSet(), "the two skyscraper sizes are among the built-in formats")

        var taken = 0

        for (name in plans) {
            val template = templateOf(name)

            for (format in sizes) {
                val was = finished(template, format, roomy = false)
                val now = finished(template, format, roomy = true)
                val gap = tallWindowGap(frameOf(format))
                val productWas = was.drawnProductArea(copy)
                val productNow = now.drawnProductArea(copy)
                val label = "$name ${format.width}x${format.height}"

                report += "$label: band ${"%.1f".format(was.band())} px before, ${"%.1f".format(now.band())} px after (gap ${"%.1f".format(gap)}); foot ${was.photographFoot()} to ${now.photographFoot()}; product ${productWas} to ${productNow}"
                assertTrue(now.band() <= was.band() + FOOT_ROUNDING, "$label: the band grew")
                assertTrue((now.size("headline") ?: 0.0) >= (was.size("headline") ?: 0.0) - SIZE_SLACK, "$label: the headline is smaller")
                assertTrue((now.buttonSize() ?: 0.0) >= (was.buttonSize() ?: 0.0) - SIZE_SLACK, "$label: the button is smaller")

                if (now.photographFoot() != was.photographFoot()) {
                    taken++
                    assertTrue(checkNotNull(productNow) > checkNotNull(productWas), "$label: the window grew and the product did not")
                }

                if (name in named)
                    assertTrue(now.band() <= gap + FOOT_ROUNDING, "$label: the band is ${now.band()} px after, over the gap $gap")
            }
        }

        write("band")
        assertTrue(taken >= named.size, "positive control: the window was drawn down at some of the skyscrapers: $taken")
    }

    @Test
    fun `a window drawn down is admitted, and one that comes nearer the words than their gap is refused with its word`() {
        var checked = 0

        for (name in named) {
            val template = templateOf(name)

            for (format in sizes) {
                val plain = finished(template, format, roomy = false)
                val kept = finished(template, format, roomy = true)

                if (kept.photographFoot() == plain.photographFoot())
                    continue

                val lack = { document: CreativeDocument -> document.firstLackOf(plain, template, format, copy, context) }
                val gap = tallWindowGap(frameOf(format))
                val label = "$name ${format.width}x${format.height}"
                val nearer = { by: Double ->
                    kept.copy(layers = kept.layers.map { if (it is Layer.Image && (it.slot == "hero" || it.slot == "backdrop")) it.copy(height = it.height + by) else it })
                }

                assertNull(lack(kept), "control: the build the finish keeps is admitted ($label)")
                assertEquals(
                    "the photograph's foot stands nearer the words than their gap",
                    lack(nearer(gap / 2 + 2 * FOOT_ROUNDING)),
                    "$label: a window half a gap nearer"
                )
                checked++
            }
        }

        assertTrue(checked > 0, "positive control: a skyscraper was drawn down")
    }

    @Test
    fun `where the product is not located the window stays, and the refusal says the product is not drawn larger`() {
        val template = templateOf("live-strideon-full-trail-poster")
        val format = sizes.first()
        val plain = finished(template, format, roomy = false)
        val kept = finished(template, format, roomy = true)
        val unlocated = copy.copy(heroSubject = null)

        assertTrue(kept.photographFoot() != plain.photographFoot(), "control: with the product located the window is drawn down")
        assertEquals(
            "the product is not drawn larger where the photograph grew",
            kept.firstLackOf(plain, template, format, unlocated, context),
            "the product's place is not known"
        )
        assertEquals(plain.photographFoot(), finished(template, format, roomy = true, content = unlocated).photographFoot(), "the window stays where the cells place it")
    }

    @Test
    fun `the window is drawn down with the panel on its foot, and not across any other shape`() {
        val format = sizes.first()
        val frame = frameOf(format)
        val layout = templateOf("live-strideon-full-trail-poster").layouts.getValue(AspectClass.SKYSCRAPER)
        val own = assertNotNull(layout.ownWindowFoot(frame))
        val foot = own + 40.0
        val drawn = assertNotNull(layout.withWindowFoot(foot, frame))
        val panel = layout.shapes.first { it.aboveHero }
        val moved = drawn.shapes.first { it.slot == panel.slot }

        assertEquals(foot, frame.box(checkNotNull(drawn.hero).box).let { it.y + it.height }, FOOT_ROUNDING)
        assertEquals(frame.box(panel.box).y + 40.0, frame.box(moved.box).y, FOOT_ROUNDING)
        assertEquals(frame.box(panel.box).height, frame.box(moved.box).height, FOOT_ROUNDING)
        assertEquals(frame.box(panel.box).let { it.y + it.height }, own, FOOT_ROUNDING)
        assertNull(layout.withWindowFoot(own, frame), "a foot that is not under the window's own")

        val across = ShapeSpec(
            slot = "band",
            name = "Band",
            shape = ShapeKind.RECT,
            box = BoxSpec(x = "0px", y = pxOf(own + 10.0), w = pxOf(frame.width), h = "10px"),
            aboveHero = false
        )
        assertNull(layout.copy(shapes = layout.shapes + across).withWindowFoot(foot, frame), "a shape lies across the ground the window takes")
        assertEquals(null, templateOf("live-strideon-full-trail-poster").layouts.getValue(AspectClass.WIDE).ownWindowFoot(frame), "a wide banner's window is not a skyscraper's")
    }

    @Test
    fun `the build the plan's stages read draws the window where the cells place it`() {
        for (name in plans) {
            val template = templateOf(name)

            for (format in sizes) {
                val planned = buildDocument(template, format, copy, brand.tokens, exampleFonts) as BuildResult.Built
                val plain = finished(template, format, roomy = false)

                assertEquals(plain.photographFoot(), planned.document.photographFoot(), "$name ${format.width}x${format.height}")
            }
        }
    }
}
