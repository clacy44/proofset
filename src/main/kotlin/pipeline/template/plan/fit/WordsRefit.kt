package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsReading
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign

/** A window laid anew that shows every known product whole, and how much of its target the headline of its class reaches. */
internal class Laid(
    val window: RelaidWindow,
    val reach: Double,
    val size: Int
)


/** What a mend adds when the block of words was set in the middle of its room and the sizes of the class are measured to stand so ([middleHolds]). */
internal const val MIDDLE_SENTENCE = " The words stand in the middle of the rows between the window and the legal line, so that the free rows are shared above and below them."


/**
 * The share of its target the smallest headline of [shape] reaches in [readings], as the fit of the words reads it (LawWords.kt); a
 * banner has no readings (its words do not decide it) and reaches all it can.
 */
internal fun reachOf(readings: List<WordsReading>, shape: AspectClass): Double = readings
    .filter { it.ceiling > 0.0 && it.headline > 0.0 }
    .minOfOrNull { it.headline / it.target(shape) } ?: Double.MAX_VALUE


/**
 * [relaid] with its block of words in the middle of its room, or null when it stays: the relay made the window smaller than the
 * plan's own ([own]), the law set the block at the foot (or, mirrored, the head) of its room, and the words at their largest leave more than
 * a row free in it ([readings], the stack's height in twelfths of the artboard). The free rows are then shared above and below the block, so
 * that they differ by a row at most; the room is the words' area, which stops above the legal line, so the legal line stays where the law
 * sets it. A class the laws laid is never changed here: only a class the relay laid anew.
 */
internal fun wordsInTheMiddle(relaid: ShapeLayout, own: ShapeLayout, readings: List<WordsReading>): ShapeLayout? {
    val window = relaid.picture?.area
    val was = own.picture?.area
    val stack = readings.maxOfOrNull { it.rows }

    if (window == null || was == null || stack == null || window.w * window.h >= was.w * was.h)
        return null

    val text = relaid.text

    if (text.valign == TextValign.MIDDLE || text.area.h - stack <= 1.0)
        return null

    return relaid.copy(text = text.copy(valign = TextValign.MIDDLE))
}


/**
 * The window the words are fitted to again, as the fit of the words chooses (LawWords.kt): of the windows that show every product
 * whole, those whose headline reaches [WORDS_REACH] of its target, else those within [REACH_SLACK] of the best reach among them. With
 * [largest] (a located scene is among the pictures, so the windows the plan wrote were not proven) the largest of those, so that the
 * window fills what the words leave; else (the pack shots, whose proof PackWindowTest holds) the first window, the count nearest the
 * plan's own, as before. Only windows that show every product are compared, so the fit never undoes the relay, and the story's rows
 * are not read (the story has its own, [relaidStory]).
 */
internal fun wordsRefit(laid: Sequence<Laid>, largest: Boolean): RelaidWindow? {
    val iterator = laid.iterator()

    if (!iterator.hasNext())
        return null

    val first = iterator.next()

    if (!largest)
        return first.window

    return fullest(listOf(first) + iterator.asSequence().toList()).window
}


/**
 * The window of [all] (never empty: it holds at least one window) that the refit takes for a located scene: the largest of those that reach
 * [WORDS_REACH] of their target, else of those within [REACH_SLACK] of the best reach, else, where no reach can be compared (a reach that is
 * not a number), the largest of all. Every filter that can come out empty falls to the next, and the last is [all] itself, so the choice is
 * never empty and never throws.
 */
internal fun fullest(all: List<Laid>): Laid {
    val best = all.maxOf { it.reach }
    val reaching = all.filter { it.reach >= WORDS_REACH }
        .ifEmpty { all.filter { it.reach >= best - REACH_SLACK } }
        .ifEmpty { all }

    return reaching.maxBy { it.size }
}
