package io.github.clacy44.creative.studio.design.look

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.SolidFill
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.MAX_PROMPT_VALUE
import io.github.clacy44.creative.pipeline.template.plan.PlanBrief
import io.github.clacy44.creative.pipeline.template.plan.PlanProduct
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.planUserPrompt
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.design.layout.LayoutContext
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.layoutContext
import io.github.clacy44.creative.studio.design.layout.recordedText
import io.github.clacy44.creative.studio.design.picture.DesignPicture
import io.github.clacy44.creative.studio.design.picture.MAX_PROMPT_PICTURE_SIDE
import io.github.clacy44.creative.studio.design.picture.designLook
import io.github.clacy44.creative.studio.run.LookRender
import io.github.clacy44.creative.studio.run.SentWords
import io.github.clacy44.creative.studio.run.lookFormats
import io.github.clacy44.creative.studio.run.lookRendersOf
import io.github.clacy44.creative.studio.run.sentWordsOf
import io.github.clacy44.creative.studio.run.standIns
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The three renders a look is shown hold only what the layout request sent: the words it carried and the photograph it
 * carried. Everything else (the logo, the subheadline, the legal text, a translated headline, a badge word that was not
 * among the first three, any other picture) is a flat gray box, which these tests prove by the pixels: change what was
 * not sent and the PNGs are the same bytes; change what was sent and they differ. No provider is involved.
 */
@Tag("slow")
class LayoutLookRenderTest {
    @TempDir
    lateinit var dir: Path

    /** The seeded Golden Mornings campaign, drawn as the studio would draw it. */
    private class World(
        val context: LayoutContext,
        val hero: DesignPicture,
        val brief: PlanBrief,
        val accepted: AcceptedPlan,
        val images: ImageSource
    ) {
        val tokens get() = context.proof.tokens
        val fonts get() = context.proof.fonts
        val base: CreativeContent get() = context.marketContent
    }

