package io.github.clacy44.creative.pipeline.model

import io.github.clacy44.creative.pipeline.document.FontRef
import io.github.clacy44.creative.pipeline.document.LogoVariant
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.format.formatProblems
import io.github.clacy44.creative.pipeline.render.brandFamilies
import io.github.clacy44.creative.pipeline.render.bundledFonts
import java.awt.Color
import java.awt.Font
import java.awt.FontFormatException
import java.awt.image.BufferedImage
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The creative part of the image prompt, used when brand.json gives none; the names in braces are filled in
 * for each product.
 */
const val DEFAULT_PROMPT_TEMPLATE =
    "A product photograph of {product}: {description}. Style: {style}. For {audience} in {region}."

/** The names a prompt template may use in braces. */
val promptPlaceholders = setOf("product", "description", "style", "audience", "region")

/** Finds each {name} in a prompt template; shared so that checking and filling a template agree on what a name is. */
internal val promptPlaceholderPattern = Regex("\\{(\\w+)\\}")

/**
 * The brand kit file exactly as written: paths and colours are still text.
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
    // the logo variants brand.json names; PRIMARY stays in [logo]
    val logos: Map<LogoVariant, BufferedImage> = emptyMap()
)

private val hexColorPattern = Regex("#[0-9a-fA-F]{6}")

/** Parses exactly #RRGGBB, in either case; anything else gives null. */
fun parseHexColor(text: String): Color? =
    if (hexColorPattern.matches(text)) Color(text.substring(1).toInt(16)) else null

/** Loads brand.json and the logo and font beside it. Throws [InvalidInputException] listing every problem. */
fun loadBrandKit(brandFile: Path): BrandKit =
    // Absolute first: a bare file name has no parent.
    loadBrandKit(readInputFile("brand kit", brandFile), brandFile.toAbsolutePath().parent, "brand kit")

/**
 * Loads the kit whose brand.json says [brandText], with the logo, the logo variants and the font that it names found
 * under [folder] (the folder brand.json is in). The same load as [loadBrandKit] for a caller that has already read the
 * text (so that what it validates is exactly what it read, and nothing has to be written beside the file to be read
 * again). Throws [InvalidInputException] listing every problem.
 */
fun loadBrandKit(brandText: String, folder: Path): BrandKit = loadBrandKit(
    brandText,
    folder.toAbsolutePath(),
    "brand kit"
)

