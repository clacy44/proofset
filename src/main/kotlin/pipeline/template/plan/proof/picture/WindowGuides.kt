package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.coverSource
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.layoutFormatOf
import io.github.clacy44.creative.pipeline.template.plan.fit.smallestWindowSentence
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

/** The whole percents of a photograph's width and height that a subject box spans: its first and its last. */
private class SubjectSpan(
    val left: Int,
    val right: Int,
    val top: Int,
    val bottom: Int
)

private fun Frac.span() = SubjectSpan(
    left = floor(x * 100).toInt(),
    right = ceil((x + w) * 100).toInt(),
    top = floor(y * 100).toInt(),
    bottom = ceil((y + h) * 100).toInt()
)

/** What the studio found in the photograph, as one sentence for the request. */
fun pictureFactSentence(facts: PictureFacts): String {
    val subject = facts.subject
    val ground = facts.ground

    if (facts.located && subject != null) {
        val span = subject.span()

        return "It is a scene; the product spans ${span.left} to ${span.right} percent of the width and " +
            "${span.top} to ${span.bottom} percent of the height of the photograph. " +
            "Keep all of it in view, and put no panel, gradient or words over it; " +
            "the studio moves the photograph inside your window to help, but cannot move your panels."
    }

    if (facts.kind == PictureKind.PRODUCT && subject != null) {
        val span = subject.span()

        return "It is a product on its own backdrop, which rule 9 treats as a pack shot: the product spans " +
            "${span.left}% to ${span.right}% of the photograph's width and " +
            "${span.top}% to ${span.bottom}% of its height. " +
            "The window may cut the backdrop around it, never the product; " +
            "draw no panel, fade or line over the product, and keep the badge, the logo and the words off it."
    }

    if (facts.kind != PictureKind.PACK_SHOT || subject == null || ground == null) {
        return "It is a scene; the studio found no single product in it."
    }

    val tone = if (luminance(ground) > 0.4) "light" else "dark"
    val hex = "#%02X%02X%02X".format(ground.red, ground.green, ground.blue)
    val span = subject.span()

    return "It is a pack shot: the product stands on a plain $tone ground ($hex) and spans " +
        "${span.left}% to ${span.right}% of the photograph's width and " +
        "${span.top}% to ${span.bottom}% of its height."
}

/** The artboard a shape is guided on: the width over the height of the first preset of that shape. */
internal fun nominalAspect(shape: AspectClass): Double {
    val preset = builtInFormats().first { aspectClassOf(it) == shape }

    return preset.width.toDouble() / preset.height
}

/**
 * The window shapes, as cells of width over cells of height, in which a window of [shape] at zoom 100 and focus center
 * keeps all of a pack shot's (or a product on its own backdrop's) product in view with the margin of
 * [PICTURE_MIN_MARGIN] in every size of [formats] that has [shape] at once: found by trying every window from 2 to 12
 * cells each way and taking the least and the greatest ratio that does, to two decimals, inward. Null for a scene and
 * for a product no window can keep whole.
 */
fun windowGuide(
    facts: PictureFacts,
    shape: AspectClass,
    formats: List<Format> = builtInFormats()
): ClosedFloatingPointRange<Double>? {
    if (!facts.measured) return null

    val subject = facts.subject ?: return null
    val aspects = formats
        .filter { layoutClassOf(it) == shape }
        .map { layoutFormatOf(it).let { laidOut -> laidOut.width.toDouble() / laidOut.height } }
        .ifEmpty { listOf(nominalAspect(shape)) }
    val keeps = (2..GRID)
        .flatMap { w -> (2..GRID).map { h -> w to h } }
        .filter { (w, h) ->
            aspects.all { aspect ->
                val window = Box(
                    x = 0.0,
                    y = 0.0,
                    width = w * aspect,
                    height = h.toDouble()
                )
                val source = coverSource(
                    iw = facts.width.toDouble(),
                    ih = facts.height.toDouble(),
                    box = window,
                    crop = Crop()
                )
                val drawn = drawnSubject(facts, subject, window, source)
                val roomX = PICTURE_MIN_MARGIN * window.width
                val roomY = PICTURE_MIN_MARGIN * window.height
                drawn.x >= window.x + roomX && drawn.y >= window.y + roomY &&
                    drawn.x + drawn.width <= window.x + window.width - roomX &&
                    drawn.y + drawn.height <= window.y + window.height - roomY
            }
        }
        .map { (w, h) -> w.toDouble() / h }
    if (keeps.isEmpty()) return null

    val low = ceil(keeps.min() * 100) / 100
    val high = floor(keeps.max() * 100) / 100

    return low..high
}

/**
 * For each shape in which a window can keep the pack shot's product whole, two sentences: the window shapes that keep
 * it whole, and the smallest window that draws it at the size floor ([smallestWindowSentence]); none for a scene.
 */
fun windowGuides(facts: PictureFacts, formats: List<Format> = builtInFormats()): List<String> =
    planShapes.flatMap { shape ->
        val range = windowGuide(facts, shape, formats) ?: return@flatMap emptyList()
        listOfNotNull(rangeSentence(shape, range), smallestWindowSentence(facts, shape, formats))
    }

private fun rangeSentence(shape: AspectClass, range: ClosedFloatingPointRange<Double>): String {
    val low = "%.2f".format(Locale.ROOT, range.start)
    val high = "%.2f".format(Locale.ROOT, range.endInclusive)

    return "${shape.word}: a window keeps all of the product in view when its width in cells divided by " +
        "its height in cells is between $low and $high."
}

/**
 * For a repair after a refusal at the picture stage: the range sentence ([windowGuide]) of every shape that one of
 * [problems] names (each begins with its shape's word), for every pack shot or product on its own backdrop among
 * [pictures], worked out over every size of [formats]; the sentence of a campaign with several of them begins with the
 * name of the product it is about.
 */
fun windowRangeSentences(
    pictures: List<LabeledFacts>,
    problems: List<String>,
    formats: List<Format> = builtInFormats()
): List<String> {
    val shapes = planShapes.filter { shape -> problems.any { it.startsWith(shape.word + " ") } }
    val measured = pictures.filter { it.facts.measured }

    return measured.flatMap { picture ->
        shapes.mapNotNull { shape ->
            val sentence = windowGuide(picture.facts, shape, formats)?.let { rangeSentence(shape, it) }
            sentence?.let { if (measured.size == 1) it else "${picture.label}: $it" }
        }
    }
}
