package io.github.clacy44.creative.pipeline.model

import io.github.clacy44.creative.pipeline.document.style.FontRef
import java.awt.Color
import java.awt.Font
import java.awt.FontFormatException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlinx.serialization.Serializable

/**
 * The creative part of the image prompt, used when brand.json gives none; the names in braces are filled in
 * for each product.
 */
const val DEFAULT_PROMPT_TEMPLATE =
    "A product photograph of {product}: {description}. Style: {style}. For {audience} in {region}."

/** The names a prompt template may use in braces. */
val promptPlaceholders = setOf("product", "description", "style", "audience", "region")

/** Finds each {name} in a prompt template; shared so that checking and filling a template agree on what a name is. */
internal val promptPlaceholderPattern = Regex("\\{(\\w+)}")

/**
 * The brand kit file exactly as written: paths and colors are still text.
 * The promptTemplate is the creative part of the image prompt, with {product}, {description}, {style}, {audience}
 * and {region} filled in for each product. The framing and no-text rules are added by the pipeline and cannot be
 * edited here.
 */
@Serializable
data class Brand(
    val name: String,
    val logo: String,
    val font: String,
    val textColor: String,
    val accentColor: String,
    val imageStyle: String,
    val promptTemplate: String = DEFAULT_PROMPT_TEMPLATE,
    val prohibitedWords: List<String> = emptyList(),
    val prohibitedWordsByLocale: Map<String, List<String>> = emptyMap(),
    val colors: BrandColors? = null, // null: derived from accentColor and textColor
    val typography: Typography? = null, // null: the "font" file for everything
    // "secondary" | "mark" | "light" | "dark" -> path; "logo" stays the primary
    val logos: Map<String, String> = emptyMap(),
    val template: String = "diagonal",
    val formats: List<String> = emptyList(), // preset ids or WxH tokens; empty = the default set
    val adCopy: Map<String, AdCopy> = emptyMap() // locale ("en", "es-MX") -> brand-approved CTA and legal line
)

/** The brand's own palette; accent is accentColor and onPrimary is textColor. All are #RRGGBB. */
@Serializable
data class BrandColors(
    val primary: String,
    val secondary: String,
    val surface: String,
    val ink: String,
    val onAccent: String
)

/** The two typefaces of the brand's ads: headline and the rest. */
@Serializable
data class Typography(
    val display: FontRef,
    val text: FontRef
)

/** The call to action and legal line the brand approves for one locale. */
@Serializable
data class AdCopy(
    val cta: String? = null,
    val legal: String? = null
)

private val hexColorPattern = Regex("#[0-9a-fA-F]{6}")

/** Parses exactly #RRGGBB, in either case; anything else gives null. */
fun parseHexColor(text: String): Color? =
    if (hexColorPattern.matches(text)) Color(text.substring(1).toInt(16)) else null

internal fun loadKitText(brandText: String, folder: Path): BrandKit {
    val brand = parseBrandText(brandText)
    val logo = try {
        ImageIO.read(folder.resolve(brand.logo).toFile())
    } catch (_: IOException) {
        null
    } catch (_: InvalidPathException) {
        null
    }
    val font = try {
        // From a stream, not the file: createFont(File) keeps the file open, which blocks deleting it on Windows.
        Files.newInputStream(folder.resolve(brand.font)).use { Font.createFont(Font.TRUETYPE_FONT, it) }
    } catch (_: IOException) {
        null
    } catch (_: FontFormatException) {
        null
    } catch (_: InvalidPathException) {
        null
    }
    val textColor = parseHexColor(brand.textColor)
    val accentColor = parseHexColor(brand.accentColor)
    val (logos, logoProblems) = loadLogoVariants(brand, folder)

    // Each problem is made here with its field and kind (the field is the name brand.json uses), so nothing reads a
    // sentence back.
    val problems = buildList {
        if (brand.name.isBlank()) add(InputProblem("name", ProblemKind.BLANK, "name must not be blank"))
        if (brand.imageStyle.isBlank()) add(
            InputProblem("imageStyle", ProblemKind.BLANK, "imageStyle must not be blank")
        )
        addAll(promptTemplateProblems(brand.promptTemplate))
        if (logo == null) add(
            InputProblem(
                "logo",
                ProblemKind.INVALID,
                "logo \"${brand.logo}\" is missing or not a readable image (paths are relative to $folder)"
            )
        )
        if (font == null) add(
            InputProblem(
                "font",
                ProblemKind.INVALID,
                "font \"${brand.font}\" is missing or not a TrueType font (paths are relative to $folder)"
            )
        )
        if (textColor == null) add(
            InputProblem(
                "textColor",
                ProblemKind.INVALID,
                "textColor must be #RRGGBB, but is \"${brand.textColor}\""
            )
        )
        if (accentColor == null) add(
            InputProblem(
                "accentColor",
                ProblemKind.INVALID,
                "accentColor must be #RRGGBB, but is \"${brand.accentColor}\""
            )
        )
        addAll(paletteProblems(brand.colors))
        addAll(typographyProblems(brand.typography))
        addAll(logoProblems)
        addAll(adCopyProblems(brand.adCopy))
        addAll(formatTokenProblems(brand.formats))
        if (brand.prohibitedWords.any { it.isBlank() }) {
            add(InputProblem("prohibitedWords", ProblemKind.BLANK, "prohibitedWords must not contain a blank word"))
        }
        brand.prohibitedWordsByLocale.forEach { (locale, words) ->
            if (words.any { it.isBlank() }) {
                add(
                    InputProblem(
                        "prohibitedWordsByLocale",
                        ProblemKind.BLANK,
                        "prohibitedWordsByLocale[$locale] must not contain a blank word",
                        key = locale
                    )
                )
            }
        }
    }
    // The null checks repeat problems already listed; they let the compiler treat the values as present below.
    if (problems.isNotEmpty() || logo == null || font == null || textColor == null || accentColor == null) {
        throw invalidInput("brand kit", problems)
    }
    return BrandKit(brand, logo, font, textColor, accentColor, logos)
}
