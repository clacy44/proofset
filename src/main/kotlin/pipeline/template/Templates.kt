package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.MAX_POLYGON_POINTS
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.checkColor
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.seam.seamProblems
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private val templateJson = Json { ignoreUnknownKeys = false }
private val templateIdPattern = Regex("[a-z0-9]+(-[a-z0-9]+)*")

/** The text slots a stack item may name, in the order a column reads. */
internal val stackSlots = listOf("eyebrow", "headline", "subheadline", "cta", "legal")

// Layer ids the engine uses itself; a decoration shape may not take one.
private val reservedSlots = setOf("background", "hero", "backdrop", "product", "logo", "badge") + stackSlots

/**
 * The ids of the templates under resources/templates/, in the order the studio lists them. A jar cannot list its own
 * folder, so adding a template means adding its file and its id here.
 */
val builtInTemplateIds: List<String> = listOf(
    "diagonal",
    "orbit",
    "arch",
    "fullbleed",
    "quiet-arcs",
    "swiss-grid",
    "poster-type",
    "gallery-mat",
    "mid-band",
    "quarter-disc",
    "ticket-stub",
    "bottom-shelf"
)

private val builtIn: List<Template> by lazy {
    builtInTemplateIds.map { id ->
        val stream = Template::class.java.getResourceAsStream("/templates/$id.json")
        val text = stream?.use { String(it.readAllBytes(), Charsets.UTF_8) }
            ?: error("template file templates/$id.json is missing from the pipeline's resources")

        decodeTemplate(text).also { template ->
            val problems = templateProblems(template)
            val valid = template.id == id && problems.isEmpty()
            check(valid) { "template $id is not valid: " + problems.joinToString("; ") }
        }
    }
}

/** The twelve built-in designs, decoded and checked once. */
fun builtInTemplates(): List<Template> = builtIn

fun builtInTemplate(id: String): Template? = builtIn.firstOrNull { it.id == id }

/** Decodes a template file; unknown keys are an error, as everywhere. Throws [SerializationException] for bad input. */
fun decodeTemplate(text: String): Template = templateJson.decodeFromString(Template.serializer(), text)

/** Every problem with [template] as a sentence; an empty list means the layout engine can use it. */
fun templateProblems(template: Template): List<String> = buildList {
    if (!templateIdPattern.matches(template.id))
        add("template id \"${template.id}\" must be lowercase letters and digits joined by single hyphens")

    if (template.name.isBlank())
        add("template \"${template.id}\" needs a name")

    val missing = AspectClass.entries.filter { it !in template.layouts }
    missing.forEach { add("template \"${template.id}\" has no layout for ${it.name.lowercase()}") }
    template.layouts.forEach { (aspectClass, layout) ->
        addAll(classProblems("${template.id}/${aspectClass.name.lowercase()}", layout))
    }
    template.story?.let { addAll(classProblems("${template.id}/story", it)) }
}

private fun MutableList<String>.length(where: String, text: String) {
    lengthProblem(text)?.let { add("$where: $it") }
}

/**
 * The numbers of a template other than lengths. The ranges are the ones a document accepts
 * (document/LayerValidation.kt) where it has one, and otherwise a few times what the built-in templates use: line
 * height 0.98 to 1.3, at most 5 lines, weights 400 to 800, a turn of -8 degrees.
 */
private fun MutableList<String>.number(where: String, what: String, value: Double, min: Double, max: Double) {
    if (!value.isFinite() || value < min || value > max)
        add("$where: $what must be $min to $max")
}

private const val MAX_SHAPES = 32 // the built-ins have 2 to 3
private const val MAX_STACKS = 8 // the built-ins have 1 to 3
private const val MAX_LINES = 20 // the built-ins have 1 to 5
private const val MAX_ASPECT = 100.0 // the built-ins use 1
// of the banner's width: the smallest and largest share a bannerPicture may name
private const val MIN_BANNER_SHARE = 0.1
private const val MAX_BANNER_SHARE = 0.6

