package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.brandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import java.util.Locale

/**
 * The kit as the studio holds it before the owner picks a typography: none, so the brand's own font file is the brand
 * font.
 */
internal fun withoutTypography(kit: BrandKit) =
    BrandKit(kit.brand.copy(typography = null), kit.logo, kit.font, kit.textColor, kit.accentColor, kit.logos)

/**
 * The derived default of a brand with no typography: the tokens name family "brand" at weight 600, and the registry
 * holds the bundled families plus the kit's own font file (examples/fonts/Inter-SemiBold.ttf) as that family, exactly
 * as FontRegistry.registerBrandFont does.
 */
internal class DerivedFont(brand: ExampleBrand) {
    private val kit = withoutTypography(brand.kit)
    val tokens: BrandTokens = brandTokens(kit)
    val fonts: FontRegistry = bundledFonts().also { it.registerBrandFont(kit) }
    private val images = brand.images

    fun context(locale: String) = RenderContext(tokens, fonts, images, Locale.forLanguageTag(locale))
}
