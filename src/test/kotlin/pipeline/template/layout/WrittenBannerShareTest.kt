package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.encodeDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.splitExamples
import io.github.clacy44.creative.pipeline.utils.sha256Hex
import io.github.clacy44.creative.studio.design.layout.emptyRectangleOf
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** How far, in px, a type size may be under its control's and still count as the same size. */
private const val SIZE_SLACK = 0.01

/** How far a share of the width may be from a candidate and still be that candidate. */
private const val SHARE_SLACK = 0.002

/** The share of its tile that the largest empty rectangle of a banner is reported from: a tenth. */
private const val REPORT_EMPTY_FROM = 0.10

/** How much an empty rectangle's share of the tile may differ from its control's and still count as the same. */
private const val EMPTY_SLACK = 1e-6

/**
 * The room a wide banner the plan wrote gives its photograph from 600 px wide in the finished build (WrittenBannerFinish.kt): the live plans with the example brands' copy and the place of the
 * product in its photograph, finished with the room on and, as the control, off ([buildDocumentFinishedWith]'s roomy). The admission is the engine's own predicate ([firstLackOf]); every build the
 * plan's stages read, [buildDocument], has the room off and draws what it drew.
 */
@Tag("slow")
class WrittenBannerShareTest {
    private val formats = builtInFormats()
    private val brands = exampleBrands.take(2)
    private val templates = liveBannerPlans.associateWith { liveTemplate(it) }
    private val wideSizes = listOf("billboard", "email-banner", "web-hero")

    /** One banner a test looks at: a live plan's template at a wide size, with a brand's copy. */
    private class Banner(
        val name: String,
        val template: Template,
        val brand: ExampleBrand,
        val format: Format,
        val copy: CreativeContent
    ) {

        val label = "$name ${brand.id} ${format.id}"

        val context = RenderContext(brand.tokens, exampleFonts, { null }, Locale.forLanguageTag(copy.locale))
    }

    private val banners: List<Banner> = buildList {
        for ((name, template) in templates)
            for (brand in brands)
                for (id in wideSizes)
                    add(Banner(name, template, brand, formats.first { it.id == id }, liveCopy(brand)))
    }

    /** The build the finish compares with: the layout as its cells place it, the room off, the closer on. */
    private fun Banner.base(): CreativeDocument = assertIs<BuildResult.Built>(
        buildWithRetries(template, format, copy, brand.tokens, exampleFonts, null, BuildOptions(), tilted = turned()),
        label
    ).document

    private fun Banner.tried(share: Double?): CreativeDocument? =
        buildWithRetries(template, format, copy, brand.tokens, exampleFonts, share, BuildOptions(roomyBanners = true), tilted = turned()).let { (it as? BuildResult.Built)?.document }

    /** Whether the finished build of this banner draws its headline turned: the finish then compares the builds of each share with the base as both are turned. */
    private fun Banner.turned(): Boolean = finished(roomy = false).layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" }?.rotation?.let { it != 0.0 } == true

    private fun Banner.finished(roomy: Boolean, content: CreativeContent = copy, tokens: BrandTokens = brand.tokens): CreativeDocument =
        assertIs<BuildResult.Built>(buildDocumentFinishedWith(template, format, content, tokens, exampleFonts, roomy = roomy), label).document

    private fun Banner.candidates(): List<Double> =
        writtenShares(checkNotNull(template.layouts.getValue(AspectClass.WIDE).ownPictureShare(frameOf(format))), AspectClass.WIDE)

    private fun CreativeDocument.photographShare(): Double = checkNotNull(photographOf(this)).width / artboard.width

