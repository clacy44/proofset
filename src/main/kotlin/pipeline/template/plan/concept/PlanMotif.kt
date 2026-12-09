package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.rules.axisProblems

/**
 * The two axes on which the candidates of one request are made to differ besides their family and the color under
 * their words. The motif is the decoration the design repeats; the ground is how the photograph lies on the page. The
 * words of each are the sets of the contract of the decoration words: a plan is checked against the motif and the
 * ground of the concept it answers by [axisProblems]. The first five motifs are made of shapes; screen, ticket, rays
 * and print are made of the texture marks (MarkPatterns.kt), which every motif may use as texture and which never make
 * a plan refused.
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
    PRINT("print")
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

internal fun motifsOf(shape: PanelShape): Set<PlanMotif> = motifWords.filterValues { shape in it }.keys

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

internal fun PictureMask.maskWord(): String = when (this) {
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
    PlanMotif.QUIET -> {
        val others = (PlanMotif.entries - PlanMotif.QUIET).flatMap { shapeWordsOfMotif(it) }.distinct()

        "quiet: use none of " + others.joinToString(", ") +
            ", and not the framed picture mask; rect, rounded, fades, tints and texture marks are fine."
    }
    PlanMotif.FRAMES -> {
        "frames: use at least one of ${wordsOfMotif(motif).joinToString(", ")} or the framed picture mask in every " +
            "shape, and none of the words of another motif but texture marks. ${motifIdea.getValue(motif)}"
    }
    else -> {
        "${motif.word}: use at least two of ${wordsOfMotif(motif).joinToString(", ")} in each of square, portrait " +
            "and landscape and at least one in tall and skyscraper, and none of the words of another motif but " +
            "texture marks. ${motifIdea.getValue(motif)}"
    }
}

/**
 * How a designer uses each motif: one sentence the model reads after the motif's words, so that the decoration is laid
 * out and not only present.
 */
private val motifIdea = mapOf(
    PlanMotif.BANDS to "Lay them as ribbons: a wide one and a thin one side by side in two colors, running off the " +
        "edges of the artboard; leans stand a ribbon up and chevrons add a row of arrow heads.",
    PlanMotif.TRIANGLES to "Put triangles of color in opposite corners of the artboard and one or two thin triangle " +
        "outlines behind the edge of the picture.",
    PlanMotif.ROUNDS to "Repeat circles at three sizes: a ring or arcs running off a corner of the artboard, and " +
        "small dots that echo the picture's window.",
    PlanMotif.FRAMES to "Offset a thin outline from the picture's window by one cell, or frame the picture like a " +
        "print with a panel behind it for a shadow.",
    PlanMotif.SCREEN to "Lay a halftone of dots in one corner of the ground and hatch along one edge, behind the " +
        "picture, for example $SCREEN_EXAMPLE.",
    PlanMotif.TICKET to "Run a perforation down the line between the words and the picture and put a barcode in a " +
        "free corner, for example $TICKET_EXAMPLE.",
    PlanMotif.RAYS to "Fan rays up from behind the picture's window and draw one thin rule across the ground, for " +
        "example $RAYS_EXAMPLE.",
    PlanMotif.PRINT to "Mark the page like a print: corner marks round the picture's window and a thin rule beside " +
        "the words, for example $PRINT_EXAMPLE."
)

private const val SCREEN_EXAMPLE = "{\"shape\":\"dots\",\"area\":{\"x\":8,\"y\":0,\"w\":4,\"h\":3}," +
    "\"color\":\"secondary\",\"opacity\":100,\"overPicture\":false}"
private const val TICKET_EXAMPLE = "{\"shape\":\"perforation\",\"area\":{\"x\":6,\"y\":0,\"w\":1,\"h\":12}," +
    "\"color\":\"secondary\",\"opacity\":100,\"overPicture\":false}"
private const val RAYS_EXAMPLE = "{\"shape\":\"rays\",\"area\":{\"x\":4,\"y\":2,\"w\":8,\"h\":6}," +
    "\"color\":\"accent\",\"opacity\":100,\"overPicture\":false}"
private const val PRINT_EXAMPLE = "{\"shape\":\"cornerMarks\",\"area\":{\"x\":6,\"y\":1,\"w\":6,\"h\":10}," +
    "\"color\":\"secondary\",\"opacity\":100,\"overPicture\":false}"
