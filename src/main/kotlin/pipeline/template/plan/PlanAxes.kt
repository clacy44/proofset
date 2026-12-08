package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.format.AspectClass

/**
 * The two axes on which the candidates of one request are made to differ besides their family and the colour under
 * their words. The motif is the decoration the design repeats; the ground is how the photograph lies on the page. The
 * words of each are the sets of the contract of the decoration words: a plan is checked against the motif and the
 * ground of the concept it answers by [axisProblems]. The first five motifs are made of shapes; screen, ticket, rays
 * and print are made of the texture marks (PlanMarks.kt), which every motif may use as texture and which never make a
 * plan refused.
 */
enum class PlanMotif(val word: String) {
    BANDS("bands"),
    TRIANGLES("triangles"),
    ROUNDS("rounds"),
    FRAMES("frames"),
    QUIET("quiet"),
    SCREEN("screen"),
    TICKET("ticket"),
    RAYS("rays"),
    PRINT("print"),
}

enum class PlanGround(val word: String) {
    FLAT("flat"),
    TINTED("tinted"),
    FADED("faded"),
    SPLIT("split"),
    WINDOWED("windowed"),
}

private val cornerWords = setOf(
    PanelShape.CORNER_TOP_LEFT,
    PanelShape.CORNER_TOP_RIGHT,
    PanelShape.CORNER_BOTTOM_LEFT,
    PanelShape.CORNER_BOTTOM_RIGHT
)

/**
 * The panel words of each motif. A rect, a rounded rectangle, a fade and a tint belong to none; the corner words belong
 * to the bands and to the triangles, and rule to the rays and to the print. The leans and the chevrons are the bands'
 * too.
 */
private val motifWords: Map<PlanMotif, Set<PanelShape>> = mapOf(
    PlanMotif.BANDS to setOf(
        PanelShape.BAND_UP,
        PanelShape.BAND_DOWN,
        PanelShape.BAND_UP_OUTLINE,
        PanelShape.BAND_DOWN_OUTLINE,
        PanelShape.SLANT_UP,
        PanelShape.SLANT_DOWN,
        PanelShape.LEAN_RIGHT,
        PanelShape.LEAN_LEFT,
        PanelShape.CHEVRONS
    ) + cornerWords,
    PlanMotif.TRIANGLES to setOf(PanelShape.TRIANGLE, PanelShape.TRIANGLE_OUTLINE) + cornerWords,
    PlanMotif.ROUNDS to setOf(PanelShape.ELLIPSE, PanelShape.CIRCLE, PanelShape.RING, PanelShape.ARCS, PanelShape.ARCH),
    PlanMotif.FRAMES to setOf(PanelShape.RECT_OUTLINE, PanelShape.ROUNDED_OUTLINE),
    PlanMotif.QUIET to emptySet(),
    PlanMotif.SCREEN to setOf(PanelShape.DOTS, PanelShape.HATCH, PanelShape.BRUSH),
    PlanMotif.TICKET to setOf(PanelShape.PERFORATION, PanelShape.BARCODE),
    PlanMotif.RAYS to setOf(PanelShape.RAYS, PanelShape.RULE),
    PlanMotif.PRINT to setOf(PanelShape.CORNER_MARKS, PanelShape.RULE)
)

/**
 * The motif each family takes first, then the others, so that a request of candidates takes a motif no earlier
 * candidate has. The four motifs of texture marks stand where the family can carry them: the diagonal's screen and
 * rays, the arch's print, the orbit's rays and ticket, the full-bleed's ticket and screen.
 */