    private fun CreativeDocument.size(slot: String): Double? = layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == slot }?.fontSize

    private fun CreativeDocument.buttonSize(): Double? = layers.filterIsInstance<Layer.Cta>().firstOrNull()?.fontSize

    private val report = mutableListOf<String>()

    private fun writeReport(name: String) = Files.writeString(Path.of("build/wide-room-$name.txt"), report.joinToString("\n"))

    @Test
    fun `a banner takes the largest share at which it keeps what the base draws, and the next share up fails`() {
        val failures = mutableListOf<String>()
        val grown = mutableSetOf<String>()

        for (banner in banners) {
            val base = banner.base()
            val lacks = banner.candidates().associateWith { share ->
                val tried = banner.tried(share)

                if (tried == null) "it does not build" else tried.firstLackOf(base, banner.template, banner.format, banner.copy, banner.context)
            }
            val expected = lacks.entries.firstOrNull { it.value == null }?.key
            val taken = banner.finished(roomy = true).photographShare()
            val line = StringBuilder("${banner.label}: base ${"%.3f".format(base.photographShare())}, taken ${"%.3f".format(taken)}")

            lacks.forEach { (share, why) -> line.append("; %.2f %s".format(share, why ?: "kept")) }
            report += line.toString()

            if (abs(taken - (expected ?: base.photographShare())) > SHARE_SLACK)
                failures += "${banner.label}: took $taken, the largest candidate that keeps is $expected"

            // The control: the next candidate up from the one taken fails, and says what it lacks.
            if (expected != null && expected < banner.candidates().first() - SHARE_SLACK) {
                val up = lacks.entries.last { it.key > expected }
                val why = up.value

                if (why == null)
                    failures += "${banner.label}: the candidate over the one taken does not fail"
                else
                    report += "  control: %.2f fails because %s".format(up.key, why)
            }

            if (taken > base.photographShare() + SHARE_SLACK)
                grown += banner.format.id
        }

        writeReport("shares")
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
        assertTrue("billboard" in grown, "the share grew at: $grown")
    }

    private fun CreativeDocument.withLogoMoved(dy: Double): CreativeDocument =
        copy(layers = layers.map { if (it is Layer.Logo) it.copy(y = it.y + dy) else it })

    /** This document with the line of words in [slot] set so that its left edge stands [away] px from the right edge of the logo's box, at the logo's height: the plate, cut back to the words' gap, cannot be cut under the logo. */
    private fun CreativeDocument.withWordsBesideLogo(slot: String, away: Double): CreativeDocument {
        val logo = layers.filterIsInstance<Layer.Logo>().first()

        return copy(layers = layers.map { if (it is Layer.Text && it.slot == slot) it.copy(x = logo.x + logo.width + away, y = logo.y) else it })
    }

    @Test
    fun `a widened build whose logo box differs from the base's is refused with its word, and one that keeps it is admitted`() {
        var checked = 0

        for (banner in banners) {
            val base = banner.base()
            val share = banner.finished(roomy = true).photographShare()

            if (share <= base.photographShare() + SHARE_SLACK)
                continue

            val kept = checkNotNull(banner.tried(share)) { banner.label }
            val lack = { document: CreativeDocument -> document.firstLackOf(base, banner.template, banner.format, banner.copy, banner.context) }

            assertEquals(null, lack(kept), "control: the build the finish keeps is admitted (${banner.label})")
            assertEquals(null, lack(kept.withLogoMoved(SIZE_SLACK / 2)), "${banner.label}: a logo within the rounding of its seat is admitted")

            for (dy in listOf(3.0, -3.0))
                assertTrue(lack(kept.withLogoMoved(dy))?.startsWith("its logo's box") == true, "${banner.label}: the logo moved ${dy} px is refused, and the word is ${lack(kept.withLogoMoved(dy))}")

            checked++
        }

        assertTrue(checked > 0, "positive control: some banner grew")
    }

    @Test
    fun `a widened build whose plate stands nearer a word than the words' gap is refused with its word, and one that keeps the gap is not refused for it`() {
        val gallery = galleryBrands.first { it.id == "strideon" }
        val copy = gallery.content(gallery.productIds.first(), gallery.locales.first()).copy(heroSubject = strideon.first().facts.heroSubject())
        val context = RenderContext(gallery.tokens, exampleFonts, { null }, Locale.forLanguageTag(copy.locale))
        var checked = 0

        for (name in liveBannerPlans.take(2)) {
            val template = templates.getValue(name)

            for (id in wideSizes) {
                val format = formats.first { it.id == id }
                val build = { share: Double? ->
                    (buildWithRetries(template, format, copy, gallery.tokens, exampleFonts, share, BuildOptions(roomyBanners = share != null)) as? BuildResult.Built)?.document
                }
                val base = checkNotNull(build(null)) { "$name $id" }
                val lack = { document: CreativeDocument -> document.firstLackOf(base, template, format, copy, context) }
                val own = checkNotNull(template.layouts.getValue(AspectClass.WIDE).ownPictureShare(frameOf(format)))
                val kept = writtenShares(own, AspectClass.WIDE).mapNotNull(build).firstOrNull { lack(it) == null && it.layers.any { layer -> layer.slot == "logo-plate" } } ?: continue

                val gap = max(LOGO_GAP * min(format.width, format.height), LOGO_WORDS_GAP_FLOOR_PX)
                val near = lack(kept.withWordsBesideLogo("subheadline", gap / 3))
                val clear = lack(kept.withWordsBesideLogo("subheadline", gap + 2))

                assertEquals("its plate stands nearer a word than the words' gap", near, "$name $id: a word ${gap / 3} px from the logo")
                assertTrue(clear?.startsWith("its plate") != true, "$name $id: a word ${gap + 2} px from the logo is not refused for the plate, and the word is $clear")
                checked++
            }
        }

        assertTrue(checked > 0, "positive control: a widened banner with a plate under its logo was checked")
    }

    @Test
    fun `the product and the empty rectangle are never worse than the base, and better wherever the share grew`() {
        val worse = mutableListOf<String>()
        val notBetter = mutableListOf<String>()
        val grown = mutableListOf<String>()
        val unseen = mutableListOf<String>()
        var seenGrown = 0

        for (banner in banners) {
            val base = banner.finished(roomy = false)
            val now = banner.finished(roomy = true)
            val grew = now.photographShare() > base.photographShare() + SHARE_SLACK
            val emptyNow = emptyRectangleOf(now, renderDocument(now, banner.brand.context("en")).metrics).share
            val emptyBase = emptyRectangleOf(base, renderDocument(base, banner.brand.context("en")).metrics).share
            val productNow = now.drawnProductArea(banner.copy)
            val productBase = base.drawnProductArea(banner.copy)

            if (productBase != null && (productNow == null || productNow < productBase - EMPTY_SLACK))
                worse += "${banner.label}: product $productNow < $productBase"

            if (emptyNow > emptyBase + EMPTY_SLACK)
                worse += "${banner.label}: empty $emptyNow > $emptyBase"

            if (grew) {
                grown += banner.label

                if (productBase == null || productNow == null)
                    unseen += "${banner.label}: the share grew where the product is not located"
                else {
                    seenGrown++

                    if (productNow <= productBase + EMPTY_SLACK)
                        notBetter += "${banner.label}: product $productNow is not more than $productBase"
                }

                if (emptyNow >= emptyBase - EMPTY_SLACK)
                    notBetter += "${banner.label}: empty $emptyNow is not under $emptyBase"
            }
        }

        report += "grown: $grown"
        report += "worse than the base: $worse"
        report += "not better where the share grew: $notBetter"
        writeReport("product-and-empty")
        assertTrue(worse.isEmpty(), "worse than the base: $worse")
        assertTrue(notBetter.isEmpty(), "not better where the share grew: $notBetter")
        assertTrue(unseen.isEmpty(), "grown with no product located: $unseen")
        assertTrue(seenGrown > 0, "positive control: some banner grew with its product located")
    }

    @Test
    fun `where a banner still has an empty rectangle over a tenth, the report says where it lies`() {
        val lines = mutableListOf<String>()

        for (banner in banners) {
            val document = banner.finished(roomy = true)
            val empty = emptyRectangleOf(document, renderDocument(document, banner.brand.context("en")).metrics)

            if (empty.share > REPORT_EMPTY_FROM)
                lines += "${banner.label}: %.3f of the tile, x %.0f to %.0f, y %.0f to %.0f, over %s".format(empty.share, empty.box.x, empty.box.right, empty.box.y, empty.box.bottom, empty.part)
        }

        report += "empty rectangles over a tenth (box in px of the tile; the part whose column it lies over):"
        report += lines
        writeReport("empty")
    }

    @Test
    fun `the product of a cut-out at a wide size stands no smaller, and larger where the share grew`() {
        val example = splitExamples.first()
        val copy = example.content("en")
        val shares = mutableListOf<String>()

        for (banner in banners.filter { it.brand === banners.first().brand && it.format.id == "billboard" }) {
            val now = banner.finished(roomy = true, content = copy, tokens = example.brand.tokens)
            val was = banner.finished(roomy = false, content = copy, tokens = example.brand.tokens)
            val area = { d: CreativeDocument -> d.layers.filterIsInstance<Layer.Image>().first { it.slot == "product" }.let { it.width * it.height } }

            shares += "${banner.name}: ${"%.3f".format(was.photographShare())} to ${"%.3f".format(now.photographShare())}"
            assertTrue(area(now) >= area(was) - EMPTY_SLACK, "${banner.label}: the product's area is ${area(now)} with the room and ${area(was)} without")

            if (now.photographShare() > was.photographShare() + SHARE_SLACK)
                assertTrue(area(now) > area(was), "${banner.label}: the share grew and the product did not")
        }

        report += "cut-out shares: $shares"
        writeReport("cutout")
    }

    @Test
    fun `the headline and the button are no smaller than the plan's cells set them, at the three large sizes`() {
        val smaller = mutableListOf<String>()

        for (banner in banners) {
            val now = banner.finished(roomy = true)
            val control = banner.finished(roomy = false)

            if ((now.size("headline") ?: 0.0) < (control.size("headline") ?: 0.0) - SIZE_SLACK)
                smaller += "${banner.label} headline"

            if ((now.buttonSize() ?: 0.0) < (control.buttonSize() ?: 0.0) - SIZE_SLACK)
                smaller += "${banner.label} button"
        }

        assertTrue(banners.isNotEmpty() && smaller.isEmpty(), "smaller than the control: $smaller")
    }

    @Test
    fun `every size but a written wide banner from 600 px and a skyscraper draws the same bytes with the room on and off`() {
        val differ = mutableListOf<String>()
        var billboardsMoved = 0

        for (name in liveBannerPlans + "live-strideon-crisp-trail-split") {
            val template = templates[name] ?: liveTemplate(name)

            for (brand in brands) {
                val copy = liveCopy(brand)

                for (format in formats) {
                    val shape = aspectClassOf(format.width, format.height)
                    val wide = (shape == AspectClass.WIDE && format.width >= ROOMY_BANNER_WIDTH) || shape == AspectClass.SKYSCRAPER
                    val on = (buildDocumentFinishedWith(template, format, copy, brand.tokens, exampleFonts, roomy = true) as? BuildResult.Built)?.document
                    val off = (buildDocumentFinishedWith(template, format, copy, brand.tokens, exampleFonts, roomy = false) as? BuildResult.Built)?.document
                    val same = on?.let { encodeDocument(it) } == off?.let { encodeDocument(it) }

                    if (wide && format.id == "billboard" && !same)
                        billboardsMoved++

                    if (!wide && !same)
                        differ += "$name ${brand.id} ${format.id}"
                }
            }
        }

        assertTrue(differ.isEmpty(), "the room moved a size it does not apply to: $differ")
        assertTrue(billboardsMoved > 0, "positive control: at least one billboard differs with the room on")
    }

    @Test
    fun `the two smallest sizes draw the same documents with the room on and off, and the room moves the billboard`() {
        val on = smallSizeDocuments(roomy = true)
        val off = smallSizeDocuments(roomy = false)

        assertEquals(off.keys, on.keys)
        assertTrue(on.isNotEmpty() && on.values.none { it == "failed" }, "every build of the two smallest sizes succeeds")

        for ((key, document) in off)
            assertEquals(document, on.getValue(key), key)

        // Control: the finished billboard moves with the room on.
        val banner = banners.first { it.format.id == "billboard" }
        val widened = sha256Hex(encodeDocument(banner.finished(roomy = true)).toByteArray())
        val written = sha256Hex(encodeDocument(banner.finished(roomy = false)).toByteArray())

        assertTrue(widened != written, "positive control: the billboard moves")
    }

    @Test
    fun `a strip of 728 by 90 costs at most five builders more than the plan's cells' build`() {
        val example = exampleBrands.first()
        val copy = limitCopy(example.content(example.products.first(), "en")).let { it.copy(headline = "Own the climb") }
        val live = templates.getValue("live-strideon-diagonal-surge")
        val strip = templates.getValue(LIVE_STRIP_PLAN)
        val format = formats.first { it.id == "leaderboard" }

        for (template in listOf(live, strip)) {
            val with = BuildCounts()
            val without = BuildCounts()

            buildDocumentFinishedWith(template, format, copy, example.tokens, exampleFonts, BuildOptions(counts = with))
            buildDocumentFinishedWith(template, format, copy, example.tokens, exampleFonts, BuildOptions(counts = without), roomy = false)

            assertEquals(without.builds, with.builds, "${template.id}: a strip is built as its cells place it")
        }
    }
}
