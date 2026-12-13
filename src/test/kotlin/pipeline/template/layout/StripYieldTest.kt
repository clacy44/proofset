package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.CtaIcon
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * At every strip the headline reads in the set's case: where it does not fit, the button gives up its arrow, the picture goes down to 15 percent, the headline
 * goes down to 9 px and takes two lines, each only as far as its floor, before the strip falls back to the family's own type. The plans are two of the six the live run saved
 * (a Strideon design and a Summer Refresh design), drawn with the example brand's tokens.
 */
@Tag("slow")
class StripYieldTest {
    private val strip = builtInFormats().first { it.width == 320 && it.height == 50 }
    private val example = splitExamples.first()

    /** Strips as low as a frame can be and still draw an eyebrow (100 px), of widths from 500 px (the strip's class begins at five times the height), so that each is a strip. */
    private val talls = listOf(500, 560, 640, 720, 800).map { width -> strip.copy(id = "strip-100-$width", name = "Strip 100 by $width", width = width, height = 100) }

    private val ridge = "Lightweight trail shoes for every long summer run on the ridge".split(" ")

    /** Headlines of growing length, from three words up, so that the width at which the set's case stops fitting is crossed at some strip. */
    private val wordings = listOf("Own the climb", "Refresh your everyday") + (3..ridge.size).map { ridge.take(it).joinToString(" ") }

    private fun template(name: String): Template {
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(Files.readString(Path.of("src/test/resources/layout-live/$name.json")), PlanForm.STORED), name).value

