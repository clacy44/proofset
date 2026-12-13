package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.document.slotSentenceName
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** The words [leftOutOf] puts between a size and a slot, and after a size that does not build. */
private const val LEFT_OUT = " left out "
private const val SQUEEZED = " squeezed "
private const val DOES_NOT_BUILD = " does not build"

/** How a rider's stroke is told: its slot is a number of the plan's, not a word. */
private const val RIDER_SLOT_PREFIX = "rider-"
private const val RIDER_WORDS = "a decoration of the seam"

/**
 * The first reason the guard turns a fill away, in plain words: the first line of [leftOutMore] (what the filled plan leaves out or squeezes that
 * the plan as it was does not, as [leftOutOf] tells it) with its size named from [formats], else the first of [shapesMore] (the shapes in which the
 * picture rules find a kind of fault that they did not find before).
 */
internal fun fillRefusalReason(leftOutMore: Set<String>, shapesMore: Set<AspectClass>, formats: List<Format>): String {
    val line = leftOutMore.minOrNull()
    val shape = shapesMore.minOrNull()

    return when {
        line != null -> leftOutReason(line, formats)
        shape != null -> "the picture rules would find a new fault in the ${shape.word} shape"
        else -> "it would make the plan worse"
    }
}

private fun leftOutReason(line: String, formats: List<Format>): String {
    val id = line.substringBefore(' ')
    val size = formats.firstOrNull { it.id == id }?.name?.lowercase() ?: id

    return when {
        line.endsWith(DOES_NOT_BUILD) -> "it would leave the $size without a layout"
        LEFT_OUT in line -> "it would leave out ${slotWords(line.substringAfter(LEFT_OUT))} at the $size"
        SQUEEZED in line -> "it would squeeze ${slotWords(line.substringAfter(SQUEEZED))} at the $size"
        else -> "it would make the $size worse"
    }
}

private fun slotWords(slot: String): String = if (slot.startsWith(RIDER_SLOT_PREFIX)) RIDER_WORDS else slotSentenceName(slot)

/** The sentence a job tells when the guard turned the fill of the design [name] away for [reason]. */
internal fun fillRefusedSentence(name: String, reason: String): String =
    "The studio's fill of $name was not taken, so the layout stays as first written: $reason."
