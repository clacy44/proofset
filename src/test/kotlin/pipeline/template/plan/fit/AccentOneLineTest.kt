package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentPlate
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.FormatGroup
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.draw.accentShown
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.accentKeptOnOneLine
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * A headline keeps its accent when it collapses to one line: the renderer draws a text of one line in one color whatever line its accent names, so a headline whose last line was the accent at every size that sets
 * it on two was all one color at the wide size that sets it on one. On the live plans, at every strip and wide size, a headline whose plan asks for an accent has some run of its text in the accent color; with the
 * option off some size has none, which is what the repair is for.
 */
@Tag("slow")
class AccentOneLineTest {
    /** A strip wide enough, and 120 px high, for any headline of the plans to fall on one line whatever else breaks the lines at the built sizes. */
    private val oneLineStrip = Format("one-line-strip", "One-line strip", FormatGroup.DISPLAY, 1500, 120)
    private val sizes = builtInFormats().filter { aspectClassOf(it) == AspectClass.STRIP || aspectClassOf(it) == AspectClass.WIDE } + oneLineStrip
    private val strideonBrand = galleryBrands.first { it.id == "strideon" }

    private class Live(val name: String, val template: Template, val content: CreativeContent, val tokens: BrandTokens)

    private fun live(): List<Live> = listOf(
        "live-strideon-diagonal-surge", "live-strideon-full-trail-poster", "live-strideon-crisp-trail-split", "live-summer-refresh-full-frame-tide", "live-summer-refresh-strip"
    ).map { name ->
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(Files.readString(Path.of("src/test/resources/layout-live/$name.json")), PlanForm.STORED), name).value
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name), name).value

        if (name.startsWith("live-strideon"))
            Live(name, template, strideonBrand.content(strideonBrand.productIds.first(), strideonBrand.locales.first()).heroedBy(strideon.first()), strideonBrand.tokens)
        else
            Live(name, template, larkwell.content(larkwell.products.first(), "en"), larkwell.tokens)
    }

    /** Per size: the sizes whose plan asks for an accent, those where a run of the headline is in it, and those where the headline is on one line. */
    private class Count(var noted: Int = 0, var asked: Int = 0, var shown: Int = 0, var oneLine: Int = 0, val bare: MutableList<String> = mutableListOf())

    private fun count(options: BuildOptions): Count {
        val count = Count()

        for (design in live())
            for (format in sizes) {
                val built = buildDocumentWith(design.template, format, design.content, design.tokens, exampleFonts, options) as? BuildResult.Built ?: continue
                val headline = built.document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" } ?: continue
                val shape = aspectClassOf(format)
                val asks = design.template.layouts[shape]?.stacks.orEmpty().flatMap { it.items }.any { it.slot == "headline" && it.style.accent != null }

                if (!asks)
                    continue

                val context = RenderContext(design.tokens, exampleFonts, { null }, Locale.forLanguageTag(design.content.locale))
                val metrics = checkNotNull(measureLayer(headline, context).text)
                val accent = headline.accent
                count.asked++

                if (metrics.lines < 2)
                    count.oneLine++

                if (built.document.origin?.accentNote != null)
                    count.noted++

                if (accent != null && accentShown(accent, headline.text, metrics.lineWidths))
                    count.shown++
                else
                    count.bare += "${design.name} ${format.id}"
            }

        return count
    }

    @Test
    fun `a headline that falls on one line keeps its accent on the word its line would have colored, at every strip and wide size of the live plans`() {
        val kept = count(BuildOptions())
        val was = count(BuildOptions(accentOnOneLine = false))

        println("ACCENT-ONE-LINE asked=${kept.asked} one-line=${kept.oneLine} shown=${kept.shown}; with the repair off shown=${was.shown} bare=${was.bare}")
        assertTrue(kept.asked > 0, "positive control: some size asks for an accent (${kept.asked})")
        assertTrue(kept.oneLine > 0, "positive control: some headline collapses to one line (${kept.oneLine})")
        assertEquals(emptyList(), kept.bare, "a headline of a plan that asks for an accent has a run in it at every size")
        assertTrue(kept.noted in 1..kept.oneLine, "a headline moved to a word says so in the origin, and only one that falls on one line does: ${kept.noted} notes in ${kept.oneLine} one-line headlines")
        assertEquals(0, was.noted, "control: with the repair off nothing is moved and nothing is told")
        assertTrue(was.bare.isNotEmpty(), "control: with the repair off some one-line headline has no accent run (${was.bare}); the counts are not pinned, since other rules decide where the lines break")
        assertTrue(kept.shown > was.shown, "the repair adds accents: ${kept.shown} against ${was.shown}")
    }

    @Test
    fun `the origin tells a headline moved to its last word in the manner of its other notes, and a plated accent is not moved`() {
        val design = live().first { it.name == "live-summer-refresh-full-frame-tide" }
        val format = oneLineStrip
        val built = (buildDocumentWith(design.template, format, design.content, design.tokens, exampleFonts) as BuildResult.Built).document

        assertEquals("The strip sets the headline on one line, so its accent stands on the last word, not on the last line.", built.origin?.accentNote)

        val headline = built.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }
        val line = headline.accent!!.copy(target = AccentTarget.LINE, plate = null)
        val plated = line.copy(plate = AccentPlate("brand:accent"))

        fun moved(accent: TextAccent): Pair<AccentTarget?, String?> {
            val builder = LayoutBuilder(design.template, format, design.content, design.tokens, exampleFonts)
            val layer = builder.accentKeptOnOneLine(headline.copy(fontSize = 16.0, fit = headline.fit?.copy(minSize = 16.0, maxSize = 16.0), accent = accent))

            return layer.accent?.target to builder.accentNote
        }

        // A size at which the plated headline still falls on one line, so that the accent has only one line to stand on.
        val small = headline.copy(fontSize = 16.0, fit = headline.fit?.copy(minSize = 16.0, maxSize = 16.0))
        val context = RenderContext(design.tokens, exampleFonts, { null }, Locale.forLanguageTag(design.content.locale))
        assertEquals(1, measureLayer(small.copy(accent = plated), context).text?.lines, "positive control: the plated headline falls on one line")
        assertEquals(AccentTarget.LAST_WORD, moved(line).first, "control: the same line accent without a plate is moved to its word")
        assertEquals(AccentTarget.LINE to null, moved(plated), "a line accent on a plate keeps its line, so that the width the fit measured stays the width it is drawn in")
    }

    @Test
    fun `only a line accent that has a word to stand for it is moved, and a headline on two lines is left as it was`() {
        val design = live().first { it.name == "live-summer-refresh-full-frame-tide" }
        val targets = sizes.mapNotNull { format ->
            val built = buildDocumentWith(design.template, format, design.content, design.tokens, exampleFonts) as? BuildResult.Built ?: return@mapNotNull null
            val headline = built.document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }
            val context = RenderContext(design.tokens, exampleFonts, { null }, Locale.forLanguageTag(design.content.locale))

            (measureLayer(headline, context).text?.lines ?: 0) to headline.accent?.target
        }

        assertTrue(targets.filter { it.first >= 2 }.all { it.second == AccentTarget.LINE }, "two lines or more keep the line accent: $targets")
        assertTrue(targets.filter { it.first < 2 }.all { it.second == AccentTarget.LAST_WORD }, "one line takes the last word: $targets")
    }
}
