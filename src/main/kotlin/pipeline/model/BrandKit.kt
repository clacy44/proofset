package io.github.clacy44.creative.pipeline.model

import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.render.text.FontFamilyInfo
import io.github.clacy44.creative.pipeline.render.text.brandFamilies
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.IOException
import java.nio.file.InvalidPathException
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * The brand ready to draw with: logo decoded, font loaded, colors parsed.
 * A plain class because comparing images for equality is meaningless.
 */
class BrandKit(
    val brand: Brand,
    val logo: BufferedImage,
    val font: Font,
    val textColor: Color,
    val accentColor: Color,
    // the logo variants brand.json names; PRIMARY stays in [logo]
    val logos: Map<LogoVariant, BufferedImage> = emptyMap()
)

/** Loads brand.json and the logo and font beside it. Throws [InvalidInputException] listing every problem. */
fun loadBrandKit(brandFile: Path): BrandKit =
    // Absolute first: a bare file name has no parent.
    loadKitText(readInputFile("brand kit", brandFile), brandFile.toAbsolutePath().parent, bundledFonts().brandFamilies())

/**
 * Loads the kit whose brand.json says [brandText], with the logo, the logo variants and the font that it names found
 * under [folder] (the folder brand.json is in). The same load as [loadBrandKit] for a caller that has already read the
 * text (so that what it validates is exactly what it read, and nothing has to be written beside the file to be read
 * again). The typography may name any family of [families] (the bundled ones unless the caller knows more). Throws
 * [InvalidInputException] listing every problem.
 */
fun loadBrandKit(
    brandText: String,
    folder: Path,
    families: List<FontFamilyInfo> = bundledFonts().brandFamilies()
): BrandKit = loadKitText(brandText, folder.toAbsolutePath(), families)

/** The names brand.json's "logos" may use: every variant except the primary, which is "logo". */
private val extraLogoNames: Map<String, LogoVariant> =
    LogoVariant.entries.filter { it != LogoVariant.PRIMARY }.associateBy { it.name.lowercase() }

/** The logo [images] a brand.json names, and the [problems] of the ones that cannot be used. */
internal data class LoadedLogos(
    val images: Map<LogoVariant, BufferedImage>,
    val problems: List<InputProblem>
)

/** Reads the logo variants brand.json names, beside it, and lists the ones that cannot be used. */
internal fun loadLogoVariants(brand: Brand, folder: Path): LoadedLogos {
    val problems = mutableListOf<InputProblem>()
    val logos = linkedMapOf<LogoVariant, BufferedImage>()

    brand.logos.forEach { (name, file) ->
        val variant = extraLogoNames[name]

        if (variant == null) {
            val known = extraLogoNames.keys.joinToString(", ")
            problems += InputProblem(
                field = "logos",
                kind = ProblemKind.INVALID,
                message = "logos[\"$name\"] is not a logo variant; use $known (the primary logo is \"logo\")",
                key = name
            )
            return@forEach
        }

        val image = try {
            ImageIO.read(folder.resolve(file).toFile())
        } catch (_: IOException) {
            null
        } catch (_: InvalidPathException) {
            null
        }

        if (image == null)
            problems += InputProblem(
                field = "logos",
                kind = ProblemKind.INVALID,
                message = "logos[\"$name\"] \"$file\" is missing or not a readable image (paths are relative to $folder)",
                key = name
            )
        else
            logos[variant] = image
    }

    return LoadedLogos(logos, problems)
}

internal fun parseBrandText(text: String): Brand =
    try {
        Json.decodeFromString<Brand>(text)
    } catch (e: SerializationException) {
        throw invalidInput("brand kit", listOf(jsonIssue(e)))
    }
