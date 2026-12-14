package io.github.clacy44.creative.studio.font

import io.github.clacy44.creative.pipeline.render.text.FontFamilyInfo
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.brandFamilies
import io.github.clacy44.creative.pipeline.render.text.bundledFonts

/**
 * The fonts people added, as the renderer and the brand kit's check see them: those of the studio, which every brand
 * kit can use, and those of one brand kit.
 */
interface AddedFonts {

    /** A number that moves every time the set of added fonts changes, so that what was built from an older set is built again. */
    val generation: Long

    /** Registers the studio's added fonts, and those of the brand kit [brandId] when it is given, that can be drawn. */
    fun registerInto(registry: FontRegistry, brandId: String?)

    /** The families of the added fonts that can be drawn (the studio's, then the kit's), with their weights. */
    fun families(brandId: String?): List<FontFamilyInfo>

    /** The families the typography of the brand kit [brandId] may name: the bundled ones and the added ones. */
    fun brandFamilies(brandId: String?): List<FontFamilyInfo> = bundledFonts().also { registerInto(it, brandId) }.brandFamilies()
}
