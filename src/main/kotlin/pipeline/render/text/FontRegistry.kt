package io.github.clacy44.creative.pipeline.render.text

import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import java.awt.Font

/** The registered fonts: bundled families plus, in the studio, the fonts a person added and a brand's own file as family "brand". */
class FontRegistry private constructor(
    private val entries: LinkedHashMap<String, MutableList<Entry>>,
    private val sources: HashMap<String, String>,
    private val lock: Any,
    /**
     * The face given when nothing is registered, made once for this registry and the ones handed down from it,
     * so that a key made of it is the same every time.
     */
    private val lastResort: Font,
    /** What the job that holds this registry remembers of its text; null remembers nothing (every caller that makes no memo). */
    val textMemo: TextMemo?
) {

    internal class Entry(
        val weight: Int,
        val italic: Boolean,
        val font: Font
    )

    constructor() : this(LinkedHashMap(), HashMap(), Any(), Font(Font.SANS_SERIF, Font.PLAIN, 1), null)

    /** This registry, with the same families (those registered later too), handed down to a job that remembers its text in [memo]. */
    fun withTextMemo(memo: TextMemo): FontRegistry = FontRegistry(entries, sources, lock, lastResort, memo)

    /** [font] is a plain size-1 face; the renderer derives the size. [source] is "bundled", "studio", "kit" or "brand". */
    fun register(family: String, weight: Int, italic: Boolean, font: Font, source: String = defaultSource(family)) {
        synchronized(lock) {
            val list = entries.getOrPut(family) { mutableListOf() }
            list.removeAll { it.weight == weight && it.italic == italic }
            list += Entry(weight, italic, font)
            sources[family] = source
        }
    }

    /**
     * brand:display and brand:text go through [tokens] for the family and keep the weight the reference asks for;
     * the nearest weight in the family is used (ties: the heavier); an unknown family gives Inter and fallback = true.
     * A registry with no Inter gives its one last-resort face, the same object every time, so a text set in it is remembered.
     */
    fun resolve(ref: FontRef, tokens: BrandTokens): ResolvedFont {
        val named = when (ref.family) {
            "brand:display" -> tokens.display
            "brand:text" -> tokens.text
            else -> ref
        }

        return resolveNamed(named.family, ref.weight, ref.italic || named.italic)
    }

    /**
     * The face for a family that is named outright: the nearest weight in [family] (ties: the heavier one); an unknown
     * family gives Inter and fallback = true. This is what [resolve] does once the brand's own names are replaced by
     * the families they stand for.
     */
    fun resolveNamed(family: String, weight: Int, italic: Boolean): ResolvedFont {
        synchronized(lock) {
            pick(family, weight, italic)?.let { return ResolvedFont(font = it, fallback = false) }
            pick(FALLBACK_FAMILY, weight, italic)?.let { return ResolvedFont(font = it, fallback = true) }

            return ResolvedFont(font = lastResort, fallback = true)
        }
    }

    /**
     * The weight [family] is drawn in when [weight] is asked for: the nearest weight the family has, a tie going to the
     * heavier one (the rule [resolve] applies). An unknown family is drawn in Inter, so the answer is Inter's; a
     * registry without Inter returns [weight].
     */
    fun snapWeight(family: String, weight: Int, italic: Boolean = false): Int {
        synchronized(lock) {
            val list = findFamily(family) ?: findFamily(FALLBACK_FAMILY) ?: return weight
            val styled = list.filter { it.italic == italic }.ifEmpty { list }

            return nearestWeight(styled.map { it.weight }, weight) ?: weight
        }
    }

    /** For GET /api/fonts. */
    fun families(): List<FontFamilyInfo> = synchronized(lock) {
        entries.map { (family, list) ->
            val weights = list
                .map { it.weight }
                .distinct()
                .sorted()
            FontFamilyInfo(family, weights, sources[family] ?: "bundled")
        }
    }

    /**
     * Registers the kit's own font file as family "brand" (weight 600) when its brand.json names no typography.
     */
    fun registerBrandFont(kit: BrandKit) {
        if (kit.brand.typography == null)
            register(
                family = BRAND_FAMILY,
                weight = 600,
                italic = false,
                font = kit.font,
                source = "brand"
            )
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
