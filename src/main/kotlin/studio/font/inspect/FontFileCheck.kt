package io.github.clacy44.creative.studio.font.inspect

import io.github.clacy44.creative.studio.font.model.MAX_FONT_FAMILY_LENGTH

private const val HEADER_BYTES = 12
private const val DIRECTORY_ENTRY_BYTES = 16
private const val MAX_TABLES = 64
private const val MIN_OS2_BYTES = 78
private const val MIN_HEAD_BYTES = 54
private const val MIN_MAXP_BYTES = 6
private const val LOCA_FORMAT_AT = 50
private const val SHORT_LOCA_ENTRY_BYTES = 2L
private const val LONG_LOCA_ENTRY_BYTES = 4L
private const val MIN_UNITS_PER_EM = 16
private const val MAX_UNITS_PER_EM = 16384
private const val MAX_WEIGHT = 1000
private const val NAME_RECORD_BYTES = 12
private const val NAME_HEADER_BYTES = 6
private const val ENGLISH_UNITED_STATES = 0x409
private const val PREFERRED_FAMILY_NAME = 16
private const val FAMILY_NAME = 1
private const val PLATFORM_MACINTOSH = 1
private const val PLATFORM_WINDOWS = 3
private const val ENCODING_ROMAN = 0
private const val ENCODING_UNICODE_BMP = 1
private const val MAX_NAME_RECORDS_TRIED = 512

private const val VERSION_TRUETYPE = 0x00010000L
private const val VERSION_TRUE = 0x74727565L
private const val VERSION_OPEN_TYPE_CFF = 0x4F54544FL
private const val VERSION_COLLECTION = 0x74746366L
private const val VERSION_WOFF = 0x774F4646L
private const val VERSION_WOFF2 = 0x774F4632L

private val requiredTables = listOf("head", "hhea", "maxp", "cmap", "name", "OS/2", "glyf", "loca", "hmtx", "post")
private val whitespaceRun = Regex("[\\p{Z}\\s]+")
private val allowedSigns = " -.'&+".map { it.code }.toSet()

private const val ONLY_TRUETYPE = "Only TrueType font files (.ttf) can be added."
private const val EMPTY_FILE = "That file is empty."
private const val WEB_FONT = "This is a web font (WOFF). Add the font's .ttf file instead."
private const val COLLECTION = "This file holds several fonts (a font collection). Add one .ttf file for each weight."
private const val POSTSCRIPT = "This font has PostScript outlines (an OpenType .otf file). The studio adds TrueType outlines only for now: add the font's .ttf file."
private const val VARIABLE = "This is a variable font. The studio draws each weight from a file of its own and cannot choose a weight inside a variable font, so the pictures would not match what you chose. Add the static .ttf file of each weight you need; most font families include them beside the variable file."
private const val ITALIC = "This is an italic font. The studio does not add italic fonts yet: add the upright file."
private const val NO_FAMILY = "The font file does not say the name of its family."
private const val LONG_FAMILY = "The font's family name is longer than $MAX_FONT_FAMILY_LENGTH characters."

private class Table(
    val offset: Int,
    val length: Int
)

/** How many more name records may be read for their text: a file with a very large name table cannot make the check long. */
private class NameBudget {
    private var left = MAX_NAME_RECORDS_TRIED

    /** True while a record may still be read, and counts it. */
    fun spend(): Boolean = left-- > 0
}

private class NameRecord(
    val platform: Int,
    val encoding: Int,
    val language: Int,
    val id: Int,
    val length: Int,
    val offset: Int
)

/**
 * What the file says of itself, found by reading its table directory and four of its tables with a bounds check on
 * every read. This is the first look at an added file: it runs before any font reader of the JDK is given the bytes, and
 * it accepts only a static TrueType font of one face: a variable font, an italic one, PostScript outlines, a collection
 * and a web font are refused, each with its own sentence. A file that cannot be read as a font file is refused as damaged
 * or incomplete.
 */
