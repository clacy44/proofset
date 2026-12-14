package io.github.clacy44.creative.studio.font

import io.github.clacy44.creative.pipeline.render.text.FontFamilyInfo
import io.github.clacy44.creative.pipeline.render.text.FontRegistry

/** No added fonts: what a studio built without a font library draws with. */
object NoAddedFonts : AddedFonts {

    override val generation = 0L

    override fun registerInto(registry: FontRegistry, brandId: String?) = Unit

    override fun families(brandId: String?): List<FontFamilyInfo> = emptyList()
}
