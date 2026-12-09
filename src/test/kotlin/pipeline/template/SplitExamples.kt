package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.template.product.ProductCut
import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import io.github.clacy44.creative.studio.picture.cutout.CutOutcome
import io.github.clacy44.creative.studio.picture.cutout.cutOutOriginal
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import javax.imageio.ImageIO

/**
 * An example product as the seeded campaigns show it: the product alone (examples/<brand>/assets/<product>/cutout.png,
 * cut as the seed cuts it, so that it is trimmed and its place in the picture it came from is known) over its backdrop
 * (backdrop.jpg or backdrop.png), two pictures and not one photograph. [content] holds the product and the backdrop
 * where the single-photograph content holds a hero; [context] draws it.
 */
internal class SplitExample(
    val brand: ExampleBrand,
    val product: ExampleProduct
) {

    private val folder: Path = Path.of("examples/${brand.id}/assets/${product.id}")
    private val cut: CutOutcome.CutOut = checkNotNull(cutOutOriginal(Files.readAllBytes(folder.resolve("cutout.png"))) as? CutOutcome.CutOut) { "${folder.resolve("cutout.png")} cannot be cut" }
    private val backdrop: BufferedImage = ImageIO.read(
        listOf("backdrop.jpg", "backdrop.png").map { folder.resolve(it) }.first { Files.isRegularFile(it) }.toFile()
    )
    val facts: CutoutFacts = cut.facts
    private val cutRef = "cutout/${product.id}"
    private val backdropRef = "backdrop/${product.id}"

    private val images = ImageSource { ref ->
        when (ref) {
            cutRef -> cut.cutout
            backdropRef -> backdrop
            else -> brand.images.image(ref)
        }
    }

    fun context(locale: String) = RenderContext(brand.tokens, exampleFonts, images, Locale.forLanguageTag(locale))

    fun content(locale: String): CreativeContent = brand.content(product, locale, withHero = false).copy(
        product = ProductCut(
            cutRef,
            facts.canvasWidth,
            facts.canvasHeight,
            facts.x,
            facts.y,
            cut.cutout.width,
            cut.cutout.height
        ),
        backdrop = backdropRef
    )
}

/** Every example product of every example brand as the seeded campaigns show it. */
internal val splitExamples: List<SplitExample> by lazy { exampleBrands.flatMap { brand -> brand.products.map { SplitExample(brand, it) } } }
