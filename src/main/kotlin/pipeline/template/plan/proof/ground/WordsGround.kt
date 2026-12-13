package io.github.clacy44.creative.pipeline.template.plan.proof.ground

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.VAlign
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.TextMetrics
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.neededContrast
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.draw.FontBox
import io.github.clacy44.creative.pipeline.render.draw.Placement
import io.github.clacy44.creative.pipeline.render.draw.accentLineIndex
import io.github.clacy44.creative.pipeline.render.draw.fontBox
import io.github.clacy44.creative.pipeline.render.draw.platedLefts
import io.github.clacy44.creative.pipeline.render.draw.platePieces
import io.github.clacy44.creative.pipeline.render.draw.plateInsetEm
import io.github.clacy44.creative.pipeline.render.draw.plateLineOf
import io.github.clacy44.creative.pipeline.render.draw.place
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.LaidOutText
import io.github.clacy44.creative.pipeline.render.text.TextLine
import io.github.clacy44.creative.pipeline.render.text.applyTransform
import io.github.clacy44.creative.pipeline.render.text.layoutText
import io.github.clacy44.creative.pipeline.render.text.wordRunOf
import io.github.clacy44.creative.pipeline.render.text.textRenderContext
import io.github.clacy44.creative.pipeline.render.turnedCover
import java.awt.Color
import java.awt.Font
import java.awt.font.TextLayout
import java.util.Locale

/**
 * The most that a shape or a line that lies over only part of a line of words may change the ground under it, as the
 * contrast ratio between the ground with the shape and the ground without it: the ground under one line of words must be
 * calm. A first value (the variation that comes from a photograph's own lights and darks is not part of it); the four
 * system plans are measured against it and it is not tuned.
 */
const val CALM_GROUND_MAX = 1.6

/**
 * What lies under the words of one text (or one button label) of one size: the worst contrast that any of its lines has
 * with any color that can lie under it ([worst], from [worstLayer]) against the contrast the words [needed], and the
 * steepest step in the ground under any of its lines ([calm], made by [calmLayer]; 1 and null when no shape or line lies
 * over part of a line). [slot] names the text and [where] the size, as a sentence names them.
 */
internal class WordsGroundMeasure(
    val shape: AspectClass,
    val where: String,
    val slot: String,
    val worst: Double,
    val worstLayer: String,
    val needed: Double,
    val calm: Double,
    val calmLayer: String?
) {

    /** Whether the text is one of the small ones (legal line, subheadline, eyebrow) that the calm ground is asked of. */
    val small: Boolean get() = slot in SMALL_TEXT_SLOTS
}

/** The texts the calm ground is asked of: a pale device behind a headline or a button label is what the references do. */
private val SMALL_TEXT_SLOTS = setOf("legal", "subheadline", "eyebrow")

/** One line of words as it is drawn: the box its glyphs occupy and the color they are drawn in. */
private class WordsLine(
    val box: Box,
    val color: Color
)

/** The lines of one text or label, with the size and weight they are set in. */
private class LaidWords(
    val lines: List<WordsLine>,
    val fontSize: Double,
    val weight: Int
)

/**
 * What lies under the words of every visible text of [document], and of every button label that has no fill of its own,
 * measured on the built document: for each laid line the box the drawer gives it (the drawer's own `place`, from the
 * baselines and widths the renderer measured; the box runs from the font's ascent above the baseline to its descent
 * below it), the colors that can lie under that box ([GroundColors]), and the contrast the words have with the worst of
 * them. A line that an accent colors is judged in the accent color. [renderContext] sets the fonts and the language the
 * words are measured in; [shape] and [where] are carried into the measures.
 */
internal fun wordsGroundMeasures(
    document: CreativeDocument,
    renderContext: RenderContext,
    shape: AspectClass,
    where: String = ""
): List<WordsGroundMeasure> {
    val ground = GroundColors(document, renderContext.tokens)

    return document.layers.withIndex().mapNotNull { (index, layer) ->
        val words = when {
            !layer.visible -> null
            layer is Layer.Text -> textWords(layer, renderContext)
            layer is Layer.Cta && layer.fill == null -> labelWords(layer, renderContext)
            else -> null
        }

        words?.let { measureWords(shape, where, layer.slot ?: layer.id, index, it, ground) }
    }
}

