package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.decodeDocument
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.model.BrandColors
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.model.Typography
import io.github.clacy44.creative.pipeline.model.loadBrandKit
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.brandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import java.awt.image.BufferedImage
import java.nio.file.Path
import java.util.Locale
import javax.imageio.ImageIO

/** The MigaSol kit as the addendum describes it: Outfit for display and text, the espresso and cream palette. */
internal val migasolKit: BrandKit by lazy {
    val kit = loadBrandKit(Path.of("examples/migasol/brand.json"))
    val brand = kit.brand.copy(
        colors = BrandColors(
            primary = "#49271A",
            secondary = "#B5561C",
            surface = "#FDF2E2",
            ink = "#49271A",
            onAccent = "#49271A"
        ),
        typography = Typography(display = FontRef("Outfit", 800), text = FontRef("Outfit", 500))
    )
    BrandKit(brand, kit.logo, kit.font, kit.textColor, kit.accentColor)
}

internal val migasolTokens: BrandTokens by lazy { brandTokens(migasolKit) }

/** One registry for all tests: loading the bundled files is the slow part. */
internal val testFonts: FontRegistry by lazy { bundledFonts() }

private fun read(path: String): BufferedImage = ImageIO.read(Path.of(path).toFile())

/** The seed pictures under examples/migasol: the logo, and two photographs by reference. */
internal val seedImages: ImageSource by lazy {
    val logo = migasolKit.logo
    val scene = read("examples/migasol/assets/maple-style-syrup/generated-1x1-850832e7.jpg")
    val pack = read("examples/migasol/assets/hot-cake-mix/reference.png")
    ImageSource { ref ->
        when (ref) {
            "logo/primary" -> logo
            "ast_7k2m9q4x1c8p", "scene" -> scene
            "pack" -> pack
            else -> null
        }
    }
}

internal fun migasolContext(images: ImageSource = seedImages, locale: Locale = Locale.forLanguageTag("es-MX")) =
    RenderContext(migasolTokens, testFonts, images, locale)

/** The B.5 example of the contract, as the lane's test resource has it. */
internal fun b5Document(): CreativeDocument =
    decodeDocument(
        object {}
            .javaClass
            .getResourceAsStream("/documents/b5-migasol-social-square-es-mx.json")!!
            .readBytes()
            .decodeToString()
    )