fun checkFontFile(bytes: ByteArray): FontFace {
    if (bytes.isEmpty())
        throw unsupportedFont("empty", EMPTY_FILE)

    if (bytes.size < HEADER_BYTES)
        throw unsupportedFont("too_short", ONLY_TRUETYPE)

    val whole = FontBytes(bytes, 0, bytes.size)

    when (whole.u32(0)) {
        VERSION_TRUETYPE, VERSION_TRUE -> {}
        VERSION_OPEN_TYPE_CFF -> throw unsupportedFont("postscript_outlines", POSTSCRIPT)
        VERSION_COLLECTION -> throw unsupportedFont("collection", COLLECTION)
        VERSION_WOFF, VERSION_WOFF2 -> throw unsupportedFont("web_font", WEB_FONT)
        else -> throw unsupportedFont("not_truetype", ONLY_TRUETYPE)
    }

    val tables = tablesOf(whole, bytes.size)

    if ("fvar" in tables || "gvar" in tables)
        throw invalidFont("variable_font", VARIABLE)

    if ("CFF " in tables || "CFF2" in tables)
        throw unsupportedFont("postscript_outlines", POSTSCRIPT)

    if (requiredTables.any { it !in tables })
        throw unreadableFont("missing_table")

    val head = windowOf(bytes, tables.getValue("head"), MIN_HEAD_BYTES)
    val os2 = windowOf(bytes, tables.getValue("OS/2"), MIN_OS2_BYTES)
    val unitsPerEm = head.u16(18)

    if (unitsPerEm !in MIN_UNITS_PER_EM..MAX_UNITS_PER_EM)
        throw unreadableFont("units_per_em")

    val weight = os2.u16(4)

    if (weight !in 1..MAX_WEIGHT)
        throw invalidFont("weight", "The font file says its weight is $weight; a weight from 1 to $MAX_WEIGHT is needed.")

    val italic = (os2.u16(62) and 1) != 0 || (head.u16(44) and 2) != 0

    if (italic)
        throw invalidFont("italic", ITALIC)

    // A font of no glyph, or of the one that stands for a missing character, draws nothing: it is refused here, before a font
    // reader of the JDK is given the bytes, because that reader writes a temporary copy of every file it accepts. The count
    // the maxp table gives is believed only when the loca table (one more entry than there are glyphs, of 2 or 4 bytes as
    // the head table says) holds that many entries: the reader of the JDK takes the same maxp count at its word, so it
    // would not notice a count that the file does not bear out.
    val glyphs = windowOf(bytes, tables.getValue("maxp"), MIN_MAXP_BYTES).u16(4)
    val locaEntryBytes = if (head.u16(LOCA_FORMAT_AT) == 0) SHORT_LOCA_ENTRY_BYTES else LONG_LOCA_ENTRY_BYTES

    if (glyphs <= 1 || tables.getValue("loca").length < (glyphs + 1L) * locaEntryBytes)
        throw unreadableFont("no_glyphs")

    val family = familyOf(windowOf(bytes, tables.getValue("name"), NAME_HEADER_BYTES))

    return FontFace(family = family, weight = weight, italic = false)
}

/**
 * The table directory: at most [MAX_TABLES] tables, none twice, each one wholly inside a file of [size] bytes (the sum
 * of its offset and its length is taken as a Long).
 */
private fun tablesOf(whole: FontBytes, size: Int): Map<String, Table> {
    val count = whole.u16(4)

    if (count !in 1..MAX_TABLES)
        throw unreadableFont("table_count")

    if (HEADER_BYTES.toLong() + DIRECTORY_ENTRY_BYTES.toLong() * count > size)
        throw unreadableFont("directory_cut")

    val tables = LinkedHashMap<String, Table>()

    for (index in 0 until count) {
        val at = HEADER_BYTES + DIRECTORY_ENTRY_BYTES * index
        val tag = String(whole.slice(at, 4), Charsets.ISO_8859_1)
        val offset = whole.u32(at + 8)
        val length = whole.u32(at + 12)

        if (offset + length > size)
            throw unreadableFont("table_outside")

        if (tables.put(tag, Table(offset.toInt(), length.toInt())) != null)
            throw unreadableFont("table_twice")
    }

    return tables
}

