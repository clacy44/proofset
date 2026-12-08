package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.document.FontRef
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import java.awt.Font
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The family a font falls back to when the requested one is not registered. */
internal const val FALLBACK_FAMILY = "Inter"

/** The family a brand.json without typography registers its own font file under. */
const val BRAND_FAMILY = "brand"

/**
 * The bundled brush-script face that only the headline of the script type set (PlanTypeSet.kt) is set in; a brand's
 * typography never names it.
 */
internal const val SCRIPT_FAMILY = "Kaushan Script"

/**
 * The bundled families a brand's typography may name: every family but the script face, whose letters and metrics fit a
 * headline and not the body of a layout.
 */
fun FontRegistry.brandFamilies(): List<FontFamilyInfo> = families().filter { it.family != SCRIPT_FAMILY }

/** The registered fonts: bundled families plus, in the studio, a brand's own file as family "brand". */
class FontRegistry {
    private class Entry(
        val weight: Int,
        val italic: Boolean,
        val font: Font
    )

    private val entries = LinkedHashMap<String, MutableList<Entry>>()
    private val sources = HashMap<String, String>()

    /** [font] is a plain size-1 face; the renderer derives the size. [source] is "bundled" or "brand". */
    @Synchronized
    fun register(family: String, weight: Int, italic: Boolean, font: Font, source: String = defaultSource(family)) {
        val list = entries.getOrPut(family) { mutableListOf() }
        list.removeAll { it.weight == weight && it.italic == italic }
        list += Entry(weight, italic, font)
        sources[family] = source
    }

    /**
     * brand:display and brand:text go through [tokens] for the family and keep the weight the reference asks for;
     * the nearest weight in the family is used (ties: the heavier); an unknown family gives Inter and fallback = true.
     */
    @Synchronized
    fun resolve(ref: FontRef, tokens: BrandTokens): ResolvedFont {
        val named = when (ref.family) {
            "brand:display" -> tokens.display
            "brand:text" -> tokens.text
            else -> ref
        }
        val italic = ref.italic || named.italic
        pick(named.family, ref.weight, italic)?.let { return ResolvedFont(it, false) }
        pick(FALLBACK_FAMILY, ref.weight, italic)?.let { return ResolvedFont(it, true) }
        return ResolvedFont(Font(Font.SANS_SERIF, Font.PLAIN, 1), true)
    }

    /**
     * The weight [family] is drawn in when [weight] is asked for: the nearest weight the family has, a tie going to the
     * heavier one (the rule [resolve] applies). An unknown family is drawn in Inter, so the answer is Inter's; a
     * registry without Inter returns [weight].
     */
    @Synchronized
    fun snapWeight(family: String, weight: Int, italic: Boolean = false): Int {
        val list = findFamily(family) ?: findFamily(FALLBACK_FAMILY) ?: return weight
        val styled = list.filter { it.italic == italic }.ifEmpty { list }
        return nearestWeight(styled.map { it.weight }, weight) ?: weight
    }

    /** For GET /api/fonts. */
    @Synchronized
    fun families(): List<FontFamilyInfo> =
        entries.map { (family, list) -> FontFamilyInfo(family, list.map { it.weight }.distinct().sorted(), sources[family] ?: "bundled") }

    /**
     * Registers the kit's own font file as family "brand" (weight 600) when its brand.json names no typography (D.3).
     */
    fun registerBrandFont(kit: BrandKit) {
        if (kit.brand.typography == null) register(BRAND_FAMILY, 600, false, kit.font, "brand")
    }

    private fun findFamily(family: String): MutableList<Entry>? =
        entries[family] ?: entries.entries.firstOrNull { it.key.equals(family, ignoreCase = true) }?.value

    private fun pick(family: String, weight: Int, italic: Boolean): Font? {
        val list = findFamily(family) ?: return null
        val styled = list.filter { it.italic == italic }.ifEmpty { list }
        val nearest = nearestWeight(styled.map { it.weight }, weight)
        return styled.firstOrNull { it.weight == nearest }?.font
    }

    private fun defaultSource(family: String) = if (family == BRAND_FAMILY) "brand" else "bundled"
}

/** The weight in [available] nearest to [wanted]; on a tie the heavier one; null when [available] is empty. */
internal fun nearestWeight(available: Collection<Int>, wanted: Int): Int? =
    available.minWithOrNull(compareBy<Int> { kotlin.math.abs(it - wanted) }.thenByDescending { it })

data class ResolvedFont(
    val font: Font,
    val fallback: Boolean
)

/** [source] is "bundled" or "brand". */
@Serializable
data class FontFamilyInfo(
    val family: String,
    val weights: List<Int>,
    val source: String
)

@Serializable
private data class FontManifest(val fonts: List<ManifestEntry>)

@Serializable
private data class ManifestEntry(
    val family: String,
    val weight: Int,
    val italic: Boolean = false,
    val file: String,
    val license: String? = null
)

private class BundledFont(
    val entry: ManifestEntry,
    val font: Font
)

private val bundledManifest: List<ManifestEntry> by lazy {
    val manifestText = resourceStream("fonts.json").use { it.readBytes().decodeToString() }
    Json.decodeFromString<FontManifest>(manifestText).fonts
}

// Loaded once per process: reading the fifteen TrueType files of fonts.json is the slow part, a registry over them is
// cheap.
private val bundledFaces: List<BundledFont> by lazy {
    bundledManifest.map { entry -> BundledFont(entry, resourceStream(entry.file).use { Font.createFont(Font.TRUETYPE_FONT, it) }) }
}

/**
 * The TrueType file of the bundled face with exactly this [family] (matched without regard to case) and [weight], the
 * very file the renderer draws it with; null when there is no such face. No nearest weight is chosen: a caller asks for
 * a weight the family has.
 */
fun bundledFontFile(family: String, weight: Int, italic: Boolean = false): ByteArray? {
    val entry = bundledManifest.firstOrNull { it.family.equals(family, ignoreCase = true) && it.weight == weight && it.italic == italic } ?: return null
    return resourceStream(entry.file).use { it.readBytes() }
}

private fun resourceStream(name: String) =
    FontRegistry::class.java.getResourceAsStream("/fonts/$name") ?: error("bundled font resource /fonts/$name is missing")

/**
 * The families under resources/fonts/, read through its fonts.json manifest. A fresh registry each call, so callers may
 * add to it.
 */
fun bundledFonts(): FontRegistry = FontRegistry().also { registry ->
    bundledFaces.forEach { registry.register(it.entry.family, it.entry.weight, it.entry.italic, it.font, "bundled") }
}