internal val motifPreference = mapOf(
    PlanType.ARCH to listOf(
        PlanMotif.ROUNDS,
        PlanMotif.PRINT,
        PlanMotif.FRAMES,
        PlanMotif.QUIET,
        PlanMotif.TRIANGLES,
        PlanMotif.TICKET,
        PlanMotif.RAYS,
        PlanMotif.SCREEN,
        PlanMotif.BANDS
    ),
    PlanType.DIAGONAL to listOf(
        PlanMotif.BANDS,
        PlanMotif.SCREEN,
        PlanMotif.TRIANGLES,
        PlanMotif.RAYS,
        PlanMotif.FRAMES,
        PlanMotif.QUIET,
        PlanMotif.PRINT,
        PlanMotif.TICKET,
        PlanMotif.ROUNDS
    ),
    PlanType.ORBIT to listOf(
        PlanMotif.ROUNDS,
        PlanMotif.RAYS,
        PlanMotif.TRIANGLES,
        PlanMotif.TICKET,
        PlanMotif.FRAMES,
        PlanMotif.QUIET,
        PlanMotif.PRINT,
        PlanMotif.SCREEN,
        PlanMotif.BANDS
    ),
    PlanType.FULLBLEED to listOf(
        PlanMotif.TRIANGLES,
        PlanMotif.TICKET,
        PlanMotif.BANDS,
        PlanMotif.SCREEN,
        PlanMotif.QUIET,
        PlanMotif.FRAMES,
        PlanMotif.PRINT,
        PlanMotif.RAYS,
        PlanMotif.ROUNDS
    )
)

/** The motifs made of texture marks: a round of three candidates offers at least one of them (see [conceptsFor]). */
internal val textureMotifs: Set<PlanMotif> = setOf(PlanMotif.SCREEN, PlanMotif.TICKET, PlanMotif.RAYS, PlanMotif.PRINT)

/** The ground each family takes first, then the others. A candidate whose campaign has no photograph is given flat. */
internal val groundPreference = mapOf(
    PlanType.ARCH to listOf(PlanGround.WINDOWED, PlanGround.FLAT, PlanGround.SPLIT, PlanGround.TINTED, PlanGround.FADED),
    PlanType.DIAGONAL to listOf(PlanGround.SPLIT, PlanGround.TINTED, PlanGround.FLAT, PlanGround.FADED, PlanGround.WINDOWED),
    PlanType.ORBIT to listOf(PlanGround.WINDOWED, PlanGround.FLAT, PlanGround.TINTED, PlanGround.SPLIT, PlanGround.FADED),
    PlanType.FULLBLEED to listOf(PlanGround.FADED, PlanGround.TINTED, PlanGround.SPLIT, PlanGround.FLAT, PlanGround.WINDOWED)
)

/**
 * The grounds a family can be asked for without contradicting itself: the arch is a window, so its photograph is never
 * most of the page; the orbit is a round window; the diagonal's block of colour needs room beside the photograph; the
 * full-bleed's photograph covers most of the page, so it is never a flat or windowed ground. A concept takes its ground
 * from the family's preference list restricted to these, so that the direction the studio checks ([directionProblems])
 * can be met together with the family.
 */
internal val groundsOfFamily = mapOf(
    PlanType.ARCH to setOf(PlanGround.WINDOWED, PlanGround.FLAT),
    PlanType.DIAGONAL to setOf(PlanGround.SPLIT, PlanGround.FLAT),
    PlanType.ORBIT to setOf(PlanGround.WINDOWED, PlanGround.FLAT),
    PlanType.FULLBLEED to setOf(PlanGround.FADED, PlanGround.TINTED, PlanGround.SPLIT)
)

/**
 * The grounds the studio's worked plan of a family meets in square, portrait and landscape, and so the grounds the
 * studio checks ([directionProblems]). A ground outside this set is told to the candidate and not checked, because the
 * worked plan shown to that candidate does not have it, and a candidate must not be refused for copying the level of
 * finish it was shown.
 */
internal val checkedGroundsOfFamily = mapOf(
    PlanType.ARCH to setOf(PlanGround.WINDOWED, PlanGround.FLAT),
    PlanType.ORBIT to setOf(PlanGround.WINDOWED, PlanGround.FLAT),
    PlanType.DIAGONAL to setOf(PlanGround.FLAT),
    PlanType.FULLBLEED to emptySet()
)

/** Whether the studio checks the ground of [concept]: it has one, and the worked plan of its family meets it. */
internal fun groundIsChecked(concept: PlanConcept): Boolean = concept.ground?.let { it in checkedGroundsOfFamily.getValue(concept.family) } == true

private val windowMasks = listOf(PictureMask.ARCH, PictureMask.ARCH_OUTLINED, PictureMask.CIRCLE, PictureMask.CIRCLE_OUTLINED, PictureMask.ELLIPSE, PictureMask.FRAMED)

/**
 * The shapes in which two panels of the motif are asked for (one panel in each of the other two, and one panel or the
 * framed mask for the frames).
 */
