package io.github.clacy44.creative.pipeline.render.text

import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import java.awt.Font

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

        pick(named.family, ref.weight, italic)?.let { return ResolvedFont(font = it, fallback = false) }
        pick(FALLBACK_FAMILY, ref.weight, italic)?.let { return ResolvedFont(font = it, fallback = true) }

        return ResolvedFont(font = Font(Font.SANS_SERIF, Font.PLAIN, 1), fallback = true)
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
        entries.map { (family, list) ->
            val weights = list
                .map { it.weight }
                .distinct()
                .sorted()
            FontFamilyInfo(family, weights, sources[family] ?: "bundled")
        }

    /**
     * Registers the kit's own font file as family "brand" (weight 600) when its brand.json names no typography (D.3).
     */
    fun registerBrandFont(kit: BrandKit) {
        if (kit.brand.typography == null) {
            register(
                family = BRAND_FAMILY,
                weight = 600,
                italic = false,
                font = kit.font,
                source = "brand"
            )
        }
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
