package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.check.of
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.LaidOutText
import io.github.clacy44.creative.pipeline.render.text.TextLine
import io.github.clacy44.creative.pipeline.render.text.applyTransform
import io.github.clacy44.creative.pipeline.render.text.layoutText
import io.github.clacy44.creative.pipeline.render.text.measureText
import io.github.clacy44.creative.pipeline.render.text.wordRunOf
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.documentProblems
import io.github.clacy44.creative.pipeline.template.reviewedCreative
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * A headline whose last word is set in a script face is as tall as its lines need to keep the script's ink off the line above, and every judge reads that one height: the review and the proof
 * both say the words fit, the ink of the script line stands 0.08 em clear of the line above, and the line below stands clear of its tail. A design with no second face has no extra space anywhere.
 */
class LineLeadsTest {
    private val formats = builtInFormats()
    private val larkwellContent = larkwell.content(larkwell.products.first(), "en")
    private val sizes = listOf("half-page", "story", "leaderboard")

    private fun plan(name: String): LayoutPlan =
        assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(Files.readString(Path.of("src/test/resources/layout-live/$name.json")), PlanForm.STORED), name).value

    /** The recorded design with the script word, as it is stored and as the laws expand its direction again (the story is the expanded one's). */
    private fun scriptDesigns(): List<Pair<String, Template>> {
        val stored = plan("live-summer-refresh-warm-arc-script")
        val expanded = expandDirection(
            checkNotNull(stored.direction),
            DirectionCampaign(stored.name, stored.idea, stored.type, PictureKind.SCENE, roleColorsOf(larkwell.tokens), true)
        ).plan

        return listOf(
            "plain" to assertIs<PlanResult.Ok<Template>>(compilePlan(stored, "leads-plain")).value,
            "expanded" to assertIs<PlanResult.Ok<Template>>(compilePlan(expanded, "leads-expanded")).value
        )
    }

    private fun built(template: Template, format: Format): CreativeDocument? =
        (buildDocument(template, format, larkwellContent, larkwell.tokens, exampleFonts) as? BuildResult.Built)?.document

    private val context = RenderContext(larkwell.tokens, exampleFonts, { null }, Locale.ENGLISH)

    private fun CreativeDocument.text(slot: String): Layer.Text? = layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == slot }

    /** The lines of [layer] as the drawer lays them out, with the left of each. */
    private fun linesOf(layer: Layer.Text): Pair<LaidOutText, List<Double>> {
        val metrics = checkNotNull(measureLayer(layer, context).text)
        val box = layerBox(layer)
        val font = context.fonts.resolve(layer.font, context.tokens).font
        val text = applyTransform(layer.text, layer.transform, context.locale)
        val run = layer.accent?.takeIf { it.target != AccentTarget.LINE }?.let { wordRunOf(text, it, null, context) }
        val laid = checkNotNull(layoutText(text, font, metrics.fontSize, box.width, layer.letterSpacing, null, context.locale, run))

        assertEquals(metrics.lines, laid.lines.size, "the lines are the ones the drawer drew")

        return laid to laid.lines.map {
            when (layer.align) {
                HAlign.LEFT -> box.x
                HAlign.CENTER -> box.x + (box.width - it.width) / 2
                HAlign.RIGHT -> box.x + box.width - it.width
            }
        }
    }

    /** px: the least gap by pixels, over the columns both share, between the lowest ink of each line of [layer] and the highest ink of the line below it; null for a text of one line. */
    private fun pixelGap(layer: Layer.Text): Double? {
        val (laid, lefts) = linesOf(layer)

        if (laid.lines.size < 2)
            return null

        val baselines = checkNotNull(measureLayer(layer, context).text).baselines
        val width = (lefts.max() + laid.widest + laid.size * 2).toInt() + 2
        val top = (baselines.first() - laid.size * 2).toInt()
        val height = (baselines.last() + laid.size * 2).toInt() - top + 2

        fun mask(i: Int): BufferedImage {
            val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            val g = image.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
            laid.lines[i].layout.draw(g, lefts[i].toFloat(), (baselines[i] - top).toFloat())
            g.dispose()

            return image
        }

        var least = Double.MAX_VALUE

        for (i in 1 until laid.lines.size) {
            val upper = mask(i - 1)
            val lower = mask(i)

            for (x in 0 until width) {
                val bottom = (height - 1 downTo 0).firstOrNull { (upper.getRGB(x, it) ushr 24) >= 128 } ?: continue
                val highest = (0 until height).firstOrNull { (lower.getRGB(x, it) ushr 24) >= 128 } ?: continue
                least = min(least, (highest - bottom - 1).toDouble())
            }
        }

        return least.takeIf { it != Double.MAX_VALUE }
    }

    private fun both(): List<Triple<String, Template, Format>> = scriptDesigns().flatMap { (name, template) ->
        sizes.map { id -> Triple(name, template, formats.first { it.id == id }) }
    }

    @Test
    fun `the review and the proof both say the words of the recorded design fit, at the half-page, the story and the leaderboard, plain and expanded`() {
        var checked = 0

        for ((name, template, format) in both()) {
            val reviewed = reviewedCreative(template, format, larkwell, larkwellContent) ?: continue
            val review = reviewed.outcomes.of("text_overflow")
            val problems = documentProblems(template, format, reviewed.document, reviewed.context).problems
            checked++

            assertTrue(review.all { it.status == Status.PASS }, "$name ${format.id}: the review warns: ${review.map { it.message }}")
            assertTrue(problems.none { "does not fit" in it }, "$name ${format.id}: the proof finds: $problems")
        }

        assertTrue(checked >= 3, "positive control: the sizes were built and judged ($checked)")
    }

    @Test
    fun `the ink of the script line stands eight hundredths of an em clear of the line above, by pixels, and the line below stands clear of its tail`() {
        var measured = 0
        var below = 0
        val gaps = mutableListOf<String>()

        for ((name, template, format) in both()) {
            val document = built(template, format) ?: continue
            val headline = document.text("headline") ?: continue
            val size = checkNotNull(measureLayer(headline, context).text).fontSize
            val gap = pixelGap(headline) ?: continue
            measured++
            gaps += "$name ${format.id} ${"%.1f".format(size)} px: $gap px"

            assertTrue(gap >= 0.08 * size - 1.0, "$name ${format.id}: the line above stands $gap px from the script line at $size px; it needs ${0.08 * size - 1.0}")

            val sub = document.text("subheadline") ?: continue
            val head = measureLayer(headline, context).bounds
            val under = measureLayer(sub, context).bounds
            val room = under.y - (head.y + head.height)
            below++
            val short = min(document.artboard.width, document.artboard.height)

            assertTrue(room >= 0.008 * short - 1.0, "$name ${format.id}: the supporting line stands $room px from the tail")
            assertTrue(room >= 0.08 * size - 1.5, "$name ${format.id}: the supporting line stands $room px from the script tail, under 0.08 em of $size px")
        }

        println("LINE-LEADS $gaps")
        assertTrue(measured >= 3, "positive control: $measured headlines of more than one line were measured")
        assertTrue(below >= 1, "positive control: $below supporting lines were measured")
    }

    @Test
    fun `a text with no word in a face of its own has no extra space, and its lines are not read`() {
        val lines = List(3) { TextLine(100.0, it * 5, 5) { error("the layout of a line was made") } }
        val plain = LaidOutText(lines, 20.0, false)

        assertEquals(listOf(0.0, 0.0, 0.0), lineLeads(plain, 0.98, HAlign.LEFT))
        assertEquals(3 * 20.0 * 0.98, textHeightOf(plain, 0.98, HAlign.LEFT), 1e-9)
    }

    @Test
    fun `the eight live designs without a script accent have no extra space at any of the seventeen sizes`() {
        val strideon = galleryBrands.first { it.id == "strideon" }
        val names = Files.list(Path.of("src/test/resources/layout-live")).use { files -> files.map { it.fileName.toString().removeSuffix(".json") }.sorted().toList() }
        var texts = 0
        val moved = mutableListOf<String>()
        var withFace = 0

        for (name in names) {
            val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan(name), name)).value
            val content = if (name.startsWith("live-strideon")) strideon.content(strideon.productIds.first(), strideon.locales.first()) else larkwellContent
            val tokens = if (name.startsWith("live-strideon")) strideon.tokens else larkwell.tokens
            val seen = formats.mapNotNull { format -> (buildDocument(template, format, content, tokens, exampleFonts) as? BuildResult.Built)?.document?.let { format to it } }
            val ctx = RenderContext(tokens, exampleFonts, { null }, Locale.forLanguageTag(content.locale))
            val scripted = seen.any { (_, document) -> document.text("headline")?.accent?.font != null }

            if (scripted) {
                withFace++
                continue
            }

            for ((format, document) in seen)
                for (layer in document.layers.filterIsInstance<Layer.Text>()) {
                    val metrics = checkNotNull(measureLayer(layer, ctx).text)
                    texts++

                    if (kotlin.math.abs(metrics.contentHeight - metrics.lines * metrics.fontSize * layer.lineHeight) > 1e-6 || metrics.accentFaceLast)
                        moved += "$name ${format.id} ${layer.id}: ${metrics.contentHeight} px for ${metrics.lines} lines at ${metrics.fontSize} px"
                }
        }

        println("LINE-LEADS negative control: $texts texts, $withFace designs with a second face left out")
        assertEquals(2, withFace, "positive control: the two designs with a script word are the ones left out")
        assertEquals(emptyList(), moved)
        assertTrue(texts > 100, "positive control: $texts texts were measured")
    }

    @Test
    fun `the height the stack measures for the headline is the height the drawing takes, at the seventeen sizes`() {
        var measured = 0
        var longer = 0

        for ((name, template) in scriptDesigns())
            for (format in formats) {
                val document = built(template, format) ?: continue
                val layer = document.text("headline") ?: continue
                val metrics = checkNotNull(measureLayer(layer, context).text)
                val text = applyTransform(layer.text, layer.transform, context.locale)
                val extent = checkNotNull(
                    measureText(text, layer.font, metrics.fontSize, layer.width, context, layer.lineHeight, layer.letterSpacing, null, accent = layer.accent, align = layer.align)
                )
                measured++

                if (metrics.contentHeight > metrics.lines * metrics.fontSize * layer.lineHeight + 0.01)
                    longer++

                assertEquals(metrics.contentHeight, extent.height, 0.01, "$name ${format.id}: the stack's extent and the drawing's content height")
            }

        assertTrue(measured >= 17, "positive control: $measured headlines were measured")
        assertTrue(longer > 0, "positive control: some headline has the room for its script line ($longer)")
    }
}