private val roomyShapes = listOf(AspectClass.SQUARE, AspectClass.PORTRAIT, AspectClass.LANDSCAPE)

private const val ARTBOARD_CELLS = GRID * GRID

/** A photograph of a flat ground covers at most half of the artboard, in cells. */
private const val FLAT_MAX_CELLS = ARTBOARD_CELLS / 2

/** The photograph of a tinted or faded ground covers at least 100 of the 144 cells. */
private const val LARGE_PICTURE_CELLS = 100

private fun Area.cellsOnArtboard(): Int = maxOf(0, minOf(x + w, GRID) - maxOf(x, 0)) * maxOf(0, minOf(y + h, GRID) - maxOf(y, 0))

private fun Area.sharedCells(other: Area): Int =
    maxOf(0, minOf(x + w, other.x + other.w, GRID) - maxOf(x, other.x, 0)) * maxOf(0, minOf(y + h, other.y + other.h, GRID) - maxOf(y, other.y, 0))

private fun Area.contains(other: Area) = x <= other.x && y <= other.y && x + w >= other.x + other.w && y + h >= other.y + other.h

private fun motifsOf(shape: PanelShape): Set<PlanMotif> = motifWords.filterValues { shape in it }.keys

/** The panel words of a motif, in the order of the plan language. */
internal fun wordsOfMotif(motif: PlanMotif): List<String> = PanelShape.entries
    .filter { it in motifWords.getValue(motif) }
    .map { it.word }

/**
 * The panel words of a motif that are not texture marks, in the order of the plan language: the marks go with every
 * motif, so no motif leaves another's out.
 */
private fun shapeWordsOfMotif(motif: PlanMotif): List<String> = PanelShape.entries
    .filter { it in motifWords.getValue(motif) && !it.isMark }
    .map { it.word }

private fun PictureMask.maskWord(): String = when (this) {
    PictureMask.NONE -> "none"
    PictureMask.ELLIPSE -> "ellipse"
    PictureMask.ARCH -> "arch"
    PictureMask.ARCH_OUTLINED -> "archOutlined"
    PictureMask.CIRCLE -> "circle"
    PictureMask.CIRCLE_OUTLINED -> "circleOutlined"
    PictureMask.FRAMED -> "framed"
}

/** What the model is told of a motif, in plain words, with the motif's own words. */
internal fun motifSentence(motif: PlanMotif): String = when (motif) {
    PlanMotif.QUIET -> "quiet: use none of " + (PlanMotif.entries - PlanMotif.QUIET).flatMap { shapeWordsOfMotif(it) }.distinct().joinToString(", ") +
        ", and not the framed picture mask; rect, rounded, fades, tints and texture marks are fine."
    PlanMotif.FRAMES -> "frames: use at least one of ${wordsOfMotif(motif).joinToString(", ")} or the framed picture mask in every shape, and none of the words of another motif but texture marks. ${motifIdea.getValue(motif)}"
    else -> "${motif.word}: use at least two of ${wordsOfMotif(motif).joinToString(", ")} in each of square, portrait and landscape and at least one in tall and skyscraper, and none of the words of another motif but texture marks. ${motifIdea.getValue(motif)}"
}

/**
 * How a designer uses each motif: one sentence the model reads after the motif's words, so that the decoration is laid
 * out and not only present.
 */
private val motifIdea = mapOf(
    PlanMotif.BANDS to "Lay them as ribbons: a wide one and a thin one side by side in two colours, running off the edges of the artboard; leans stand a ribbon up and chevrons add a row of arrow heads.",
    PlanMotif.TRIANGLES to "Put triangles of colour in opposite corners of the artboard and one or two thin triangle outlines behind the edge of the picture.",
    PlanMotif.ROUNDS to "Repeat circles at three sizes: a ring or arcs running off a corner of the artboard, and small dots that echo the picture's window.",
    PlanMotif.FRAMES to "Offset a thin outline from the picture's window by one cell, or frame the picture like a print with a panel behind it for a shadow.",
    PlanMotif.SCREEN to "Lay a halftone of dots in one corner of the ground and hatch along one edge, behind the picture, for example $SCREEN_EXAMPLE.",
    PlanMotif.TICKET to "Run a perforation down the line between the words and the picture and put a barcode in a free corner, for example $TICKET_EXAMPLE.",
    PlanMotif.RAYS to "Fan rays up from behind the picture's window and draw one thin rule across the ground, for example $RAYS_EXAMPLE.",
    PlanMotif.PRINT to "Mark the page like a print: corner marks round the picture's window and a thin rule beside the words, for example $PRINT_EXAMPLE."
)

