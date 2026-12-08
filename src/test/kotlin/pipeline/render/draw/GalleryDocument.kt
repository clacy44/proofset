package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.CtaIcon
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.GradientStop
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.ImageFit
import io.github.clacy44.creative.pipeline.document.style.LinearFill
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.Shadow
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.document.style.TextFit
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.document.style.VAlign
import io.github.clacy44.creative.pipeline.render.badgeLayer
import io.github.clacy44.creative.pipeline.render.ctaLayer
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.groupLayer
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.render.solid
import io.github.clacy44.creative.pipeline.render.textLayer

private const val WIDTH = 2400
private const val HEIGHT = 3380
private const val MARGIN = 60.0
private const val FRAME = "#B3A793"
private const val CAPTION = "#5C4B3F"

/**
 * One sheet that shows every drawing capability of the renderer, each item with a caption: text (fit, uppercase,
 * spacing, shadow, outline, alignment, bundled families), the CTA presets, the badge shapes, shapes with fills and
 * strokes, images with each mask and a crop, rotation, opacity and a group. The chair looks at the picture this
 * document renders to.
 */
internal fun galleryDocument(): CreativeDocument {
    val layers = mutableListOf<Layer>()
    var counter = 0
    fun id(prefix: String) = "$prefix-${counter++}"

    fun caption(x: Double, y: Double, width: Double, text: String) {
        layers += textLayer(id("cap"), text, x, y, width, 34.0, 23.0, weight = 600, color = CAPTION, maxLines = 1,
            fit = TextFit(14.0, 23.0, 1))
    }
    fun heading(y: Double, text: String) {
        layers += textLayer(
            id("head"),
            text,
            MARGIN,
            y,
            1400.0,
            56.0,
            44.0,
            family = "Outfit",
            weight = 800,
            color = "brand:primary"
        )
        layers += shapeLayer(
            id("rule"),
            ShapeKind.RECT,
            MARGIN,
            y + 58.0,
            WIDTH - 2 * MARGIN,
            3.0,
            solid("brand:accent")
        )
    }
    fun frame(x: Double, y: Double, w: Double, h: Double) {
        layers += shapeLayer(id("frame"), ShapeKind.RECT, x, y, w, h, stroke = Stroke(FRAME, 1.5))
    }

    layers += shapeLayer("sheet", ShapeKind.RECT, 0.0, 0.0, WIDTH.toDouble(), HEIGHT.toDouble(), solid("brand:surface"))
    layers += textLayer(
        "title",
        "Renderer gallery",
        MARGIN,
        36.0,
        1200.0,
        80.0,
        68.0,
        family = "Outfit",
        weight = 800,
        color = "brand:primary"
    )
    layers += textLayer(
        "subtitle",
        "MigaSol tokens: Outfit 800 / 500, espresso, rust, amber, cream. Frames show layer boxes.",
        MARGIN,
        108.0,
        2000.0,
        36.0,
        26.0,
        family = "Outfit",
        weight = 500,
        color = CAPTION
    )

    // ---- Text ----
    var y = 190.0
    heading(y, "Text")
    y += 82.0
    val sample = "Golden mornings start with a warm stack"
    caption(MARGIN, y, 540.0, "auto-fit, small box 240 x 100 (max 3 lines)")
    frame(MARGIN, y + 44, 240.0, 100.0)
    layers += textLayer(
        "fit-small",
        sample,
        MARGIN,
        y + 44,
        240.0,
        100.0,
        56.0,
        family = "Outfit",
        weight = 800,
        color = "brand:ink",
        fit = TextFit(10.0, 56.0, 3),
        lineHeight = 1.0
    )
    caption(640.0, y, 540.0, "auto-fit, large box 520 x 250 (max 3 lines)")
    frame(640.0, y + 44, 520.0, 250.0)
    layers += textLayer(
        "fit-large",
        sample,
        640.0,
        y + 44,
        520.0,
        250.0,
        120.0,
        family = "Outfit",
        weight = 800,
        color = "brand:ink",
        fit = TextFit(10.0, 120.0, 3),
        lineHeight = 1.0
    )
    caption(1220.0, y, 540.0, "uppercase + letter spacing 0.12 / -0.04 / 0.00 / 0.20")
    layers += textLayer(
        "upper",
        "New in Mexico",
        1220.0,
        y + 44,
        540.0,
        50.0,
        34.0,
        family = "Outfit",
        weight = 700,
        color = "brand:secondary",
        transform = TextTransform.UPPERCASE,
        letterSpacing = 0.12
    )
    listOf(-0.04, 0.0, 0.2).forEachIndexed { i, ls ->
        layers += textLayer(
            id("track"),
            "Tracking $ls",
            1220.0,
            y + 100 + i * 56.0,
            540.0,
            50.0,
            40.0,
            family = "Outfit",
            weight = 500,
            color = "brand:ink",
            letterSpacing = ls
        )
    }
    caption(1800.0, y, 540.0, "shadow (6, 6, blur 10) and outline (5 px)")
    layers += shapeLayer(
        "dark-panel",
        ShapeKind.RECT,
        1800.0,
        y + 44,
        540.0,
        250.0,
        solid("brand:primary"),
        cornerRadius = 20.0
    )
    layers += textLayer(
        "shadow",
        "Shadow",
        1830.0,
        y + 62,
        480.0,
        100.0,
        86.0,
        family = "Outfit",
        weight = 800,
        color = "brand:surface",
        shadow = Shadow("#000000", 6.0, 6.0, 10.0, 0.7)
    )
    layers += textLayer(
        "outline",
        "Outline",
        1830.0,
        y + 170,
        480.0,
        100.0,
        86.0,
        family = "Outfit",
        weight = 800,
        color = "brand:primary",
        stroke = Stroke("brand:accent", 5.0)
    )
    y += 330.0
    listOf(HAlign.LEFT to "Left", HAlign.CENTER to "Center", HAlign.RIGHT to "Right").forEachIndexed { i, (align, name) ->
        val x = MARGIN + i * 185.0
        frame(x, y + 44, 170.0, 80.0)
        layers += textLayer(
            id("align"),
            name,
            x,
            y + 44,
            170.0,
            80.0,
            30.0,
            family = "Outfit",
            weight = 700,
            color = "brand:ink",
            align = align,
            verticalAlign = VAlign.MIDDLE
        )
    }
    caption(MARGIN, y, 540.0, "align: left / center / right")
    caption(640.0, y, 540.0, "verticalAlign: top / middle / bottom")
    listOf(VAlign.TOP to "Top", VAlign.MIDDLE to "Middle", VAlign.BOTTOM to "Bottom").forEachIndexed { i, (v, name) ->
        val x = 640.0 + i * 185.0
        frame(x, y + 44, 170.0, 110.0)
        layers += textLayer(
            id("valign"),
            name,
            x,
            y + 44,
            170.0,
            110.0,
            30.0,
            family = "Outfit",
            weight = 700,
            color = "brand:ink",
            align = HAlign.CENTER,
            verticalAlign = v
        )
    }
    caption(1220.0, y, 540.0, "bundled weights: Outfit 500 / 700 / 800, Inter 400 / 900")
    listOf(
        Triple("Outfit", 500, "Outfit 500 Aa"),
        Triple("Outfit", 700, "Outfit 700 Aa"),
        Triple("Outfit", 800, "Outfit 800 Aa"),
        Triple("Inter", 400, "Inter 400 Aa"),
        Triple("Inter", 900, "Inter 900 Aa")
    ).forEachIndexed { i, (family, weight, text) ->
        layers += textLayer(
            id("weight"),
            text,
            1220.0,
            y + 44 + i * 40.0,
            540.0,
            40.0,
            32.0,
            family = family,
            weight = weight,
            color = "brand:ink"
        )
    }
    caption(1800.0, y, 540.0, "Playfair Display 400 / 900, Oswald 500 / 700, accents")
    listOf(
        Triple("Playfair Display", 400, "Playfair 400 Aa"),
        Triple("Playfair Display", 900, "Playfair 900 Aa"),
        Triple("Oswald", 500, "OSWALD 500 AA"),
        Triple("Oswald", 700, "Oswald 700 Aa"),
        Triple("Inter", 600, "Aquí empiezan las buenas mañanas")
    ).forEachIndexed { i, (family, weight, text) ->
        layers += textLayer(
            id("family"),
            text,
            1800.0,
            y + 44 + i * 40.0,
            560.0,
            40.0,
            32.0,
            family = family,
            weight = weight,
            color = "brand:ink"
        )
    }
    y += 270.0

    // ---- CTA presets ----
    heading(y, "CTA presets, without and with the arrow icon")
    y += 82.0
    val accent = solid("brand:accent")
    val primary = solid("brand:primary")
    val ghost = solid("#49271A1A")
    class Preset(
        val name: String,
        val fill: Fill?,
        val text: String,
        val radius: Double,
        val stroke: Stroke?
    )
    val presets = listOf(
        Preset("pill", accent, "brand:onAccent", 42.0, null),
        Preset("pill outline", null, "brand:primary", 42.0, Stroke("brand:primary", 3.0)),
        Preset("rounded", primary, "brand:onPrimary", 16.0, null),
        Preset("square", solid("brand:secondary"), "#FFFFFF", 0.0, null),
        Preset("ghost", ghost, "brand:primary", 42.0, null)
    )
    for ((rowIndex, icon) in listOf(CtaIcon.NONE, CtaIcon.ARROW).withIndex()) {
        presets.forEachIndexed { i, p ->
            val x = MARGIN + i * 468.0
            val top = y + rowIndex * 130.0
            layers += ctaLayer(
                id("cta"),
                "Find a store",
                x,
                top,
                340.0,
                84.0,
                30.0,
                p.fill,
                p.text,
                p.radius,
                icon = icon,
                stroke = p.stroke,
                hug = false
            )
            caption(x, top + 90.0, 430.0, "${p.name}, " + if (icon == CtaIcon.NONE) "no icon" else "arrow icon")
        }
    }
    val extra = y + 260.0
    layers += ctaLayer(
        "cta-chevron",
        "Shop now",
        MARGIN,
        extra,
        340.0,
        84.0,
        30.0,
        accent,
        "brand:onAccent",
        42.0,
        icon = CtaIcon.CHEVRON
    )
    caption(MARGIN, extra + 90.0, 430.0, "pill, chevron icon")
    layers += ctaLayer(
        "cta-shadow",
        "With shadow",
        528.0,
        extra,
        340.0,
        84.0,
        30.0,
        primary,
        "brand:onPrimary",
        42.0,
        icon = CtaIcon.ARROW,
        shadow = Shadow("#000000", 0.0, 8.0, 14.0, 0.35)
    )
    caption(528.0, extra + 90.0, 430.0, "pill + soft shadow")
    layers += ctaLayer(
        "cta-gradient",
        "Gradient",
        996.0,
        extra,
        340.0,
        84.0,
        30.0,
        LinearFill(0.0, listOf(GradientStop(0.0, "brand:accent"), GradientStop(1.0, "brand:secondary"))),
        "#FFFFFF",
        42.0,
        icon = CtaIcon.ARROW
    )
    caption(996.0, extra + 90.0, 430.0, "pill, gradient fill")
    layers += ctaLayer(
        "cta-fixed",
        "A long label shrinks to fit",
        1464.0,
        extra,
        340.0,
        84.0,
        30.0,
        primary,
        "brand:onPrimary",
        42.0,
        icon = CtaIcon.ARROW,
        paddingX = 30.0
    )
    caption(1464.0, extra + 90.0, 430.0, "fixed box: label shrinks (hug off)")
    layers += ctaLayer(
        "cta-upper",
        "Order now",
        1932.0,
        extra,
        340.0,
        84.0,
        30.0,
        accent,
        "brand:onAccent",
        8.0,
        transform = TextTransform.UPPERCASE,
        icon = CtaIcon.CHEVRON
    )
    caption(1932.0, extra + 90.0, 430.0, "uppercase label, radius 8")
    y += 440.0

    // ---- Badges ----
    heading(y, "Promotional badges")
    y += 82.0
    layers += badgeLayer(
        "badge-circle",
        BadgeShape.CIRCLE,
        listOf("Save", "20%"),
        80.0,
        y,
        230.0,
        230.0,
        90.0,
        accent,
        "brand:onAccent",
        rotation = -8.0
    )
    caption(MARGIN, y + 250.0, 400.0, "circle, rotation -8")
    layers += badgeLayer(
        "badge-burst",
        BadgeShape.BURST,
        listOf("New", "in store"),
        520.0,
        y - 10.0,
        260.0,
        260.0,
        90.0,
        primary,
        "brand:onPrimary",
        stroke = Stroke("brand:accent", 5.0)
    )
    caption(520.0, y + 250.0, 400.0, "burst, accent stroke")
    layers += badgeLayer(
        "badge-ribbon",
        BadgeShape.RIBBON,
        listOf("Limited", "edition"),
        1000.0,
        y + 20.0,
        440.0,
        160.0,
        70.0,
        solid("brand:secondary"),
        "#FFFFFF"
    )
    caption(1000.0, y + 250.0, 440.0, "ribbon")
    layers += badgeLayer("badge-pill", BadgeShape.PILL, listOf("Only", "today"), 1600.0, y + 20.0, 400.0, 160.0, 70.0,
        LinearFill(0.0, listOf(GradientStop(0.0, "brand:accent"), GradientStop(1.0, "brand:secondary"))), "#FFFFFF")
    caption(1600.0, y + 250.0, 440.0, "pill, gradient fill")
    layers += badgeLayer(
        "badge-three",
        BadgeShape.CIRCLE,
        listOf("3", "for", "2"),
        2110.0,
        y,
        230.0,
        230.0,
        90.0,
        solid("brand:surface"),
        "brand:primary",
        stroke = Stroke("brand:primary", 6.0)
    )
    caption(2110.0, y + 250.0, 260.0, "circle, three lines")
    y += 320.0

    // ---- Shapes ----
    heading(y, "Shapes: fills and strokes")
    y += 82.0
    val gradient = LinearFill(135.0, listOf(GradientStop(0.0, "brand:accent"), GradientStop(1.0, "brand:secondary")))
    val vertical = LinearFill(
        90.0,
        listOf(
            GradientStop(0.0, "brand:surface"),
            GradientStop(0.5, "brand:accent"),
            GradientStop(1.0, "brand:primary")
        )
    )
    val diagonal = listOf(Point(0.0, 0.0), Point(1.0, 0.0), Point(0.72, 1.0), Point(0.0, 1.0))
    val hexagon = listOf(
        Point(0.25, 0.0),
        Point(0.75, 0.0),
        Point(1.0, 0.5),
        Point(0.75, 1.0),
        Point(0.25, 1.0),
        Point(0.0, 0.5)
    )
    class ShapeCell(
        val name: String,
        val kind: ShapeKind,
        val fill: Fill?,
        val stroke: Stroke?,
        val radius: Double = 0.0,
        val points: List<Point> = emptyList()
    )
    val shapeCells = listOf(
        ShapeCell("rectangle, radius 36, solid", ShapeKind.RECT, primary, null, 36.0),
        ShapeCell("rectangle, gradient 135, stroke 8", ShapeKind.RECT, gradient, Stroke("brand:primary", 8.0), 12.0),
        ShapeCell("ellipse, solid, stroke 8", ShapeKind.ELLIPSE, solid("brand:secondary"), Stroke("brand:accent", 8.0)),
        ShapeCell("ellipse, vertical gradient, 3 stops", ShapeKind.ELLIPSE, vertical, null),
        ShapeCell("polygon: diagonal panel", ShapeKind.POLYGON, primary, null, points = diagonal),
        ShapeCell(
            "polygon: hexagon, gradient, stroke",
            ShapeKind.POLYGON,
            gradient,
            Stroke("brand:primary", 6.0),
            points = hexagon
        ),
        ShapeCell("ARCH, solid", ShapeKind.ARCH, solid("brand:secondary"), null),
        ShapeCell("ARCH, gradient, stroke 8", ShapeKind.ARCH, vertical, Stroke("brand:primary", 8.0))
    )
    shapeCells.forEachIndexed { i, cell ->
        val x = MARGIN + (i % 4) * 585.0
        val top = y + (i / 4) * 300.0
        val w = if (cell.kind == ShapeKind.ARCH) 240.0 else 360.0
        layers += shapeLayer(id("shape"), cell.kind, x, top, w, 220.0, cell.fill, cell.stroke, cell.radius, cell.points)
        caption(x, top + 232.0, 560.0, cell.name)
    }
    y += 620.0

    // ---- Images ----
    heading(y, "Images: masks and crop")
    y += 82.0
    class ImageCell(
        val name: String,
        val asset: String,
        val mask: Mask?,
        val crop: Crop = Crop(),
        val fit: ImageFit = ImageFit.COVER,
        val stroke: Stroke? = null
    )
    val imageCells = listOf(
        ImageCell("no mask (cover)", "scene", null),
        ImageCell("rounded rectangle, radius 48", "scene", Mask(ShapeKind.RECT, 48.0)),
        ImageCell("ellipse", "scene", Mask(ShapeKind.ELLIPSE), stroke = Stroke("brand:accent", 6.0)),
        ImageCell("ARCH, stroke", "scene", Mask(ShapeKind.ARCH), stroke = Stroke("brand:primary", 6.0)),
        ImageCell("crop: zoom 2.5 at the bottle", "scene", Mask(ShapeKind.RECT, 48.0), Crop(0.42, 0.66, 2.5)),
        ImageCell("contain (whole picture)", "pack", null, fit = ImageFit.CONTAIN)
    )
    imageCells.forEachIndexed { i, cell ->
        val x = MARGIN + i * 390.0
        if (cell.fit == ImageFit.CONTAIN) layers += shapeLayer(
            id("under"),
            ShapeKind.RECT,
            x,
            y,
            360.0,
            300.0,
            solid("#D8CDBB")
        )
        layers += imageLayer(id("image"), cell.asset, x, y, 360.0, 300.0, cell.mask, cell.crop, cell.fit, cell.stroke)
        caption(x, y + 312.0, 380.0, cell.name)
    }
    y += 400.0

    // ---- Transforms ----
    heading(y, "Rotation, opacity and group")
    y += 82.0
    layers += textLayer(
        "rot-text",
        "Rotated 8",
        MARGIN + 20,
        y + 70.0,
        320.0,
        70.0,
        56.0,
        family = "Outfit",
        weight = 800,
        color = "brand:primary",
        rotation = 8.0
    )
    caption(MARGIN, y + 250.0, 380.0, "text, rotation 8")
    layers += shapeLayer(
        "rot-rect",
        ShapeKind.RECT,
        480.0,
        y + 30.0,
        240.0,
        150.0,
        gradient,
        Stroke("brand:primary", 6.0),
        20.0,
        rotation = 20.0
    )
    caption(450.0, y + 250.0, 380.0, "shape, rotation 20")
    layers += imageLayer(
        "rot-image",
        "scene",
        860.0,
        y + 10.0,
        260.0,
        200.0,
        Mask(ShapeKind.RECT, 30.0),
        rotation = -6.0,
        stroke = Stroke("brand:accent", 5.0)
    )
    caption(840.0, y + 250.0, 380.0, "image + mask, rotation -6")
    layers += shapeLayer("opacity-band", ShapeKind.RECT, 1230.0, y, 380.0, 220.0, solid("brand:primary"))
    listOf(1.0, 0.6, 0.25).forEachIndexed { i, o ->
        layers += shapeLayer(
            id("opacity"),
            ShapeKind.ELLIPSE,
            1250.0 + i * 120.0,
            y + 50.0,
            110.0,
            110.0,
            solid("brand:accent"),
            opacity = o
        )
    }
    caption(1230.0, y + 250.0, 380.0, "opacity 1.0 / 0.6 / 0.25")
    layers += groupLayer("gallery-group", 1700.0, y, 280.0, 220.0, opacity = 0.5)
    listOf(
        Triple(1700.0, 40.0, "brand:primary"),
        Triple(1790.0, 0.0, "brand:accent"),
        Triple(1850.0, 70.0, "brand:secondary")
    ).forEach { (cx, dy, color) ->
        layers += shapeLayer(id("member"), ShapeKind.ELLIPSE, cx, y + dy, 140.0, 140.0, solid(color)).copy(
            groupId = "gallery-group"
        )
    }
    caption(1700.0, y + 250.0, 420.0, "group of 3, group opacity 0.5")
    layers += ctaLayer(
        "rot-cta",
        "Rotated CTA",
        2090.0,
        y + 70.0,
        270.0,
        76.0,
        26.0,
        primary,
        "brand:onPrimary",
        38.0,
        icon = CtaIcon.ARROW
    ).copy(rotation = -6.0)
    caption(2060.0, y + 250.0, 330.0, "CTA, rotation -6")

    return doc(WIDTH, HEIGHT, *layers.toTypedArray())
}
