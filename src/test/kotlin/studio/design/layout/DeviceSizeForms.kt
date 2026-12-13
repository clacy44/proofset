package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner

private const val SHAPES = "skyscraper|tall|portrait|square|landscape|wide|strip"
private const val DEVICE_NAMES = "(?:seam's )?(?<device>band|ghost|outline|echo|swath|stroke|dots)(?: rider)?"
private const val CORNER_NAME = "(?:top|bottom) (?:left|right)"

/** The first part of a sentence that names sizes: "At 300x600 and 1080x1350 the tall format draws ...". */
private val firstPart = Regex("^At (?<sizes>[0-9x, and]+) the (?<shape>$SHAPES)(?: format)? (?<action>.+)$")

/** A later part: "at 970x250 it draws ..." or "at the other tall sizes it draws ...". */
private val laterPart = Regex("^at (?:the other (?<other>$SHAPES) sizes|(?<sizes>[0-9x, and]+)) it (?<action>.+)$")

/** What a part says the class does with the device, in the order the forms are tried. */
private val actions = listOf(
    Regex("^leaves out the $DEVICE_NAMES$") to ClaimKind.ABSENT,
    Regex("^draws the $DEVICE_NAMES, where it stands following the words and the product$") to ClaimKind.DRAWN,
    Regex("^draws the $DEVICE_NAMES where the words and the product leave it room$") to ClaimKind.SOMETIMES,
    Regex("^draws the $DEVICE_NAMES at the (?<corners>$CORNER_NAME(?: and $CORNER_NAME)*) corners?$") to ClaimKind.CORNERS,
    Regex("^draws the $DEVICE_NAMES$") to ClaimKind.DRAWN
)

/** The sizes that [words] ("a, b and c") names. */
private fun sizesOf(words: String): Set<String> = words.split(", ", " and ").filter { it.isNotBlank() }.toSet()

/**
 * The claims that a sentence of the form "At <sizes> the <class> <does>; at <sizes> it <does>; at the other <class> sizes it <does>." makes, one for
 * each part, each about the sizes it names (the other sizes: those no part names); an empty list when [sentence] has not that form or a part says
 * what no form reads.
 */
internal fun parseSizeSentence(sentence: String): List<DeviceClaim> {
    val parts = sentence.removeSuffix(".").split("; ")
    val first = firstPart.matchEntire(parts.first()) ?: return emptyList()
    val shape = AspectClass.entries.firstOrNull { it.name.equals(first.groups["shape"]?.value, ignoreCase = true) } ?: return emptyList()
    val later = parts.drop(1).map { laterPart.matchEntire(it) ?: return emptyList() }
    val named = sizesOf(first.groups["sizes"]?.value.orEmpty()) + later.flatMap { sizesOf(it.groups["sizes"]?.value.orEmpty()) }
    val claims = mutableListOf<DeviceClaim>()

    for ((index, part) in (listOf<MatchResult>(first) + later).withIndex()) {
        val action = part.groups["action"]?.value.orEmpty()
        val sizes = sizesOf(part.groups["sizes"]?.value.orEmpty())
        val read = actions.firstNotNullOfOrNull { (form, kind) -> form.matchEntire(action)?.let { it to kind } } ?: return emptyList()
        val device = deviceNamed(read.first.groups["device"]?.value.orEmpty()) ?: return emptyList()
        val cornerWords = if (read.second == ClaimKind.CORNERS) read.first.groups["corners"]?.value.orEmpty() else ""
        val corners = cornerWords.split(" and ").mapNotNull { name -> FrameCorner.entries.firstOrNull { it.words == name } }

        claims += DeviceClaim(
            sentence = sentence,
            shape = shape,
            device = device,
            kind = read.second,
            corners = corners.toSet(),
            sizes = sizes,
            except = if (index > 0 && part.groups["other"] != null) named else emptySet()
        )
    }

    return claims
}