private const val SCREEN_EXAMPLE = "{\"shape\":\"dots\",\"area\":{\"x\":8,\"y\":0,\"w\":4,\"h\":3},\"color\":\"secondary\",\"opacity\":100,\"overPicture\":false}"
private const val TICKET_EXAMPLE = "{\"shape\":\"perforation\",\"area\":{\"x\":6,\"y\":0,\"w\":1,\"h\":12},\"color\":\"secondary\",\"opacity\":100,\"overPicture\":false}"
private const val RAYS_EXAMPLE = "{\"shape\":\"rays\",\"area\":{\"x\":4,\"y\":2,\"w\":8,\"h\":6},\"color\":\"accent\",\"opacity\":100,\"overPicture\":false}"
private const val PRINT_EXAMPLE = "{\"shape\":\"cornerMarks\",\"area\":{\"x\":6,\"y\":1,\"w\":6,\"h\":10},\"color\":\"secondary\",\"opacity\":100,\"overPicture\":false}"

/** What the model is told of a ground, in plain words. */
internal fun groundSentence(ground: PlanGround): String = when (ground) {
    PlanGround.FLAT -> "flat: the photograph covers at most half of the artboard, in square, portrait and landscape."
    PlanGround.TINTED -> "tinted: the photograph covers $LARGE_PICTURE_CELLS or more of the $ARTBOARD_CELLS cells, and a rect panel over it at opacity $MIN_OPACITY to ${MIN_COVER_OPACITY - 1} lies on at least half of it, or its tone is \"tinted\", in square, portrait and landscape."
    PlanGround.FADED -> "faded: the photograph covers $LARGE_PICTURE_CELLS or more of the $ARTBOARD_CELLS cells, and a fade over it holds the text area, in square, portrait and landscape."
    PlanGround.SPLIT -> "split: the photograph spans the full height or the full width of the artboard and covers 40 to 70 percent of it, and the words sit on the background or on an opaque panel, in square, portrait and landscape."
    PlanGround.WINDOWED -> "windowed: the photograph is in a window with a mask of ${windowMasks.joinToString(", ") { it.maskWord() }}, and the words sit on the background, in square, portrait and landscape."
}

/** The first of [preference] that no earlier candidate has taken, or the first of all when every one is taken. */
internal fun <T> firstFree(preference: List<T>, taken: Collection<T>): T = preference.firstOrNull { it !in taken } ?: preference.first()

/**
 * Why [plan] does not show the motif and the ground of [concept]: the sentences, each naming the shape and the axis,
 * empty when it does or when the concept asks for neither. The motif is checked in all five shapes, the ground in
 * square, portrait and landscape.
 */
internal fun axisProblems(plan: LayoutPlan, concept: PlanConcept): List<String> = buildList {
    concept.motif?.let { motif -> for (shape in planShapes) plan.layouts[shape]?.let { addAll(motifProblems(shape, it, motif)) } }
    concept.ground?.let { ground -> for (shape in roomyShapes) plan.layouts[shape]?.let { addAll(groundProblems(shape, it, ground)) } }
}

/**
 * Why [plan] ignores the composition direction [concept] gave it: the sentences, empty when it follows it, when the
 * concept asks for no ground or when its ground is not one the studio checks ([groundIsChecked]); only a checked ground
 * is refused. This is the part of [axisProblems] that is cheap and certain, and it is what the studio refuses a plan
 * for. The ground is checked in square, portrait and landscape by the facts its sentence states in numbers, and with
 * room: whether the photograph is clearly small or clearly large ([DIRECTION_FLAT_MAX_CELLS],
 * [DIRECTION_LARGE_MIN_CELLS]), whether it spans a side, whether it has a window mask. Whether a tint, a fade or a
 * words' panel is there, and what share of the page a split photograph takes, are left to [axisProblems]. The motif is
 * not checked: the recorded good answers of the studio and its finished designs mix the decoration of several motifs,
 * and a decoration that is a little off is no reason to refuse a design and ask again.
 */
