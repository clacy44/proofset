package io.github.clacy44.creative.pipeline.render.color

import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.model.parseHexColor
import io.github.clacy44.creative.pipeline.render.logo.LogoInk
import io.github.clacy44.creative.pipeline.render.logo.logoInkOf
import io.github.clacy44.creative.pipeline.render.text.BRAND_FAMILY
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import java.awt.Color
import kotlin.math.abs

/**
 * The brand as the renderer sees it: palette, typography and logo references, so editing the brand kit changes every
 * document that used a token. Colors: primary, secondary, accent, surface, ink, onPrimary, onAccent.
 */
class BrandTokens(
    val colors: Map<String, Color>,
    val display: FontRef,
    val text: FontRef,
    val logos: Map<LogoVariant, String>, // image refs; PRIMARY always present; a missing variant falls back to PRIMARY
    val logoAspects: Map<LogoVariant, Double>,
    // the studio's brand kit revision (a run of the pipeline on its own: 0); part of every cache key
    val revision: Long,
    // the colors each variant is drawn in; a variant missing here is not judged for readability
    val logoInks: Map<LogoVariant, LogoInk> = emptyMap()
) {

    /**
     * The same brand with other image references for its logos (the studio draws a logo from the kit's own asset);
     * everything else is kept, the logo inks too.
     */
    fun withLogos(logos: Map<LogoVariant, String>) = BrandTokens(
        colors,
        display,
        text,
        logos,
        logoAspects,
        revision,
        logoInks
    )
}

/**
 * The pairing the templates are drawn against: display faces at weight 800, text faces at weight 500 (Outfit 800 and
 * Outfit 500, the example brands). A brand whose typography names another weight for a face moves every layer set in
 * that face by the difference, so the weight a brand kit gives is the weight the creative is drawn in (see
 * [brandedWeight]).
 */
const val REFERENCE_DISPLAY_WEIGHT = 800
const val REFERENCE_TEXT_WEIGHT = 500

/** The lightest and the heaviest weight a layer may be given. */
private const val LIGHTEST_WEIGHT = 100
private const val HEAVIEST_WEIGHT = 900

/**
 * [templateWeight] moved by [shift] (the brand's weight minus the reference weight of the face), kept within 100..900.
 */
fun shiftedWeight(templateWeight: Int, shift: Int): Int {
    val shifted = templateWeight + shift

    return shifted.coerceIn(LIGHTEST_WEIGHT, HEAVIEST_WEIGHT)
}

/**
 * The weight a layout writes into a layer whose template asks for [templateWeight] in [family]. For "brand:display" and
 * "brand:text" it is the weight that will be drawn: the template's weight moved by the difference between the brand's
 * weight for that face and the reference weight, kept within 100..900, then snapped to the nearest weight the brand's
 * family has (a tie goes to the heavier one), so the document never names a weight its family lacks. The shift is zero
 * for a brand at the reference weights and for a brand without typography (its own font file is family "brand", which
 * has the one weight it was registered with). A family that is not a brand reference is written as the template says.
 */
internal fun brandedWeight(family: String, templateWeight: Int, tokens: BrandTokens, fonts: FontRegistry): Int {
    val (named, reference) = when (family) {
        "brand:display" -> tokens.display to REFERENCE_DISPLAY_WEIGHT
        "brand:text" -> tokens.text to REFERENCE_TEXT_WEIGHT
        else -> return templateWeight
    }

    val shift = if (named.family == BRAND_FAMILY) 0 else named.weight - reference

    return fonts.snapWeight(named.family, shiftedWeight(templateWeight, shift), named.italic)
}

/** PRIMARY -> "logo/primary", and "logo/<variant>" for the others (used when brand.json names the file). */
val defaultLogoRefs: Map<LogoVariant, String> = LogoVariant.entries.associateWith { "logo/${it.name.lowercase()}" }

