package io.github.clacy44.creative.studio.font

import io.github.clacy44.creative.pipeline.render.text.bundledFontFile
import io.github.clacy44.creative.studio.font.inspect.checkFontFile

/** What a person is told of a variable font. */
internal const val VARIABLE_FONT_SENTENCE =
    "This is a variable font. The studio draws each weight from a file of its own and cannot choose a weight inside a variable font, so the pictures would not match what you chose. Add the static .ttf file of each weight you need; most font families include them beside the variable file."

/** Where one table of a font file stands: the entry of its table directory, and its offset and length. */
internal class TablePlace(
    val entry: Int,
    val offset: Int,
    val length: Int
)

/** The bundled file of [family] in [weight], the positive control of every test of the check. */
internal fun bundledBytes(family: String, weight: Int): ByteArray = checkNotNull(bundledFontFile(family, weight)) { "$family $weight" }

private fun ByteArray.u16At(at: Int) = ((this[at].toInt() and 0xFF) shl 8) or (this[at + 1].toInt() and 0xFF)

private fun ByteArray.u32At(at: Int) = (u16At(at).toLong() shl 16) or u16At(at + 2).toLong()

/** The place of the table [tag] in the directory of this font file. */
internal fun ByteArray.tableOf(tag: String): TablePlace {
    for (index in 0 until u16At(4)) {
        val entry = 12 + 16 * index

        if (String(this, entry, 4, Charsets.ISO_8859_1) == tag)
            return TablePlace(entry, u32At(entry + 8).toInt(), u32At(entry + 12).toInt())
    }

    error("no table $tag")
}

/** A copy with the 16-bit number at [at] set to [value]. */
internal fun ByteArray.withU16(at: Int, value: Int): ByteArray = copyOf().also {
    it[at] = (value shr 8).toByte()
    it[at + 1] = value.toByte()
}

/** A copy with the 32-bit number at [at] set to [value]. */
internal fun ByteArray.withU32(at: Int, value: Long): ByteArray = withU16(at, (value shr 16).toInt()).withU16(at + 2, value.toInt())

/** A copy whose table [from] is called [to]. */
internal fun ByteArray.withTag(from: String, to: String): ByteArray = copyOf().also {
    to.forEachIndexed { index, char -> it[tableOf(from).entry + index] = char.code.toByte() }
}

/** A copy whose table directory says that the loca table holds [length] bytes. */
internal fun ByteArray.withLocaLength(length: Long): ByteArray = withU32(tableOf("loca").entry + 12, length)

/** A copy that says it has [weight] as its weight. */
internal fun ByteArray.withWeight(weight: Int): ByteArray = withU16(tableOf("OS/2").offset + 4, weight)

/** A copy whose family is [name], which must be as long as the family it has (the strings are replaced in place). */
internal fun ByteArray.renamed(name: String): ByteArray {
    val old = checkFontFile(this).family
    require(old.length == name.length) { "$old and $name differ in length" }
    val place = tableOf("name")
    val copy = copyOf()

    val replacements = listOf(
        old.toByteArray(Charsets.UTF_16BE) to name.toByteArray(Charsets.UTF_16BE),
        old.toByteArray() to name.toByteArray()
    )

    for ((from, to) in replacements) {
        var at = place.offset

        while (at + from.size <= place.offset + place.length) {
            if (from.indices.all { copy[at + it] == from[it] }) {
                to.copyInto(copy, at)
                at += from.size
            } else
                at++
        }
    }

    return copy
}

/** One record of the name table of [syntheticFont]. */
internal class NameEntry(
    val platform: Int,
    val encoding: Int,
    val id: Int,
    val text: String,
    val language: Int = 0x409
)

/**
 * A font file that has the ten tables the check needs and nothing a font reader could draw with: its weight, italic
 * flags, units per em and name records are as given.
 */
internal fun syntheticFont(
    names: List<NameEntry>,
    weight: Int = 400,
    macStyle: Int = 0,
    selection: Int = 0,
    unitsPerEm: Int = 1000
): ByteArray {
    val strings = names.map { if (it.platform == 3) it.text.toByteArray(Charsets.UTF_16BE) else it.text.toByteArray(Charsets.US_ASCII) }
    val nameTable = ByteArray(6 + 12 * names.size + strings.sumOf { it.size })
        .withU16(2, names.size)
        .withU16(4, 6 + 12 * names.size)
    var table = nameTable
    var stringAt = 0

    names.forEachIndexed { index, entry ->
        val at = 6 + 12 * index
        table = table
            .withU16(at, entry.platform)
            .withU16(at + 2, entry.encoding)
            .withU16(at + 4, entry.language)
            .withU16(at + 6, entry.id)
            .withU16(at + 8, strings[index].size)
            .withU16(at + 10, stringAt)
        strings[index].copyInto(table, 6 + 12 * names.size + stringAt)
        stringAt += strings[index].size
    }

    val head = ByteArray(54).withU16(18, unitsPerEm).withU16(44, macStyle)
    val os2 = ByteArray(78).withU16(4, weight).withU16(62, selection)
    val contents = listOf(
        "OS/2" to os2,
        "cmap" to ByteArray(4),
        "glyf" to ByteArray(4),
        "head" to head,
        "hhea" to ByteArray(36),
        "hmtx" to ByteArray(4),
        "loca" to ByteArray(6),
        "maxp" to ByteArray(6).withU16(4, 2),
        "name" to table,
        "post" to ByteArray(32)
    )

    val bytes = ByteArray(12 + 16 * contents.size + contents.sumOf { it.second.size })
        .withU32(0, 0x00010000L)
        .withU16(4, contents.size)
    var out = bytes
    var offset = 12 + 16 * contents.size

    contents.forEachIndexed { index, (tag, content) ->
        val entry = 12 + 16 * index
        tag.forEachIndexed { i, char -> out[entry + i] = char.code.toByte() }
        out = out.withU32(entry + 8, offset.toLong()).withU32(entry + 12, content.size.toLong())
        content.copyInto(out, offset)
        offset += content.size
    }

    return out
}

/** A font of the family Marble in [weight], made from a bundled file of another family: the added font most tests use. */
internal fun marble(weight: Int = 500): ByteArray = bundledBytes("Outfit", 500).renamed("Marble").withWeight(weight)

/** A font of the family Quartz in [weight], for a test that needs a second family. */
internal fun quartz(weight: Int = 500): ByteArray = bundledBytes("Oswald", 500).renamed("Quartz").withWeight(weight)

/** The name table records of a font whose family is [family], as the Windows platform writes them. */
internal fun windowsNames(family: String) = listOf(NameEntry(3, 1, 1, family))