/** [wordsGroundMeasures] in the language [document] was built for, from the brand's [tokens] and [fonts]. */
internal fun wordsGroundMeasures(
    document: CreativeDocument,
    tokens: BrandTokens,
    fonts: FontRegistry,
    shape: AspectClass,
    where: String
): List<WordsGroundMeasure> {
    val locale = document.origin?.locale?.let { Locale.forLanguageTag(it) } ?: Locale.ROOT
    val context = RenderContext(
        tokens = tokens,
        fonts = fonts,
        images = { null },
        locale = locale
    )

    return wordsGroundMeasures(document, context, shape, where)
}

/**
 * The worst of [words], drawn at layer [index]; null when no line has words or there is no ground to judge. A line that
 * has a photograph under it that is not tinted is not judged: geometry cannot certify pixels it has not seen.
 */
private fun measureWords(
    shape: AspectClass,
    where: String,
    slot: String,
    index: Int,
    words: LaidWords,
    ground: GroundColors
): WordsGroundMeasure? {
    val judged = words.lines.mapNotNull { line ->
        val under = ground.under(index, line.box)

        if (under.photograph)
            return@mapNotNull null

        val worst = under.colors.minByOrNull { contrastRatio(line.color, it.color) } ?: return@mapNotNull null

        Triple(contrastRatio(line.color, worst.color), worst.layer, under.steps.maxByOrNull { it.ratio })
    }
    val worst = judged.minByOrNull { it.first } ?: return null
    val steepest = judged.mapNotNull { it.third }.maxByOrNull { it.ratio }

    return WordsGroundMeasure(
        shape = shape,
        where = where,
        slot = slot,
        worst = worst.first,
        worstLayer = worst.second,
        needed = neededContrast(words.fontSize, words.weight),
        calm = steepest?.ratio ?: 1.0,
        calmLayer = steepest?.layer
    )
}

/**
 * The lines of [layer] as the drawer sets them (DrawText.kt): each laid line at the left and baseline `place` gives it. A layer that
 * is turned gives each line as the boxes that cover it turned about the layer's center ([turnedCover]).
 */
private fun textWords(layer: Layer.Text, context: RenderContext): LaidWords {
    val metrics = checkNotNull(measureLayer(layer, context).text)
    val font = context.fonts.resolve(layer.font, context.tokens).font
    val vertical = fontBox(font, metrics.fontSize, layer.letterSpacing)
    val placement = place(
        laid = laidOf(metrics, font),
        box = layerBox(layer),
        lineHeight = layer.lineHeight,
        align = layer.align,
        vertical = layer.verticalAlign,
        font = vertical
    )
    val color = resolveColor(layer.color, context.tokens)
    val accentAt = layer.accent?.takeIf { it.target == AccentTarget.LINE }?.let { accentLineIndex(metrics.lineWidths, it.line) }
    val accent = layer.accent?.let { resolveColor(it.color, context.tokens) }
    val lefts = insetLefts(layer, context, font, metrics, accentAt, placement.lefts)
    val lines = metrics.lineWidths.indices
        .filter { metrics.lineWidths[it] > 0.0 }
        // A line on a plate is judged by the plate's own rule (HeadlineAccent.kt), not against the ground behind the plate.
        .filter { !(it == accentAt && layer.accent?.plate != null) }
        .flatMap { i ->
            val line = Box(
                x = lefts[i],
                y = metrics.baselines[i] - vertical.ascent,
                width = metrics.lineWidths[i],
                height = vertical.ascent + vertical.descent
            )

            val ink = if (i == accentAt && accent != null) accent else color

            // A turned headline is read as the pieces that cover its turned line, so that nothing is judged under a corner of it.
            turnedCover(line, layer).map { piece -> WordsLine(box = piece, color = ink) }
        }

    val word = accent?.let { wordAccentLines(layer, context, font, metrics, placement, vertical, it) }.orEmpty()

    return LaidWords(lines + word, metrics.fontSize, layer.font.weight)
}

/**
 * The word a word accent sets apart, judged in the accent color it is drawn in: the box of its characters on each line that holds them, from the black box of the laid text. A line accent is judged through its whole
 * line ([textWords]); a word accent has no line, so the word is judged here as well as the line it stands in, which is judged in the words' own color as before. A word on a plate is judged by the plate's own rule (HeadlineAccent.kt) and is not read here;
 * nothing is read where the text lays out in other lines than the renderer measured.
 */
