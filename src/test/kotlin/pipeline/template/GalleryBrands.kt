package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.BrandColors
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.model.Typography
import io.github.clacy44.creative.pipeline.model.parseHexColor
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.brandTokens
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.lang.ref.SoftReference
import java.util.Locale
import javax.imageio.ImageIO
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int

/**
 * The fixture of eight invented brands: src/test/resources/gallery-brands/briefs.json and one logo picture each under
 * logos/.
 */
private const val GALLERY_BRIEFS = "/gallery-brands/briefs.json"

/** The size of a stand-in picture; the hero window crops it as it crops a real one. */
private const val STAND_IN_SIZE = 1200

private val galleryJson = Json { ignoreUnknownKeys = true }

@Serializable
private class GalleryFile(val brands: List<GalleryEntry>)

@Serializable
private class GalleryEntry(
    val id: String,
    val name: String,
    val colors: BrandColors,
    val textColor: String,
    val accentColor: String,
    val display: List<JsonPrimitive>,
    val text: List<JsonPrimitive>,
    val imageStyle: String,
    val camp: GalleryCampaign
)

@Serializable
private class GalleryCampaign(
    val message: String,
    val translations: Map<String, String>,
    val products: List<GalleryProduct>,
    val copy: Map<String, GalleryCopy>
)

@Serializable
private class GalleryProduct(val name: String)

@Serializable
private class GalleryCopy(
    val eyebrow: String,
    val subheadline: String,
    val cta: String,
    val legal: String,
    val badge: List<String> = emptyList()
)

/**
 * A gallery brand as the layout tests use it: its kit and tokens, its products, its locales and its copy, with a
 * stand-in picture for every product.
 */
internal class GalleryBrand(
    val id: String,
    val kit: BrandKit,
    val productIds: List<String>,
    private val copy: Map<String, ExampleCopy>
) {

    val tokens: BrandTokens = brandTokens(kit)

    val locales: List<String> = copy.keys.toList()

    // The stand-ins are the bulk of a gallery brand (a 1200 px picture is 5.8 MB, and the proof's halved copies of it
    // are kept as long as it is), and the brands are a top-level lazy that every class of the JVM that asks for one
    // keeps for the JVM's life. So they are held softly: while a test uses them they stay, and
    // when the heap is wanted for something else they go, to be drawn again (a gradient: a few milliseconds) by the next test that asks.
    private var standIns = SoftReference<Map<String, BufferedImage>?>(null)

    @Synchronized
    private fun standIn(ref: String): BufferedImage? {
        val held = standIns.get() ?: productIds.withIndex().associate { (index, id) -> "hero/$id" to standInPicture(tokens, index) }.also { standIns = SoftReference(it) }
        return held[ref]
    }

    val images = ImageSource { ref -> if (ref == "logo/primary") kit.logo else standIn(ref) }

    fun context(locale: String) = RenderContext(tokens, exampleFonts, images, Locale.forLanguageTag(locale))

    /** The content of one creative: the brief's words in [locale] and the stand-in picture of [productId]. */
    fun content(productId: String, locale: String): CreativeContent {
        val c = copy.getValue(locale)

        return CreativeContent(
            productId = productId,
            locale = locale,
            headline = c.headline,
            eyebrow = c.eyebrow,
            subheadline = c.subheadline,
            cta = c.cta,
            legal = c.legal,
            badge = c.badge,
            hero = "hero/$productId"
        )
    }

    /**
     * The brand as a proof is run against it: its tokens, the bundled fonts, its locales and the words of its first
     * product.
     */
    fun proofCampaign() = ProofCampaign(
        tokens,
        exampleFonts,
        locales,
        emptyList(),
        locales.associateWith { content(productIds.first(), it) }
    )
}

/**
 * A picture that stands for a product photograph: a diagonal gradient from the brand's secondary to its accent color.
 */
private fun standInPicture(tokens: BrandTokens, index: Int): BufferedImage {
    val image = BufferedImage(STAND_IN_SIZE, STAND_IN_SIZE, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    val from = tokens.colors.getValue(if (index % 2 == 0) "secondary" else "accent")
    val to = tokens.colors.getValue(if (index % 2 == 0) "accent" else "secondary")
    g.paint = GradientPaint(0f, 0f, from, STAND_IN_SIZE.toFloat(), STAND_IN_SIZE.toFloat(), to)
    g.fillRect(0, 0, STAND_IN_SIZE, STAND_IN_SIZE)
    g.dispose()
    return image
}

/** A face as briefs.json writes it: the family, then the weight. */
private fun List<JsonPrimitive>.toFontRef() = FontRef(this[0].content, this[1].int)

private fun slug(name: String) = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

private fun galleryEntries(): List<GalleryEntry> {
    val text = checkNotNull(GalleryFile::class.java.getResourceAsStream(GALLERY_BRIEFS)) { "$GALLERY_BRIEFS is missing from the test resources" }
        .use { String(it.readAllBytes(), Charsets.UTF_8) }
    return galleryJson.decodeFromString(GalleryFile.serializer(), text).brands
}

private fun GalleryEntry.toBrand(): GalleryBrand {
    val logo = checkNotNull(GalleryFile::class.java.getResourceAsStream("/gallery-brands/logos/$id.png")) { "the logo of $id is missing" }
        .use { ImageIO.read(it) }
    val brand = Brand(
        name = name,
        logo = "logo.png",
        font = "Inter-SemiBold.ttf",
        textColor = textColor,
        accentColor = accentColor,
        imageStyle = imageStyle,
        colors = colors,
        typography = Typography(display.toFontRef(), text.toFontRef())
    )
    // The kit's own font file is only the fallback of a brand without typography; these brands name theirs.
    val kit = BrandKit(
        brand,
        logo,
        migasol.kit.font,
        checkNotNull(parseHexColor(textColor)),
        checkNotNull(parseHexColor(accentColor))
    )
    val words = camp.copy.mapValues { (locale, c) ->
        val headline = if (locale == "en") camp.message else camp.translations.getValue(locale)
        ExampleCopy(headline, c.eyebrow, c.subheadline, c.cta, c.legal, c.badge)
    }
    return GalleryBrand(id, kit, camp.products.map { slug(it.name) }, words)
}

/**
 * The eight gallery brands: invented, with a wordmark logo each, so wide that the smallest banners cannot hold it at
 * the old floor.
 */
internal val galleryBrands: List<GalleryBrand> by lazy { galleryEntries().map { it.toBrand() } }