/** The window of [table], which must hold at least [least] bytes. */
private fun windowOf(bytes: ByteArray, table: Table, least: Int): FontBytes {
    if (table.length < least)
        throw unreadableFont("table_short")

    return FontBytes(bytes, table.offset, table.length)
}

/**
 * The family name: name ID 16 (the preferred family), else name ID 1, read as UTF-16 from a Windows record or else as
 * ASCII from a Macintosh one, trimmed and with every run of white space made one space. It is one to
 * [MAX_FONT_FAMILY_LENGTH] characters of letters, digits, spaces and the signs - . ' & +. At most [MAX_NAME_RECORDS_TRIED]
 * name records are read for their text, whatever the table holds.
 */
private fun familyOf(name: FontBytes): String {
    val count = name.u16(2)
    val stringOffset = name.u16(4)

    if (NAME_HEADER_BYTES.toLong() + NAME_RECORD_BYTES.toLong() * count > name.length)
        throw unreadableFont("name_records")

    val records = (0 until count).map { index ->
        val at = NAME_HEADER_BYTES + NAME_RECORD_BYTES * index

        NameRecord(
            platform = name.u16(at),
            encoding = name.u16(at + 2),
            language = name.u16(at + 4),
            id = name.u16(at + 6),
            length = name.u16(at + 8),
            offset = name.u16(at + 10)
        )
    }

    val budget = NameBudget()
    val found = listOf(PREFERRED_FAMILY_NAME, FAMILY_NAME)
        .firstNotNullOfOrNull { id -> nameOf(name, records, id, stringOffset, budget)?.takeIf { it.isNotEmpty() } }
        ?: throw invalidFont("no_family", NO_FAMILY)

    if (found.length > MAX_FONT_FAMILY_LENGTH)
        throw invalidFont("family_length", LONG_FAMILY)

    val odd = found.codePoints().toArray().firstOrNull { !Character.isLetterOrDigit(it) && it !in allowedSigns }

    if (odd != null)
        throw invalidFont("family_character", "The font's family name has a character the studio does not take: \"${String(Character.toChars(odd))}\".")

    return found
}

/**
 * The cleaned text of the record for name [id]: a Windows (Unicode) record first, then a Macintosh one in plain ASCII;
 * each record read costs one of the [budget].
 */
private fun nameOf(name: FontBytes, records: List<NameRecord>, id: Int, stringOffset: Int, budget: NameBudget): String? {
    val ofId = records.filter { it.id == id }
    val windows = ofId
        .filter { it.platform == PLATFORM_WINDOWS && it.encoding == ENCODING_UNICODE_BMP }
        .sortedByDescending { it.language == ENGLISH_UNITED_STATES }
    val macintosh = ofId.filter { it.platform == PLATFORM_MACINTOSH && it.encoding == ENCODING_ROMAN }

    windows
        .firstNotNullOfOrNull {
            if (budget.spend()) cleaned(name.slice(stringOffset + it.offset, it.length).toString(Charsets.UTF_16BE)) else null
        }
        ?.let { return it }

    return macintosh.firstNotNullOfOrNull { record ->
        if (!budget.spend())
            return@firstNotNullOfOrNull null

        val raw = name.slice(stringOffset + record.offset, record.length)

        if (raw.all { it in 0x20..0x7E }) cleaned(raw.toString(Charsets.US_ASCII)) else null
    }
}

private fun cleaned(text: String): String? = text.trim().split(whitespaceRun).joinToString(" ").takeIf { it.isNotEmpty() }
