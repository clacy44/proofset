package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner

/** One form of device sentence: the [pattern] that reads it (named groups "shape", "device", "corners" where the form has them) and what it says. */
internal class SentenceForm(
    val pattern: Regex,
    val kind: ClaimKind
)

private const val SHAPE = "(?<shape>skyscraper|tall|portrait|square|landscape|wide|strip)(?: format)?"
private const val DEVICE = "(?:seam's )?(?<device>band|ghost|outline|echo|swath|stroke|dots)"
private const val CORNER = "(?:top|bottom) (?:left|right)"

/** The forms of device sentence the check reads, in the order they are tried; a reworded sentence is a change to one line of this table. */
private val sentenceForms = listOf(
    SentenceForm(Regex("^The $SHAPE leaves out the stroke of the swath at the (?<corners>$CORNER) corner"), ClaimKind.CORNER_ABSENT),
    SentenceForm(Regex("^The $SHAPE draws the $DEVICE at the (?<corners>$CORNER(?: and $CORNER)*) corners?\\b"), ClaimKind.CORNERS),
    SentenceForm(Regex("^The $SHAPE draws the $DEVICE(?: rider)? where the words and the product leave it room\\.$"), ClaimKind.SOMETIMES),
    SentenceForm(Regex("^The $SHAPE draws the $DEVICE(?: rider)?; where it stands follows the words and the product\\.$"), ClaimKind.DRAWN),
    SentenceForm(Regex("^The $SHAPE draws the $DEVICE rider on the photograph's side"), ClaimKind.DRAWN),
    SentenceForm(Regex("^$SHAPE: rider \\d+, the $DEVICE, was taken out"), ClaimKind.ABSENT),
    SentenceForm(Regex("^$SHAPE: rider \\d+, the $DEVICE, was (?!taken out)"), ClaimKind.DRAWN),
    SentenceForm(Regex("^The $SHAPE leaves out the $DEVICE(?: rider)?:"), ClaimKind.ABSENT)
)

/** The sentence a stroke makes of itself when it is the only one drawn. */
private const val ONLY_THIS_STROKE = "Only this stroke is drawn"

/**
 * The words that make a sentence a device sentence: one of these, as a word, in a sentence no form reads, is listed as not read. The band the apps
 * cover is the story's own band, not a device.
 */
private val deviceWords = Regex("\\b(stroke|strokes|swath|swaths|dots|band(?! the apps cover)|bands|outline|outlines|echo|echoes|ghost|ghosts)\\b", RegexOption.IGNORE_CASE)

/** Whether [sentence] mentions a device by name. */
internal fun mentionsDevice(sentence: String): Boolean = deviceWords.containsMatchIn(sentence)

/** The corners that [words] ("top left and bottom right") names. */
private fun cornersOf(words: String): Set<FrameCorner> =
    words.split(" and ").mapNotNull { name -> FrameCorner.entries.firstOrNull { it.words == name } }.toSet()

/** The claim that [sentence] makes, or null when no form of the table reads it. */
internal fun parseDeviceSentence(sentence: String): DeviceClaim? {
    for (form in sentenceForms) {
        val found = form.pattern.find(sentence) ?: continue
        val shape = AspectClass.entries.firstOrNull { it.name.equals(found.groups["shape"]?.value, ignoreCase = true) } ?: continue
        val device = if (form.kind == ClaimKind.CORNER_ABSENT) DeviceWord.SWATH else deviceNamed(found.groups["device"]?.value.orEmpty()) ?: continue
        val named = form.kind == ClaimKind.CORNERS || form.kind == ClaimKind.CORNER_ABSENT
        val corners = if (named) cornersOf(found.groups["corners"]?.value.orEmpty()) else emptySet()

        return DeviceClaim(sentence, shape, device, form.kind, corners, form.kind == ClaimKind.CORNERS && ONLY_THIS_STROKE in sentence)
    }

    return null
}
