package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.template.plan.direct.law.DEVICE_FLOOR
import java.util.Locale
import kotlin.math.roundToInt

/** [share], a share of the short side, as the notes write it: "22 percent of the short side". */
private fun sideWords(share: Double): String = "${(share * 100).roundToInt()} percent of the short side"

/** The sentence that says a swath of the class [word] leaves out its stroke at [corner]: no place there holds it at [floor] of the short side. */
internal fun strokeOutSentence(word: String, corner: FrameCorner, floor: Double): String =
    "The $word leaves out the stroke of the swath at the ${corner.words} corner: no place at that corner holds it at ${sideWords(floor)}, the least a stroke is drawn at."

/** The sentence that says the class [word] leaves out the dots because the product would take some of them, and dots are drawn whole or not at all. */
internal fun dotsProductSentence(word: String): String = "The $word leaves out the dots: the product would take some of them, and dots are drawn whole or not at all."

/** The sentence that says the class [word] draws the dots at [drawn] and not at [asked]. */
internal fun dotsMovedSentence(word: String, drawn: FrameCorner, asked: FrameCorner): String =
    "The $word draws the dots at the ${drawn.words} corner: at the ${asked.words} corner they would lie on the photograph or meet something."

/** The sentence that says the class [word] leaves out the dots: no corner holds them whole on a ground where they reach [DEVICE_FLOOR]. */
internal fun dotsGroundSentence(word: String): String {
    val floor = "%.2f".format(Locale.ROOT, DEVICE_FLOOR)

    return "The $word leaves out the dots: no corner holds them whole on a ground where they reach $floor to 1, clear of the words, the logo, the badge and the product."
}
