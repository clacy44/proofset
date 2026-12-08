package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.GroupLayer
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.CtaIcon
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.ImageFit
import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.Shadow
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.SolidFill
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.document.style.TextFit
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.document.style.VAlign

// Short builders for tests and the gallery: every layer property that matters has a parameter, the rest takes the
// default.

internal fun solid(color: String): Fill = SolidFill(color)

internal fun doc(width: Int, height: Int, vararg layers: Layer, background: String? = null) =
    CreativeDocument(
        artboard = Artboard(width, height, background, Insets(0.0, 0.0, 0.0, 0.0)),
        layers = layers.toList()
    )

internal fun textLayer(
    id: String,
    text: String,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    size: Double,
    family: String = "Inter",
    weight: Int = 400,
    color: String = "#000000",
    fit: TextFit? = null,
    lineHeight: Double = 1.15,
    letterSpacing: Double = 0.0,
    align: HAlign = HAlign.LEFT,
    verticalAlign: VAlign = VAlign.TOP,
    transform: TextTransform = TextTransform.NONE,
    maxLines: Int? = null,
    shadow: Shadow? = null,
    stroke: Stroke? = null,
    rotation: Double = 0.0,
    opacity: Double = 1.0,
    groupId: String? = null,
    visible: Boolean = true
) = TextLayer(
    id = id,
    name = id,
    x = x,
    y = y,
    width = width,
    height = height,
    text = text,
    font = FontRef(family, weight),
    fontSize = size,
    fit = fit,
    lineHeight = lineHeight,
    letterSpacing = letterSpacing,
    align = align,
    verticalAlign = verticalAlign,
    color = color,
    transform = transform,
    maxLines = maxLines,
    shadow = shadow,
    outline = stroke,
    rotation = rotation,
    opacity = opacity,
    groupId = groupId,
    visible = visible
)

internal fun shapeLayer(
    id: String,
    shape: ShapeKind,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    fill: Fill? = null,
    stroke: Stroke? = null,
    cornerRadius: Double = 0.0,
    points: List<Point> = emptyList(),
    rotation: Double = 0.0,
    opacity: Double = 1.0,
    groupId: String? = null
) = ShapeLayer(
    id = id,
    name = id,
    x = x,
    y = y,
    width = width,
    height = height,
    shape = shape,
    cornerRadius = cornerRadius,
    points = points,
    fill = fill,
    stroke = stroke,
    rotation = rotation,
    opacity = opacity,
    groupId = groupId
)

internal fun imageLayer(
    id: String,
    asset: String,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    mask: Mask? = null,
    crop: Crop = Crop(),
    fit: ImageFit = ImageFit.COVER,
    stroke: Stroke? = null,
    rotation: Double = 0.0,
    opacity: Double = 1.0,
    shadow: Shadow? = null,
    tone: ImageTone = ImageTone()
) = ImageLayer(
    id = id,
    name = id,
    x = x,
    y = y,
    width = width,
    height = height,
    asset = asset,
    fit = fit,
    crop = crop,
    mask = mask,
    stroke = stroke,
    rotation = rotation,
    opacity = opacity,
    shadow = shadow,
    tone = tone
)

internal fun ctaLayer(
    id: String,
    text: String,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    size: Double,
    fill: Fill?,
    textColor: String,
    cornerRadius: Double,
    icon: CtaIcon = CtaIcon.NONE,
    stroke: Stroke? = null,
    hug: Boolean = false,
    weight: Int = 700,
    family: String = "Outfit",
    paddingX: Double = size * 1.4,
    shadow: Shadow? = null,
    transform: TextTransform = TextTransform.NONE
) = CtaLayer(
    id = id,
    name = id,
    x = x,
    y = y,
    width = width,
    height = height,
    text = text,
    font = FontRef(family, weight),
    fontSize = size,
    textColor = textColor,
    fill = fill,
    stroke = stroke,
    cornerRadius = cornerRadius,
    paddingX = paddingX,
    paddingY = size * 0.7,
    icon = icon,
    hug = hug,
    shadow = shadow,
    transform = transform
)

internal fun badgeLayer(
    id: String,
    shape: BadgeShape,
    lines: List<String>,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    size: Double,
    fill: Fill,
    textColor: String,
    stroke: Stroke? = null,
    rotation: Double = 0.0,
    family: String = "Outfit",
    weight: Int = 800
) = BadgeLayer(
    id = id,
    name = id,
    x = x,
    y = y,
    width = width,
    height = height,
    shape = shape,
    lines = lines,
    font = FontRef(family, weight),
    fontSize = size,
    textColor = textColor,
    fill = fill,
    stroke = stroke,
    rotation = rotation
)

internal fun groupLayer(
    id: String,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    opacity: Double = 1.0,
    visible: Boolean = true
) =
    GroupLayer(id = id, name = id, x = x, y = y, width = width, height = height, opacity = opacity, visible = visible)