/** Builds the tokens from a loaded brand kit, deriving the colors brand.json does not give (D.2). */
fun brandTokens(kit: BrandKit, logoRefs: Map<LogoVariant, String> = defaultLogoRefs, revision: Long = 0): BrandTokens {
    val accent = kit.accentColor
    val onPrimary = kit.textColor
    val given = kit.brand.colors
    val hue = hueOf(accent)
    val primary = given?.let { parseHexColor(it.primary) } ?: hsl(hue = hue, saturation = 0.55, lightness = 0.18)
    val ink = given?.let { parseHexColor(it.ink) } ?: primary
    val secondary = given?.let { parseHexColor(it.secondary) } ?: hsl(hue = hue, saturation = 0.60, lightness = 0.40)
    val surface = given?.let { parseHexColor(it.surface) } ?: hsl(hue = hue, saturation = 0.35, lightness = 0.95)
    val colors = linkedMapOf(
        "primary" to primary,
        "secondary" to secondary,
        "accent" to accent,
        "surface" to surface,
        "ink" to ink,
        "onPrimary" to onPrimary,
        "onAccent" to (given?.let { parseHexColor(it.onAccent) } ?: moreContrasting(accent, ink))
    )

    // The kit's own font file is registered as family "brand" by FontRegistry.registerBrandFont when no typography is
    // given.
    val typography = kit.brand.typography
    val brandFont = FontRef(family = BRAND_FAMILY, weight = 600)
    val others = kit.logos.keys.filter { it != LogoVariant.PRIMARY }
    val variants = listOf(LogoVariant.PRIMARY) + others

    return BrandTokens(
        colors = colors,
        display = typography?.display ?: brandFont,
        text = typography?.text ?: brandFont,
        logos = variants.associateWith { logoRefs[it] ?: defaultLogoRefs.getValue(it) },
        logoAspects = variants.associateWith { variant ->
            val image = if (variant == LogoVariant.PRIMARY) kit.logo else kit.logos.getValue(variant)
            image.width.toDouble() / image.height
        },
        revision = revision,
        logoInks = variants.mapNotNull { variant ->
            val image = if (variant == LogoVariant.PRIMARY) kit.logo else kit.logos.getValue(variant)
            logoInkOf(image)?.let { variant to it }
        }.toMap()
    )
}

private val hexRef = Regex("#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?")
private val tokenNames = setOf("primary", "secondary", "accent", "surface", "ink", "onPrimary", "onAccent")

/**
 * The color a ColorRef names: #RRGGBB, #RRGGBBAA, or a brand:<token> looked up in [tokens]. Throws
 * IllegalArgumentException for anything else.
 */
fun resolveColor(ref: ColorRef, tokens: BrandTokens): Color {
    if (ref.startsWith("brand:")) {
        val name = ref.removePrefix("brand:")
        require(name in tokenNames) {
            "unknown brand color \"$ref\"; use one of " + tokenNames.joinToString { "brand:$it" }
        }

        return tokens.colors[name] ?: throw IllegalArgumentException("the brand has no color \"$name\"")
    }

    require(hexRef.matches(ref)) { "color \"$ref\" must be #RRGGBB, #RRGGBBAA or brand:<token>" }
    val rgb = ref.substring(1, 7).toInt(16)
    val alpha = if (ref.length == 9) ref.substring(7, 9).toInt(16) else 255

    return Color(rgb shr 16 and 0xFF, rgb shr 8 and 0xFF, rgb and 0xFF, alpha)
}

private fun hueOf(color: Color): Double = Color.RGBtoHSB(color.red, color.green, color.blue, null)[0] * 360.0

/** HSL with hue in degrees, saturation and lightness in 0..1. */
private fun hsl(hue: Double, saturation: Double, lightness: Double): Color {
    val c = (1 - abs(2 * lightness - 1)) * saturation
    val h = (hue % 360 + 360) % 360 / 60
    val x = c * (1 - abs(h % 2 - 1))

    val (r, g, b) = when (h.toInt()) {
        0 -> Triple(c, x, 0.0)
        1 -> Triple(x, c, 0.0)
        2 -> Triple(0.0, c, x)
        3 -> Triple(0.0, x, c)
        4 -> Triple(x, 0.0, c)
        else -> Triple(c, 0.0, x)
    }

    val m = lightness - c / 2
    fun channel(v: Double) = ((v + m) * 255).toInt().coerceIn(0, 255)

    return Color(channel(r), channel(g), channel(b))
}

private fun moreContrasting(against: Color, second: Color): Color =
    if (contrastRatio(Color.WHITE, against) >= contrastRatio(second, against)) Color.WHITE else second
