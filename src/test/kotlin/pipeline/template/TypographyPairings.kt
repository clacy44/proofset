package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.brandFamilies

/** A typography a brand kit can name: a family and a weight for each face. */
internal class Pairing(
    val name: String,
    val display: FontRef,
    val text: FontRef
)

/** The example brand's tokens with the typography of [pairing] in place of its own. */
internal fun ExampleBrand.under(pairing: Pairing) = BrandTokens(
    tokens.colors,
    pairing.display,
    pairing.text,
    tokens.logos,
    tokens.logoAspects,
    tokens.revision
)

/**
 * The typographies the weight rule is tested with: each bundled family at its lightest and at its heaviest weight for
 * both faces, the two ends set against each other, and the two pairings the contact sheets show (Playfair Display 900
 * with Inter 400, Oswald 500 with Inter 400).
 */
internal val typographyPairings: List<Pairing> by lazy {
    val families = exampleFonts.brandFamilies().filter { it.source == "bundled" }
    val ends = families.flatMap { f ->
        listOf(f.weights.min(), f.weights.max()).map { w -> Pairing("${f.family} $w", FontRef(f.family, w), FontRef(f.family, w)) }
    }
    ends + listOf(
        Pairing("Playfair Display 900 / Inter 400", FontRef("Playfair Display", 900), FontRef("Inter", 400)),
        Pairing("Oswald 500 / Inter 400", FontRef("Oswald", 500), FontRef("Inter", 400)),
        Pairing("Inter 100 / Inter 900", FontRef("Inter", 100), FontRef("Inter", 900)),
        Pairing("Inter 900 / Inter 100", FontRef("Inter", 900), FontRef("Inter", 100))
    )
}