        return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value
    }

    private fun build(template: Template, headline: String, options: BuildOptions, format: Format = strip): CreativeDocument {
        val content = example.content("en").copy(headline = headline)

        return assertIs<BuildResult.Built>(buildDocumentWith(template, format, content, example.brand.tokens, exampleFonts, options)).document
    }

    /** The wordings and strips of 100 px at which the strip, left to itself, falls back to the family's type with its eyebrow drawn: the cases in which giving way has an eyebrow to keep. */
    private fun givingWay(template: Template): List<Pair<String, Format>> = talls.flatMap { format ->
        wordings.filter { words ->
            val family = build(template, words, BuildOptions(yieldStrips = false), format)

            family.origin?.stripNote == STRIP_FAMILY_NOTE && family.layers.any { it.slot == "eyebrow" }
        }.map { it to format }
    }

    private val context = RenderContext(example.brand.tokens, exampleFonts, { null }, Locale.forLanguageTag("en"))

    private fun lines(document: CreativeDocument): Int? = measureLayer(document.headline(), context).text?.lines

    /** The live Summer Refresh design's template with the strip's words cut to the eyebrow, the headline and the button: a strip of three slots that has room for all of them. */
    private fun eyebrowStrip(): Template {
        val full = template("live-summer-refresh-full-frame-tide")
        val strip = full.layouts.getValue(AspectClass.STRIP)
        val kept = strip.stacks.map { stack -> stack.copy(items = stack.items.filter { it.slot !in setOf("subheadline", "legal") }) }

        return full.copy(layouts = full.layouts + (AspectClass.STRIP to strip.copy(stacks = kept)))
    }

    /** The live Strideon design's template with the strip's window a centered square arch, which a share of the banner's width would take away (BannerShare.kt). */
    private fun archStrip(): Template {
        val live = template("live-strideon-diagonal-surge")
        val strip = live.layouts.getValue(AspectClass.STRIP)

        return live.copy(layouts = live.layouts + (AspectClass.STRIP to strip.copy(hero = strip.hero?.copy(box = strip.hero!!.box.copy(aspect = 1.0), mask = Mask(ShapeKind.ARCH)))))
    }

    private fun Template.withoutEyebrow(): Template {
        val strip = layouts.getValue(AspectClass.STRIP)

        return copy(layouts = layouts + (AspectClass.STRIP to strip.copy(stacks = strip.stacks.map { stack -> stack.copy(items = stack.items.filter { it.slot != "eyebrow" }) })))
    }

    private fun CreativeDocument.picture(): Layer.Image = layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" || it.slot == "backdrop" }

    private fun CreativeDocument.headline(): Layer.Text = layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }

    private fun Box.meets(other: Box): Boolean = x < other.x + other.width && other.x < x + width && y < other.y + other.height && other.y < y + height

    @Test
    fun `a strip whose headline fell back to the family's type reads in the set's capitals, nothing under a word and the picture never under 15 percent`() {
        for (name in listOf("live-strideon-diagonal-surge", "live-summer-refresh-strip")) {
            val template = template(name)
            val words = if (name.startsWith("live-strideon")) "Own the climb" else "Refresh your everyday"
            val before = build(template, words, BuildOptions(yieldStrips = false))
            val after = build(template, words, BuildOptions())
            val headline = after.headline()
            val picture = after.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" || it.slot == "backdrop" }
            val button = after.layers.filterIsInstance<Layer.Cta>().first()

            assertEquals(STRIP_FAMILY_NOTE, before.origin?.stripNote, "$name: positive control, without the giving way the strip falls back to the family's type")
            assertNotEquals(TextTransform.UPPERCASE, before.headline().transform, "$name: and sets it as written")
            assertNull(after.origin?.stripNote, "$name: with the giving way there is no fallback note")
            assertEquals(TextTransform.UPPERCASE, headline.transform, "$name: the set's capitals")
            assertTrue(headline.fontSize >= STRIP_HEADLINE_LEAST - 0.01, "$name: the headline is at the least size or more: ${headline.fontSize}")
            assertTrue(picture.width >= STRIP_PICTURE_FLOOR * strip.width - 0.5, "$name: the picture is ${picture.width} px, not under 15 percent")
            assertEquals(CtaIcon.NONE, button.icon, "$name: the button gave up its arrow")
            assertTrue(!layerBox(headline).meets(layerBox(button)), "$name: the headline is not under the button")

            for (logo in after.layers.filterIsInstance<Layer.Logo>()) {
                val words = layerBox(headline)
                val box = layerBox(logo)

                assertTrue(!words.meets(box), "$name: the headline is not under the logo")
                // The parts stand side by side: the words' span and the logo's do not overlap in width, and the words are centered on the strip's height.
                assertTrue(words.x >= box.x + box.width || words.x + words.width <= box.x, "$name: the words' span ${words.x} to ${words.x + words.width} and the logo's ${box.x} to ${box.x + box.width} overlap")
            }

            assertEquals(strip.height / 2.0, headline.y + headline.height / 2, 5.0, "$name: the words are centered on the strip's height")
            assertTrue(!layerBox(headline).meets(layerBox(button)), "$name: the words' span and the button's do not overlap")
            // No empty span wider than three of the strip's usual gaps lies between the words and the button: the parts stand side by side, the words centered in their span
            // (the headline is at its largest size by then, so what is left of the span is shared on both sides).
            val ink = measureLayer(headline, context).bounds
            val empty = button.x - (ink.x + ink.width)
            assertTrue(empty <= 3 * BUTTON_AIR * strip.width, "$name: ${empty} px lie empty between the words' ink and the button")
        }
    }

    @Test
    fun `the strip takes the larger headline of one line and two and not the first that fits, and a tie is the same either way`() {
        val template = template("live-strideon-diagonal-surge")
        val larger = build(template, "Own the climb", BuildOptions())
        val first = build(template, "Own the climb", BuildOptions(largerOfLines = false))
        val tied = listOf("Unstoppable", "Backcountry", "Ridgerunner")

        assertTrue(larger.headline().fontSize > first.headline().fontSize + 1.0, "the larger try sets it at ${larger.headline().fontSize} px, the first that fits at ${first.headline().fontSize} px")

        for (words in tied) {
            assertEquals(STRIP_FAMILY_NOTE, build(template, words, BuildOptions(yieldStrips = false)).origin?.stripNote, "$words: positive control, the strip gives way, so the rule is read")
            assertNull(build(template, words, BuildOptions()).origin?.stripNote, "$words: and the set's case is kept")
            assertEquals(build(template, words, BuildOptions(largerOfLines = false)).headline().fontSize, build(template, words, BuildOptions()).headline().fontSize, 0.01, "control, $words: where the first that fits is the larger, the rule changes nothing")
        }
    }

    @Test
    fun `a strip that gives way sets its headline on one line or two, at the least size or more, never on three`() {
        val template = template("live-strideon-diagonal-surge")
        val chosen = build(template, "Own the climb", BuildOptions())

        assertTrue((lines(chosen) ?: 9) <= 2, "the set's case on ${lines(chosen)} lines")
        assertTrue(chosen.headline().fontSize >= STRIP_HEADLINE_LEAST - 0.01, "the headline is ${chosen.headline().fontSize} px")
    }

    @Test
    fun `a short headline fits the set's case at once and nothing gives way`() {
        val template = template("live-strideon-diagonal-surge")
        val plain = build(template, "Go", BuildOptions(yieldStrips = false))
        val after = build(template, "Go", BuildOptions())

        assertNull(plain.origin?.stripNote, "the short words fit as they are")
        assertEquals(plain, after, "control: the strip with nothing to give way is built as it was")
    }

    @Test
    fun `a frame under 100 px high draws no eyebrow, so the strip that gives way sets its headline as large with the eyebrow in its template as without it`() {
        val template = eyebrowStrip()
        val words = "Lightweight trail shoes"
        val after = build(template, words, BuildOptions())
        val without = build(template.withoutEyebrow(), words, BuildOptions())

        assertEquals(STRIP_FAMILY_NOTE, build(template, words, BuildOptions(yieldStrips = false)).origin?.stripNote, "positive control: the strip has to give way")
        assertNull(after.origin?.stripNote, "the strip keeps the set's case")
        assertTrue(after.layers.none { it.slot == "eyebrow" }, "the strip is under 100 px high: no eyebrow is drawn")
        assertTrue(after.origin?.dropped.orEmpty().any { it.slot == "eyebrow" && it.reason == EYEBROW_SMALL_REASON }, "and the origin says so: ${after.origin?.dropped?.map { it.reason }}")
        assertEquals(without.headline().fontSize, after.headline().fontSize, 0.01, "control: the eyebrow's slot costs the headline nothing")
    }

    @Test
    fun `closing up the words never leaves out what the build it replaces kept, whatever the family build left out`() {
        val template = eyebrowStrip()
        val cases = givingWay(template)
        var closed = 0

        assertTrue(cases.isNotEmpty(), "positive control: some wording makes a strip of 100 px give way with its eyebrow drawn")

        for ((words, tall) in cases) {
            val laid = layoutSetupOf(template, tall).template
            val content = example.content("en").copy(headline = words)
            val family = assertIs<BuildResult.Built>(buildDocumentWith(template, tall, content, example.brand.tokens, exampleFonts, BuildOptions(yieldStrips = false)))
            val origin = checkNotNull(family.document.origin)
            val leftOut = DroppedSlot("eyebrow", "left out by the family's build", DropKind.NO_ROOM)
            val dropping = BuildResult.Built(family.document.copy(origin = origin.copy(dropped = origin.dropped.filter { it.slot != "eyebrow" } + leftOut)))
            val kept = stripYielded(laid, tall, content, example.brand.tokens, exampleFonts, BuildOptions(), false, family, null)
            val yielded = stripYielded(laid, tall, content, example.brand.tokens, exampleFonts, BuildOptions(), false, dropping, null)

            if (kept == null || kept.document.layers.none { it.slot == "eyebrow" })
                continue

            closed++
            assertTrue(yielded?.document?.layers?.any { it.slot == "eyebrow" } == true, "$words at ${tall.width}: the eyebrow the first rung kept is still there")
        }

        assertTrue(closed > 0, "positive control: the strip gave way and kept its eyebrow for some wording ($closed of ${cases.size})")
    }

    @Test
    fun `the first rung lays the picture as the build before it did, with no share the family's layout, mask and all`() {
        val template = archStrip()
        val laid = layoutSetupOf(template, strip).template

        for (words in listOf("Trailhead", "Strongest", "Explore")) {
            val content = example.content("en").copy(headline = words)
            val level = assertIs<BuildResult.Built>(buildDocumentWith(template, strip, content, example.brand.tokens, exampleFonts, BuildOptions(yieldStrips = false)))
            val family = checkNotNull(stripYielded(laid, strip, content, example.brand.tokens, exampleFonts, BuildOptions(), false, level, null))
            val widened = checkNotNull(stripYielded(laid, strip, content, example.brand.tokens, exampleFonts, BuildOptions(), false, level, 0.2))

            assertEquals(CtaIcon.NONE, family.document.layers.filterIsInstance<Layer.Cta>().first().icon, "$words: the first rung, the arrow, is enough")
            assertEquals(Mask(ShapeKind.ARCH), family.document.picture().mask, "$words: the window keeps its mask where the level kept the family's layout")
            assertNull(widened.document.picture().mask, "control, $words: a share of the width lays the window anew, with no mask")
        }
    }

    @Test
    fun `the words keep the strip's usual gap from the button after closing up`() {
        val templates = listOf(template("live-strideon-diagonal-surge"), eyebrowStrip())
        val phrases = listOf("Own the climb", "Lightweight trail shoes", "Refresh your everyday", "Trail ready", "Go further", "Grip the rock", "Summit fast", "Born to climb", "Lightweight", "Grip that holds on wet rock")
        var checked = 0

        for (template in templates) {
            for (words in phrases) {
                val before = build(template, words, BuildOptions(yieldStrips = false))
                val after = build(template, words, BuildOptions())

                if (before.origin?.stripNote != STRIP_FAMILY_NOTE || after.origin?.stripNote != null)
                    continue

                val button = after.layers.filterIsInstance<Layer.Cta>().first()
                val headline = after.headline()
                val gap = button.x - (headline.x + headline.width)
                checked++

                assertTrue(gap >= BUTTON_AIR * strip.width - 0.01, "$words: ${gap} px between the words and the button, the strip's usual gap is ${BUTTON_AIR * strip.width} px")
            }
        }

        assertTrue(checked >= 4, "positive control: strips that gave way were checked: $checked")
    }
}