fun directionProblems(plan: LayoutPlan, concept: PlanConcept): List<String> =
    concept.ground?.takeIf { groundIsChecked(concept) }?.let { groundDirectionProblems(plan, it) } ?: emptyList()

/**
 * Why [plan] does not have [ground] in square, portrait and landscape, by the cheap and certain facts of
 * [directionProblems]; empty when it has it.
 */
internal fun groundDirectionProblems(plan: LayoutPlan, ground: PlanGround): List<String> = buildList {
    for (shape in roomyShapes) plan.layouts[shape]?.let { addAll(groundDirection(shape, it, ground)) }
}

/**
 * The most cells of 144 the photograph of a flat ground may cover before the studio refuses the plan: three fifths of
 * the artboard. The sentence of the ground says half (72), and the studio's own recorded good answers, made for other
 * grounds, draw a photograph of 84 cells in the portrait shape; a plan is refused only when it is clearly not flat.
 */
private const val DIRECTION_FLAT_MAX_CELLS = ARTBOARD_CELLS * 3 / 5

/**
 * The fewest cells the photograph of a tinted or faded ground may cover before the studio refuses the plan: half of the
 * artboard. The sentence of the ground says 100; a plan is refused only when it is clearly not large.
 */
private const val DIRECTION_LARGE_MIN_CELLS = ARTBOARD_CELLS / 2

/**
 * What the studio refuses a plan for, in one shape, against [ground]: the size of the photograph for the flat, tinted
 * and faded grounds, and the span and the window mask as [groundBasics] has them.
 */
private fun groundDirection(shape: AspectClass, layout: ShapeLayout, ground: PlanGround): List<String> = buildList {
    val cells = layout.picture?.area?.cellsOnArtboard() ?: 0
    val where = groundWhere(shape)
    val own = groundOwn(ground)
    when (ground) {
        PlanGround.FLAT -> if (cells > DIRECTION_FLAT_MAX_CELLS) add("$where: $own; the photograph covers $cells of $ARTBOARD_CELLS cells; this ground asks for at most $FLAT_MAX_CELLS, and the studio refuses above $DIRECTION_FLAT_MAX_CELLS")
        PlanGround.TINTED, PlanGround.FADED -> if (cells < DIRECTION_LARGE_MIN_CELLS) add("$where: $own; the photograph covers $cells of $ARTBOARD_CELLS cells; this ground asks for $LARGE_PICTURE_CELLS or more, and the studio refuses below $DIRECTION_LARGE_MIN_CELLS")
        else if (ground == PlanGround.FADED && layout.picture?.tone == PictureTone.TINTED) add("$where: $own; the photograph is toned \"tinted\", which is the tinted ground, and a faded one asks for a fade")
        PlanGround.SPLIT, PlanGround.WINDOWED -> addAll(groundBasics(shape, layout, ground))
    }
}

private fun motifProblems(shape: AspectClass, layout: ShapeLayout, motif: PlanMotif): List<String> = buildList {
    val where = "${shape.word} motif"
    val own = layout.panels.count { motif in motifsOf(it.shape) } + if (motif == PlanMotif.FRAMES && layout.picture?.mask == PictureMask.FRAMED) 1 else 0
    val needed = when {
        motif == PlanMotif.QUIET -> 0
        motif == PlanMotif.FRAMES || shape !in roomyShapes -> 1
        else -> 2
    }
    if (own < needed) {
        add("$where: this candidate's motif is ${motif.word}; the layout has $own of its panels and needs at least $needed; use ${wordsOfMotif(motif).joinToString(", ")}${if (motif == PlanMotif.FRAMES) " or the framed picture mask" else ""}")
    }
    layout.panels.forEachIndexed { i, panel ->
        val belongs = motifsOf(panel.shape)
        if (belongs.isNotEmpty() && motif !in belongs && !panel.shape.isMark) {
            add("$where: panel ${i + 1} is a ${panel.shape.word}, a word of ${belongs.joinToString(" and ") { it.word }}; this candidate's motif is ${motif.word}, so leave it out")
        }
    }
    if (motif == PlanMotif.QUIET && layout.picture?.mask == PictureMask.FRAMED) {
        add(
            "$where: the picture mask is framed, a word of frames; this candidate's motif is quiet, so use another mask"
        )
    }
}