private fun MutableList<String>.box(where: String, box: BoxSpec) {
    length("$where x", box.x)
    length("$where y", box.y)
    length("$where w", box.w)
    length("$where h", box.h)

    if (box.aspect != null && !(box.aspect > 0.0 && box.aspect <= MAX_ASPECT))
        add("$where: aspect must be more than 0 and at most $MAX_ASPECT")
}

/** Whether this point of a polygon is not a finite position in the unit square the points are relative to. */
private fun Point.isOutsideUnitSquare(): Boolean = !x.isFinite() || !y.isFinite() || x !in 0.0..1.0 || y !in 0.0..1.0

private fun classProblems(where: String, layout: ClassLayout): List<String> = buildList {
    checkColor("$where background", layout.background)
    val used = mutableSetOf<String>()

    if (layout.shapes.size > MAX_SHAPES)
        add("$where: at most $MAX_SHAPES decoration shapes")

    if (layout.stacks.size > MAX_STACKS)
        add("$where: at most $MAX_STACKS text columns")

    addAll(seamProblems(where, layout.seam, layout.shapes.size))

    layout.shapes.forEach { shape ->
        val at = "$where shape \"${shape.slot}\""

        if (shape.slot in reservedSlots || !used.add(shape.slot))
            add("$at: the slot name is reserved or used twice")

        box(at, shape.box)
        shape.cornerRadius?.let { length("$at cornerRadius", it) }

        val fill = shape.fill

        if (fill != null && (fill.color == null) == (fill.gradient == null))
            add("$at: a fill needs exactly one of color and gradient")

        fill?.color?.let { checkColor(at, it) }
        fill?.gradient?.let { gradient ->
            if (gradient.stops.size !in 2..8)
                add("$at: a gradient needs 2 to 8 stops")

            number(
                where = at,
                what = "gradient angle",
                value = gradient.angle,
                min = -360.0,
                max = 360.0
            )
            gradient.stops.forEachIndexed { i, stop ->
                checkColor(at, stop.color)
                number(
                    where = at,
                    what = "gradient stop ${i + 1} offset",
                    value = stop.offset,
                    min = 0.0,
                    max = 1.0
                )
                number(
                    where = at,
                    what = "gradient stop ${i + 1} opacity",
                    value = stop.opacity,
                    min = 0.0,
                    max = 1.0
                )

                if (i > 0 && stop.offset < gradient.stops[i - 1].offset)
                    add("$at: gradient stop offsets must ascend")
            }
        }
        shape.stroke?.let {
            checkColor(at, it.color)
            length("$at stroke", it.width)
        }

        if (shape.shape == ShapeKind.POLYGON && shape.points.size !in 3..MAX_POLYGON_POINTS)
            add("$at: a polygon needs 3 to $MAX_POLYGON_POINTS points")

        shape.points.forEach { point ->
            if (point.isOutsideUnitSquare())
                add("$at: polygon points are relative to the box and must be 0 to 1")
        }

        if (shape.opacity !in 0.0..1.0)
            add("$at: opacity must be 0 to 1")
    }

    layout.hero?.let { hero ->
        box("$where hero", hero.box)
        number(
            where = "$where hero",
            what = "focusX",
            value = hero.focusX,
            min = 0.0,
            max = 1.0
        )
        number(
            where = "$where hero",
            what = "focusY",
            value = hero.focusY,
            min = 0.0,
            max = 1.0
        )
        number(
            where = "$where hero",
            what = "zoom",
            value = hero.zoom,
            min = 1.0,
            max = 8.0
        )
        hero.mask?.let { mask ->
            number(
                where = "$where hero mask",
                what = "cornerRadius",
                value = mask.cornerRadius,
                min = 0.0,
                max = MAX_PIXEL_TERM
            )

            if (mask.shape == ShapeKind.POLYGON && mask.points.size !in 3..MAX_POLYGON_POINTS)
                add("$where hero mask: a polygon needs 3 to $MAX_POLYGON_POINTS points")

            if (mask.points.any { it.isOutsideUnitSquare() })
                add("$where hero mask: polygon points are relative to the box and must be 0 to 1")
        }
        hero.stroke?.let {
            checkColor("$where hero", it.color)
            length("$where hero stroke", it.width)
        }

        if (hero.tone.amount !in 0..100)
            add("$where hero: the tone's amount must be 0 to 100")

        if (hero.tone.mode == ToneMode.TINTED && hero.tone.tint == null)
            add("$where hero: a tinted tone needs a tint color")

        hero.tone.tint?.let { checkColor("$where hero tone", it) }
    }

    box("$where logo", layout.logo)

    layout.bannerPicture?.let { picture ->
        val finite = picture.minShare.isFinite() && picture.maxShare.isFinite()
        val inRange = picture.minShare in MIN_BANNER_SHARE..MAX_BANNER_SHARE && picture.maxShare in MIN_BANNER_SHARE..MAX_BANNER_SHARE

        if (!finite || !inRange)
            add("$where bannerPicture: the shares must be $MIN_BANNER_SHARE to $MAX_BANNER_SHARE")
        else if (picture.minShare > picture.maxShare)
            add("$where bannerPicture: the smallest share must not be more than the largest")
    }

    layout.badge?.let { badge ->
        box("$where badge", badge.box)
        length("$where badge maxSize", badge.maxSize)
        number(
            where = "$where badge",
            what = "rotation",
            value = badge.rotation,
            min = -180.0,
            max = 180.0
        )

        if (badge.weight !in 1..1000)
            add("$where badge: weight must be 1 to 1000")

        checkColor("$where badge", badge.fill)
        checkColor("$where badge", badge.textColor)
    }

    val slots = mutableSetOf<String>()
    layout.stacks.forEach { stack ->
        box("$where stack \"${stack.id}\"", stack.box)
        stack.items.forEach { item ->
            val at = "$where stack \"${stack.id}\" ${item.slot}"

            if (item.slot !in stackSlots)
                add("$at: unknown slot; use one of ${stackSlots.joinToString()}")
            else if (!slots.add(item.slot))
                add("$at: a slot appears in at most one stack")

            length("$at gapBefore", item.gapBefore)
            length("$at maxSize", item.style.maxSize)
            length("$at minSize", item.style.minSize)
            checkColor(at, item.style.color)
            item.style.accent?.let { accent ->
                if (item.slot != "headline")
                    add("$at: only the headline may carry an accent")

                if (accent.colors.isEmpty())
                    add("$at accent: at least one color is needed")

                accent.colors.forEach { checkColor("$at accent", it) }
                checkColor("$at accent ground", accent.on)
            }

            if (item.style.tilt && item.slot != "headline")
                add("$at: only the headline may tilt")

            if (item.style.maxLines !in 1..MAX_LINES)
                add("$at: maxLines must be 1 to $MAX_LINES")

            if (item.style.weight !in 1..1000)
                add("$at: weight must be 1 to 1000")

            number(
                where = at,
                what = "lineHeight",
                value = item.style.lineHeight,
                min = 0.5,
                max = 3.0
            )
            number(
                where = at,
                what = "letterSpacing",
                value = item.style.letterSpacing,
                min = -0.1,
                max = 0.5
            )

            val cta = item.cta

            if (item.slot == "cta" && cta == null)
                add("$at: a cta item needs a cta style")

            cta?.let {
                checkColor(at, it.fill)
                checkColor(at, it.textColor)

                if (it.radius != "pill" && it.radius != "circle")
                    length("$at radius", it.radius)

                length("$at padX", it.padX)
                length("$at padY", it.padY)
            }
        }
    }

    val unknown = layout.dropOrder.filter { it !in stackSlots && it != "badge" }
    unknown.forEach { add("$where: dropOrder names \"$it\", which is not a slot") }
}
