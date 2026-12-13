package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.applyTransform
import io.github.clacy44.creative.pipeline.render.text.layoutText
import io.github.clacy44.creative.pipeline.render.text.styledFont
import io.github.clacy44.creative.pipeline.render.text.textRenderContext
import io.github.clacy44.creative.pipeline.render.text.wordRunOf
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import java.awt.RenderingHints
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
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

/**
 * An accent plate keeps clear of the ink of the lines next to it, by the clearance the lines of a text keep from each other, by shortening its pad over the word it sits behind as far as its least pad; where both
 * cannot hold it keeps the least pad and the ink stays over it. A plate that meets no ink is as it always was.
 */
class PlateInkClearTest {
    private val formats = builtInFormats()
    private val strideon = galleryBrands.first { it.id == "strideon" }
    private val scripts = setOf("live-summer-refresh-warm-arc-script", "live-larkwell-warm-arc-script")
    private val names = Files.list(Path.of("src/test/resources/layout-live")).use { files -> files.map { it.fileName.toString().removeSuffix(".json") }.sorted().toList() }

    /** One plate with how far the ink of the line above and of the line below reaches into it (negative: stands clear of it), and the pad it keeps over its word, in px. */
    private class Seen(val label: String, val size: Double, val rect: Rectangle2D, val old: Rectangle2D, val above: Double?, val below: Double?, val padAbove: Double, val padBelow: Double)

    private fun seen(name: String): List<Seen> {
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(Files.readString(Path.of("src/test/resources/layout-live/$name.json")), PlanForm.STORED), name).value
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value
        val content = if (name.startsWith("live-strideon")) strideon.content(strideon.productIds.first(), strideon.locales.first()) else larkwell.content(larkwell.products.first(), "en")
        val tokens = if (name.startsWith("live-strideon")) strideon.tokens else larkwell.tokens
        val context = RenderContext(tokens, exampleFonts, { null }, Locale.forLanguageTag(content.locale))

