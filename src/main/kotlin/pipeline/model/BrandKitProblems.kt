package io.github.clacy44.creative.pipeline.model

import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.format.formatProblems
import io.github.clacy44.creative.pipeline.render.text.brandFamilies
import io.github.clacy44.creative.pipeline.render.text.bundledFonts

/** Lists each palette color that is not #RRGGBB; a brand with no palette has none to check. */
internal fun paletteProblems(colors: BrandColors?): List<InputProblem> {
    colors ?: return emptyList()

    val swatches = listOf(
        "primary" to colors.primary,
        "secondary" to colors.secondary,
        "surface" to colors.surface,
        "ink" to colors.ink,
        "onAccent" to colors.onAccent
    )

    return swatches
        .filter { (_, value) -> parseHexColor(value) == null }
        .map { (name, value) ->
            InputProblem("colors.$name", ProblemKind.INVALID, "colors.$name must be #RRGGBB, but is \"$value\"")
        }
}

/**
 * Lists a typography face whose family is not one of the bundled families, or whose weight that family does not have.
 * The two messages name the choices, so the brand file can be fixed from the message alone.
 */
internal fun typographyProblems(typography: Typography?): List<InputProblem> {
    typography ?: return emptyList()
    val families = bundledFonts().brandFamilies()

    return listOf("display" to typography.display, "text" to typography.text).mapNotNull { (role, face) ->
        val family = families.firstOrNull { it.family.equals(face.family, ignoreCase = true) }

        val message = when {
            family == null ->
                "typography.$role family \"${face.family}\" is not a bundled font; " +
                    "use one of ${families.joinToString(", ") { it.family }}"
            face.weight !in family.weights ->
                "typography.$role weight ${face.weight} is not available in ${family.family}; " +
                    "use one of ${family.weights.joinToString(", ")}"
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
internal fun formatTokenProblems(tokens: List<String>): List<InputProblem> {
    val allWithOthers = tokens.map { it.trim() }.distinct().size > 1 && tokens.any { it.trim() == "all" }
    val conflict = if (allWithOthers) {
        InputProblem("formats", ProblemKind.INVALID, "formats: all cannot be combined with other formats")
    } else {
        null
    }

    return listOfNotNull(conflict) + tokens.flatMapIndexed { index, raw ->
        val token = raw.trim()
        val size = formatSizeToken.matchEntire(token)

        when {
            size != null -> {
                val custom = customFormat(size.groupValues[1].toInt(), size.groupValues[2].toInt())
                formatProblems(custom).map {
                    InputProblem(
                        field = "formats",
                        kind = ProblemKind.INVALID,
                        message = "formats: $it",
                        index = index
                    )
                }
            }
            slugPattern.matches(token) -> emptyList()
            else -> listOf(
                InputProblem(
                    field = "formats",
                    kind = ProblemKind.INVALID,
                    message = "formats: \"$raw\" is not a format id or WIDTHxHEIGHT such as 600x300",
                    index = index
                )
            )
        }
    }
}

/** Lists a blank call to action or legal line. An entry may leave either out, but not leave it empty. */
internal fun adCopyProblems(adCopy: Map<String, AdCopy>): List<InputProblem> = buildList {
    adCopy.forEach { (locale, copy) ->
        if (copy.cta != null && copy.cta.isBlank()) {
            val problem = InputProblem(
                field = "adCopy.cta",
                kind = ProblemKind.BLANK,
                message = "adCopy[$locale].cta must not be blank",
                key = locale
            )
            add(problem)
        }
        if (copy.legal != null && copy.legal.isBlank()) {
            val problem = InputProblem(
                field = "adCopy.legal",
                kind = ProblemKind.BLANK,
                message = "adCopy[$locale].legal must not be blank",
                key = locale
            )
            add(problem)
        }
    }
}

/** Lists what is wrong with a prompt template: it is blank, or it uses a {name} that is not a known placeholder. */
internal fun promptTemplateProblems(template: String): List<InputProblem> {
    if (template.isBlank()) {
        return listOf(InputProblem("promptTemplate", ProblemKind.BLANK, "promptTemplate must not be blank"))
    }

    val names = promptPlaceholders.map { "{$it}" }
    val known = names.dropLast(1).joinToString(", ") + " and " + names.last()
    val unknownNames = promptPlaceholderPattern
        .findAll(template)
        .map { it.groupValues[1] }
        .distinct()
        .filter { it !in promptPlaceholders }

    return unknownNames
        .map {
            InputProblem("promptTemplate", ProblemKind.UNKNOWN, "promptTemplate uses {$it}, but only $known are known")
        }
        .toList()
}
