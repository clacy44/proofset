package io.github.clacy44.creative.pipeline.document

import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.LinearFill
import io.github.clacy44.creative.pipeline.document.style.Shadow
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.SolidFill
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.document.style.ToneMode

private val colorPattern = Regex(
    "#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?|brand:(primary|secondary|accent|surface|ink|onPrimary|onAccent)"
)

internal fun MutableList<String>.checkColor(where: String, ref: ColorRef) {
    if (!colorPattern.matches(ref)) {
        add("$where: color \"$ref\" must be #RRGGBB, #RRGGBBAA or brand:primary, secondary, accent, surface, ink, onPrimary or onAccent")
    }
}

private fun MutableList<String>.range(where: String, what: String, value: Double, min: Double, max: Double) {
    if (!value.isFinite() || value < min || value > max) add("$where: $what must be $min to $max, but is $value")
}

private fun MutableList<String>.positive(where: String, what: String, value: Double) {
    if (!value.isFinite() || value <= 0) add("$where: $what must be more than 0, but is $value")
}

private fun MutableList<String>.nonNegative(where: String, what: String, value: Double) {
    if (!value.isFinite() || value < 0) add("$where: $what must be 0 or more, but is $value")
}

private fun MutableList<String>.checkStroke(where: String, stroke: Stroke?) {
    stroke ?: return
    checkColor("$where stroke", stroke.color)
    nonNegative(where, "stroke width", stroke.width)
}

private fun MutableList<String>.checkTone(where: String, tone: ImageTone) {
    if (tone.amount !in 0..100) add("$where: tone amount must be 0 to 100, but is ${tone.amount}")
    if (tone.mode == ToneMode.TINTED && tone.tint == null) add("$where: a tinted tone needs a tint color")
    tone.tint?.let { checkColor("$where tone tint", it) }
}

private fun MutableList<String>.checkShadow(where: String, shadow: Shadow?) {
    shadow ?: return
    checkColor("$where shadow", shadow.color)
    nonNegative(where, "shadow blur", shadow.blur)
    range(where, "shadow opacity", shadow.opacity, 0.0, 1.0)
}

private fun MutableList<String>.checkFill(where: String, fill: Fill?) {
    when (fill) {
        null -> {}
        is SolidFill -> checkColor("$where fill", fill.color)
        is LinearFill -> {
            if (fill.stops.size !in 2..8) add("$where: a gradient needs 2 to 8 stops, but has ${fill.stops.size}")
            if (!fill.angle.isFinite()) add("$where: gradient angle must be a number")
            fill.stops.forEachIndexed { i, stop ->
                checkColor("$where gradient stop ${i + 1}", stop.color)
                range(where, "gradient stop ${i + 1} offset", stop.offset, 0.0, 1.0)
                range(where, "gradient stop ${i + 1} opacity", stop.opacity, 0.0, 1.0)
                if (i > 0 && stop.offset < fill.stops[i - 1].offset) add("$where: gradient stop offsets must ascend")
            }
        }
    }
}

private fun MutableList<String>.checkPoints(where: String, shape: ShapeKind, points: List<Point>) {
    if (shape != ShapeKind.POLYGON) return
    if (points.size !in 3..16) add("$where: a polygon needs 3 to 16 points, but has ${points.size}")
    if (points.any { !it.x.isFinite() || !it.y.isFinite() || it.x !in 0.0..1.0 || it.y !in 0.0..1.0 }) {
        add("$where: polygon points are relative to the box and must be 0 to 1")
    }
}

private fun MutableList<String>.checkFont(where: String, font: FontRef) {
    if (font.family.isBlank()) add("$where: font family must not be blank")
    if (font.weight !in 1..1000) add("$where: font weight must be 1 to 1000, but is ${font.weight}")
}

private fun MutableList<String>.checkLength(
    where: String,
    what: String,
    text: String,
    max: Int,
    oneLine: Boolean = false
) {
    if (text.isEmpty() || text.length > max) add("$where: $what must be 1 to $max characters, but has ${text.length}")
    if (oneLine && text.contains('\n')) add("$where: $what must be one line")
}