private fun loadBrandKit(brandText: String, folder: Path, what: String): BrandKit {
    val brand = parseBrandText(brandText, what)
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

/** Lists each palette colour that is not #RRGGBB; a brand with no palette has none to check. */
private fun paletteProblems(colors: BrandColors?): List<InputProblem> {
    colors ?: return emptyList()
    return listOf(
        "primary" to colors.primary, "secondary" to colors.secondary, "surface" to colors.surface,
        "ink" to colors.ink, "onAccent" to colors.onAccent
    ).filter { parseHexColor(it.second) == null }
        .map { InputProblem("colors.${it.first}", ProblemKind.INVALID, "colors.${it.first} must be #RRGGBB, but is \"${it.second}\"") }
}

/**
 * Lists a typography face whose family is not one of the bundled families, or whose weight that family does not have.
 * The two messages name the choices, so the brand file can be fixed from the message alone.
 */
private fun typographyProblems(typography: Typography?): List<InputProblem> {
    typography ?: return emptyList()
    val families = bundledFonts().brandFamilies()
    return listOf("display" to typography.display, "text" to typography.text).mapNotNull { (role, face) ->
        val family = families.firstOrNull { it.family.equals(face.family, ignoreCase = true) }
        val message = when {
            family == null ->
                "typography.$role family \"${face.family}\" is not a bundled font; use one of ${families.joinToString(", ") { it.family }}"
            face.weight !in family.weights ->
                "typography.$role weight ${face.weight} is not available in ${family.family}; use one of ${family.weights.joinToString(", ")}"
            else -> null
        }
        message?.let { InputProblem("typography.$role", ProblemKind.UNKNOWN, it) }
    }
}

private val formatSizeToken = Regex("(\\d{1,5})x(\\d{1,5})")

/**
 * Lists each entry of brand.json's "formats" that is neither a preset id (or "all") nor a WIDTHxHEIGHT size in range.
 * Whether an id names a real preset is decided when the run chooses its formats, because the studio adds formats of its
 * own.
 */
private fun formatTokenProblems(tokens: List<String>): List<InputProblem> = listOfNotNull(
    if (tokens.map { it.trim() }.distinct().size > 1 && tokens.any { it.trim() == "all" }) {
        InputProblem("formats", ProblemKind.INVALID, "formats: all cannot be combined with other formats")
    } else {
        null
    }
) + tokens.flatMapIndexed { index, raw ->
    val token = raw.trim()
    val size = formatSizeToken.matchEntire(token)
    when {
        size != null -> formatProblems(customFormat(size.groupValues[1].toInt(), size.groupValues[2].toInt()))
            .map { InputProblem("formats", ProblemKind.INVALID, "formats: $it", index = index) }
        slugPattern.matches(token) -> emptyList()
        else -> listOf(
            InputProblem(
                "formats",
                ProblemKind.INVALID,
                "formats: \"$raw\" is not a format id or WIDTHxHEIGHT such as 600x300",
                index = index
            )
        )
    }
}

/** Lists a blank call to action or legal line. An entry may leave either out, but not leave it empty. */
private fun adCopyProblems(adCopy: Map<String, AdCopy>): List<InputProblem> = buildList {
    adCopy.forEach { (locale, copy) ->
        if (copy.cta != null && copy.cta.isBlank()) add(
            InputProblem("adCopy.cta", ProblemKind.BLANK, "adCopy[$locale].cta must not be blank", key = locale)
        )
        if (copy.legal != null && copy.legal.isBlank()) add(
            InputProblem("adCopy.legal", ProblemKind.BLANK, "adCopy[$locale].legal must not be blank", key = locale)
        )
    }
}

/** The names brand.json's "logos" may use: every variant except the primary, which is "logo". */
private val extraLogoNames: Map<String, LogoVariant> =
    LogoVariant.entries.filter { it != LogoVariant.PRIMARY }.associateBy { it.name.lowercase() }

/** Reads the logo variants brand.json names, beside it, and lists the ones that cannot be used. */
private fun loadLogoVariants(brand: Brand, folder: Path): Pair<Map<LogoVariant, BufferedImage>, List<InputProblem>> {
    val problems = mutableListOf<InputProblem>()
    val logos = linkedMapOf<LogoVariant, BufferedImage>()
    brand.logos.forEach { (name, file) ->
        val variant = extraLogoNames[name]
        if (variant == null) {
            problems += InputProblem(
                "logos", ProblemKind.INVALID,
                "logos[\"$name\"] is not a logo variant; use ${extraLogoNames.keys.joinToString(", ")} (the primary logo is \"logo\")", key = name
            )
            return@forEach
        }
        val image = try {
            ImageIO.read(folder.resolve(file).toFile())
        } catch (e: IOException) {
            null
        } catch (e: InvalidPathException) {
            null
        }
        if (image == null) {
            problems += InputProblem(
                "logos",
                ProblemKind.INVALID,
                "logos[\"$name\"] \"$file\" is missing or not a readable image (paths are relative to $folder)",
                key = name
            )
        } else {
            logos[variant] = image
        }
    }
    return logos to problems
}

/** Lists what is wrong with a prompt template: it is blank, or it uses a {name} that is not a known placeholder. */
private fun promptTemplateProblems(template: String): List<InputProblem> {
    if (template.isBlank()) return listOf(
        InputProblem("promptTemplate", ProblemKind.BLANK, "promptTemplate must not be blank")
    )
    val names = promptPlaceholders.map { "{$it}" }
    val known = names.dropLast(1).joinToString(", ") + " and " + names.last()
    val unknownNames = promptPlaceholderPattern.findAll(template).map { it.groupValues[1] }.distinct()
        .filter { it !in promptPlaceholders }
    return unknownNames.map { InputProblem("promptTemplate", ProblemKind.UNKNOWN, "promptTemplate uses {$it}, but only $known are known") }.toList()
}

private fun parseBrandText(text: String, what: String): Brand =
    try {
        Json.decodeFromString<Brand>(text)
    } catch (e: SerializationException) {
        throw invalidInput(what, listOf(jsonIssue(e)))
    }