    private fun world(plan: String = "good-arch-golden"): World = runBlocking {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> error("a render sends nothing") })
        val context = app.layoutContext(GOLDEN)
        val hero = app.designLook(context, send = true).pictures.first()
        val accepted = assertIs<PlanOk<AcceptedPlan>>(acceptPlan(recordedText(plan), "made-test")).value
        World(
            context,
            hero,
            context.brief(null, null),
            accepted,
            app.renderContexts.forBrand(context.brandId).images
        )
    }

    private fun World.render(
        content: CreativeContent = base,
        sent: SentWords = sentWordsOf(brief),
        images: ImageSource = this.images
    ): List<LookRender> = runBlocking { lookRendersOf(accepted.template, content, tokens, fonts, images, hero.assetId, sent) }

    private fun assertSameRenders(expected: List<LookRender>, actual: List<LookRender>, message: String) {
        assertEquals(expected.size, actual.size, message)
        expected.zip(actual).forEach { (a, b) -> assertContentEquals(a.picture.bytes, b.picture.bytes, "$message: undefined") }
    }

    private fun assertDifferentRenders(expected: List<LookRender>, actual: List<LookRender>, message: String) {
        assertTrue(expected.zip(actual).any { (a, b) -> !a.picture.bytes.contentEquals(b.picture.bytes) }, message)
    }

    private fun decode(render: LookRender): BufferedImage = ImageIO.read(ByteArrayInputStream(render.picture.bytes))

    // ---- R4: the three sizes ----

    @Test
    fun `the look draws the half-page, the social portrait and the social square, at 384 by 768, 614 by 768 and 768 by 768, as PNG`() {
        // The tall size of the look is the half-page: the story is a square-class size now (StoryFrame.kt), and the
        // first size of the tall shape is 300 by 600.
        assertEquals(listOf("half-page", "social-portrait", "social-square"), lookFormats().map { it.id })
        assertEquals(
            listOf(AspectClass.TALL, AspectClass.PORTRAIT, AspectClass.SQUARE),
            lookFormats().map { aspectClassOfFormat(it) }
        )
        val renders = world().render()
        assertEquals(
            listOf("Half-page 300x600", "Portrait social 1080x1350", "Square social 1080x1080"),
            renders.map { it.size }
        )
        assertEquals(
            listOf(384 to 768, 614 to 768, 768 to 768),
            renders.map { decode(it).let { image -> image.width to image.height } }
        )
        assertEquals(listOf("image/png", "image/png", "image/png"), renders.map { it.picture.mimeType })
        assertEquals(
            listOf("look 1: Half-page 300x600", "look 2: Portrait social 1080x1350", "look 3: Square social 1080x1080"),
            renders.map { it.picture.label }
        )
        assertTrue(renders.all { it.picture.bytes.size > 2000 }, "real pictures")
    }

    private fun aspectClassOfFormat(format: Format) = aspectClassOf(format)

    // ---- R1: what was not sent is not in a render ----

    @Test
    fun `the renders are the same bytes when the subheadline, the legal text, the logo image or the translated headline change, none of which the request sent`() {
        val w = world()
        val sent = SentWords(setOf("make mornings golden", "find a store"), setOf("new", "sale", "hot"))
        // The words differ and have the same length: the boxes of unsent words keep the size the design gives them (a
        // text's box is as high as its lines need), so the equality holds
        // for words that take the same lines (see the test that says what the boxes still tell).
        val one = w.base.copy(
            headline = "Haz tus mananas doradas",
            subheadline = "A subheadline that was never sent",
            legal = "Legal words that were never sent 1",
            badge = listOf("NEW", "SALE", "HOT")
        )
        val other = w.base.copy(
            headline = "Haz vos mananas doradas",
            subheadline = "A subheadline that was never seen",
            legal = "Legal words that were never sent 2",
            badge = listOf("NEW", "SALE", "HOT")
        )
        val logoRefs = w.tokens.logos.values.toSet()
        assertTrue(logoRefs.isNotEmpty(), "the brand has a logo")
        fun logoAs(color: Int) = ImageSource { ref -> if (ref in logoRefs) solid(color) else w.images.image(ref) }
        val first = w.render(one, sent, logoAs(0xFF0000))
        val second = w.render(other, sent, logoAs(0x0000FF))
        assertSameRenders(first, second, "words and a logo that were not sent")
        // The equality proves nothing for a layer a size does not draw: the subheadline and the legal text are in the
        // document built for each of the three sizes.
        for (format in lookFormats()) {
            val built = assertIs<Built>(
                buildDocument(w.accepted.template, format, one.copy(hero = w.hero.assetId), w.tokens, w.fonts)
            ).document
            val texts = built.layers.filterIsInstance<TextLayer>().filter { it.slot == "subheadline" || it.slot == "legal" }.associate { it.slot to it.text }
            assertEquals(
                mapOf<String?, String>("subheadline" to one.subheadline!!, "legal" to one.legal!!),
                texts,
                "the subheadline and the legal text are drawn in ${format.id}"
            )
        }
        // The same two renders with every word sent differ: the equality above is the stand-ins' doing and not that the
        // words are too small to see.
        val sentAll = SentWords(sent.words + setOf("haz tus mananas doradas", "haz vos mananas doradas", "a subheadline that was never sent", "a subheadline that was never seen"), sent.badges)
        assertDifferentRenders(w.render(one, sentAll, logoAs(0xFF0000)), w.render(other, sentAll, logoAs(0xFF0000)), "positive control: sent headlines are drawn")
        // A control in which the legal text alone differs: unsent, the renders are the same bytes; sent, the legal line
        // is drawn in each of the three sizes, so each render differs.
        val legalOnly = one.copy(legal = other.legal)
        assertSameRenders(w.render(one, sent), w.render(legalOnly, sent), "the legal text alone, not sent")
        val sentLegal = SentWords(sent.words + setOf(lookKeyOf(one.legal!!), lookKeyOf(other.legal!!)), sent.badges)
        val legalFirst = w.render(one, sentLegal)
        val legalSecond = w.render(legalOnly, sentLegal)
        assertEquals(lookFormats().size, legalFirst.size)
        for ((a, b) in legalFirst.zip(legalSecond)) assertFalse(
            a.picture.bytes.contentEquals(b.picture.bytes),
            "positive control: the sent legal text is drawn in ${a.size}"
        )
    }

    @Test
    fun `what a gray box still tells is the size its design gives it, so a text that takes more lines makes a taller box and no word of it is in the pixels`() {
        val w = world()
        val sent = SentWords(setOf("find a store"), emptySet())
        val short = w.render(w.base.copy(headline = "Short words"), sent)
        val longer = w.render(w.base.copy(headline = "Words that are far too long for one line of a headline, so they take several lines of it, and then some more"), sent)
        assertDifferentRenders(short, longer, "the box of a headline follows the lines its words take")
        // Two different texts of the same length that take the same lines are the same picture (the test above).
    }

    @Test
    fun `only the hero photograph is ever asked of the picture source, whatever the layers hold`() {
        val w = world()
        val asked = ConcurrentHashMap.newKeySet<String>()
        val recording = ImageSource { ref -> asked += ref; w.images.image(ref) }
        w.render(w.base.copy(badge = listOf("NEW")), images = recording)
        assertEquals(
            setOf(w.hero.assetId),
            asked.toSet(),
            "the logo, and every other picture, are gray boxes: never read"
        )
    }

    @Test
    fun `a logo and a word that was not sent are drawn as the gray box #9E9E9E, which a pixel of the render shows, and the sent headline is not gray`() {
        val w = world()
        val tall = lookFormats().first()
        val built = assertIs<Built>(
            buildDocument(w.accepted.template, tall, w.base.copy(hero = w.hero.assetId), w.tokens, w.fonts)
        ).document
        val logo = built.layers.filterIsInstance<LogoLayer>().first()
        val headline = built.layers.filterIsInstance<TextLayer>().first { it.slot == "headline" }
        val scale = MAX_PROMPT_PICTURE_SIDE.toDouble() / tall.height
        fun pixel(render: LookRender, x: Double, y: Double) = decode(render).getRGB((x * scale).toInt(), (y * scale).toInt()) and 0xFFFFFF
        val unsent = w.render(w.base.copy(headline = "A headline that was never sent"), SentWords(emptySet(), emptySet())).first()
        assertEquals(0x9E9E9E, pixel(unsent, logo.x + logo.width / 2, logo.y + logo.height / 2), "the logo's box")
        assertEquals(
            0x9E9E9E,
            pixel(unsent, headline.x + headline.width / 2, headline.y + headline.height / 2),
            "the headline's box"
        )
        // The market's headline may be a translation, which was not sent (the request carries the message as the brief
        // has it): the sent message is what is drawn.
        val sentRender = w.render(w.base.copy(headline = w.brief.message), sentWordsOf(w.brief)).first()
        assertEquals(
            0x9E9E9E,
            pixel(sentRender, logo.x + logo.width / 2, logo.y + logo.height / 2),
            "the logo's box is gray in every render, the sent words or not"
        )
        assertNotEquals(
            0x9E9E9E,
            pixel(sentRender, headline.x + headline.width / 2, headline.y + headline.height / 2),
            "the sent headline is drawn, not a gray box"
        )
    }

    // ---- R2: what was sent is drawn ----

    @Test
    fun `the renders differ when the sent message changes and when the hero photograph changes`() {
        val w = world()
        val message = w.brief.message
        val sent = SentWords(setOf(lookKeyOf(message), "find a store", "a different sent message"), emptySet())
        val plain = w.render(w.base.copy(headline = message), sent)
        assertDifferentRenders(
            plain,
            w.render(w.base.copy(headline = "A different sent message"), sent),
            "the sent headline is drawn"
        )
        assertDifferentRenders(
            plain,
            w.render(w.base.copy(headline = "A headline that was never sent"), sent),
            "a headline that was not sent is a gray box, not the headline"
        )
        val heroRef = w.hero.assetId
        val otherHero = ImageSource { ref -> if (ref == heroRef) solid(0x2255AA) else w.images.image(ref) }
        assertDifferentRenders(plain, w.render(w.base, sent, otherHero), "the hero photograph is drawn")
    }

    private fun lookKeyOf(text: String) = text.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    private fun solid(rgb: Int, size: Int = 64) = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB).also { image ->
        val g = image.createGraphics()
        g.color = Color(rgb)
        g.fillRect(0, 0, size, size)
        g.dispose()
    }

    // ---- R3: the badge ----

    @Test
    fun `a badge with a line that is not among the first three sent badge words is a gray box, and one whose lines are all sent is drawn`() {
        val w = world()
        val tall = lookFormats().first()
        val badge = listOf("NEW", "SALE", "HOT")
        val built = assertIs<Built>(
            buildDocument(
                w.accepted.template,
                tall,
                w.base.copy(hero = w.hero.assetId, badge = badge),
                w.tokens,
                w.fonts
            )
        ).document
        val badgeLayer = built.layers.filterIsInstance<BadgeLayer>().single()
        assertEquals(badge, badgeLayer.lines)
        fun layersWith(sent: SentWords) = standIns(built, sent, w.hero.assetId).layers.first { it.id == badgeLayer.id }
        assertIs<BadgeLayer>(layersWith(SentWords(emptySet(), setOf("new", "sale", "hot"))), "all three sent: drawn")
        val gray = assertIs<ShapeLayer>(
            layersWith(SentWords(emptySet(), setOf("new", "sale"))),
            "the third was not sent: gray"
        )
        assertEquals(SolidFill("#9E9E9E"), gray.fill)
        assertEquals(
            listOf(badgeLayer.x, badgeLayer.y, badgeLayer.width, badgeLayer.height, badgeLayer.rotation),
            listOf(gray.x, gray.y, gray.width, gray.height, gray.rotation)
        )
        assertEquals(badgeLayer.groupId, gray.groupId)
        assertEquals(badgeLayer.visible, gray.visible)

        // By the pixels: two badges that differ only in a line that was not sent are the same render; one with every
        // line sent is not.
        val sentTwo = SentWords(sentWordsOf(w.brief).words, setOf("new", "sale"))
        val a = w.render(w.base.copy(badge = listOf("NEW", "SALE", "SECRET ONE")), sentTwo)
        val b = w.render(w.base.copy(badge = listOf("NEW", "SALE", "SECRET TWO")), sentTwo)
        assertSameRenders(a, b, "a badge line that was not sent")
        val allSent = SentWords(sentWordsOf(w.brief).words, setOf("new", "sale", "secret one", "secret two"))
        assertDifferentRenders(
            w.render(w.base.copy(badge = listOf("NEW", "SALE", "SECRET ONE")), allSent),
            w.render(w.base.copy(badge = listOf("NEW", "SALE", "SECRET TWO")), allSent),
            "positive control"
        )
    }

    @Test
    fun `the request names the first three badge words, trimmed and not blank, and the look draws exactly those`() {
        val w = world()
        val brief = PlanBrief(
            brandName = "Brand",
            voice = null,
            tokens = w.tokens,
            message = "The message",
            cta = "Buy",
            eyebrow = null,
            legalRequired = false,
            products = listOf(PlanProduct("Product One", "A description")),
            audience = "a",
            region = "r",
            languages = listOf("en"),
            formats = lookFormats(),
            badge = listOf(" ONE ", "", "Two", "THREE", "Four", "Five")
        )
        val request = planUserPrompt(brief)
        val line = request.lines().single { it.startsWith("badge words: ") }
        assertEquals("badge words: \"ONE\", \"Two\", \"THREE\"", line)
        assertEquals(setOf("one", "two", "three"), sentWordsOf(brief).badges)
        assertTrue(sentWordsOf(brief).sentBadge("  three "))
        assertFalse(sentWordsOf(brief).sentBadge("Four"))
    }

    // ---- which words were sent ----

    @Test
    fun `the sent words are the message, the button label, the eyebrow, the brand, every product's name and description, as the request cuts them, and case and spacing are the only freedom`() {
        val long = "w".repeat(MAX_PROMPT_VALUE + 1)
        val atLimit = "v".repeat(MAX_PROMPT_VALUE)
        val brief = PlanBrief(
            brandName = "Brand  Name",
            voice = "a voice never drawn",
            tokens = world().tokens,
            message = "  Make Mornings\nGOLDEN ",
            cta = "Find a store",
            eyebrow = long,
            legalRequired = true,
            products = listOf(PlanProduct("Hot Cake Mix", atLimit), PlanProduct("Syrup", "Classic")),
            audience = "families",
            region = "Mexico",
            languages = listOf("en"),
            formats = lookFormats()
        )
        val sent = sentWordsOf(brief)
        for (word in listOf("make mornings golden", "MAKE   mornings golden", "Find A Store", "brand name", "HOT CAKE MIX", "syrup", "classic", atLimit)) assertTrue(sent.sent(word), word)
        for (word in listOf("a voice never drawn", "families", "mexico", long, "make mornings", "make mornings golden now", "")) assertFalse(sent.sent(word), word.take(30))
    }

    @Test
    fun `every layer that is not sent keeps its place, id, box, rotation, visibility and group as a gray box, and the hero photograph is kept`() {
        val w = world()
        val tall = lookFormats().first()
        val built = assertIs<Built>(
            buildDocument(
                w.accepted.template,
                tall,
                w.base.copy(hero = w.hero.assetId, badge = listOf("NEW")),
                w.tokens,
                w.fonts
            )
        ).document
        val other = ImageLayer(
            id = "other-photo",
            name = "Other",
            x = 10.0,
            y = 20.0,
            width = 100.0,
            height = 100.0,
            asset = "some-other-asset"
        )
        val doc = built.copy(layers = built.layers + other)
        val drawn = standIns(doc, SentWords(emptySet(), emptySet()), w.hero.assetId)
        assertEquals(doc.layers.map { it.id }, drawn.layers.map { it.id }, "same layers in the same places")
        for ((before, after) in doc.layers.zip(drawn.layers)) {
            val replaced = before is LogoLayer || before is TextLayer || before is CtaLayer || before is BadgeLayer || (before is ImageLayer && before.asset != w.hero.assetId)
            if (replaced) {
                val gray = assertIs<ShapeLayer>(after, before.id)
                assertEquals(SolidFill("#9E9E9E"), gray.fill, before.id)
                assertEquals(null, gray.stroke)
                assertEquals(1.0, gray.opacity)
                assertEquals(
                    listOf(
                        before.x,
                        before.y,
                        before.width,
                        before.height,
                        before.rotation,
                        before.visible,
                        before.groupId
                    ),
                    listOf(gray.x, gray.y, gray.width, gray.height, gray.rotation, gray.visible, gray.groupId),
                    before.id
                )
            } else {
                assertEquals(before, after, before.id)
            }
        }
        assertTrue(drawn.layers.filterIsInstance<ImageLayer>().single().asset == w.hero.assetId)
        assertTrue(drawn.layers.none { it is LogoLayer || it is TextLayer || it is CtaLayer || it is BadgeLayer })
    }
}
