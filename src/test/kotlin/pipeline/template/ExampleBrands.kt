package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.model.AdCopy
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.model.loadBrandKit
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.brandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import java.awt.image.BufferedImage
import java.nio.file.Path
import java.util.Locale
import javax.imageio.ImageIO

/** The copy one example brand runs in one locale. */
internal class ExampleCopy(
    val headline: String,
    val eyebrow: String,
    val subheadline: String,
    val cta: String,
    val legal: String,
    val badge: List<String>
)

/** A product of an example brand with the picture the contact sheets use as its hero. */
internal class ExampleProduct(
    val id: String,
    val name: String,
    val picture: String
)

/**
 * An example brand as the templates are tested with it: the kit read from examples/<brand>/brand.json, which carries
 * the brand-kit fields of the contract's E.3 and the addendum's section 4 (one source of truth with the command line),
 * its tokens, its products and its copy per locale. The call to action and the legal line come from the kit's adCopy;
 * the rest of the copy is the tests' own.
 */
internal class ExampleBrand(
    val id: String,
    val kit: BrandKit,
    val products: List<ExampleProduct>,
    val copy: Map<String, ExampleCopy>
) {
    val tokens: BrandTokens = brandTokens(kit)

    private val pictures: Map<String, BufferedImage> =
        products.associate { "hero/${it.id}" to ImageIO.read(Path.of(it.picture).toFile()) }

    val images = ImageSource { ref -> if (ref == "logo/primary") kit.logo else pictures[ref] }

    fun context(locale: String) = RenderContext(tokens, exampleFonts, images, Locale.forLanguageTag(locale))

    fun content(product: ExampleProduct, locale: String, withHero: Boolean = true): CreativeContent {
        val c = copy.getValue(locale)
        return CreativeContent(
            productId = product.id, locale = locale, headline = c.headline, eyebrow = c.eyebrow, subheadline = c.subheadline,
            cta = c.cta, legal = c.legal, badge = c.badge, hero = if (withHero) "hero/${product.id}" else null
        )
    }
}

internal val exampleLocales = listOf("en", "es-MX")

internal val exampleFonts: FontRegistry by lazy { bundledFonts() }

/** The kit as the example's brand.json describes it, with the copy that brand.json holds for a locale. */
private fun adCopyOf(kit: BrandKit, locale: String): AdCopy = checkNotNull(kit.brand.adCopy[locale]) { "brand.json has no adCopy for $locale" }

/** MigaSol: espresso and cream (addendum section 4), template arch, the copy of section 4. */
internal val migasol: ExampleBrand by lazy {
    val kit = loadBrandKit(Path.of("examples/migasol/brand.json"))
    ExampleBrand(
        "migasol", kit,
        listOf(
            ExampleProduct("hot-cake-mix", "Hot Cake Mix", "examples/migasol/assets/hot-cake-mix/reference.png"),
            ExampleProduct(
                "maple-style-syrup",
                "Maple Style Syrup",
                "examples/migasol/assets/maple-style-syrup/generated-1x1-850832e7.jpg"
            )
        ),
        mapOf(
            "en" to ExampleCopy(
                "Good mornings start here",
                "New in Mexico",
                "Breakfast favorites, ready in minutes.",
                adCopyOf(kit, "en").cta!!,
                adCopyOf(kit, "en").legal!!,
                listOf("New")
            ),
            "es-MX" to ExampleCopy(
                "Aquí empiezan las buenas mañanas", "Nuevo en México", "Tus favoritos del desayuno, listos en minutos.",
                adCopyOf(kit, "es-MX").cta!!, adCopyOf(kit, "es-MX").legal!!, listOf("Nuevo")
            )
        )
    )
}

/**
 * Larkwell: the colors, template and ad copy of brand.json (the contract's E.3, Outfit as in the addendum). brand.json
 * has no badge, so the tests add one ("New", "Nuevo") to have it laid out on this brand too.
 */
internal val larkwell: ExampleBrand by lazy {
    val kit = loadBrandKit(Path.of("examples/larkwell/brand.json"))
    ExampleBrand(
        "larkwell", kit,
        listOf(
            ExampleProduct(
                "citrus-sparkling-water",
                "Citrus Sparkling Water",
                "examples/larkwell/assets/citrus-sparkling-water/hero.jpg"
            ),
            ExampleProduct(
                "sea-salt-dark-chocolate",
                "Sea Salt Dark Chocolate",
                "examples/larkwell/assets/sea-salt-dark-chocolate/generated-1x1-14fb5dc6.jpg"
            )
        ),
        mapOf(
            "en" to ExampleCopy(
                "Refresh your everyday",
                "Summer refresh",
                "Small treats for long summer days.",
                adCopyOf(kit, "en").cta!!,
                adCopyOf(kit, "en").legal!!,
                listOf("New")
            ),
            "es-MX" to ExampleCopy(
                "Refresca tu día",
                "Verano Larkwell",
                "Pequeños gustos para los largos días de verano.",
                adCopyOf(kit, "es-MX").cta!!,
                adCopyOf(kit, "es-MX").legal!!,
                listOf("Nuevo")
            )
        )
    )
}

internal val exampleBrands: List<ExampleBrand> get() = listOf(migasol, larkwell)