        return formats.flatMap { format ->
            val document = (buildDocument(template, format, content, tokens, exampleFonts) as? BuildResult.Built)?.document
            val headline = document?.layers?.filterIsInstance<Layer.Text>()?.firstOrNull { it.slot == "headline" }

            if (headline == null) emptyList() else platesOf("$name ${format.id}", headline, context)
        }
    }

    private fun platesOf(label: String, layer: Layer.Text, context: RenderContext): List<Seen> {
        val accent = layer.accent?.takeIf { it.plate != null } ?: return emptyList()
        val metrics = checkNotNull(measureLayer(layer, context).text)
        val box = layerBox(layer)
        val font = context.fonts.resolve(layer.font, context.tokens).font
        val text = applyTransform(layer.text, layer.transform, context.locale)
        val run = if (accent.target == AccentTarget.LINE) null else wordRunOf(text, accent, null, context)
        val laid = layoutText(text, font, metrics.fontSize, box.width, layer.letterSpacing, null, context.locale, run, plateInsetEm(accent), plateLineOf(accent)) ?: return emptyList()

        if (!accentShown(accent, text, laid.lines.map { it.width }))
            return emptyList()

        val at = if (accent.target == AccentTarget.LINE) accentLineIndex(laid.lines.map { it.width }, accent.line) else null
        val pieces = platePieces(laid, accent, at, run)
        val flush = laid.lines.map {
            when (layer.align) {
                HAlign.LEFT -> box.x
                HAlign.CENTER -> box.x + (box.width - it.width) / 2
                HAlign.RIGHT -> box.x + box.width - it.width
            }
        }
        val placement = Placement(metrics.baselines, platedLefts(laid, flush, pieces, layer.align), metrics.contentHeight)
        val left = mutableListOf<PlatePiece>()
        val shapes = plateShapes(laid, placement, pieces, font, box, left)
        val kept = pieces.filter { piece -> left.none { it === piece } }
        val size = laid.size
        val cap = styledFont(font, size).createGlyphVector(textRenderContext, "H").visualBounds.height

        fun mask(i: Int): BufferedImage {
            val image = BufferedImage(box.x.toInt() + box.width.toInt() + 4 + size.toInt(), (metrics.baselines.last() + size * 2).toInt() + 2, BufferedImage.TYPE_INT_ARGB)
            val g = image.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
            laid.lines[i].layout.draw(g, placement.lefts[i].toFloat(), metrics.baselines[i].toFloat())
            g.dispose()

            return image
        }

        return kept.mapIndexed { n, piece ->
            val rect = shapes[n]
            val ink = laid.lines[piece.line].layout.getBlackBoxBounds(piece.from, piece.to).bounds2D
            val baseline = metrics.baselines[piece.line]
            val columns = floorOf(rect.minX)..floorOf(rect.maxX)

            val above = if (piece.line > 0) {
                val image = mask(piece.line - 1)
                columns.mapNotNull { x -> (image.height - 1 downTo 0).firstOrNull { x < image.width && (image.getRGB(x, it) ushr 24) >= 128 } }.maxOrNull()?.let { it + 1 - rect.minY }
            } else {
                null
            }

            val below = if (piece.line < laid.lines.size - 1) {
                val image = mask(piece.line + 1)
                columns.mapNotNull { x -> (0 until image.height).firstOrNull { x < image.width && (image.getRGB(x, it) ushr 24) >= 128 } }.minOrNull()?.let { rect.maxY - it }
            } else {
                null
            }

            val pad = 0.10 * size
            var top = baseline - max(cap, -ink.minY) - pad
            var bottom = baseline + max(ink.maxY, 0.0) + pad
            top = max(top, box.y)
            bottom = min(bottom, box.y + box.height)

            if (piece.line > 0)
                top = max(top, metrics.baselines[piece.line - 1] + 0.08 * size)

            if (piece.line < laid.lines.size - 1)
                bottom = min(bottom, metrics.baselines[piece.line + 1] - cap - 0.08 * size)

            Seen(
                label = label,
                size = size,
                rect = rect,
                old = Rectangle2D.Double(rect.x, top, rect.width, bottom - top),
                above = above,
                below = below,
                padAbove = baseline - max(cap, -ink.minY) - rect.minY,
                padBelow = rect.maxY - (baseline + max(ink.maxY, 0.0))
            )
        }
    }

    private fun floorOf(value: Double): Int = kotlin.math.floor(value).toInt()

    @Test
    fun `a plate that the ink of the line above or below reaches into gives way to it down to its least pad, in the two script designs at every size`() {
        val all = scripts.flatMap { seen(it) }
        val meeting = all.filter { (it.above ?: -1000.0) > 0.5 || (it.below ?: -1000.0) > 0.5 }
        val worst = all.maxOfOrNull { max(it.above ?: -1000.0, it.below ?: -1000.0) }
        val short = all.filter { (it.above ?: -1000.0) > 0.5 && it.padAbove > PLATE_LEAST_PAD_EM * it.size + 0.75 || (it.below ?: -1000.0) > 0.5 && it.padBelow > PLATE_LEAST_PAD_EM * it.size + 0.75 }

        println("PLATE-INK plates ${all.size}, meeting the ink of a neighboring line ${meeting.size}, deepest $worst px, still meeting with more than the least pad ${short.size}")
        println("PLATE-INK plates: " + all.joinToString("; ") { "${it.label.removePrefix("live-")} above ${it.above?.let { v -> "%.1f".format(v) }} below ${it.below?.let { v -> "%.1f".format(v) }} pad ${"%.1f".format(it.padAbove)}/${"%.1f".format(it.padBelow)}" })
        assertTrue(all.size >= 17, "positive control: the plates were measured (${all.size})")
        assertEquals(emptyList(), short.map { "${it.label}: the ink reaches ${it.above} px into the plate above and ${it.below} px below, and the pad is ${it.padAbove} and ${it.padBelow} px at ${it.size} px" })
        assertTrue(all.any { it.rect.minY > it.old.minY + 0.5 || it.rect.maxY < it.old.maxY - 0.5 }, "positive control: some plate gave way")
    }

    @Test
    fun `a plate that meets no ink is as it always was, in the script designs and in the eight others at every size`() {
        var clear = 0
        var plain = 0
        val moved = mutableListOf<String>()

        for (name in names)
            for (plate in seen(name)) {
                val free = (plate.above ?: -1000.0) < -(LINE_INK_CLEAR_EM * plate.size + 1.0) && (plate.below ?: -1000.0) < -(LINE_INK_CLEAR_EM * plate.size + 1.0)

                if (name !in scripts)
                    plain++

                if (!free && name !in scripts)
                    continue

                if (!free)
                    continue

                clear++

                if (abs(plate.rect.minY - plate.old.minY) > 1e-9 || abs(plate.rect.maxY - plate.old.maxY) > 1e-9)
                    moved += "${plate.label}: ${plate.old} became ${plate.rect}"
            }

        println("PLATE-INK negative control: $clear plates that meet nothing, $plain plates of the designs without a script")
        assertEquals(emptyList(), moved)
        assertTrue(clear > 0, "positive control: some plate meets nothing ($clear)")
    }
}