private fun groundProblems(shape: AspectClass, layout: ShapeLayout, ground: PlanGround): List<String> = groundBasics(shape, layout, ground) + groundExtras(shape, layout, ground)

/** The words a ground is told by: the shape's word, and the sentence that says whose ground it is. */
private fun groundWhere(shape: AspectClass) = "${shape.word} ground"

private fun groundOwn(ground: PlanGround) = "this candidate's ground is ${ground.word}"

/**
 * What a plan must show to be of [ground] at all, in one shape: how large the photograph is, whether it spans a side,
 * whether it has a window. These are the facts the sentence of the ground states in numbers, and each is a count or a
 * comparison of areas, so a plan that fails one has not the ground, whatever else it does.
 */
private fun groundBasics(shape: AspectClass, layout: ShapeLayout, ground: PlanGround): List<String> = buildList {
    val where = groundWhere(shape)
    val own = groundOwn(ground)
    val picture = layout.picture
    val cells = picture?.area?.cellsOnArtboard() ?: 0
    when (ground) {
        PlanGround.FLAT -> if (cells > FLAT_MAX_CELLS) add("$where: $own; the photograph covers $cells of $ARTBOARD_CELLS cells and at most $FLAT_MAX_CELLS are allowed")
        PlanGround.TINTED, PlanGround.FADED -> if (cells < LARGE_PICTURE_CELLS) add("$where: $own; the photograph covers $cells of $ARTBOARD_CELLS cells and at least $LARGE_PICTURE_CELLS are needed")
        PlanGround.SPLIT -> {
            val spans = picture != null && ((picture.area.y <= 0 && picture.area.y + picture.area.h >= GRID) || (picture.area.x <= 0 && picture.area.x + picture.area.w >= GRID))
            if (!spans) add(
                "$where: $own; the photograph does not span the full height or the full width of the artboard"
            )
        }
        PlanGround.WINDOWED -> if (picture == null || picture.mask !in windowMasks) add("$where: $own; the photograph needs a window with a mask of ${windowMasks.joinToString(", ") { it.maskWord() }}")
    }
}

/**
 * What else the sentence of a ground asks for in one shape: the tint, the fade, the share of the page, what the words
 * sit on.
 */
private fun groundExtras(shape: AspectClass, layout: ShapeLayout, ground: PlanGround): List<String> = buildList {
    val where = groundWhere(shape)
    val own = groundOwn(ground)
    val picture = layout.picture
    val cells = picture?.area?.cellsOnArtboard() ?: 0
    val under = underArea(shape.word, "text area", layout, layout.text.area)
    when (ground) {
        PlanGround.FLAT -> {}
        PlanGround.TINTED -> {
            // The photograph itself may be toned in the background colour ("tone": "tinted"): no panel then lies over
            // it, so none can cover the product.
            val tint = picture != null && (picture.tone == PictureTone.TINTED ||
                layout.panels.any { it.shape == PanelShape.RECT && it.overPicture && it.opacity in MIN_OPACITY until MIN_COVER_OPACITY && it.area.sharedCells(picture.area) * 2 >= cells })
            if (!tint) add("$where: $own; no rect panel over the picture at opacity $MIN_OPACITY to ${MIN_COVER_OPACITY - 1} lies on at least half of it")
        }
        PlanGround.FADED -> {
            val fade = layout.panels.any { it.shape.isFade && it.overPicture && it.area.contains(layout.text.area) }
            if (!fade) add("$where: $own; no fade over the picture holds the text area")
        }
        PlanGround.SPLIT -> {
            if (cells * 100 < 40 * ARTBOARD_CELLS || cells * 100 > 70 * ARTBOARD_CELLS) add(
                "$where: $own; the photograph covers $cells of $ARTBOARD_CELLS cells and 40 to 70 percent are needed"
            )
            if (under !is UnderColour) add(
                "$where: $own; the words must sit on the background or on an opaque panel and not on the photograph"
            )
        }
        PlanGround.WINDOWED -> if (under !is UnderColour || under.role != layout.background) add(
            "$where: $own; the words must sit on the background"
        )
    }
}
