package io.github.clacy44.creative.model

import java.awt.Color
import java.awt.Font
import java.awt.FontFormatException
import java.awt.image.BufferedImage
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The brand kit file exactly as written: paths and colours are still text. */
@Serializable
data class Brand(
    val name: String,
    val logo: String,
    val font: String,
    val textColor: String,
    val accentColor: String,
    val imageStyle: String,
    val prohibitedWords: List<String> = emptyList(),
    val prohibitedWordsByLocale: Map<String, List<String>> = emptyMap(),
)

/**
 * The brand ready to draw with: logo decoded, font loaded, colours parsed.
 * A plain class because comparing images for equality is meaningless.
 */
class BrandKit(
    val brand: Brand,
    val logo: BufferedImage,
    val font: Font,
    val textColor: Color,
    val accentColor: Color,
)

private val hexColorPattern = Regex("#[0-9a-fA-F]{6}")

/** Parses exactly #RRGGBB, in either case; anything else gives null. */
fun parseHexColor(text: String): Color? =
    if (hexColorPattern.matches(text)) Color(text.substring(1).toInt(16)) else null

/** Loads brand.json and the logo and font beside it. Throws [InvalidInputException] listing every problem. */
fun loadBrandKit(brandFile: Path): BrandKit {
    val brand = readBrand(brandFile)
    // Absolute first: a bare file name has no parent.
    val folder = brandFile.toAbsolutePath().parent
    val logo = try {
        ImageIO.read(folder.resolve(brand.logo).toFile())
    } catch (e: IOException) {
        null
    } catch (e: InvalidPathException) {
        null
    }
    val font = try {
        // From a stream, not the file: createFont(File) keeps the file open, which blocks deleting it on Windows.
        Files.newInputStream(folder.resolve(brand.font)).use { Font.createFont(Font.TRUETYPE_FONT, it) }
    } catch (e: IOException) {
        null
    } catch (e: FontFormatException) {
        null
    } catch (e: InvalidPathException) {
        null
    }
    val textColor = parseHexColor(brand.textColor)
    val accentColor = parseHexColor(brand.accentColor)

    val problems = buildList {
        if (brand.name.isBlank()) add("name must not be blank")
        if (brand.imageStyle.isBlank()) add("imageStyle must not be blank")
        if (logo == null) add("logo \"${brand.logo}\" is missing or not a readable image (paths are relative to $folder)")
        if (font == null) add("font \"${brand.font}\" is missing or not a TrueType font (paths are relative to $folder)")
        if (textColor == null) add("textColor must be #RRGGBB, but is \"${brand.textColor}\"")
        if (accentColor == null) add("accentColor must be #RRGGBB, but is \"${brand.accentColor}\"")
        if (brand.prohibitedWords.any { it.isBlank() }) add("prohibitedWords must not contain a blank word")
        brand.prohibitedWordsByLocale.forEach { (locale, words) ->
            if (words.any { it.isBlank() }) add("prohibitedWordsByLocale[$locale] must not contain a blank word")
        }
    }
    // The null checks repeat problems already listed; they let the compiler treat the values as present below.
    if (problems.isNotEmpty() || logo == null || font == null || textColor == null || accentColor == null) {
        throw InvalidInputException("brand kit", problems)
    }
    return BrandKit(brand, logo, font, textColor, accentColor)
}

private fun readBrand(file: Path): Brand {
    try {
        return Json.decodeFromString<Brand>(Files.readString(file))
    } catch (e: NoSuchFileException) {
        throw InvalidInputException("brand kit", listOf("file not found: $file"))
    } catch (e: IOException) {
        throw InvalidInputException("brand kit", listOf("cannot read $file: ${e.message}"))
    } catch (e: SerializationException) {
        throw InvalidInputException("brand kit", listOf(e.message ?: "invalid JSON"))
    }
}