/** Problems with one layer: the common box, opacity and rotation, then whatever its own type adds. */
internal fun MutableList<String>.checkLayer(layer: Layer) {
    val w = "layer \"${layer.id}\""
    if (!layer.x.isFinite() || !layer.y.isFinite()) add("$w: x and y must be numbers")
    positive(w, "width", layer.width)
    positive(w, "height", layer.height)
    range(w, "opacity", layer.opacity, 0.0, 1.0)
    if (!layer.rotation.isFinite() || layer.rotation <= -180.0 || layer.rotation > 180.0) {
        add("$w: rotation must be above -180 and at most 180 degrees, but is ${layer.rotation}")
    }
    when (layer) {
        is TextLayer -> {
            checkLength(w, "text", layer.text, 500)
            checkFont(w, layer.font)
            positive(w, "fontSize", layer.fontSize)
            positive(w, "lineHeight", layer.lineHeight)
            range(w, "letterSpacing", layer.letterSpacing, -0.1, 0.5)
            checkColor(w, layer.color)
            layer.fit?.let {
                positive(w, "fit.minSize", it.minSize)
                if (it.maxSize < it.minSize) add(
                    "$w: fit.maxSize ${it.maxSize} must not be below fit.minSize ${it.minSize}"
                )
                if (it.maxLines < 1) add("$w: fit.maxLines must be 1 or more, but is ${it.maxLines}")
            }
            if (layer.maxLines != null && layer.maxLines < 1) add(
                "$w: maxLines must be 1 or more, but is ${layer.maxLines}"
            )
            checkShadow(w, layer.shadow)
            checkStroke("$w outline", layer.outline)
            layer.accent?.let { checkColor("$w accent", it.color) }
        }
        is ShapeLayer -> {
            nonNegative(w, "cornerRadius", layer.cornerRadius)
            checkPoints(w, layer.shape, layer.points)
            checkFill(w, layer.fill)
            checkStroke(w, layer.stroke)
        }
        is ImageLayer -> {
            if (layer.asset.isBlank()) add("$w: asset must not be blank")
            range(w, "crop focusX", layer.crop.focusX, 0.0, 1.0)
            range(w, "crop focusY", layer.crop.focusY, 0.0, 1.0)
            range(w, "crop zoom", layer.crop.zoom, 1.0, 8.0)
            layer.mask?.let {
                nonNegative(w, "mask cornerRadius", it.cornerRadius)
                checkPoints("$w mask", it.shape, it.points)
            }
            checkStroke(w, layer.stroke)
            checkShadow(w, layer.shadow)
            checkTone(w, layer.tone)
        }
        is LogoLayer -> if (layer.asset != null && layer.asset.isBlank()) add("$w: asset must not be blank when set")
        is CtaLayer -> {
            checkLength(w, "text", layer.text, 40, oneLine = true)
            checkFont(w, layer.font)
            positive(w, "fontSize", layer.fontSize)
            checkColor(w, layer.textColor)
            checkFill(w, layer.fill)
            checkStroke(w, layer.stroke)
            nonNegative(w, "cornerRadius", layer.cornerRadius)
            nonNegative(w, "paddingX", layer.paddingX)
            nonNegative(w, "paddingY", layer.paddingY)
            range(w, "letterSpacing", layer.letterSpacing, -0.1, 0.5)
            checkShadow(w, layer.shadow)
        }
        is BadgeLayer -> {
            if (layer.lines.size !in 1..3) add("$w: a badge has 1 to 3 lines, but has ${layer.lines.size}")
            layer.lines.forEachIndexed { i, line -> checkLength(w, "badge line ${i + 1}", line, 24) }
            checkFont(w, layer.font)
            positive(w, "fontSize", layer.fontSize)
            checkColor(w, layer.textColor)
            checkFill(w, layer.fill)
            checkStroke(w, layer.stroke)
        }
        is GroupLayer -> {}
    }
}