private fun wordAccentLines(layer: Layer.Text, context: RenderContext, font: Font, metrics: TextMetrics, placement: Placement, vertical: FontBox, color: Color): List<WordsLine> {
    val accent = layer.accent?.takeIf { it.target != AccentTarget.LINE && it.plate == null } ?: return emptyList()
    val text = applyTransform(layer.text, layer.transform, context.locale)
    val run = wordRunOf(text, accent, null, context) ?: return emptyList()
    val laid = layoutText(text, font, metrics.fontSize, layerBox(layer).width, layer.letterSpacing, null, context.locale, run, 0.0, null, context.fonts.textMemo) ?: return emptyList()

    if (laid.lines.size != metrics.lineWidths.size)
        return emptyList()

    return platePieces(laid, accent, null, run).flatMap { piece ->
        val ink = laid.lines[piece.line].layout.getBlackBoxBounds(piece.from, piece.to).bounds2D
        val box = Box(
            x = placement.lefts[piece.line] + ink.minX,
            y = placement.baselines[piece.line] - vertical.ascent,
            width = ink.width,
            height = vertical.ascent + vertical.descent
        )

        turnedCover(box, layer).map { WordsLine(box = it, color = color) }
    }
}

/**
 * The left edges of the lines of a headline whose accent is on a plate, as the drawer sets them: a line whose plated piece starts it (left
 * alignment) or ends it (right alignment) is moved in by the plate's pad, the others stay flush with the column (render/draw/AccentPlates.kt).
 */
private fun insetLefts(layer: Layer.Text, context: RenderContext, font: Font, metrics: TextMetrics, accentAt: Int?, lefts: List<Double>): List<Double> {
    val accent = layer.accent?.takeIf { it.plate != null } ?: return lefts
    val text = applyTransform(layer.text, layer.transform, context.locale)
    val run = if (accent.target == AccentTarget.LINE) null else wordRunOf(text, accent, null, context)
    val laid = layoutText(
        text, font, metrics.fontSize, layerBox(layer).width, layer.letterSpacing, null, context.locale, run, plateInsetEm(accent), plateLineOf(accent), context.fonts.textMemo
    ) ?: return lefts

    if (laid.lines.size != lefts.size)
        return lefts

    return platedLefts(laid, lefts, platePieces(laid, accent, accentAt, run), layer.align)
}

/** The label of [layer], one line centered in the button's box (DrawCta.kt), on the baseline the renderer measured. */
private fun labelWords(layer: Layer.Cta, context: RenderContext): LaidWords {
    val metrics = checkNotNull(measureLayer(layer, context).text)
    val font = context.fonts.resolve(layer.font, context.tokens).font
    val vertical = fontBox(font, metrics.fontSize, layer.letterSpacing)
    val placement = place(
        laid = laidOf(metrics, font),
        box = layerBox(layer),
        lineHeight = 1.0,
        align = HAlign.CENTER,
        vertical = VAlign.TOP,
        font = vertical
    )
    val line = WordsLine(
        box = Box(
            x = placement.lefts.first(),
            y = metrics.baselines.first() - vertical.ascent,
            width = metrics.lineWidths.first(),
            height = vertical.ascent + vertical.descent
        ),
        color = resolveColor(layer.textColor, context.tokens)
    )

    return LaidWords(listOf(line), metrics.fontSize, layer.font.weight)
}

/**
 * The lines the renderer measured ([metrics]) as the text the drawer's `place` takes: only the widths and the size count
 * to it, so each line carries a blank layout in [font].
 */
private fun laidOf(metrics: TextMetrics, font: Font): LaidOutText {
    val blank = TextLayout(" ", font, textRenderContext)

    return LaidOutText(
        lines = metrics.lineWidths.map { TextLine(blank, it) },
        size = metrics.fontSize,
        wordTooWide = false
    )
}

/**
 * The box of every line of words of every visible text of [document], as the drawer sets it (the box [wordsGroundMeasures] judges
 * the ground under), measured in the language [document] was built for from the brand's [tokens] and [fonts].
 */
internal fun wordLineBoxes(document: CreativeDocument, tokens: BrandTokens, fonts: FontRegistry): List<Box> {
    val locale = document.origin?.locale?.let { Locale.forLanguageTag(it) } ?: Locale.ROOT
    val context = RenderContext(
        tokens = tokens,
        fonts = fonts,
        images = { null },
        locale = locale
    )

    return document.layers.filter { it.visible }.filterIsInstance<Layer.Text>().flatMap { text -> textLineBoxes(text, context) }
}

/** The box of every line of words of [text], as the drawer sets it, in the pieces that cover a turned line: the boxes [wordLineBoxes] gathers, for one text. */
internal fun textLineBoxes(text: Layer.Text, context: RenderContext): List<Box> = textWords(text, context).lines.map { it.box }
