package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.draw.accentShown
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.expandedPlanOf
import io.github.clacy44.creative.pipeline.template.plan.direct.model.HeadlineTilt
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A headline that asks for an angle is tried at a wide banner from 200 px tall (the billboard, 970 by 250, and the email banner, 600 by 200), and stands there only where the tilt's own fault check passes, at the usual share of the level headline's size; otherwise the headline is level and the origin's tilt sentence says which refused it. A strip and the 320 by 100 banner are never tried and tell nothing.
 */
/** The height under which a wide banner was never tried before the tilt reached the short banners. */
private const val OLD_MIN_BANNER_HEIGHT = 400

class TiltShortBannerTest {
    private val example = exampleBrands.first()
    private val strideonBrand = galleryBrands.first { it.id == "strideon" }
    private val formats = builtInFormats()

    private class Case(val name: String, val template: Template, val content: CreativeContent, val tokens: BrandTokens)

    private fun reference(file: String): Case {
        val reference = referenceDirections.first { it.file == file }
        val expanded = expandedPlanOf(reference)
        val direction = checkNotNull(expanded.direction)
        val plan = expanded.copy(direction = direction.copy(style = reference.style, type = direction.type.copy(tilt = HeadlineTilt.TILTED)))

        return Case(file, assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "short-banner-$file")).value, example.content(example.products.first(), "en"), example.tokens)
    }

    private fun cases(): List<Case> {
        val stored = Files.readString(Path.of("src/test/resources/layout-live/live-strideon-diagonal-surge.json"))
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value
        val live = Case("live-strideon-diagonal-surge", assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "live-diagonal")).value, strideonBrand.content(strideonBrand.productIds.first(), strideonBrand.locales.first()).heroedBy(strideon.first()), strideonBrand.tokens)

        return listOf(reference("ref-3-flash"), reference("ref-5-red"), live)
    }

    private fun CreativeDocument.headline(): Layer.Text = layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }

    private fun decided(case: Case, id: String, minBannerHeight: Int, keep: Double = TILT_KEEP, options: BuildOptions = BuildOptions()): CreativeDocument {
        val format = formats.first { it.id == id }

        return assertIs<BuildResult.Built>(tiltDecided(case.template, format, case.content, case.tokens, exampleFonts, options, keep, minBannerHeight), "${case.name} ${format.id}").document
    }

    @Test
    fun `at 970 by 250 and 600 by 200 a headline that asks for an angle is turned or the tilt sentence names the refusal, and the old constant leaves both level and silent`() {
        var turned = 0
        val refused = mutableListOf<String>()

        for (case in cases())
            for (id in listOf("billboard", "email-banner")) {
                val now = decided(case, id, TILT_MIN_BANNER_HEIGHT)
                val old = decided(case, id, OLD_MIN_BANNER_HEIGHT)
                val level = now.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }
                val format = formats.first { it.id == id }

                println("SHORT-BANNER ${case.name} ${format.width}x${format.height}: rotation ${now.headline().rotation} size ${"%.1f".format(now.headline().fontSize)} px against level ${"%.1f".format(old.headline().fontSize)} px; note ${now.origin?.tiltNote}")
                assertEquals(0.0, old.headline().rotation, "control: with the old constant ${case.name} ${format.id} is level")
                assertNull(old.origin?.tiltNote, "control: and silent")

                if (level.rotation != 0.0) {
                    turned++
                    assertTrue(now.headline().fontSize >= TILT_KEEP * old.headline().fontSize - 0.01, "${case.name} ${format.id}: a tilted headline keeps the usual share of the level one")
                    assertNull(now.origin?.tiltNote, "a turned headline tells no refusal")
                } else {
                    refused += "${case.name} ${format.id}"
                    assertTrue(now.origin?.tiltNote?.startsWith("The headline stays level:") == true, "${case.name} ${format.id}: a level headline names the refusal: ${now.origin?.tiltNote}")
                }
            }

        println("SHORT-BANNER turned=$turned refused=$refused")
        assertEquals(5, turned, "the recorded designs keep a tilt at five of the six sizes")
        assertEquals(listOf("live-strideon-diagonal-surge billboard"), refused, "the one refusal is the live design at 970 by 250, whose turned headline would be under the share it keeps")
    }

    @Test
    fun `a strip and the 320 by 100 banner are level and tell nothing, with the new constant too`() {
        for (case in cases())
            for (id in listOf("leaderboard", "large-leaderboard", "mobile-banner", "large-mobile-banner")) {
                val format = formats.first { it.id == id }
                val document = decided(case, id, TILT_MIN_BANNER_HEIGHT)

                assertTrue(aspectClassOf(format) == AspectClass.STRIP || format.height < TILT_MIN_BANNER_HEIGHT, id)
                assertEquals(0.0, document.headline().rotation, "${case.name} $id")
                assertNull(document.origin?.tiltNote, "${case.name} $id: nothing is told that is not true")
            }
    }

    @Test
    fun `a wide banner from 200 px is tried at the usual share and no other, and a strip and anything under 200 px are not`() {
        val case = cases().first()

        assertEquals(0.80, TILT_KEEP)
        assertEquals(200, TILT_MIN_BANNER_HEIGHT)

        val strict = decided(case, "billboard", TILT_MIN_BANNER_HEIGHT, keep = 1.5)
        assertEquals(0.0, strict.headline().rotation, "control: no turned headline keeps a share over one")
        assertTrue(strict.origin?.tiltNote?.endsWith("under the 150 percent it keeps.") == true, "the sentence names the share asked: ${strict.origin?.tiltNote}")

        val barred = decided(case, "billboard", 251)
        assertEquals(0.0, barred.headline().rotation, "a banner under the least height is level")
        assertNull(barred.origin?.tiltNote, "and not tried, so nothing is told")

        val tried = decided(case, "large-mobile-banner", 100)
        assertTrue(tried.headline().rotation != 0.0 || tried.origin?.tiltNote != null, "a banner at the least height is tried: it is turned or says why not")
        assertEquals(0.0, decided(case, "large-mobile-banner", TILT_MIN_BANNER_HEIGHT).headline().rotation, "control: with the usual least height the 320 by 100 banner is not")
    }

    /** The case with its headline's accent asking for the last line, a color alone, as the laws write a line accent. */
    private fun lineAccented(case: Case): Case {
        fun accented(item: ItemSpec): ItemSpec = if (item.slot == "headline") item.copy(style = item.style.copy(accent = item.style.accent?.copy(line = AccentLine.LAST, target = AccentTarget.LINE, font = null))) else item

        val layouts = case.template.layouts.mapValues { (_, layout) -> layout.copy(stacks = layout.stacks.map { stack -> stack.copy(items = stack.items.map(::accented)) }) }

        return Case(case.name, case.template.copy(layouts = layouts), case.content, case.tokens)
    }

    @Test
    fun `a turned headline that falls on one line keeps its line accent on the last word, as a level one does`() {
        val case = lineAccented(cases().last())
        val format = formats.first { it.id == "email-banner" }
        val context = RenderContext(case.tokens, exampleFonts, { null }, Locale.forLanguageTag(case.content.locale))
        val document = decided(case, format.id, TILT_MIN_BANNER_HEIGHT)
        val headline = document.headline()
        val off = decided(case, format.id, TILT_MIN_BANNER_HEIGHT, options = BuildOptions(accentOnOneLine = false)).headline()

        assertTrue(headline.rotation != 0.0, "positive control: the headline is turned at 600 by 200")
        assertEquals(1, measureLayer(headline, context).text?.lines, "and falls on one line")
        assertEquals(AccentTarget.LINE, off.accent?.target, "control: with the repair off the line accent stays on its line")
        assertTrue(off.accent?.let { !accentShown(it, off.text, checkNotNull(measureLayer(off, context).text).lineWidths) } == true, "and shows no color")
        assertEquals(AccentTarget.LAST_WORD, headline.accent?.target, "the turned headline's accent stands on the last word")
        assertTrue(headline.accent?.let { accentShown(it, headline.text, checkNotNull(measureLayer(headline, context).text).lineWidths) } == true, "and shows")
        assertEquals("The wide sets the headline on one line, so its accent stands on the last word, not on the last line.", document.origin?.accentNote)
    }
}
